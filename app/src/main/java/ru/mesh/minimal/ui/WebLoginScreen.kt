package ru.mesh.minimal.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import ru.mesh.minimal.data.WebCookies
import ru.mesh.minimal.log.DebugLog

/**
 * Полноэкранный вход через сайт МЭШ.
 *
 * Пользователь проходит обычный SSO, а приложение само забирает cookie
 * `aupd_token` из CookieManager. Пароль и токен не покидают WebView.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebLoginScreen(
    vm: MainViewModel,
    onClose: () -> Unit,
    autoCloseOnLogin: Boolean = true,
) {
    val context = LocalContext.current
    val appState by vm.appState.collectAsStateWithLifecycle()
    val busy by vm.loginBusy.collectAsStateWithLifecycle()
    var webView by remember { mutableStateOf<WebView?>(null) }
    var progress by remember { mutableStateOf(0) }
    var status by remember {
        mutableStateOf(
            if (autoCloseOnLogin) {
                "Войдите в МЭШ, как обычно."
            } else {
                "Войдите по логину и паролю, чтобы открыть ЦДЗ."
            },
        )
    }
    // Токен мог быть получен раньше (вход по токену). В режиме апгрейда
    // после school.mos.ru один раз открываем uchebnik.mos.ru и ждём
    // SSO-cookie Session-Id-External.
    var lastSignature by remember { mutableStateOf("") }
    var navigatedToTasks by remember { mutableStateOf(false) }

    LaunchedEffect(appState) {
        if (autoCloseOnLogin && appState is AppState.Ready) onClose()
    }

    LaunchedEffect(webView) {
        val view = webView ?: return@LaunchedEffect
        while (true) {
            delay(900)
            if (autoCloseOnLogin && appState is AppState.Ready) return@LaunchedEffect
            var school = WebCookies.readSchool()
            var uchebnik = WebCookies.readUchebnik()
            val token = WebCookies.tokenFrom(school)
                ?: WebCookies.tokenFrom(uchebnik)
                ?: continue

            if (!autoCloseOnLogin) {
                // Вход для ЦДЗ всегда начинаем с school.mos.ru: так SSO
                // гарантированно показывает форму и выдаёт свой токен.
                // Затем один раз открываем uchebnik.mos.ru, чтобы SSO
                // поставил Session-Id-External для запуска задания.
                if (!navigatedToTasks) {
                    navigatedToTasks = true
                    status = "Открываем сессию заданий…"
                    view.loadUrl(WebCookies.UCHEBNIK_URL + "/")
                    continue
                }
                val fullSession = hasSiteSession(uchebnik)
                if (!fullSession) {
                    status = "Ожидаем сессию заданий…"
                    continue
                }
                val signature = "full|$token|${uchebnik.length}"
                if (signature == lastSignature) continue
                lastSignature = signature
                DebugLog.i(
                    "AUTH",
                    "WebView cookie: school=${cookieNames(school).joinToString(",")} " +
                        "uchebnik=${cookieNames(uchebnik).joinToString(",")}",
                )
                status = "Сессия заданий получена. Входим…"
                vm.signInFromWeb(school, uchebnik)
                continue
            }

            val siteReady = hasSiteSession(school) || hasSiteSession(uchebnik)
            val signature = "$token|$siteReady"
            if (signature == lastSignature) continue
            lastSignature = signature
            status = "Токен найден, готовим сессию…"
            // После SSO cookie могут появляться чуть позже токена.
            delay(700)
            school = WebCookies.readSchool().ifBlank { school }
            uchebnik = WebCookies.readUchebnik().ifBlank { uchebnik }
            DebugLog.i(
                "AUTH",
                "WebView cookie: school=${cookieNames(school).joinToString(",")} " +
                    "uchebnik=${cookieNames(uchebnik).joinToString(",")}",
            )
            status = "Токен найден, входим…"
            vm.signInFromWeb(school, uchebnik)
        }
    }

    fun checkNow() {
        val school = WebCookies.readSchool()
        val uchebnik = WebCookies.readUchebnik()
        val token = WebCookies.tokenFrom(school) ?: WebCookies.tokenFrom(uchebnik)
        if (token == null) {
            status = "Токен пока не появился. Завершите вход на сайте МЭШ."
            return
        }
        if (!autoCloseOnLogin && !hasSiteSession(uchebnik)) {
            navigatedToTasks = true
            progress = 5
            status = "Открываем сессию заданий…"
            webView?.loadUrl(WebCookies.UCHEBNIK_URL + "/")
            return
        }
        status = "Проверяем сессию…"
        vm.signInFromWeb(school, uchebnik)
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onClose) {
                        Icon(Icons.Outlined.Close, contentDescription = "Закрыть")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Вход через МЭШ", style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (busy) "Проверяем токен…" else status,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                        )
                    }
                    IconButton(onClick = { webView?.reload() }) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Обновить")
                    }
                }
                if (progress in 1..99) {
                    LinearProgressIndicator(
                        progress = { progress / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp),
                    )
                } else {
                    Spacer(Modifier.height(3.dp))
                }

                Box(modifier = Modifier.weight(1f)) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.databaseEnabled = true
                                settings.allowFileAccess = false
                                settings.allowContentAccess = false
                                settings.mixedContentMode =
                                    android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                settings.mediaPlaybackRequiresUserGesture = true
                                settings.loadsImagesAutomatically = true
                                settings.setSupportZoom(true)
                                // В WebView wide viewport иногда даёт нулевую
                                // высоту layout viewport: login.mos.ru
                                // (height:100dvh) превращается в белый экран.
                                settings.useWideViewPort = false
                                settings.loadWithOverviewMode = false
                                // МЭШ иногда отдаёт пустую страницу WebView-браузеру:
                                // убираем маркер `wv` из UA, сохраняя версию Chrome.
                                settings.userAgentString =
                                    WebSettings.getDefaultUserAgent(ctx)
                                        .replace("; wv", "")
                                        .replace(" Version/4.0", "")
                                CookieManager.getInstance().setAcceptCookie(true)
                                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                                webViewClient = object : WebViewClient() {
                                    override fun onPageStarted(
                                        view: WebView?,
                                        url: String?,
                                        favicon: android.graphics.Bitmap?,
                                    ) {
                                        super.onPageStarted(view, url, favicon)
                                        progress = 5
                                        status = "Загружаем ${safeLoginUrl(url)}…"
                                        DebugLog.d("AUTH", "WebView login → ${safeLoginUrl(url)}")
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        super.onPageFinished(view, url)
                                        progress = 100
                                        if (Uri.parse(url.orEmpty()).host == "login.mos.ru") {
                                            // login.mos.ru использует height:100dvh.
                                            // В Android WebView эти единицы иногда
                                            // вычисляются в 0, и форма входа
                                            // превращается в белый экран. Задаём
                                            // высоту в пикселях и возвращаем скролл.
                                            fixLoginViewport(view)
                                            view?.postDelayed({ fixLoginViewport(view) }, 600)
                                            view?.postDelayed({ fixLoginViewport(view) }, 1800)
                                        }
                                        DebugLog.d("AUTH", "WebView login ✓ ${safeLoginUrl(url)}")
                                        DebugLog.i(
                                            "AUTH",
                                            "WebView login cookie: " +
                                                "school=${cookieNames(WebCookies.readSchool())}" +
                                                " uchebnik=${cookieNames(WebCookies.readUchebnik())}",
                                        )
                                        val hasToken = WebCookies.tokenFrom(
                                            WebCookies.readSchool(),
                                        ) != null || WebCookies.tokenFrom(
                                            WebCookies.readUchebnik(),
                                        ) != null
                                        val hasSession = hasSiteSession(
                                            WebCookies.readSchool() + ";" +
                                                WebCookies.readUchebnik(),
                                        )
                                        status = when {
                                            !autoCloseOnLogin && hasSession ->
                                                "Сессия получена. Проверяем…"
                                            autoCloseOnLogin && hasToken ->
                                                "Токен найден. Проверяем…"
                                            autoCloseOnLogin ->
                                                "Загружено: ${safeLoginUrl(url)}"
                                            else ->
                                                "Войдите по логину и паролю, чтобы открыть ЦДЗ."
                                        }
                                    }

                                    override fun onReceivedError(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                        error: WebResourceError?,
                                    ) {
                                        super.onReceivedError(view, request, error)
                                        if (request?.isForMainFrame == true) {
                                            progress = 100
                                            status = "Ошибка ${error?.errorCode ?: "?"}: " +
                                                safeLoginUrl(request.url.toString())
                                            DebugLog.w(
                                                "AUTH",
                                                "WebView login error ${error?.errorCode} " +
                                                    "${error?.description} " +
                                                    safeLoginUrl(request.url.toString()),
                                            )
                                        }
                                    }

                                    override fun onReceivedHttpError(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                        errorResponse: android.webkit.WebResourceResponse?,
                                    ) {
                                        super.onReceivedHttpError(view, request, errorResponse)
                                        val url = request?.url ?: return
                                        if (request.isForMainFrame) {
                                            progress = 100
                                            status = "HTTP ${errorResponse?.statusCode}: " +
                                                safeLoginUrl(url.toString())
                                            DebugLog.w(
                                                "AUTH",
                                                "WebView login HTTP ${errorResponse?.statusCode} " +
                                                    safeLoginUrl(url.toString()),
                                            )
                                        }
                                    }

                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                    ): Boolean {
                                        val uri = request?.url ?: return false
                                        return when (uri.scheme?.lowercase()) {
                                            "http", "https" -> false
                                            else -> {
                                                runCatching {
                                                    context.startActivity(
                                                        Intent(Intent.ACTION_VIEW, uri),
                                                    )
                                                }
                                                true
                                            }
                                        }
                                    }
                                }
                                webChromeClient = object : android.webkit.WebChromeClient() {
                                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                        progress = newProgress
                                    }
                                }
                                // Оба режима начинаем с school.mos.ru.
                                // В режиме ЦДЗ после входа сами откроем
                                // uchebnik.mos.ru для SSO-cookie.
                                loadUrl("https://school.mos.ru/")
                                webView = this
                            }
                        },
                        update = { webView = it },
                    )

                    if (progress in 0..99 && !busy) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.background),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(28.dp),
                                    strokeWidth = 2.5.dp,
                                )
                                Text(
                                    "Загружаем сайт МЭШ…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    if (busy) {
                        Surface(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(18.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                )
                                Text(
                                    "Проверяем токен МЭШ…",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = {
                            progress = 5
                            status = "Открываем сайт МЭШ…"
                            webView?.loadUrl("https://school.mos.ru/")
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Открыть МЭШ")
                    }
                    Button(
                        onClick = { checkNow() },
                        modifier = Modifier.weight(1f),
                        enabled = !busy,
                    ) {
                        Text("Я вошёл")
                    }
                }
                Text(
                    if (autoCloseOnLogin) {
                        "Приложение не видит пароль. Оно забирает только cookie сессии " +
                            "school.mos.ru, чтобы работать с дневником и ЦДЗ."
                    } else {
                        "Для ЦДЗ нужна сессия сайта. Если сайт не просит пароль — " +
                            "нажмите «Войти заново»."
                    },
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(
                    onClick = {
                        // Сброс WebView-cookie: старый токен мог «залипнуть»
                        // и мешать странице входа показать форму.
                        WebCookies.clear()
                        lastSignature = ""
                        navigatedToTasks = false
                        progress = 5
                        status = "Войдите по логину и паролю, чтобы открыть ЦДЗ."
                        webView?.loadUrl("https://school.mos.ru/")
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                ) {
                    Text("Войти заново (сбросить cookie)")
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webView?.stopLoading()
            webView?.destroy()
            webView = null
        }
    }
}

/**
 * Чинит вёрстку login.mos.ru в WebView.
 *
 * Сайт задаёт высоту через `100dvh`, а WebView на части устройств считает
 * такие единицы нулевыми: body получает height 0, и форма оказывается
 * обрезанной, хотя DOM и поля доступны. Подставляем реальную высоту окна
 * в пикселях.
 */
private fun fixLoginViewport(view: WebView?) {
    view ?: return
    view.evaluateJavascript(
        """
        (function () {
          var h = window.innerHeight || document.documentElement.clientHeight || 0;
          if (!h) return;
          var id = 'mesh-login-vh';
          var st = document.getElementById(id);
          if (!st) {
            st = document.createElement('style');
            st.id = id;
            (document.head || document.documentElement).appendChild(st);
          }
          st.textContent =
            'html,body,.system__body{height:' + h + 'px!important;min-height:' + h + 'px!important}' +
            '.system__layout{height:' + h + 'px!important;min-height:' + h + 'px!important;overflow:auto!important}';
          if (window.__meshLoginHeight !== h) {
            window.__meshLoginHeight = h;
            window.scrollTo(0, 0);
            var layout = document.querySelector('.system__layout');
            if (layout) layout.scrollTop = 0;
          }
        })();
        """.trimIndent(),
        null,
    )
}

private fun cookieNames(raw: String): List<String> =
    raw.split(';').mapNotNull { part ->
        val index = part.indexOf('=')
        if (index <= 0) null else part.substring(0, index).trim().ifBlank { null }
    }

private fun hasSiteSession(raw: String): Boolean =
    cookieNames(raw).any { it == "Session-Id-External" }

/** URL для логов: без query и фрагмента (там бывают коды OAuth). */
private fun safeLoginUrl(raw: String?): String {
    if (raw.isNullOrBlank()) return "—"
    val fallback = raw.substringBefore('?').take(120)
    return runCatching {
        val uri = java.net.URI(raw)
        buildString {
            append(uri.host.orEmpty())
            append(uri.path.orEmpty())
        }.ifBlank { fallback }
    }.getOrDefault(fallback)
}
