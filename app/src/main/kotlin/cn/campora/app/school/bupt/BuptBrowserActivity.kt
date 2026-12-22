package cn.campora.app.school.bupt

import android.annotation.SuppressLint
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

/** Non-exported, isolated WebView process. No account bridge, page scripts or app cookies. */
class BuptBrowserActivity : ComponentActivity() {
    private companion object {
        var initialized = false
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!initialized) {
            WebView.setDataDirectorySuffix("teaching_browser")
            initialized = true
        }
        setContent {
            MaterialTheme {
                var browser by remember { mutableStateOf<WebView?>(null) }
                var confirm by remember { mutableStateOf(false) }
                var clearing by remember { mutableStateOf(false) }
                BackHandler {
                    val view = browser
                    if (view != null && view.canGoBack()) view.goBack() else finish()
                }
                DisposableEffect(Unit) {
                    onDispose { browser?.destroy() }
                }
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.safeDrawingPadding()) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = { finish() }) { Text("关闭") }
                            TextButton(onClick = { browser?.loadUrl(BuptWebSessionBridge.UCLOUD_HOME_URL) }) { Text("首页") }
                            TextButton(onClick = { browser?.loadUrl(BuptWebSessionBridge.UCLOUD_ASSIGNMENTS_URL) }) { Text("作业列表") }
                            TextButton(onClick = { confirm = true }) { Text("清除数据") }
                        }
                        Text("原生浏览模式 · 独立保留登录状态", modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
                            style = MaterialTheme.typography.labelMedium)
                        if (!clearing) AndroidView(modifier = Modifier.fillMaxSize(), factory = { context ->
                            WebView(context).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.allowFileAccess = false
                                settings.allowContentAccess = false
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                                        request.url.scheme != "https" || !BuptWebSessionBridge.isAllowedHost(request.url.host)
                                }
                                browser = this
                                loadUrl(BuptWebSessionBridge.UCLOUD_HOME_URL)
                            }
                        })
                    }
                }
                if (confirm) AlertDialog(
                    onDismissRequest = { confirm = false },
                    title = { Text("清除原生浏览数据？") },
                    text = { Text("清除此模式的 Cookie、网页存储和缓存并关闭页面。Campora 的学校登录不受影响。") },
                    confirmButton = { TextButton(onClick = {
                        confirm = false
                        clearing = true
                        browser?.stopLoading()
                        browser?.clearCache(true)
                        WebStorage.getInstance().deleteAllData()
                        CookieManager.getInstance().removeAllCookies { finish() }
                    }) { Text("清除并关闭") } },
                    dismissButton = { TextButton(onClick = { confirm = false }) { Text("取消") } }
                )
            }
        }
    }
}
