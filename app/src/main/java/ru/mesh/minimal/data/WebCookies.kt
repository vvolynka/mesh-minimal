package ru.mesh.minimal.data

import android.webkit.CookieManager

/**
 * Мост между cookie-сессией WebView и сетевыми запросами приложения.
 *
 * Для обычных familyweb-запросов достаточно Bearer-токена, но запуск ЦДЗ
 * и скачивание части вложений используют SSO-cookie. WebView-вход собирает
 * их автоматически, а этот объект переносит cookie в WebView после
 * восстановления сессии и достаёт токен `aupd_token`.
 */
object WebCookies {
    const val SCHOOL_URL = "https://school.mos.ru"
    const val UCHEBNIK_URL = "https://uchebnik.mos.ru"
    private const val LOGIN_URL = "https://login.mos.ru"
    private const val DNEVNIK_URL = "https://dnevnik.mos.ru"

    /** Все домены МЭШ, которым может понадобиться SSO-cookie. */
    private val mosHosts = listOf(SCHOOL_URL, LOGIN_URL, UCHEBNIK_URL, DNEVNIK_URL)

    fun install(school: String, uchebnik: String, token: String = "") {
        val manager = CookieManager.getInstance()
        manager.setAcceptCookie(true)

        val schoolCookies = linkedMapOf<String, String>()
        parse(school).forEach { (name, value) -> schoolCookies[name] = value }
        if (schoolCookies["aupd_token"].isNullOrBlank() && token.isNotBlank()) {
            schoolCookies["aupd_token"] = token
        }

        val uchebnikCookies = linkedMapOf<String, String>()
        parse(uchebnik).forEach { (name, value) -> uchebnikCookies[name] = value }
        if (uchebnikCookies["aupd_token"].isNullOrBlank() && token.isNotBlank()) {
            uchebnikCookies["aupd_token"] = token
        }

        // Cookie МЭШ живут на разных поддоменах. WebView не умеет делить
        // один общий jar между school/uchebnik/login, поэтому переносим
        // SSO-набор на каждый домен: иначе запуск ЦДЗ упирается в OAuth
        // и показывает пустую страницу.
        //
        // Но Session-Id-External / Session-Eom-Profile — это сессия
        // uchebnik.mos.ru. Если отправить её на school.mos.ru, launcher
        // может ответить пустой страницей. Такие cookie оставляем только
        // на своём домене и вычищаем с чужих.
        val sessionOnly = setOf("Session-Id-External", "Session-Eom-Profile")
        val shared = linkedMapOf<String, String>()
        schoolCookies.forEach { (name, value) ->
            if (name !in sessionOnly) shared[name] = value
        }
        uchebnikCookies.forEach { (name, value) ->
            if (name !in sessionOnly) shared[name] = value
        }
        mosHosts.forEach { host ->
            val own = when (host) {
                SCHOOL_URL -> schoolCookies
                UCHEBNIK_URL -> uchebnikCookies
                else -> emptyMap()
            }
            val allowSession = host == UCHEBNIK_URL
            sessionOnly.forEach { name ->
                if (!allowSession || !own.containsKey(name)) {
                    delete(manager, host, name)
                }
            }
            // Свои cookie домена не перезаписываем чужими: aupd_token
            // на school и uchebnik может отличаться.
            own.forEach { (name, value) ->
                if (allowSession || name !in sessionOnly) {
                    set(manager, host, name, value)
                }
            }
            shared.forEach { (name, value) ->
                if (!own.containsKey(name)) set(manager, host, name, value)
            }
        }
        manager.flush()
    }

    fun readSchool(): String = read(SCHOOL_URL)

    fun readUchebnik(): String = read(UCHEBNIK_URL)

    fun tokenFrom(cookies: String): String? =
        parse(cookies)["aupd_token"]?.takeIf { it.isNotBlank() }

    fun clear() {
        val manager = CookieManager.getInstance()
        runCatching { manager.removeAllCookies(null) }
        runCatching { manager.flush() }
    }

    private fun read(url: String): String =
        runCatching { CookieManager.getInstance().getCookie(url).orEmpty() }
            .getOrDefault("")

    private fun set(manager: CookieManager, url: String, name: String, value: String) {
        if (name.isBlank() || value.isBlank()) return
        runCatching {
            manager.setCookie(url, "$name=$value; Path=/; Secure")
        }
    }

    private fun delete(manager: CookieManager, url: String, name: String) {
        runCatching {
            manager.setCookie(
                url,
                "$name=; Path=/; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT",
            )
        }
    }

    private fun parse(raw: String): Map<String, String> {
        val result = linkedMapOf<String, String>()
        raw.split(';').forEach { part ->
            val index = part.indexOf('=')
            if (index <= 0) return@forEach
            val name = part.substring(0, index).trim()
            val value = part.substring(index + 1).trim()
            if (name.isNotEmpty() && value.isNotEmpty()) result[name] = value
        }
        return result
    }
}
