package ru.mesh.minimal.ui.components

import android.annotation.SuppressLint
import android.content.Intent
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.json.JSONTokener
import ru.mesh.minimal.data.Session
import ru.mesh.minimal.log.DebugLog
import ru.mesh.minimal.ui.AppState
import ru.mesh.minimal.ui.CdzViewState
import ru.mesh.minimal.ui.LlmState
import ru.mesh.minimal.ui.MainViewModel

/**
 * Полноэкранный ЦДЗ: официальный запуск открывается в WebView с cookie сессии.
 * Если в профиле задан API-ключ, текущий текст страницы можно отправить ИИ.
 */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CdzScreen(
    vm: MainViewModel,
    state: CdzViewState,
    onClose: () -> Unit,
    onRetry: () -> Unit = {},
    onWebLogin: () -> Unit = {},
) {
    val context = LocalContext.current
    val llmState by vm.llmState.collectAsStateWithLifecycle()
    val settings by vm.llmSettings.collectAsStateWithLifecycle()
    val sessionFull by vm.cdzSessionFull.collectAsStateWithLifecycle()
    val appState by vm.appState.collectAsStateWithLifecycle()
    val session = (appState as? AppState.Ready)?.session
    val ready = state as? CdzViewState.Ready

    var webView by remember { mutableStateOf<WebView?>(null) }
    var progress by remember { mutableIntStateOf(0) }
    var pageReady by remember { mutableStateOf(false) }
    var extracting by remember { mutableStateOf(false) }
    var blankPage by remember { mutableStateOf(false) }
    val alive = remember { java.util.concurrent.atomic.AtomicBoolean(true) }

    fun extractText(onResult: (String) -> Unit) {
        val view = webView
        if (view == null) {
            onResult("")
            return
        }
        runCatching {
            view.evaluateJavascript(EXTRACT_JS) { raw ->
                if (!alive.get()) return@evaluateJavascript
                val text = runCatching {
                    JSONTokener(raw).nextValue() as? String
                }.getOrNull().orEmpty()
                onResult(text.trim())
            }
        }.onFailure { onResult("") }
    }

    fun askAi(title: String) {
        if (settings.isConfigured.not()) {
            Toast.makeText(
                context,
                "Сначала добавьте API-ключ в профиле",
                Toast.LENGTH_SHORT,
            ).show()
            return
        }
        if (extracting) return
        extracting = true
        extractText { text ->
            extracting = false
            vm.askLlm(title, text)
        }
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
            Box(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.safeDrawing),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 4.dp, end = 4.dp, top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = onClose) {
                            Icon(Icons.Outlined.Close, contentDescription = "Закрыть")
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when (state) {
                                    is CdzViewState.Loading -> state.title
                                    is CdzViewState.Ready -> state.title
                                    else -> "Цифровое задание"
                                }.ifBlank { "Цифровое задание" },
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (ready != null) {
                                    hostOf(ready.url)
                                } else {
                                    "Открываем в МЭШ…"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                        if (ready != null) {
                            IconButton(
                                onClick = { askAi(ready.title) },
                                enabled = pageReady && !extracting,
                            ) {
                                if (extracting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp,
                                    )
                                } else {
                                    Icon(
                                        Icons.Outlined.AutoAwesome,
                                        contentDescription = "Спросить ИИ по заданию",
                                        tint = if (pageReady) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                }
                            }
                            IconButton(onClick = {
                                pageReady = false
                                webView?.reload()
                            }) {
                                Icon(Icons.Outlined.Refresh, contentDescription = "Обновить")
                            }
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

                    when (state) {
                        is CdzViewState.Ready -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                            ) {
                            AndroidView(
                                modifier = Modifier.fillMaxSize(),
                                factory = { ctx ->
                                    WebView(ctx).apply {
                                        setBackgroundColor(android.graphics.Color.TRANSPARENT)
                                        this.settings.javaScriptEnabled = true
                                        this.settings.domStorageEnabled = true
                                        this.settings.databaseEnabled = true
                                        this.settings.allowFileAccess = false
                                        this.settings.allowContentAccess = false
                                        this.settings.mixedContentMode =
                                            android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                        this.settings.mediaPlaybackRequiresUserGesture = true
                                        this.settings.loadsImagesAutomatically = true
                                        this.settings.setSupportZoom(true)
                                        this.settings.builtInZoomControls = true
                                        this.settings.displayZoomControls = false
                                        this.settings.useWideViewPort = false
                                        this.settings.loadWithOverviewMode = false
                                        this.settings.javaScriptCanOpenWindowsAutomatically = true
                                        // МЭШ иногда отдаёт пустую страницу WebView-браузеру:
                                        // убираем маркер `wv` из UA, сохраняя версию Chrome.
                                        this.settings.userAgentString =
                                            WebSettings.getDefaultUserAgent(ctx)
                                                .replace("; wv", "")
                                                .replace(" Version/4.0", "")
                                        CookieManager.getInstance().setAcceptCookie(true)
                                        CookieManager.getInstance()
                                            .setAcceptThirdPartyCookies(this, true)
                                        webViewClient = object : WebViewClient() {
                                            override fun onPageStarted(
                                                view: WebView?,
                                                url: String?,
                                                favicon: android.graphics.Bitmap?,
                                            ) {
                                                super.onPageStarted(view, url, favicon)
                                                DebugLog.d("CDZ", "WebView → ${safeUrl(url)}")
                                                blankPage = false
                                                progress = 5
                                                pageReady = false
                                            }

                                            override fun onPageFinished(
                                                view: WebView?,
                                                url: String?,
                                            ) {
                                                super.onPageFinished(view, url)
                                                DebugLog.d("CDZ", "WebView ✓ ${safeUrl(url)}")
                                                if (!url.isNullOrBlank()) {
                                                    val names = cookieNames(
                                                        CookieManager.getInstance()
                                                            .getCookie(url)
                                                            .orEmpty(),
                                                    )
                                                    if (names.isNotEmpty()) {
                                                        DebugLog.i(
                                                            "CDZ",
                                                            "WebView cookie: " +
                                                                names.joinToString(","),
                                                        )
                                                    }
                                                }
                                                progress = 100
                                                pageReady = true
                                                // В WebView login.mos.ru и ЦДЗ
                                                // используют 100dvh. На части
                                                // устройств эти единицы равны 0,
                                                // и страница остаётся белой.
                                                fixCdzViewport(view)
                                                view?.postDelayed({ fixCdzViewport(view) }, 700)
                                                view?.postDelayed({ fixCdzViewport(view) }, 2_000)
                                                val target = view ?: return
                                                val finishedUrl = url ?: return
                                                fun probe(attempt: Int) {
                                                    target.postDelayed({
                                                        if (!alive.get() || target.url != finishedUrl) {
                                                            return@postDelayed
                                                        }
                                                        runCatching {
                                                            target.evaluateJavascript(
                                                                """
                                                                (function() {
                                                                  try {
                                                                    var b = document.body || {};
                                                                    var app = document.getElementById('app');
                                                                    var loading = document.getElementById('loading');
                                                                    var style = b.nodeType
                                                                      ? getComputedStyle(b) : {};
                                                                    return [
                                                                      'state=' + document.readyState,
                                                                      'text=' + ((b.innerText || '').trim().length),
                                                                      'nodes=' + (b.querySelectorAll
                                                                        ? b.querySelectorAll('*').length : 0),
                                                                      'app=' + (app ? app.children.length : -1),
                                                                      'loading=' + (loading ? 1 : 0),
                                                                      'path=' + (location.protocol === 'data:'
                                                                        ? 'data:' : location.pathname.slice(0, 80)),
                                                                      'title=' + (document.title || '').slice(0, 40),
                                                                      'bg=' + (style.backgroundColor || ''),
                                                                      'size=' + window.innerWidth + 'x' + window.innerHeight,
                                                                      'height=' + (document.documentElement
                                                                        ? document.documentElement.scrollHeight : 0)
                                                                    ].join(' ');
                                                                  } catch (e) { return 'err=' + e; }
                                                                })()
                                                                """.trimIndent(),
                                                            ) { raw ->
                                                                if (!alive.get()) {
                                                                    return@evaluateJavascript
                                                                }
                                                                val info = raw.trim().trim('"').take(240)
                                                                DebugLog.i("CDZ", "DOM $info")
                                                                val length = info.intField("text")
                                                                val appChildren = info.intField("app")
                                                                val loading = info.intField("loading")
                                                                val stuck = length == 0 ||
                                                                    (loading == 1 && appChildren == 0)
                                                                if (stuck) {
                                                                    if (attempt >= 2) {
                                                                        DebugLog.w(
                                                                            "CDZ",
                                                                            "WebView пустая страница: " +
                                                                                safeUrl(finishedUrl),
                                                                        )
                                                                        blankPage = true
                                                                    } else {
                                                                        probe(attempt + 1)
                                                                    }
                                                                } else {
                                                                    blankPage = false
                                                                }
                                                            }
                                                        }
                                                    }, if (attempt == 0) 2_500 else 3_000)
                                                }
                                                probe(0)
                                            }

                                            override fun onReceivedHttpError(
                                                view: WebView?,
                                                request: WebResourceRequest?,
                                                errorResponse: android.webkit.WebResourceResponse?,
                                            ) {
                                                super.onReceivedHttpError(view, request, errorResponse)
                                                val url = request?.url ?: return
                                                val path = url.path.orEmpty()
                                                val interesting = request.isForMainFrame ||
                                                    path.contains("/acl/") ||
                                                    path.contains("/session") ||
                                                    path.contains("/authenticate") ||
                                                    path.contains("/exam/") ||
                                                    path.contains("/launcher/")
                                                if (interesting) {
                                                    DebugLog.w(
                                                        "CDZ",
                                                        "WebView HTTP ${errorResponse?.statusCode} " +
                                                            "${if (request.isForMainFrame) "main" else "sub"} " +
                                                            safeUrl(url.toString()),
                                                    )
                                                }
                                            }

                                            override fun onReceivedError(
                                                view: WebView?,
                                                request: WebResourceRequest?,
                                                error: WebResourceError?,
                                            ) {
                                                super.onReceivedError(view, request, error)
                                                if (request?.isForMainFrame == true) {
                                                    DebugLog.e(
                                                        "CDZ",
                                                        "WebView error ${error?.errorCode} " +
                                                            "${error?.description} " +
                                                            safeUrl(request.url.toString()),
                                                    )
                                                    pageReady = true
                                                }
                                            }

                                            override fun shouldInterceptRequest(
                                                view: WebView?,
                                                request: WebResourceRequest?,
                                            ): android.webkit.WebResourceResponse? {
                                                val url = request?.url
                                                if (url != null && url.scheme?.lowercase() in
                                                    setOf("http", "https")
                                                ) {
                                                    val path = url.path.orEmpty()
                                                    if (path.contains("/acl/api/session") ||
                                                        path.contains("/authenticate")
                                                    ) {
                                                        DebugLog.d(
                                                            "CDZ",
                                                            "WebView запрос ${request.method} " +
                                                                safeUrl(url.toString()),
                                                        )
                                                    }
                                                }
                                                return super.shouldInterceptRequest(view, request)
                                            }

                                            override fun shouldOverrideUrlLoading(
                                                view: WebView?,
                                                request: WebResourceRequest?,
                                            ): Boolean {
                                                val uri = request?.url ?: return false
                                                return when (uri.scheme?.lowercase()) {
                                                    "http", "https" -> {
                                                        DebugLog.d(
                                                            "CDZ",
                                                            "WebView nav ${safeUrl(uri.toString())}",
                                                        )
                                                        false
                                                    }
                                                    else -> {
                                                        DebugLog.w(
                                                            "CDZ",
                                                            "WebView nav ${uri.scheme}: ${safeUrl(uri.toString())}",
                                                        )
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
                                        webChromeClient = object : WebChromeClient() {
                                            override fun onProgressChanged(
                                                view: WebView?,
                                                newProgress: Int,
                                            ) {
                                                progress = newProgress
                                            }

                                            override fun onConsoleMessage(
                                                consoleMessage: ConsoleMessage?,
                                            ): Boolean {
                                                val message = consoleMessage ?: return true
                                                val safe = message.message()
                                                    .replace(Regex("\\?\\S*"), "?…")
                                                    .replace(Regex("[?#][^\\s]*"), "")
                                                    .take(180)
                                                DebugLog.w(
                                                    "CDZ",
                                                    "console ${message.messageLevel()}: $safe " +
                                                        "(${message.sourceId().substringAfterLast('/')}:" +
                                                        "${message.lineNumber()})",
                                                )
                                                return true
                                            }
                                        }
                                        loadCdzUrl(this, state.url, session)
                                        webView = this
                                    }
                                },
                                update = { view ->
                                    if (view.url == null) loadCdzUrl(view, state.url, session)
                                },
                            )
                            if (!sessionFull) {
                                Surface(
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .fillMaxWidth(),
                                    color = MaterialTheme.colorScheme.errorContainer,
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            "Вход только по токену — для ЦДЗ нужна сессия сайта.",
                                            modifier = Modifier.weight(1f),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                        )
                                        TextButton(onClick = onWebLogin) { Text("Войти") }
                                    }
                                }
                            }
                            if (pageReady && blankPage) {
                                EmptyPagePanel(
                                    modifier = Modifier.align(Alignment.BottomCenter),
                                    sessionFull = sessionFull,
                                    onRetry = onRetry,
                                    onWebLogin = onWebLogin,
                                    onClose = onClose,
                                )
                            }
                            }
                        }

                        is CdzViewState.Loading -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .weight(1f),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(28.dp),
                                        strokeWidth = 2.5.dp,
                                    )
                                    Text(
                                        "Получаем ссылку у МЭШ…",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        is CdzViewState.Error -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .weight(1f),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    modifier = Modifier.padding(28.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Icon(
                                        Icons.Outlined.ErrorOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(34.dp),
                                    )
                                    Text(
                                        "Не удалось открыть ЦДЗ",
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    Text(
                                        state.message,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    if (!sessionFull) {
                                        Button(onClick = onWebLogin) {
                                            Text("Войти через сайт МЭШ")
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TextButton(onClick = onRetry) { Text("Ещё раз") }
                                        TextButton(onClick = onClose) { Text("Закрыть") }
                                    }
                                }
                            }
                        }

                        CdzViewState.Idle -> Unit
                    }
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            alive.set(false)
            webView?.stopLoading()
            webView?.destroy()
            webView = null
        }
    }

    if (llmState !is LlmState.Idle) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { vm.resetLlm() },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            LlmSheetContent(
                state = llmState,
                onClose = { vm.resetLlm() },
            )
        }
    }
}

@Composable
private fun LlmSheetContent(
    state: LlmState,
    onClose: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(bottom = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Outlined.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                "Помощник ИИ",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
            )
            IconButton(onClick = onClose) {
                Icon(Icons.Outlined.Close, contentDescription = "Закрыть")
            }
        }

        when (state) {
            is LlmState.Loading -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 36.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(26.dp),
                            strokeWidth = 2.5.dp,
                        )
                        Text(
                            "Думаем над заданием…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            is LlmState.Error -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        Icons.Outlined.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(30.dp),
                    )
                    Text(
                        state.message,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Button(onClick = onClose) { Text("Понятно") }
                }
            }

            is LlmState.Ready -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 460.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(top = 8.dp, bottom = 12.dp),
                ) {
                    Text(
                        state.text,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = {
                            clipboard.setText(AnnotatedString(state.text))
                            Toast.makeText(context, "Ответ скопирован", Toast.LENGTH_SHORT)
                                .show()
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            Icons.Outlined.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Копировать")
                    }
                    TextButton(onClick = onClose) { Text("Закрыть") }
                }
            }

            LlmState.Idle -> Unit
        }
    }
}

/**
 * Перекрытие для случая, когда МЭШ вернул пустую страницу.
 *
 * Чаще всего это неполная SSO-сессия: вход по токену не создаёт cookie,
 * которые требует launcher ЦДЗ. Предлагаем повторный запуск и вход через сайт.
 */
@Composable
private fun EmptyPagePanel(
    modifier: Modifier,
    sessionFull: Boolean,
    onRetry: () -> Unit,
    onWebLogin: () -> Unit,
    onClose: () -> Unit,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(20.dp),
        tonalElevation = 4.dp,
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("МЭШ вернул пустую страницу", style = MaterialTheme.typography.titleMedium)
            Text(
                if (sessionFull) {
                    "Ссылка запуска могла устареть или уже быть использованной. " +
                        "Получите новую и попробуйте снова."
                } else {
                    "Похоже, вход выполнен только по токену. Для ЦДЗ нужна " +
                        "cookie-сессия сайта МЭШ — войдите через сайт один раз."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!sessionFull) {
                    Button(onClick = onWebLogin, modifier = Modifier.weight(1f)) {
                        Text("Войти через МЭШ")
                    }
                }
                Button(onClick = onRetry, modifier = Modifier.weight(1f)) {
                    Text("Ещё раз")
                }
                TextButton(onClick = onClose) { Text("Закрыть") }
            }
        }
    }
}

private val EXTRACT_JS = """
    (function() {
      try {
        var parts = [];
        var main = document.querySelector('main') ||
                   document.querySelector('[role="main"]') ||
                   document.body;
        function read(root) {
          if (!root) return '';
          try {
            var clone = root.cloneNode(true);
            var junk = clone.querySelectorAll('script, style, noscript, nav, footer');
            for (var i = 0; i < junk.length; i++) junk[i].remove();
            return (clone.innerText || clone.textContent || '');
          } catch (e) { return ''; }
        }
        parts.push(read(main));
        var frames = document.querySelectorAll('iframe');
        for (var f = 0; f < frames.length; f++) {
          try {
            var doc = frames[f].contentDocument;
            if (doc && doc.body) parts.push(read(doc.body));
          } catch (e) {}
        }
        var text = parts.join('\n\n');
        return text
          .replace(/[ \t]+/g, ' ')
          .replace(/\n{3,}/g, '\n\n')
          .trim()
          .slice(0, 20000);
      } catch (e) {
        return '';
      }
    })()
""".trimIndent()

/**
 * Подставляет реальную высоту окна вместо `100dvh`/`100vh`.
 *
 * В Android WebView на части прошивок viewport-единицы вычисляются в 0.
 * Тогда `#app` с `min-height:100vh` схлопывается, и ЦДЗ показывает белый
 * экран, хотя DOM загружен.
 */
private fun fixCdzViewport(view: WebView?) {
    view ?: return
    runCatching {
        view.evaluateJavascript(
            """
            (function () {
              var h = window.innerHeight || document.documentElement.clientHeight || 0;
              if (!h) return;
              var id = 'mesh-cdz-vh';
              var st = document.getElementById(id);
              if (!st) {
                st = document.createElement('style');
                st.id = id;
                (document.head || document.documentElement).appendChild(st);
              }
              st.textContent =
                'html,body{height:' + h + 'px!important;min-height:' + h + 'px!important}' +
                '#app,#root{height:' + h + 'px!important;min-height:' + h + 'px!important}' +
                '.system__body{height:' + h + 'px!important;min-height:' + h + 'px!important}' +
                '.system__layout{height:' + h + 'px!important;min-height:' + h + 'px!important;overflow:auto!important}';
            })();
            """.trimIndent(),
            null,
        )
    }
}

private fun hostOf(url: String): String {
    if (url.startsWith("data:", ignoreCase = true)) return "Демо-страница"
    return runCatching { java.net.URI(url).host }.getOrNull().orEmpty().ifBlank { url }
}

/** URL для логов: только хост и путь, без query (в нём одноразовый JWT). */
private fun safeUrl(raw: String?): String {
    if (raw.isNullOrBlank()) return "—"
    if (raw.startsWith("data:", ignoreCase = true)) return "data:"
    val fallback = raw.substringBefore('?').take(120)
    return runCatching {
        val uri = java.net.URI(raw)
        buildString {
            append(uri.host.orEmpty())
            append(uri.path.orEmpty())
        }.ifBlank { fallback }
    }.getOrDefault(fallback)
}

private fun String.intField(name: String): Int =
    Regex("(?:^|\\s)$name=(-?\\d+)")
        .find(this)
        ?.groupValues
        ?.getOrNull(1)
        ?.toIntOrNull() ?: -1

private fun cookieNames(raw: String): List<String> =
    raw.split(';').mapNotNull { part ->
        val index = part.indexOf('=')
        if (index <= 0) null else part.substring(0, index).trim().ifBlank { null }
    }

private fun loadCdzUrl(view: WebView, url: String, session: Session?) {
    if (url.startsWith("http://", ignoreCase = true) ||
        url.startsWith("https://", ignoreCase = true)
    ) {
        val host = runCatching { java.net.URI(url).host }.getOrNull().orEmpty()
        val headers = linkedMapOf<String, String>()
        headers["Referer"] = "https://school.mos.ru/"
        val token = session?.token.orEmpty()
        if (token.isNotBlank() && host.endsWith("mos.ru")) {
            // Часть OAuth-редиректов МЭШ принимает Bearer, даже если cookie
            // неполные. WebView передаёт эти заголовки для главного запроса.
            headers["Authorization"] = "Bearer $token"
            headers["Auth-Token"] = token
            headers["X-Mes-RoleId"] = "1"
            headers["Profile-Type"] = "student"
            val childId = session?.child?.id ?: 0L
            if (childId > 0) headers["Profile-Id"] = childId.toString()
            headers["X-Mes-Subsystem"] =
                if (host == "uchebnik.mos.ru") "testw" else "familyweb"
        }
        view.loadUrl(url, headers)
    } else {
        view.loadUrl(url)
    }
}
