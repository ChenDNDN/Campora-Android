package cn.campora.app.school.bupt

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.net.URLDecoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.coroutines.resume
import cn.campora.app.school.*

/** Bridges encrypted BUPT CAS SSO cookies (auth.bupt.edu.cn) to Android WebView CookieManager
 *  for passwordless viewing of official BUPT pages and silent iClass-token / iClass-uuid minting.
 *  All cookies & web storage are wiped completely on logout or school switch. */
internal object BuptWebSessionBridge {
    const val UCLOUD_HOME_URL = "https://ucloud.bupt.edu.cn/"
    const val UCLOUD_ASSIGNMENTS_URL =
        "https://ucloud.bupt.edu.cn/uclass/course.html#/student/studentAssignmentListPage?ind=3"
    const val OFFICIAL_NOTICES_URL =
        "http://my.bupt.edu.cn/list.jsp?urltype=tree.TreeTempUrl&wbtreeid=1154"
    private const val UCLOUD_SSO_ENTRY_URL =
        "https://auth.bupt.edu.cn/authserver/login?service=https://ucloud.bupt.edu.cn/"

    fun assignmentWebUrl(assignmentId: String): String =
        if (assignmentId.isBlank()) UCLOUD_ASSIGNMENTS_URL
        else "https://ucloud.bupt.edu.cn/uclass/course.html#/student/assignmentDetails_fullpage?assignmentId=${Uri.encode(assignmentId)}&activeTabName=first"

    fun isUcloudUrl(rawUrl: String?): Boolean = runCatching {
        val uri = java.net.URI(rawUrl ?: return false)
        uri.scheme == "https" && uri.host == "ucloud.bupt.edu.cn" && uri.port in listOf(-1, 443)
    }.getOrDefault(false)

    fun isAllowedHost(host: String?): Boolean {
        val h = host?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return h == "bupt.edu.cn" || h.endsWith(".bupt.edu.cn")
    }

    fun isAllowedUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val uri = runCatching { Uri.parse(rawUrl) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        if (scheme != "https" && scheme != "http") return false
        return isAllowedHost(uri.host)
    }

    fun formatSetCookieHeader(cookie: PersistedSsoCookie): String {
        val fmt = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("GMT")
        }
        val sb = StringBuilder()
        sb.append(cookie.name).append('=').append(cookie.value)
        sb.append("; Domain=").append(cookie.domain.removePrefix("."))
        sb.append("; Path=").append(cookie.path.ifBlank { "/" })
        if (cookie.expiresAt > 0L) {
            sb.append("; Expires=").append(fmt.format(Date(cookie.expiresAt)))
        }
        if (cookie.secure) sb.append("; Secure")
        if (cookie.httpOnly) sb.append("; HttpOnly")
        return sb.toString()
    }

    fun syncCookies(cookies: List<PersistedSsoCookie>) {
        val now = System.currentTimeMillis()
        val valid = cookies.filter { it.isValid(now) && isAllowedHost(it.domain.removePrefix(".")) }
        if (valid.isEmpty()) return
        runCatching {
            val manager = CookieManager.getInstance()
            manager.setAcceptCookie(true)
            valid.forEach { c ->
                val domain = c.domain.removePrefix(".")
                val origin = "https://$domain"
                manager.setCookie(origin, formatSetCookieHeader(c))
            }
            manager.flush()
        }
    }

    fun parseUcloudCookiePair(rawCookieHeader: String?): Pair<String, String>? {
        if (rawCookieHeader.isNullOrBlank()) return null
        val map = mutableMapOf<String, String>()
        rawCookieHeader.split(';').forEach { part ->
            val idx = part.indexOf('=')
            if (idx > 0) {
                val key = part.substring(0, idx).trim()
                val rawVal = part.substring(idx + 1).trim()
                val decoded = runCatching { URLDecoder.decode(rawVal, "UTF-8") }.getOrDefault(rawVal)
                if (key.isNotEmpty() && decoded.isNotEmpty()) map[key] = decoded
            }
        }
        val token = map["iClass-token"].orEmpty().trim()
        if (token.isBlank() || token.length > 32768 || token.any(Char::isWhitespace)) return null
        val uuid = map["iClass-uuid"].orEmpty().trim().ifBlank { decodeJwtMeta(token).second }
        return token to uuid
    }

    // A stale root cookie must not hide a newer course cookie or delayed DOM storage write.
    internal fun usableSession(
        identity: SchoolIdentity,
        candidates: Sequence<Pair<String, String>>,
        rejected: (String) -> Boolean,
        now: Long = System.currentTimeMillis()
    ): TeachingSession? = candidates.mapNotNull { (token, uid) ->
        sessionFromUcloudCookies(identity, token, uid, now)
    }.firstOrNull { !shouldRefreshTeachingSession(it.expiresAt, now) && !rejected(it.access) }

    internal fun storageCandidates(raw: String?): Sequence<Pair<String, String>> {
        val obj = runCatching {
            JSONObject(org.json.JSONTokener(raw.orEmpty()).nextValue() as String)
        }.getOrNull() ?: return emptySequence()
        return sequenceOf("primary", "alternate").map {
            obj.optString(it, "").trim() to obj.optString("uid", "").trim()
        }
    }

    fun decodeJwtMeta(token: String, defaultNowMs: Long = System.currentTimeMillis()): Pair<Long, String> {
        val fallbackExp = defaultNowMs + 3_600_000L
        return runCatching {
            val bare = token.trim()
                .removePrefix("bearer ").removePrefix("Bearer ")
                .trim()
            val parts = bare.split('.')
            if (parts.size < 2) return fallbackExp to ""
            val payloadBytes = java.util.Base64.getUrlDecoder().decode(parts[1])
            val json = JSONObject(String(payloadBytes, Charsets.UTF_8))
            val expSec = json.optLong("exp", 0L)
            val expMs = if (expSec > 0L) expSec * 1000L else fallbackExp
            val uid = listOf("user_id", "userId", "sub", "id")
                .firstNotNullOfOrNull { k ->
                    json.optString(k, "").trim().takeUnless { it.isBlank() || it == "null" }
                }.orEmpty()
            expMs to uid
        }.getOrDefault(fallbackExp to "")
    }

    fun sessionFromUcloudCookies(
        identity: SchoolIdentity,
        token: String,
        userId: String,
        nowMs: Long = System.currentTimeMillis()
    ): TeachingSession? {
        val cleanToken = token.trim()
        if (cleanToken.isBlank() || cleanToken.length > 32768 || cleanToken.any(Char::isWhitespace)) return null
        val (expMs, jwtUid) = decodeJwtMeta(cleanToken, nowMs)
        // Metadata can veto a mismatch, never establish trust without the API check.
        val claims = runCatching {
            JSONObject(String(java.util.Base64.getUrlDecoder().decode(cleanToken.split('.')[1]), Charsets.UTF_8))
        }.getOrNull()
        val namedAccount = claims?.optString("user_name").orEmpty().trim()
        if (namedAccount.isNotBlank() && namedAccount != identity.studentId) return null
        val explicitUid = claims?.optString("user_id").orEmpty().trim()
        if (explicitUid.isNotBlank() && userId.isNotBlank() && explicitUid != userId.trim()) return null
        val resolvedUid = userId.trim().ifBlank { jwtUid }
        return TeachingSession(
            identity = identity,
            access = cleanToken,
            refresh = "",
            expiresAt = expMs,
            userId = resolvedUid
        )
    }

    // A local page targets only the teaching-cloud origin, leaving shared CAS data intact.
    @SuppressLint("SetJavaScriptEnabled")
    suspend fun clearCloudLogin(context: Context) = withContext(Dispatchers.Main) {
        val manager = CookieManager.getInstance()
        val keys = listOf("iClass-token", "saber-access-token", "iClass-uuid", "iClass-site-id")
        for (key in keys) {
            for (path in listOf("/", "/uclass", "/uclass/")) {
                manager.setCookie(UCLOUD_HOME_URL, "$key=; Path=$path; Max-Age=0; Secure")
                manager.setCookie(UCLOUD_HOME_URL, "$key=; Domain=ucloud.bupt.edu.cn; Path=$path; Max-Age=0; Secure")
            }
        }
        manager.flush()
        val view = WebView(context.applicationContext)
        try {
            view.settings.javaScriptEnabled = true
            view.settings.domStorageEnabled = true
            view.settings.blockNetworkLoads = true
            val cleared = withTimeoutOrNull(5_000L) {
                suspendCancellableCoroutine<Boolean> { cont ->
                    view.webViewClient = object : WebViewClient() {
                        override fun onPageFinished(page: WebView, url: String?) {
                            if (!cont.isActive) return
                            if (!isUcloudUrl(url)) {
                                cont.resume(false)
                                return
                            }
                            page.evaluateJavascript(
                                """(function(){try{
                                    const keys = ${org.json.JSONArray(keys)};
                                    keys.forEach(k => localStorage.removeItem(k));
                                    return keys.every(k => localStorage.getItem(k) === null);
                                }catch(e){return false;}})()"""
                            ) { value -> if (cont.isActive) cont.resume(value == "true") }
                        }
                    }
                    view.loadDataWithBaseURL(UCLOUD_HOME_URL, "<html></html>", "text/html", "UTF-8", UCLOUD_HOME_URL)
                }
            }
            if (cleared != true) throw TeachingWebTimeout()
        } finally {
            view.destroy()
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun mintUcloudSessionViaWebView(
        context: Context,
        identity: SchoolIdentity,
        ssoCookies: List<PersistedSsoCookie>,
        rejected: (String) -> Boolean,
        onTimeout: () -> Unit = {}
    ): TeachingSession? {
        if (identity.schoolId != "bupt" || ssoCookies.isEmpty()) return null
        fun cookieSession(): TeachingSession? = runCatching {
            val manager = CookieManager.getInstance()
            val pairs = sequenceOf(UCLOUD_HOME_URL, UCLOUD_ASSIGNMENTS_URL)
                .mapNotNull { parseUcloudCookiePair(manager.getCookie(it)) }
            usableSession(identity, pairs, rejected)
        }.getOrNull()

        var completed = false
        val result = withTimeoutOrNull<TeachingSession?>(15_000L) {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine { cont ->
                    syncCookies(ssoCookies)
                    val handler = Handler(Looper.getMainLooper())
                    var webView: WebView? = null
                    var settled = false
                    var pollRunnable: Runnable? = null

                    fun finish(result: TeachingSession?) {
                        if (settled) return
                        settled = true
                        completed = cont.isActive
                        handler.removeCallbacksAndMessages(null)
                        pollRunnable = null
                        runCatching {
                            webView?.stopLoading()
                            webView?.destroy()
                        }
                        webView = null
                        if (cont.isActive) cont.resume(result)
                    }

                    var readingStorage = false
                    fun checkSession(view: WebView) {
                        if (settled || !cont.isActive) return
                        cookieSession()?.let { finish(it); return }
                        if (readingStorage || !isUcloudUrl(view.url)) return
                        readingStorage = true
                        view.evaluateJavascript(
                            """(function(){
                                if(location.origin !== 'https://ucloud.bupt.edu.cn') return '';
                                try { return JSON.stringify({
                                    primary:localStorage.getItem('iClass-token') || '',
                                    alternate:localStorage.getItem('saber-access-token') || '',
                                    uid:localStorage.getItem('iClass-uuid') || ''
                                }); } catch(e) { return ''; }
                            })()""".trimIndent()
                        ) { raw ->
                            readingStorage = false
                            if (!settled && cont.isActive && isUcloudUrl(view.url)) {
                                usableSession(identity, storageCandidates(raw), rejected)?.let(::finish)
                            }
                        }
                    }

                    val created = runCatching {
                        WebView(context.applicationContext).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val target = request?.url?.toString().orEmpty()
                                    if (target.isBlank()) return false
                                    return !isAllowedUrl(target)
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    if (settled) return

                                    if (view == null) return
                                    checkSession(view)
                                    if (settled) return
                                    val host = runCatching { Uri.parse(url).host?.lowercase(Locale.ROOT) }.getOrNull()
                                    if (host == "auth.bupt.edu.cn") {
                                        handler.postDelayed({
                                            if (settled || !cont.isActive) return@postDelayed
                                            cookieSession()?.let { finish(it); return@postDelayed }
                                            val currentHost = runCatching { Uri.parse(webView?.url).host?.lowercase(Locale.ROOT) }.getOrNull()
                                            if (currentHost == "auth.bupt.edu.cn") {
                                                view.evaluateJavascript(
                                                    "(function(){return !!document.querySelector('input[name=\"password\"],input[type=\"password\"]');})()"
                                                ) { raw ->
                                                    if (raw == "true" && !settled && cont.isActive &&
                                                        view.url.orEmpty().toUri().host.equals("auth.bupt.edu.cn", ignoreCase = true)
                                                    ) finish(cookieSession())
                                                }
                                            }
                                        }, 2_800L)
                                    }
                                }
                            }
                        }
                    }.getOrNull()

                    if (created == null) {
                        finish(null)
                        return@suspendCancellableCoroutine
                    }
                    webView = created
                    cont.invokeOnCancellation { handler.post { finish(null) } }

                    val checker = object : Runnable {
                        override fun run() {
                            if (settled) return
                            checkSession(created)
                            if (!settled && cont.isActive) handler.postDelayed(this, 350L)
                        }
                    }
                    pollRunnable = checker
                    created.loadUrl(UCLOUD_SSO_ENTRY_URL)
                    handler.postDelayed(checker, 350L)
                }
            }
        }
        if (!completed) onTimeout()
        return result
    }

    suspend fun clearAll() {
        val manager = CookieManager.getInstance()
        withTimeoutOrNull(5_000L) {
            suspendCancellableCoroutine<Unit> { waiter ->
                manager.removeAllCookies { if (waiter.isActive) waiter.resume(Unit) }
            }
        } ?: error("Timed out clearing school cookies")
        withContext(Dispatchers.IO) { manager.flush() }
        WebStorage.getInstance().deleteAllData()
    }
}
