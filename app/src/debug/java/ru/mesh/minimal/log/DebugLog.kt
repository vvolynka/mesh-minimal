package ru.mesh.minimal.log

import android.content.Context
import android.os.Build
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import ru.mesh.minimal.BuildConfig
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.util.concurrent.ConcurrentLinkedDeque
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Debug-сборка отправляет логи на локальный сервер разработчика.
 *
 * Адрес сервера ищется автоматически по UDP-broadcast, поэтому приложение
 * не нужно пересобирать при смене IP ноутбука. Если поиск не удался,
 * пробуются стандартные адреса эмулятора и adb reverse.
 */
object DebugLog {
    private const val TAG = "MeshDebug"
    private const val DISCOVERY_PORT = 8766
    private const val DISCOVERY_TOKEN = "MESHLOG_DISCOVER_V1"
    private const val MAX_QUEUE = 2000

    private val pending = ConcurrentLinkedDeque<JSONObject>()
    private val pendingCount = AtomicInteger()
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "mesh-debug-log").apply { isDaemon = true }
    }

    @Volatile
    private var endpoint: String? = null

    @Volatile
    private var started = false

    private var device = ""
    private var fallbackIndex = 0

    fun init(context: Context) {
        LogFiles.init(context)
        if (started) return
        started = true
        device = buildString {
            append(Build.MANUFACTURER.replaceFirstChar { it.uppercase() })
            append(' ')
            append(Build.MODEL)
            append(" · Android ")
            append(Build.VERSION.RELEASE)
            append(" (SDK ")
            append(Build.VERSION.SDK_INT)
            append(')')
        }

        val configured = BuildConfig.DEBUG_LOG_URL.trim()
        if (configured.isNotBlank()) {
            endpoint = normalizeEndpoint(configured)
        }

        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val message = "Uncaught в ${thread.name}: ${error.javaClass.simpleName}: ${error.message}"
                val stack = error.stackTraceToString()
                LogFiles.append("E", "CRASH", message, stack)
                enqueue(
                    level = "E",
                    tag = "CRASH",
                    message = message,
                    stack = stack,
                )
                flushBlocking()
            } catch (ignored: Throwable) {
                // Падение не должно маскироваться ошибкой отправки лога.
            }
            previousHandler?.uncaughtException(thread, error)
        }

        executor.execute { worker() }
        i("APP", "Debug-логи включены: ${endpoint ?: "ищу сервер в локальной сети"}")
        i("APP", "Устройство: $device · ${context.packageName}")
    }

    fun d(tag: String, message: String) = write("D", tag, message, null)

    fun i(tag: String, message: String) = write("I", tag, message, null)

    fun w(tag: String, message: String) = write("W", tag, message, null)

    fun e(tag: String, message: String, error: Throwable? = null) =
        write("E", tag, message, error?.stackTraceToString())

    private fun write(level: String, tag: String, message: String, stack: String?) {
        when (level) {
            "E" -> Log.e(TAG, "[$tag] $message", null)
            "W" -> Log.w(TAG, "[$tag] $message")
            "D" -> Log.d(TAG, "[$tag] $message")
            else -> Log.i(TAG, "[$tag] $message")
        }
        LogFiles.append(level, tag, message, stack)
        enqueue(level, tag, message, stack)
    }

    private fun enqueue(level: String, tag: String, message: String, stack: String?) {
        if (!started) return
        val entry = JSONObject()
            .put("ts", System.currentTimeMillis())
            .put("level", level)
            .put("tag", tag)
            .put("message", message.take(MAX_MESSAGE))
            .put("device", device)
        if (!stack.isNullOrBlank()) entry.put("stack", stack.take(MAX_STACK))
        pending.offerLast(entry)
        var count = pendingCount.incrementAndGet()
        while (count > MAX_QUEUE) {
            if (pending.pollFirst() != null) {
                count = pendingCount.decrementAndGet()
            } else {
                pendingCount.set(0)
                break
            }
        }
    }

    private fun worker() {
        var nextDiscoveryAt = 0L
        while (true) {
            try {
                var target = endpoint
                if (target == null) {
                    val now = System.currentTimeMillis()
                    if (now >= nextDiscoveryAt) {
                        target = discoverEndpoint()
                        if (target != null) {
                            endpoint = target
                            i("NET", "Сервер логов найден: $target")
                        } else {
                            nextDiscoveryAt = now + DISCOVERY_RETRY_MS
                        }
                    }
                    if (target == null) {
                        Thread.sleep(500)
                        continue
                    }
                }

                val batch = ArrayList<JSONObject>(64)
                while (batch.size < 100) {
                    val entry = pending.pollFirst() ?: break
                    pendingCount.decrementAndGet()
                    batch += entry
                }
                if (batch.isEmpty()) {
                    Thread.sleep(250)
                    continue
                }
                if (!post(target, batch)) {
                    endpoint = null
                    nextDiscoveryAt = 0
                    for (entry in batch.asReversed()) {
                        pending.offerFirst(entry)
                        pendingCount.incrementAndGet()
                    }
                }
            } catch (interrupted: InterruptedException) {
                return
            } catch (error: Throwable) {
                Log.w(TAG, "log worker error: ${error.message}")
                try {
                    Thread.sleep(1000)
                } catch (interrupted: InterruptedException) {
                    return
                }
            }
        }
    }

    private fun flushBlocking() {
        val target = endpoint ?: discoverEndpoint() ?: return
        val batch = ArrayList<JSONObject>(32)
        while (batch.size < 100) {
            val entry = pending.pollFirst() ?: break
            pendingCount.decrementAndGet()
            batch += entry
        }
        if (batch.isNotEmpty()) post(target, batch)
    }

    private fun discoverEndpoint(): String? {
        val configured = BuildConfig.DEBUG_LOG_URL.trim()
        if (configured.isNotBlank()) return normalizeEndpoint(configured)

        val socket = DatagramSocket()
        try {
            socket.broadcast = true
            socket.soTimeout = 700
            val payload = DISCOVERY_TOKEN.toByteArray()
            for (target in listOf("255.255.255.255", "10.0.2.2")) {
                runCatching {
                    socket.send(
                        DatagramPacket(
                            payload,
                            payload.size,
                            InetAddress.getByName(target),
                            DISCOVERY_PORT,
                        ),
                    )
                }
            }
            val buffer = ByteArray(256)
            val deadline = System.currentTimeMillis() + 1600
            while (System.currentTimeMillis() < deadline) {
                val packet = DatagramPacket(buffer, buffer.size)
                try {
                    socket.receive(packet)
                } catch (timeout: java.net.SocketTimeoutException) {
                    continue
                }
                val reply = String(packet.data, 0, packet.length).trim()
                if (reply.startsWith("MESHLOG")) {
                    val port = reply.split(' ').getOrNull(1)?.toIntOrNull() ?: 8765
                    val host = packet.address?.hostAddress ?: continue
                    return "http://$host:$port/log"
                }
            }
        } catch (ignored: Throwable) {
            // Ниже попробуем резервные адреса.
        } finally {
            runCatching { socket.close() }
        }

        val fallbacks = fallbackEndpoints
        if (fallbacks.isEmpty()) return null
        val candidate = fallbacks[fallbackIndex % fallbacks.size]
        fallbackIndex += 1
        return candidate
    }

    private fun post(target: String, entries: List<JSONObject>): Boolean {
        val body = JSONObject()
            .put("entries", JSONArray(entries))
            .toString()
            .toByteArray(Charsets.UTF_8)
        val connection = (URL(target).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 2000
            readTimeout = 3000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("User-Agent", "MeshDebug/1.0")
        }
        return try {
            connection.outputStream.use { it.write(body) }
            val code = connection.responseCode
            if (code !in 200..299) {
                Log.w(TAG, "log server HTTP $code")
                code in 200..299
            } else {
                true
            }
        } catch (error: Throwable) {
            Log.w(TAG, "log server unavailable: ${error.message}")
            false
        } finally {
            connection.disconnect()
        }
    }

    private fun normalizeEndpoint(raw: String): String {
        var value = raw.trim()
        if (!value.startsWith("http://") && !value.startsWith("https://")) {
            value = "http://$value"
        }
        value = value.trimEnd('/')
        return if (value.endsWith("/log") || value.endsWith("/logs")) {
            value
        } else {
            "$value/log"
        }
    }

    private val fallbackEndpoints: List<String>
        get() = listOf(
            "http://127.0.0.1:8765/log",
            "http://10.0.2.2:8765/log",
        )

    private const val MAX_MESSAGE = 8000
    private const val MAX_STACK = 24000
    private const val DISCOVERY_RETRY_MS = 5000L
}
