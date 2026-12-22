package cn.campora.app.school.bupt

import android.app.Activity
import androidx.lifecycle.repeatOnLifecycle
import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.MimeTypeMap
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceResponse
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.net.http.SslError
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import cn.campora.app.*
import cn.campora.app.design.*
import cn.campora.app.school.*

internal fun isPortalLogin(url: String?): Boolean = runCatching {
    val uri = java.net.URI(url ?: return false)
    uri.scheme == "https" && uri.host == "auth.bupt.edu.cn" &&
        uri.path == "/authserver/login" && uri.port in listOf(-1, 443)
}.getOrDefault(false)

/** Scoped official BUPT campus web viewer (Teaching Cloud homework / campus notices).
 *  Injects persisted encrypted auth.bupt.edu.cn CAS cookies before load so BUPT SSO opens
 *  without re-entering passwords. Strictly restricted to *.bupt.edu.cn; external URLs hand off
 *  to system Custom Tabs. Never replaces Campora's native Compose screens. */
@SuppressLint("SetJavaScriptEnabled")
@Composable internal fun BuptWebViewerPage(
    title: String,
    initialUrl: String,
    ssoCookies: List<PersistedSsoCookie>,
    onOpenExternal: (String) -> Unit,
    onUcloudSessionCaptured: ((String, String) -> Unit)? = null,
    onDownload: ((url: String, userAgent: String, contentDisposition: String, mimeType: String, contentLength: Long, cookieHeader: String, referer: String) -> Unit)? = null,
    onRenewPortal: (suspend () -> Boolean)? = null,
    identity: () -> SchoolIdentity? = { null },
    onClose: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var browserMenu by remember { mutableStateOf(false) }
    val notices = initialUrl == BuptWebSessionBridge.OFFICIAL_NOTICES_URL
    var renewRequested by remember(initialUrl) { mutableStateOf(false) }
    val dark = LocalCampusDark.current
    val bg = CampusPalette.background(dark)
    val card = CampusPalette.card(dark)
    val border = CampusPalette.cardBorder(dark)
    val ink = CampusPalette.ink(dark)
    val muted = CampusPalette.muted(dark)
    val accent = CampusPalette.accent(dark)

    val isUcloud = remember(initialUrl) { BuptWebSessionBridge.isUcloudUrl(initialUrl) }
    val effectiveUrl = remember(initialUrl) { BuptWebSessionBridge.webEntry(initialUrl) }
    var renderer by remember { mutableIntStateOf(0) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var loadError by remember(initialUrl) { mutableStateOf("") }
    val coordinator = remember(initialUrl) {
        if (isUcloud) BuptWebSessionCoordinator(initialUrl, identity,
            renew = { onRenewPortal?.invoke() == true },
            captured = { token, user -> onUcloudSessionCaptured?.invoke(token, user) },
            error = { loadError = it })
        else null
    }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(webViewRef, coordinator, lifecycle) {
        val view = webViewRef ?: return@LaunchedEffect
        if (coordinator != null) lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            coordinator.watch(view)
        }
    }
    var progress by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var currentUrl by remember { mutableStateOf(effectiveUrl) }
    var canGoBack by remember { mutableStateOf(false) }
    var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }

    val fileChooserLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val cb = pendingFileCallback
        pendingFileCallback = null
        if (cb == null) return@rememberLauncherForActivityResult
        if (result.resultCode != Activity.RESULT_OK) {
            cb.onReceiveValue(null)
            return@rememberLauncherForActivityResult
        }
        val uris = extractChooserUris(result.data)
        cb.onReceiveValue(if (uris.isNotEmpty()) uris.toTypedArray() else null)
    }

    BackHandler(enabled = canGoBack) {
        webViewRef?.goBack()
    }

    LaunchedEffect(ssoCookies) {
        if (!isUcloud) BuptWebSessionBridge.syncCookies(ssoCookies)

    }

    LaunchedEffect(renewRequested) {
        if (!renewRequested || onRenewPortal == null) return@LaunchedEffect
        val view = webViewRef ?: return@LaunchedEffect
        val renewed = try { onRenewPortal() }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { false }
        if (renewed && view === webViewRef && isPortalLogin(view.url)) view.loadUrl(effectiveUrl)
    }

    DisposableEffect(Unit) {
        onDispose {
            pendingFileCallback?.onReceiveValue(null)
            pendingFileCallback = null
            coordinator?.stop()
            webViewRef?.setDownloadListener(null)
            webViewRef?.stopLoading()
            webViewRef?.destroy()
            webViewRef = null
        }
    }

    Column(
        Modifier.fillMaxSize()
            .background(bg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Slim top status & quick action bar (leaves room for CampusFixedHeader back disc on left)
        Row(
            Modifier.fillMaxWidth()
                .height(68.dp)
                .padding(start = 74.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (notices) "北邮官方门户" else "北邮官方网页",
                    fontSize = 11.sp,
                    color = muted,
                    maxLines = 1
                )
            }
            if (canGoBack) {
                Box(
                    Modifier.size(38.dp).clip(RoundedCornerShape(50)).background(card)
                        .then(if (border.alpha > 0f) Modifier.border(.5.dp, border, RoundedCornerShape(50)) else Modifier)
                        .campusClickable(role = Role.Button) { webViewRef?.goBack() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.ArrowBack, "网页后退", tint = ink, modifier = Modifier.size(18.dp))
                }
            }
            Box(
                Modifier.size(38.dp).clip(RoundedCornerShape(50)).background(card)
                    .then(if (border.alpha > 0f) Modifier.border(.5.dp, border, RoundedCornerShape(50)) else Modifier)
                    .campusClickable(role = Role.Button) {
                        loadError = ""
                        if (!isUcloud) BuptWebSessionBridge.syncCookies(ssoCookies)

                        if (coordinator != null) coordinator.retry() else webViewRef?.reload()
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Refresh, if (isUcloud) "重新登录教学云" else "刷新网页", tint = ink, modifier = Modifier.size(18.dp))
            }
            Box(
                Modifier.height(38.dp).clip(RoundedCornerShape(50)).background(card)
                    .then(if (border.alpha > 0f) Modifier.border(.5.dp, border, RoundedCornerShape(50)) else Modifier)
                    .campusClickable(role = Role.Button) {
                        if (isUcloud) browserMenu = true else onOpenExternal(currentUrl.ifBlank { initialUrl })
                    }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(if (isUcloud) "浏览器 ▾" else "浏览器 ↗", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = ink)
                if (isUcloud) androidx.compose.material3.DropdownMenu(
                    expanded = browserMenu, onDismissRequest = { browserMenu = false }
                ) {
                    if (initialUrl != BuptWebSessionBridge.UCLOUD_HOME_URL) {
                        androidx.compose.material3.DropdownMenuItem(text = { Text("打开原作业页") }, onClick = {
                            browserMenu = false
                            loadError = ""
                            webViewRef?.let { coordinator?.openOriginal(it) }
                        })
                    }
                    androidx.compose.material3.DropdownMenuItem(text = { Text("原生浏览模式") }, onClick = {
                        browserMenu = false
                        context.startActivity(Intent(context, BuptBrowserActivity::class.java))
                    })
                    androidx.compose.material3.DropdownMenuItem(text = { Text("系统浏览器打开") }, onClick = {
                        browserMenu = false
                        onOpenExternal(initialUrl)
                    })
                }
            }
        }

        if (loading && progress < 100) {
            LinearProgressIndicator(
                progress = { (progress / 100f).coerceIn(0.05f, 1f) },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = accent,
                trackColor = CampusPalette.divider(dark)
            )
        } else {
            Box(Modifier.fillMaxWidth().height(.5.dp).background(CampusPalette.divider(dark)))
        }

        Box(Modifier.fillMaxWidth().weight(1f)) {
        key(initialUrl, renderer) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                if (!isUcloud) BuptWebSessionBridge.syncCookies(ssoCookies)

                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    settings.allowFileAccess = false
                    settings.allowContentAccess = true
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    if (onDownload != null) {
                        setDownloadListener { url, userAgent, contentDisposition, mimetype, contentLength ->
                            val cookieHeader = runCatching { CookieManager.getInstance().getCookie(url).orEmpty() }.getOrDefault("")
                            val referer = currentUrl.ifBlank { initialUrl }
                            onDownload(url, userAgent.orEmpty(), contentDisposition.orEmpty(), mimetype.orEmpty(), contentLength, cookieHeader, referer)
                        }
                    }
                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            progress = newProgress
                            loading = newProgress < 100
                        }

                        override fun onShowFileChooser(
                            webView: WebView?,
                            filePathCallback: ValueCallback<Array<Uri>>?,
                            fileChooserParams: FileChooserParams?
                        ): Boolean {
                            if (webView?.url?.startsWith("http://") == true) return false
                            pendingFileCallback?.onReceiveValue(null)
                            pendingFileCallback = filePathCallback
                            val allowMultiple = fileChooserParams?.mode == FileChooserParams.MODE_OPEN_MULTIPLE
                            val mimeTypes = resolveChooserMimeTypes(fileChooserParams?.acceptTypes)
                            val baseIntent = Intent(Intent.ACTION_GET_CONTENT).apply {
                                addCategory(Intent.CATEGORY_OPENABLE)
                                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, allowMultiple)
                                when (mimeTypes.size) {
                                    0 -> type = "*/*"
                                    1 -> type = mimeTypes.first()
                                    else -> {
                                        type = "*/*"
                                        putExtra(Intent.EXTRA_MIME_TYPES, mimeTypes.toTypedArray())
                                    }
                                }
                            }
                            val chooser = Intent.createChooser(baseIntent, "选择要上传的文件")
                            return runCatching {
                                fileChooserLauncher.launch(chooser)
                                true
                            }.getOrElse {
                                pendingFileCallback?.onReceiveValue(null)
                                pendingFileCallback = null
                                false
                            }
                        }
                    }
                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest): WebResourceResponse? {
                            if (request.url.scheme == "http" && (!notices ||
                                    request.url.host != "my.bupt.edu.cn" || request.url.port !in listOf(-1, 80) ||
                                    request.method !in listOf("GET", "HEAD"))) {
                                return WebResourceResponse("text/plain", "UTF-8", 403, "HTTPS Required", emptyMap(), null)
                            }
                            return null
                        }

                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                            loading = true
                            loadError = ""
                            if (!url.isNullOrBlank()) currentUrl = url
                            canGoBack = view?.canGoBack() == true

                        }

                        override fun onReceivedHttpError(view: WebView, request: android.webkit.WebResourceRequest,
                                                         errorResponse: android.webkit.WebResourceResponse) {
                            if (view === webViewRef) coordinator?.http(request.url.toString(), errorResponse.statusCode)
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            if (!isUcloud && onRenewPortal != null && !renewRequested && isPortalLogin(url) && view?.url == url) {
                                view?.evaluateJavascript("!!document.querySelector('input[type=password],iframe#loginIframe')") { visible ->
                                    if (visible == "true" && view.url == url && view === webViewRef) renewRequested = true
                                }
                            }
                            loading = false
                            if (!url.isNullOrBlank()) currentUrl = url
                            canGoBack = view?.canGoBack() == true

                            fitDesktopViewportIfNeeded(view, url)
                            view?.postDelayed({
                                if (view.isAttachedToWindow) {
                                    fitDesktopViewportIfNeeded(view, view.url ?: url)
                                }
                            }, 650L)

                        }

                        override fun onReceivedError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            error: WebResourceError?
                        ) {
                            if (request?.isForMainFrame == true) {
                                loading = false
                                coordinator?.stop()
                                val desc = error?.description?.toString().orEmpty().trim()
                                loadError = if (desc.isNotBlank()) "网页暂时无法打开（$desc）" else "网页暂时无法打开，请检查网络或校园网连接"
                            }
                        }

                        override fun onReceivedSslError(
                            view: WebView?,
                            handler: SslErrorHandler?,
                            error: SslError?
                        ) {
                            coordinator?.stop()
                            handler?.cancel()
                            loading = false
                            loadError = "站点安全证书校验失败，可尝试在系统浏览器中打开"
                        }

                        override fun onRenderProcessGone(
                            view: WebView?,
                            detail: RenderProcessGoneDetail?
                        ): Boolean {
                            loading = false
                            coordinator?.stop()
                            webViewRef = null
                            view?.destroy()
                            loadError = "网页渲染进程已中断，请点击重试"
                            return true
                        }

                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            val target = request?.url?.toString().orEmpty()
                            if (target.isBlank()) return false
                            if (BuptWebSessionBridge.isAllowedUrl(target)) return false
                            if (!notices) onOpenExternal(target)
                            return true
                        }
                    }
                    webViewRef = this
                    if (coordinator == null) loadUrl(effectiveUrl)
                }
            }
        )
        }
        if (loadError.isNotBlank()) {
            Box(
                Modifier.fillMaxSize()
                    .background(bg)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                CampusEmptyState(
                    title = "无法打开页面",
                    subtitle = loadError,
                    icon = SettingsGlyphs.info,
                    actionLabel = if (isUcloud) "重新登录" else "重新加载",
                    onAction = {
                        loadError = ""
                        if (!isUcloud) BuptWebSessionBridge.syncCookies(ssoCookies)

                        if (webViewRef == null) renderer++
                        if (coordinator != null) coordinator.retry() else webViewRef?.loadUrl(effectiveUrl)
                    }
                )
            }
        }
        }
    }
}

/** Resolves HTML input accept tokens into clean Android MIME types (returns empty for wildcard all). */
internal fun resolveChooserMimeTypes(acceptTypes: Array<out String>?): List<String> {
    if (acceptTypes.isNullOrEmpty()) return emptyList()
    val tokens = acceptTypes
        .flatMap { it.split(',') }
        .map { it.trim().lowercase() }
        .filter { it.isNotBlank() }
    if (tokens.isEmpty() || tokens.any { it == "*/*" }) return emptyList()
    return tokens.mapNotNull { token ->
        when {
            token.contains('/') -> token
            token.startsWith('.') -> {
                val ext = token.removePrefix(".")
                runCatching { MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) }.getOrNull()
                    ?.takeIf { it.isNotBlank() }
                    ?: when (ext) {
                        "pdf" -> "application/pdf"
                        "doc" -> "application/msword"
                        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                        "xls" -> "application/vnd.ms-excel"
                        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                        "ppt" -> "application/vnd.ms-powerpoint"
                        "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
                        "zip" -> "application/zip"
                        "txt" -> "text/plain"
                        "csv" -> "text/csv"
                        "png" -> "image/png"
                        "jpg", "jpeg" -> "image/jpeg"
                        else -> null
                    }
            }
            else -> null
        }
    }.distinct()
}

private fun extractChooserUris(data: Intent?): List<Uri> {
    if (data == null) return emptyList()
    val clip = data.clipData
    if (clip != null && clip.itemCount > 0) {
        return (0 until clip.itemCount).mapNotNull { clip.getItemAt(it)?.uri }
    }
    return data.data?.let(::listOf).orEmpty()
}

/** Scales desktop-only wide pages cleanly to fit screen width while leaving mobile pages and CAS logins untouched. */
private fun fitDesktopViewportIfNeeded(view: WebView?, url: String?) {
    if (view == null || url.isNullOrBlank()) return
    if (url.contains("auth.bupt.edu.cn", ignoreCase = true)) return
    val density = view.resources.displayMetrics.density.coerceAtLeast(1f)
    val dpWidth = (view.width / density).toInt()
    if (dpWidth <= 0) return
    val js = """
        (function() {
          try {
            var href = location.href;
            var meta = document.querySelector('meta[name="viewport"]');
            if (window.__camporaFitUrl === href && meta && meta.getAttribute('data-campora-fit') === '1') return;
            var docEl = document.documentElement;
            var body = document.body;
            var contentW = Math.max(
              docEl ? (docEl.scrollWidth || 0) : 0,
              body ? (body.scrollWidth || 0) : 0
            );
            var dpW = $dpWidth;
            if (contentW > dpW + 24) {
              var fitScale = Math.max(0.25, Math.min(1.0, dpW / contentW));
              var minScale = Math.max(0.2, fitScale * 0.85);
              if (!meta) {
                meta = document.createElement('meta');
                meta.name = 'viewport';
                (document.head || docEl).appendChild(meta);
              }
              meta.setAttribute(
                'content',
                'width=' + Math.round(contentW) +
                ', initial-scale=' + fitScale.toFixed(4) +
                ', minimum-scale=' + minScale.toFixed(4) +
                ', maximum-scale=5.0, user-scalable=yes'
              );
              meta.setAttribute('data-campora-fit', '1');
              window.__camporaFitUrl = href;
            }
          } catch (e) {}
        })();
    """.trimIndent()
    view.evaluateJavascript(js, null)
}
