package cn.campora.app.school.bupt

import android.webkit.WebView
import cn.campora.app.school.SchoolIdentity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

internal enum class WebEvent(val label: String) {
    READY("首页内容已就绪"), TARGET("目标页面已显示内容"), OPEN("加载教学云官方首页"), SSO("进入学校单点登录"), RENEW("尝试恢复学校认证"),
    MANUAL("等待官方页面验证"), HTTP401("教学云请求 401"), DENIED("检测到访问受限"),
    INVALID("网页凭证无效"), VALID("课程接口验证通过"), RESTORE("打开目标页"),
    PERMISSION("会话有效，保留站点权限提示"), TIMEOUT("等待登录超时"),
    NETWORK("无法验证会话，保留现有登录"), STOP("已达到自动恢复上限")
}

// Fixed event names only. Never retain URLs, page text, identifiers or credentials.
internal object TeachingWebLog {
    private val entries = ArrayDeque<Pair<Long, WebEvent>>()
    fun add(event: WebEvent) {
        val now = System.currentTimeMillis()
        entries.addLast(now to event)
        while (entries.size > 40 || now - entries.first().first > 86_400_000L) entries.removeFirst()
    }
    fun clear() = entries.clear()
    fun summary(): String = entries.filter { System.currentTimeMillis() - it.first in 0L..86_400_000L }
        .joinToString("\n") { (time, event) ->
            java.time.Instant.ofEpochMilli(time).atZone(java.time.ZoneId.systemDefault()).toLocalTime()
                .withNano(0).toString() + " [网页] " + event.label
        }
}

internal enum class WebVerdict { VALID, INVALID, UNKNOWN }
internal enum class WebDecision { LOGIN, KEEP_PERMISSION, CONTINUE, RETRY_NETWORK }

internal class WebRecoveryCycle {
    private var attempts = 0
    private var submitted = false
    fun begin(): Boolean {
        if (attempts >= 2) return false
        attempts++
        return true
    }
    fun mayRenew(): Boolean {
        if (submitted) return false
        submitted = true
        return true
    }
    fun healthy() { attempts = 0; submitted = false }

    companion object {
        fun decide(verdict: WebVerdict, loginRequired: Boolean, permissionPage: Boolean): WebDecision = when {
            verdict == WebVerdict.UNKNOWN -> WebDecision.RETRY_NETWORK
            verdict == WebVerdict.INVALID || loginRequired -> WebDecision.LOGIN
            permissionPage -> WebDecision.KEEP_PERMISSION
            else -> WebDecision.CONTINUE
        }

        fun signal(url: String, status: Int): Boolean = runCatching {
            val uri = java.net.URI(url)
            status in setOf(401, 403) && uri.scheme == "https" && uri.port in listOf(-1, 443) &&
                uri.host in setOf("ucloud.bupt.edu.cn", "apiucloud.bupt.edu.cn")
        }.getOrDefault(false)
    }
}

/** Require two observations of the same completed portal route, never just a cookie. */
internal class PortalReadiness {
    private var previous: String? = null
    fun reset() { previous = null }
    fun observe(url: String?, complete: Boolean, contentReady: Boolean): Boolean {
        if (!complete || !contentReady || !BuptWebSessionBridge.isUcloudUrl(url)) {
            reset()
            return false
        }
        // Never retain a CAS ticket or query string.
        val route = url!!.substringBefore('?').substringBefore('#') + "#" +
            url.substringAfter('#', "").substringBefore('?')
        val stable = previous == route
        previous = route
        return stable
    }
}

/** Confined to the visible viewer's main-thread coroutine. */
internal class BuptWebSessionCoordinator(
    private val initial: String,
    private val identity: () -> SchoolIdentity?,
    private val renew: suspend () -> Boolean,
    private val captured: (String, String) -> Unit,
    private val error: (String) -> Unit
) {
    private enum class Phase { CHECK, SIGN_IN, MANUAL, ACTIVE, FAILED }
    private val client = BuptUcloudClient()
    private val cycle = WebRecoveryCycle()
    private var phase = Phase.CHECK
    private var generation = 0
    private val readiness = PortalReadiness()
    private var warningSamples = 0
    private var portalAttempted = false
    private var recordedTarget = false
    private var target = initial
    private var ticks = 0
    private var healthyTicks = 0
    private var signal = false
    private var denied = false
    private var manual = false
    private var rejected: String? = null
    private var browserRejected = false
    private var networkRetried = false

    fun openOriginal(view: WebView) {
        generation++
        phase = Phase.ACTIVE
        recordedTarget = false
        denied = false
        signal = false
        browserRejected = false
        readiness.reset()
        TeachingWebLog.add(WebEvent.RESTORE)
        view.loadUrl(initial)
    }

    fun retry() {
        generation++
        cycle.healthy()
        networkRetried = false
        manual = true
        phase = Phase.CHECK
    }

    fun http(url: String, code: Int) {
        if (phase != Phase.ACTIVE || !WebRecoveryCycle.signal(url, code)) return
        if (!signal) TeachingWebLog.add(if (code == 401) WebEvent.HTTP401 else WebEvent.DENIED)
        signal = true
        if (code == 401 && BuptWebSessionBridge.isUcloudUrl(url)) browserRejected = true
    }

    fun stop() { generation++; phase = Phase.FAILED }

    private fun fail(event: WebEvent, message: String) {
        TeachingWebLog.add(event)
        stop()
        error(message)
    }

    private fun login(view: WebView) {
        if (!cycle.begin()) {
            fail(WebEvent.STOP, "未能恢复教学云登录，请重新登录或完成学校验证")
            return
        }
        generation++
        ticks = 0
        healthyTicks = 0
        signal = false
        denied = false
        browserRejected = false
        phase = Phase.SIGN_IN
        warningSamples = 0
        portalAttempted = true
        recordedTarget = false
        readiness.reset()
        TeachingWebLog.add(WebEvent.SSO)
        view.stopLoading()
        view.loadUrl(BuptWebSessionBridge.webEntry(initial))
    }

    private suspend fun verify(pair: Pair<String, String>?): WebVerdict {
        val account = identity() ?: return WebVerdict.UNKNOWN
        if (pair == null || pair.first == rejected) return WebVerdict.INVALID
        val candidate = BuptWebSessionBridge.sessionFromUcloudCookies(account, pair.first, pair.second)
            ?: return WebVerdict.INVALID
        if (candidate.expiresAt <= System.currentTimeMillis()) return WebVerdict.INVALID
        return try {
            client.listCurrentCourses(candidate)
            if (identity()?.studentId == account.studentId) WebVerdict.VALID else WebVerdict.UNKNOWN
        } catch (e: CancellationException) { throw e }
        catch (_: UcloudSessionRejected) { WebVerdict.INVALID }
        catch (_: Exception) { WebVerdict.UNKNOWN }
    }

    // Only return a small status number from the exact official origin.
    private suspend fun pageState(view: WebView, cas: Boolean): Int {
        val js = if (cas) """
            (() => {
              if(location.origin!=='https://auth.bupt.edu.cn') return 0;
              if([...document.querySelectorAll('input[name*=captcha],input[autocomplete=one-time-code]')].some(el=>el.getClientRects().length)) return 3;
              return document.querySelector('input[type=password],iframe#loginIframe') ? 1 : 0;
            })()
        """ else """
            (() => {
              if(location.origin!=='https://ucloud.bupt.edu.cn') return 0;
              const t=(document.body?.innerText || '').slice(0,1500);
              if(/无访问权限|没有访问权限|暂无访问权限|无权访问|没有权限访问/.test(t)) return 2;
              if(/登录已过期|请重新登录|登录状态已失效|登录超时|未登录/.test(t)) return 1;
              if (document.readyState !== 'complete' || !t.trim() || /^(正在)?加载中[.。…]*$/.test(t.trim())) return 0;
              if (document.querySelector('input[type=password]')) return 1;
              if (/我的课程|课程中心|我的作业|课程列表|教学空间|学习空间|课程管理|个人中心|退出登录|我的学习|待办事项/.test(t)) return 5;
              return 4;
            })()
        """
        return withTimeoutOrNull(1500L) {
            suspendCancellableCoroutine<Int> { cont ->
                view.evaluateJavascript(js) { if (cont.isActive) cont.resume(it?.toIntOrNull() ?: 0) }
            }
        } ?: 0
    }

    suspend fun watch(view: WebView) {
        while (true) {
            val owner = generation
            val url = view.url
            val cas = isPortalLogin(url)
            val cloud = BuptWebSessionBridge.isUcloudUrl(url)
            val state = if ((cloud || cas) && phase !in listOf(Phase.CHECK, Phase.FAILED))
                pageState(view, cas) else 0
            if (owner != generation || view.url != url) { delay(250); continue }
            if (phase == Phase.CHECK) {
                TeachingWebLog.add(WebEvent.OPEN)
                if (manual) login(view) else {
                    phase = Phase.SIGN_IN
                    view.loadUrl(BuptWebSessionBridge.UCLOUD_HOME_URL)
                }
            } else if (phase != Phase.FAILED) {
                if (phase == Phase.SIGN_IN) ticks++
                if (!cloud || state != 5) readiness.reset()
                warningSamples = if (cloud && state in 1..2 && view.progress == 100) warningSamples + 1 else 0
                if (cas && state in 1..3 && phase != Phase.MANUAL) {
                    phase = Phase.MANUAL
                    TeachingWebLog.add(WebEvent.MANUAL)
                    if (!manual && state == 1 && cycle.mayRenew()) {
                        TeachingWebLog.add(WebEvent.RENEW)
                        val ok = try { renew() } catch (e: CancellationException) { throw e }
                            catch (_: Exception) { false }
                        if (owner == generation && ok && isPortalLogin(view.url)) {
                            phase = Phase.SIGN_IN
                            ticks = 0
                            view.loadUrl(BuptWebSessionBridge.webEntry(initial))
                        }
                    }
                } else if (phase == Phase.ACTIVE) {
                    if (signal || (cloud && state in 1..2 && !denied)) {
                        if (state == 1) browserRejected = true
                        signal = false
                        healthyTicks = 0
                        if (state == 2) TeachingWebLog.add(WebEvent.DENIED)
                        validate(view, owner, state in 1..2)
                    } else if (cloud && state >= 4 && view.progress == 100) {
                        denied = false
                        if (!recordedTarget && readiness.observe(url, true, true)) {
                            recordedTarget = true
                            TeachingWebLog.add(WebEvent.TARGET)
                        }
                        if (++healthyTicks >= 3) { cycle.healthy(); manual = false; portalAttempted = false }
                        if (url != null && url.startsWith(BuptWebSessionBridge.UCLOUD_HOME_URL) &&
                            url.contains("#/student/") && !url.contains("ticket=", true)) target = url
                    }
                } else if (phase == Phase.MANUAL && cloud) {
                    phase = Phase.SIGN_IN
                    ticks = 0
                } else if (phase == Phase.SIGN_IN) {
                    when {
                        warningSamples >= 3 && state == 1 -> login(view)
                        warningSamples >= 3 && state == 2 -> {
                            TeachingWebLog.add(WebEvent.DENIED)
                            if (!portalAttempted) login(view) else {
                                phase = Phase.ACTIVE
                                denied = true
                                TeachingWebLog.add(WebEvent.PERMISSION)
                            }
                        }
                        readiness.observe(url, view.progress == 100, state == 5) -> {
                            phase = Phase.ACTIVE
                            ticks = 0
                            readiness.reset()
                            TeachingWebLog.add(WebEvent.READY)
                            BuptWebSessionBridge.extractUcloudCookies()?.let { captured(it.first, it.second) }
                            if (target != BuptWebSessionBridge.UCLOUD_HOME_URL && target != view.url) {
                                TeachingWebLog.add(WebEvent.RESTORE)
                                view.loadUrl(target)
                            }
                        }
                        ticks >= 40 -> {
                            if (cloud && state == 4) {
                                // Keep an unfamiliar site layout usable instead of guessing login success.
                                TeachingWebLog.add(WebEvent.TIMEOUT)
                                recordedTarget = true
                                phase = Phase.ACTIVE
                            } else fail(WebEvent.TIMEOUT, "教学云首页加载超时，请重试或使用原生浏览模式")
                        }
                    }
                }
            }
            delay(if (phase == Phase.ACTIVE) 2000L else 500L)
        }
    }

    private suspend fun validate(view: WebView, owner: Int, pageDenied: Boolean) {
        val pair = BuptWebSessionBridge.extractUcloudCookies()
        val verdict = if (pair == null) WebVerdict.INVALID else verify(pair)
        if (owner != generation || pair != BuptWebSessionBridge.extractUcloudCookies()) return
        if (verdict != WebVerdict.UNKNOWN) networkRetried = false
        when (WebRecoveryCycle.decide(verdict, browserRejected, pageDenied)) {
            WebDecision.LOGIN -> {
                TeachingWebLog.add(WebEvent.INVALID)
                if (verdict == WebVerdict.INVALID) rejected = pair?.first
                login(view)
            }
            WebDecision.RETRY_NETWORK -> {
                if (networkRetried) {
                    fail(WebEvent.NETWORK, "暂时无法验证教学云会话，请检查网络后重试")
                } else {
                    networkRetried = true
                    TeachingWebLog.add(WebEvent.NETWORK)
                    signal = true
                    delay(1500L)
                }
            }
            WebDecision.KEEP_PERMISSION -> {
                denied = true
                TeachingWebLog.add(WebEvent.PERMISSION)
            }
            WebDecision.CONTINUE -> TeachingWebLog.add(WebEvent.VALID)
        }
    }
}
