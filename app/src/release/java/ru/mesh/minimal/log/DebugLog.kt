package ru.mesh.minimal.log

import android.content.Context

/**
 * В release-сборке отладочные логи не отправляются и не пишутся.
 * API совпадает с debug-версией, чтобы основной код собирался одинаково.
 */
object DebugLog {
    fun init(context: Context) = Unit

    fun d(tag: String, message: String) = Unit

    fun i(tag: String, message: String) = Unit

    fun w(tag: String, message: String) = Unit

    fun e(tag: String, message: String, error: Throwable? = null) = Unit
}
