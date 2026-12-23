package cn.campora.app.school.bupt

import cn.campora.app.school.api.*

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import java.time.OffsetDateTime
import java.time.ZoneId
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import cn.campora.app.school.*



internal interface UcloudApiGateway {
    suspend fun listCurrentCourses(session: TeachingSession): List<LearningCourse>
    suspend fun listCourseAssignments(session: TeachingSession, course: LearningCourse): List<LearningAssignment>
    suspend fun getAssignmentDetail(session: TeachingSession, assignmentId: String): LearningAssignmentDetail
}

private class BuptUcloudClientGateway : UcloudApiGateway {
    private val client = BuptUcloudClient()

    override suspend fun listCurrentCourses(session: TeachingSession) =
        client.listCurrentCourses(session)

    override suspend fun listCourseAssignments(session: TeachingSession, course: LearningCourse) =
        client.listCourseAssignments(session, course)

    override suspend fun getAssignmentDetail(session: TeachingSession, assignmentId: String) =
        client.getAssignmentDetail(session, assignmentId)
}

internal interface BuptUcloudCacheStore {
    suspend fun save(account: String, fetchedAt: String, courses: List<LearningCourse>, assignments: List<LearningAssignment>)
    suspend fun read(expectedAccount: String): Triple<String, List<LearningCourse>, List<LearningAssignment>>?
    suspend fun clear()
}



internal class TeachingSessionCoordinator(
    private val configured: () -> Boolean,
    private val currentIdentity: () -> SchoolIdentity?,
    private val currentGeneration: () -> Int,
    private val currentSsoCookies: () -> List<PersistedSsoCookie>,
    private val refreshWithSession: suspend (TeachingSession) -> TeachingSession?,
    private val mintFromCookies: suspend (List<PersistedSsoCookie>) -> TeachingAuthOutcome?,
    private val readSavedPassword: suspend (String) -> String?,
    private val loginWithPassword: suspend (String, String) -> TeachingAuthOutcome?,
    private val persistSession: suspend (SchoolIdentity, TeachingSession?, List<PersistedSsoCookie>?) -> Unit,
    private val onSessionUpdated: (TeachingSession?, List<PersistedSsoCookie>?, String?) -> Unit,
    private val nowMs: () -> Long = { System.currentTimeMillis() },
    private val clearCloudLogin: suspend () -> Unit = {},
    private val online: () -> Boolean = { true },
    private val verify: suspend (TeachingSession) -> Boolean = { true },
    private val report: (RecoveryEvent) -> Unit = {}
) {
    private val mutex = Mutex()

    @Volatile
    var currentSession: TeachingSession? = null

    private var revision = 0L

    fun setSession(session: TeachingSession?) {
        revision++
        currentSession = session
        blocked = false
        rejected.clear()
        resetRetry()
    }

    private fun isValidScope(expectedGen: Int, expectedStudentId: String): Boolean {
        val id = currentIdentity()?.takeIf { it.schoolId == "bupt" } ?: return false
        return currentGeneration() == expectedGen && id.studentId == expectedStudentId
    }

    private suspend inline fun <T> runSafe(crossinline block: suspend () -> T): T? {
        return try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    suspend fun ensureFreshSession(
        forceRefresh: Boolean = false,
        rejectedAccessToken: String? = null
    ): TeachingSession? {
        if (!configured()) return null
        val initialId = currentIdentity()?.takeIf { it.schoolId == "bupt" } ?: return null
        val initialGen = currentGeneration()
        val initialRevision = revision
        return mutex.withLock {
            recoverLocked(
                initialGen = initialGen, initialRevision = initialRevision,
                expectedStudentId = initialId.studentId,
                forceRefresh = forceRefresh,
                rejectedAccessToken = rejectedAccessToken
            )
        }
    }

    // Portal CAS cookies expire independently of the teaching-cloud access token.
    suspend fun renewPortal(login: suspend (String, String) -> TeachingAuthOutcome): Boolean {
        val id = currentIdentity()?.takeIf { it.schoolId == "bupt" } ?: return false
        val gen = currentGeneration()
        val expectedRevision = revision
        return mutex.withLock {
            fun valid() = revision == expectedRevision && isValidScope(gen, id.studentId)
            if (!valid()) return@withLock false
            val pwd = readSavedPassword(id.studentId) ?: return@withLock false
            if (!valid()) return@withLock false
            val result = login(id.studentId, pwd)
            if (!valid() || result.identity.studentId != id.studentId || result.identity.schoolId != id.schoolId ||
                result.ssoCookies.none { it.isValid(nowMs()) }) return@withLock false
            val active = currentSession?.takeIf { it.identity.studentId == id.studentId }
            persistSession(id, active, result.ssoCookies)
            if (!valid()) return@withLock false
            onSessionUpdated(active, result.ssoCookies, "校园通知会话已更新")
            true
        }
    }

    private val rejected = linkedSetOf<String>()
    fun isRejected(access: String) = access in rejected
    private var blocked = false
    private var retryAt = 0L
    private var failures = 0
    fun resetRetry() { retryAt = 0; failures = 0 }
    fun retryDue() = failures > 0 && nowMs() >= retryAt
    fun allowNetworkRetry() { if (failures > 0) retryAt = 0 }
    fun awaitingNetwork() = failures > 0
    fun requiresInteraction() = blocked

    private fun reject(access: String) {
        if (rejected.size >= 8) rejected.remove(rejected.first())
        rejected.add(access)
    }

    suspend fun refreshExplicitly(): RefreshSchoolSessionOutcome {
        val previous = currentSession ?: return RefreshSchoolSessionOutcome.Ignored
        val gen = currentGeneration()
        val expectedRevision = revision
        val result = ensureFreshSession(true, null)
        return when {
            revision != expectedRevision || !isValidScope(gen, previous.identity.studentId) -> RefreshSchoolSessionOutcome.Ignored
            result != null -> RefreshSchoolSessionOutcome.Refreshed(result)
            failures > 0 -> RefreshSchoolSessionOutcome.NetworkError
            currentSession === previous && previous.access !in rejected && previous.expiresAt > nowMs() -> RefreshSchoolSessionOutcome.Retained
            else -> RefreshSchoolSessionOutcome.Expired
        }
    }

    private suspend fun accept(candidate: TeachingSession, cookies: List<PersistedSsoCookie>?,
                               gen: Int, account: String, expectedRevision: Long): TeachingSession? {
        val previous = currentSession
        fun valid() = revision == expectedRevision && isValidScope(gen, account) && currentSession === previous
        if (!valid() || candidate.identity.schoolId != "bupt" || candidate.identity.studentId != account ||
            candidate.access.isBlank() || candidate.access in rejected ||
            shouldRefreshTeachingSession(candidate.expiresAt, nowMs()) ||
            (previous != null && previous.userId.isNotBlank() && candidate.userId.isNotBlank() &&
                previous.userId != candidate.userId)) return null
        val accepted = try { verify(candidate) } catch (_: UcloudSessionRejected) { false }
        if (!valid()) return null
        if (!accepted) {
            reject(candidate.access)
            report(RecoveryEvent.INVALID)
            return null
        }
        persistSession(candidate.identity, candidate, cookies)
        if (!valid()) return null
        currentSession = candidate
        blocked = false
        resetRetry()
        onSessionUpdated(candidate, cookies, "教学云会话已验证")
        report(RecoveryEvent.SUCCESS)
        return candidate
    }

    private suspend fun recoverLocked(
        initialGen: Int, initialRevision: Long, expectedStudentId: String, forceRefresh: Boolean, rejectedAccessToken: String?
    ): TeachingSession? {
        fun valid() = revision == initialRevision && isValidScope(initialGen, expectedStudentId)
        if (!valid()) return null
        val old = currentSession?.takeIf { it.identity.studentId == expectedStudentId }
        if (old != null && old.access !in rejected && !shouldRefreshTeachingSession(old.expiresAt, nowMs()) &&
            (!forceRefresh || (rejectedAccessToken != null && old.access != rejectedAccessToken))) return old
        if (forceRefresh && rejectedAccessToken != null && old?.access == rejectedAccessToken) reject(rejectedAccessToken)
        if (nowMs() < retryAt || blocked) return null
        suspend fun take(session: TeachingSession?, cookies: List<PersistedSsoCookie>?): TeachingSession? =
            session?.let { accept(it, cookies, initialGen, expectedStudentId, initialRevision) }
        var authenticating = false
        try {
            if (!online()) throw java.io.IOException()
            // Only a still-valid session can use proactive token renewal.
            if (old != null && old.access !in rejected && old.expiresAt > nowMs()) {
                report(RecoveryEvent.REFRESH)
                val fresh = try { refreshWithSession(old) }
                    catch (e: CancellationException) { throw e }
                    catch (e: java.io.IOException) { throw e }
                    catch (_: Exception) { null }
                take(fresh, null)?.let { return it }
            }
            if (!valid()) return null
            val invalid = old != null && (old.access in rejected || old.expiresAt <= nowMs())
            if (old != null && !invalid && !forceRefresh) return old
            if (invalid) reject(old.access)
            val pwd = readSavedPassword(expectedStudentId)?.takeIf { it.isNotEmpty() }
            if (!valid()) return null
            // Initial sign-in may already have issued fresh CAS cookies without a cloud token.
            val useSso = !invalid || pwd == null
            var ssoTimeout: TeachingWebTimeout? = null
            val cookies = if (useSso) currentSsoCookies().filter { it.isValid(nowMs()) } else emptyList()
            if (invalid || cookies.isNotEmpty()) {
                clearCloudLogin()
                if (!valid()) return null
            }
            if (cookies.isNotEmpty()) {
                report(RecoveryEvent.SSO)
                val via = try { mintFromCookies(cookies) }
                    catch (e: TeachingWebTimeout) { ssoTimeout = e; null }
                    catch (e: CancellationException) { throw e }
                    catch (e: java.io.IOException) { throw e }
                    catch (_: Exception) { null }
                if (via?.identity?.studentId == expectedStudentId && via.identity.schoolId == "bupt")
                    take(via.session, via.ssoCookies)?.let { return it }
            }
            if (!valid()) return null
            if (pwd != null) {
                if (!invalid) {
                    clearCloudLogin()
                    if (!valid()) return null
                }
                if (!online()) throw java.io.IOException()
                report(RecoveryEvent.LOGIN)
                authenticating = true
                val outcome = loginWithPassword(expectedStudentId, pwd)
                if (outcome?.identity?.studentId == expectedStudentId && outcome.identity.schoolId == "bupt")
                    take(outcome.session, outcome.ssoCookies)?.let { return it }
                if (valid()) {
                    report(RecoveryEvent.INVALID)
                    retryAt = nowMs() + retryDelay(failures++)
                    return null
                }
            } else {
                ssoTimeout?.let { throw it }
                report(RecoveryEvent.NO_PASSWORD)
            }
        } catch (e: CancellationException) { throw e }
        catch (e: java.io.IOException) {
            if (valid()) {
                retryAt = nowMs() + retryDelay(failures++)
                report(if (e is TeachingWebTimeout) RecoveryEvent.TIMEOUT else RecoveryEvent.NETWORK)
            }
            return null
        } catch (e: Exception) {
            if (!valid()) return null
            val code = e.message.orEmpty()
            blocked = code.contains("BUPT-LOGIN-03") || code.contains("BUPT-LOGIN-04") || code.contains("PASSWORD_INVALID")
            report(when {
                code.contains("PASSWORD_INVALID") -> RecoveryEvent.BAD_PASSWORD
                blocked -> RecoveryEvent.VERIFY
                else -> RecoveryEvent.INVALID
            })
            if (authenticating && !blocked) {
                retryAt = nowMs() + retryDelay(failures++)
                return null
            }
        }
        if (valid()) {
            resetRetry()
            if (old != null && currentSession === old && (old.access in rejected || old.expiresAt <= nowMs())) {
                reject(old.access)
                currentSession = null
                runSafe { persistSession(old.identity, null, null) }
                if (valid()) onSessionUpdated(null, null, null)
            }
        }
        return null
    }
}

internal fun retryDelay(attempt: Int) = when (attempt) {
    0 -> 15_000L
    1 -> 60_000L
    else -> 300_000L
}

internal class TeachingWebTimeout : java.io.IOException()

internal enum class RecoveryEvent(val label: String) {
    REFRESH("尝试续期"), SSO("尝试单点登录"), LOGIN("尝试已保存的统一认证"),
    NETWORK("网络异常，稍后重试"), NO_PASSWORD("未保存统一认证密码"), BAD_PASSWORD("请更新统一认证密码"),
    VERIFY("需核对密码或完成学校验证"), INVALID("教学云续期失败，请在学校账户页重新认证"),
    TIMEOUT("教学云网页加载超时"), SUCCESS("教学云会话验证成功")
}

private class BuptUcloudEncryptedCache(
    context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : BuptUcloudCacheStore {
    private val prefs = context.getSharedPreferences("bupt_ucloud_cache_private_v1", Context.MODE_PRIVATE)
    private val mutex = Mutex()
    private val alias = "campus_bupt_ucloud_cache_v1"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            generateKey()
        }
    }

    override suspend fun save(account: String, fetchedAt: String, courses: List<LearningCourse>, assignments: List<LearningAssignment>) =
        withContext(ioDispatcher) {
            mutex.withLock {
                val payload = JSONObject()
                    .put("account", account)
                    .put("fetchedAt", fetchedAt)
                    .put("courses", JSONArray().apply { courses.forEach { put(it.toJson()) } })
                    .put("assignments", JSONArray().apply { assignments.forEach { put(it.toSnapshotItem()) } })
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, key())
                val encrypted = cipher.doFinal(payload.toString().toByteArray(Charsets.UTF_8))
                prefs.edit()
                    .putString("iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
                    .putString("data", Base64.encodeToString(encrypted, Base64.NO_WRAP))
                    .commit()
                Unit
            }
        }

    override suspend fun read(expectedAccount: String): Triple<String, List<LearningCourse>, List<LearningAssignment>>? =
        withContext(ioDispatcher) {
            mutex.withLock {
                val raw = prefs.getString("data", null) ?: return@withLock null
                val iv = prefs.getString("iv", null) ?: return@withLock null
                val json = runCatching {
                    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                    cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
                    JSONObject(String(cipher.doFinal(Base64.decode(raw, Base64.NO_WRAP)), Charsets.UTF_8))
                }.getOrNull() ?: return@withLock null
                if (json.optString("account") != expectedAccount) return@withLock null
                val fetchedAt = json.optString("fetchedAt").trim()
                val cArr = json.optJSONArray("courses")
                val courses = if (cArr == null) emptyList() else (0 until cArr.length()).mapNotNull {
                    cArr.optJSONObject(it)?.let(LearningCourse::fromJson)
                }
                val aArr = json.optJSONArray("assignments")
                val assignments = if (aArr == null) emptyList() else (0 until aArr.length()).mapNotNull {
                    aArr.optJSONObject(it)?.let(LearningAssignment::fromSnapshotItem)
                }
                Triple(fetchedAt, courses, assignments)
            }
        }

    override suspend fun clear() {
        withContext(ioDispatcher) {
            mutex.withLock {
                prefs.edit().clear().commit()
                Unit
            }
        }
    }
}

/** Manages BUPT Teaching Cloud courses + associated assignments with encrypted device-local cache.
 *  Strictly scoped to the active authenticated BUPT studentId and wiped completely on logout/school switch. */
internal class BuptUcloudRepository(
    context: Context?,
    private val scope: CoroutineScope,
    private val client: UcloudApiGateway = BuptUcloudClientGateway(),
    private val cache: BuptUcloudCacheStore = BuptUcloudEncryptedCache(requireNotNull(context).applicationContext),
    private val isConfigured: () -> Boolean = { true }
) {
    constructor(context: Context, scope: CoroutineScope) : this(
        context = context.applicationContext,
        scope = scope,
        client = BuptUcloudClientGateway(),
        cache = BuptUcloudEncryptedCache(context.applicationContext)
    )

    private val mutex = Mutex()
    private val zone = ZoneId.of("Asia/Shanghai")
    private val _state = MutableStateFlow(AssignmentState(configured = isConfigured()))
    val state = _state.asStateFlow()

    @Volatile private var currentSession: TeachingSession? = null
    private var generation = 0
    private var bindJob: Job? = null
    private var syncJob: Job? = null
    private val detailJobs = mutableMapOf<String, Job>()
    private var cachePersistJob: Job? = null

    private fun <T> runSerializedCache(block: suspend () -> T): Deferred<T> {
        val prev = cachePersistJob
        val deferred = scope.async {
            prev?.join()
            block()
        }
        cachePersistJob = deferred
        return deferred
    }

    fun bind(
        identity: SchoolIdentity?,
        session: TeachingSession?,
        autoSync: Boolean = true,
        onRefreshSession: (suspend (Boolean, String?) -> TeachingSession?)? = null
    ) {
        if (identity == null || identity.schoolId != "bupt") {
            clear()
            return
        }
        verifiedCourses = null
        recoveryHint = null
        val gen = ++generation
        bindJob?.cancel(); bindJob = null
        syncJob?.cancel(); syncJob = null
        detailJobs.values.forEach { it.cancel() }
        detailJobs.clear()
        currentSession = session
        _state.value = AssignmentState(
            account = identity.studentId,
            configured = isConfigured(),
            status = if (isConfigured()) "" else "尚未配置教学云客户端"
        )
        bindJob = scope.launch {
            val cached = try {
                runSerializedCache { cache.read(identity.studentId) }.await()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (gen != generation || _state.value.account != identity.studentId) return@launch
            if (cached != null) {
                _state.value = _state.value.copy(
                    account = identity.studentId,
                    configured = isConfigured(),
                    fetchedAt = cached.first,
                    courses = cached.second,
                    assignments = cached.third,
                    status = if (isConfigured()) "已恢复缓存 · ${cached.second.size} 门课" else "尚未配置教学云客户端"
                )
            }
            if (autoSync && isConfigured() && (session != null || onRefreshSession != null)) {
                sync(onRefreshSession)
            }
        }
    }

    fun updateSession(session: TeachingSession?) {
        val activeAccount = _state.value.account
        if (session != null && activeAccount != null && session.identity.studentId != activeAccount) {
            return
        }
        currentSession = session
    }

    fun sync(onRefreshSession: (suspend (Boolean, String?) -> TeachingSession?)? = null) {
        val account = _state.value.account ?: return
        if (!isConfigured()) {
            _state.value = _state.value.copy(configured = false, status = "尚未配置教学云客户端")
            return
        }
        val gen = generation
        syncJob?.cancel()
        syncJob = scope.launch {
            mutex.withLock {
                if (gen != generation || _state.value.account != account) return@withLock
                _state.value = _state.value.copy(busy = true, status = "正在同步教学云课程与作业…")
                try {
                    var active = onRefreshSession?.invoke(false, null)?.also { refreshed ->
                        if (gen == generation && _state.value.account == account && refreshed.identity.studentId == account && refreshed.identity.schoolId == "bupt") {
                            currentSession = refreshed
                        }
                    } ?: if (onRefreshSession == null) currentSession else null
                    if (gen != generation || _state.value.account != account) return@withLock
                    if (active == null || active.identity.studentId != account || active.identity.schoolId != "bupt") {
                        _state.value = _state.value.copy(busy = false, status = recoveryHint ?: "教学云会话不可用，请在学校账户页重新认证")
                        return@withLock
                    }
                    val (courses, assignments) = try {
                        fetchAll(active)
                    } catch (_: UcloudSessionRejected) {
                        if (gen != generation || _state.value.account != account) return@withLock
                        val refreshed = onRefreshSession?.invoke(true, active.access)
                            ?: throw UcloudSessionRejected()
                        if (gen != generation || _state.value.account != account) return@withLock
                        if (refreshed.identity.studentId != account || refreshed.identity.schoolId != "bupt") throw UcloudSessionRejected()
                        currentSession = refreshed
                        active = refreshed
                        fetchAll(active)
                    }
                    if (gen != generation || _state.value.account != account) return@withLock
                    val now = OffsetDateTime.now(zone).toString()
                    runSerializedCache {
                        if (gen == generation && _state.value.account == account) {
                            runCatching { cache.save(account, now, courses, assignments) }
                        }
                    }.await()
                    if (gen != generation || _state.value.account != account) return@withLock
                    _state.value = _state.value.copy(
                        busy = false,
                        courses = courses,
                        assignments = assignments,
                        fetchedAt = now,
                        status = "已同步 ${courses.size} 门课程 · ${assignments.size} 项作业"
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (_: UcloudSessionRejected) {
                    if (gen == generation && _state.value.account == account) {
                        currentSession = null
                        _state.value = _state.value.copy(busy = false, status = recoveryHint ?: "教学云会话已过期，请重新认证")
                    }
                } catch (e: Exception) {
                    if (gen == generation && _state.value.account == account) {
                        _state.value = _state.value.copy(busy = false, status = e.message?.take(80) ?: "教学云同步失败")
                    }
                }
            }
        }
    }

    var recoveryHint: String? = null
    private var verifiedCourses: Pair<TeachingSession, List<LearningCourse>>? = null
    suspend fun validateSession(session: TeachingSession): Boolean {
        val owner = generation
        val courses = client.listCurrentCourses(session)
        if (owner != generation || session.identity.studentId != _state.value.account) return false
        verifiedCourses = session to courses
        return true
    }

    private suspend fun fetchAll(session: TeachingSession): Pair<List<LearningCourse>, List<LearningAssignment>> {
        val cached = verifiedCourses
        verifiedCourses = null
        val courses = cached?.takeIf { it.first === session }?.second ?: client.listCurrentCourses(session)
        val sem = Semaphore(4)
        val works = coroutineScope {
            courses.map { course ->
                async { sem.withPermit { client.listCourseAssignments(session, course) } }
            }.awaitAll()
        }.flatten()
        val deduped = works.distinctBy { it.id }.sortedWith(
            compareBy<LearningAssignment>({ it.status != "99" && it.status != "2" }, { it.due.ifBlank { "9999" } })
        )
        return courses to deduped
    }

    fun loadDetail(assignmentId: String, onRefreshSession: (suspend (Boolean, String?) -> TeachingSession?)? = null) {
        val account = _state.value.account ?: return
        if (assignmentId.isBlank() || !isConfigured()) return
        // Reopen to fetch newly released grades. Keep the last detail visible while loading.
        if (assignmentId in _state.value.loadingDetailIds) return
        val gen = generation
        detailJobs[assignmentId]?.cancel()
        detailJobs[assignmentId] = scope.launch {
            _state.value = _state.value.copy(loadingDetailIds = _state.value.loadingDetailIds + assignmentId)
            try {
                val active = onRefreshSession?.invoke(false, null)?.also { refreshed ->
                    if (gen == generation && _state.value.account == account && refreshed.identity.studentId == account && refreshed.identity.schoolId == "bupt") {
                        currentSession = refreshed
                    }
                } ?: if (onRefreshSession == null) currentSession else null
                if (gen != generation || _state.value.account != account) return@launch
                if (active != null && active.identity.studentId == account && active.identity.schoolId == "bupt") {
                    val detail = try {
                        client.getAssignmentDetail(active, assignmentId)
                    } catch (_: UcloudSessionRejected) {
                        if (gen != generation || _state.value.account != account) return@launch
                        val refreshed = onRefreshSession?.invoke(true, active.access)
                        if (gen != generation || _state.value.account != account) return@launch
                        if (refreshed != null && refreshed.identity.studentId == account && refreshed.identity.schoolId == "bupt") {
                            currentSession = refreshed
                            client.getAssignmentDetail(refreshed, assignmentId)
                        } else null
                    }
                    if (detail != null && gen == generation && _state.value.account == account) {
                        _state.value = _state.value.copy(details = _state.value.details + (assignmentId to detail))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keep existing summary content cleanly if detail fetch fails.
            } finally {
                if (gen == generation && _state.value.account == account) {
                    detailJobs.remove(assignmentId)
                    _state.value = _state.value.copy(loadingDetailIds = _state.value.loadingDetailIds - assignmentId)
                }
            }
        }
    }

    fun clear() {
        verifiedCourses = null
        recoveryHint = null
        ++generation
        bindJob?.cancel(); bindJob = null
        syncJob?.cancel(); syncJob = null
        detailJobs.values.forEach { it.cancel() }
        detailJobs.clear()
        currentSession = null
        _state.value = AssignmentState(configured = isConfigured())
        runSerializedCache { runCatching { cache.clear() } }
    }
}
