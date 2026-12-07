package ru.mesh.minimal.log

import android.content.Context
import android.util.Log

/**
 * Release-сборка не отправляет логи на сервер.
 *
 * Записи хранятся только в локальном файле на устройстве. Из профиля их
 * можно отправить через системное «Поделиться» — например, чтобы приложить
 * к сообщению об ошибке.
 */
object DebugLog {
    private const val TAG = "Mesh"

    @Volatile
    private var crashHandlerInstalled = false

    fun init(context: Context) {
        LogFiles.init(context)
        if (!crashHandlerInstalled) {
            crashHandlerInstalled = true
            val previous = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, error ->
                runCatching {
                    LogFiles.append(
                        "E",
                        "CRASH",
                        "Uncaught в ${thread.name}: ${error.javaClass.simpleName}: ${error.message}",
                        error.stackTraceToString(),
                    )
                }
                previous?.uncaughtException(thread, error)
            }
        }
        LogFiles.append("I", "APP", "Release-сборка: логи хранятся только на устройстве")
    }

    fun d(tag: String, message: String) = write("D", tag, message, null)

    fun i(tag: String, message: String) = write("I", tag, message, null)

    fun w(tag: String, message: String) = write("W", tag, message, null)

    fun e(tag: String, message: String, error: Throwable? = null) =
        write("E", tag, message, error?.stackTraceToString())

    private fun write(level: String, tag: String, message: String, stack: String?) {
        LogFiles.append(level, tag, message, stack)
        when (level) {
            "E" -> Log.e(TAG, "[$tag] $message")
            "W" -> Log.w(TAG, "[$tag] $message")
            "D" -> Log.d(TAG, "[$tag] $message")
            else -> Log.i(TAG, "[$tag] $message")
        }
    }
}
