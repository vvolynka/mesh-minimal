package ru.mesh.minimal.log

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Локальный файл логов, общий для debug- и release-сборок.
 *
 * Debug дополнительно отправляет записи на сервер в локальной сети,
 * release — только пишет их сюда. Файл можно отправить через системное
 * «Поделиться» из профиля.
 */
object LogFiles {
    private const val DIR_NAME = "logs"
    private const val FILE_NAME = "mesh-log.txt"
    private const val MAX_BYTES = 1_000_000L
    private const val KEEP_BYTES = 500_000L
    private const val HEADER = "--- старые записи обрезаны ---\n"

    private val lock = Any()
    private val stampFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS")

    @Volatile
    private var directory: File? = null

    fun init(context: Context) {
        if (directory != null) return
        synchronized(lock) {
            if (directory == null) {
                directory = File(context.applicationContext.filesDir, DIR_NAME).apply {
                    if (!exists()) mkdirs()
                }
            }
        }
    }

    fun append(level: String, tag: String, message: String, stack: String? = null) {
        val dir = directory ?: return
        synchronized(lock) {
            runCatching {
                val file = File(dir, FILE_NAME)
                if (file.exists() && file.length() > MAX_BYTES) rotate(file)
                val entry = buildString {
                    append(LocalDateTime.now().format(stampFormat))
                    append(' ')
                    append(level)
                    append(" [")
                    append(tag)
                    append("] ")
                    append(message)
                    if (!stack.isNullOrBlank()) {
                        append('\n')
                        append(stack.trimEnd())
                    }
                    append('\n')
                }
                file.appendText(entry, Charsets.UTF_8)
            }
        }
    }

    fun sizeBytes(): Long {
        val dir = directory ?: return 0
        return synchronized(lock) { File(dir, FILE_NAME).length() }
    }

    fun clear() {
        val dir = directory ?: return
        synchronized(lock) {
            runCatching { File(dir, FILE_NAME).writeText("", Charsets.UTF_8) }
        }
    }

    /** Открывает системное «Поделиться» с текстовым файлом логов. */
    fun share(context: Context): Boolean {
        init(context)
        val dir = directory ?: return false
        val file = synchronized(lock) {
            File(dir, FILE_NAME).also {
                if (!it.exists() || it.length() == 0L) {
                    it.writeText("Логов пока нет.\n", Charsets.UTF_8)
                }
            }
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "МЭШ Лайт — логи")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(send, "Поделиться логами").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
        return true
    }

    private fun rotate(file: File) {
        val length = file.length()
        if (length <= KEEP_BYTES) return
        val tail = ByteArray(KEEP_BYTES.toInt())
        file.inputStream().use { input ->
            input.skip(length - KEEP_BYTES)
            var offset = 0
            while (offset < tail.size) {
                val read = input.read(tail, offset, tail.size - offset)
                if (read <= 0) break
                offset += read
            }
        }
        file.writeText(HEADER, Charsets.UTF_8)
        file.appendBytes(tail)
    }
}
