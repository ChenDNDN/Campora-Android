package cn.campora.app.school.bupt

import cn.campora.app.school.TeachingSession

import cn.campora.app.school.api.*

import cn.campora.app.school.PersistedSsoCookie
import cn.campora.app.school.SchoolIdentity
import cn.campora.app.school.SchoolSessionExpired
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.coroutines.ContinuationInterceptor

class TeachingSessionAndUcloudBehaviorTest {

    @Test fun portalDetectsCasLoginPageStrictly() {
        assertTrue(isPortalLogin("https://auth.bupt.edu.cn/authserver/login?service=example"))
        assertTrue(!isPortalLogin("https://auth.bupt.edu.cn.example.org/authserver/login"))
    }

    @Test fun portalRenewalPreservesCloudAndChecksIdentityAndGeneration() = runBlocking {
        val id = SchoolIdentity("student", "test", 1, "bupt")
        val cloud = TeachingSession(id, "old", "refresh", 5000, "uid")
        val cookies = listOf(PersistedSsoCookie("test","fake","auth.bupt.edu.cn",expiresAt=2000))
        var gen = 1
        var writes = 0
        var password: String? = null
        val coordinator = TeachingSessionCoordinator(
            configured={true}, currentIdentity={id}, currentGeneration={gen}, currentSsoCookies={emptyList()},
            refreshWithSession={null}, mintFromCookies={null}, readSavedPassword={password},
            loginWithPassword={_,_->null}, nowMs={1000L},
            persistSession={_,s,c->assertEquals(cloud,s);assertEquals(cookies,c);writes++},
            onSessionUpdated={_,_,_->}
        ).apply { setSession(cloud) }
        val good = TeachingAuthOutcome(id,null,cookies)
        assertTrue(!coordinator.renewPortal { _,_->error("no password") })
        password = "test"
        assertTrue(!coordinator.renewPortal { _,_->good.copy(identity=id.copy(studentId="other")) })
        assertTrue(!coordinator.renewPortal { _,_->gen++;good })
        assertTrue(!coordinator.renewPortal { _,_->good.copy(ssoCookies=emptyList()) })
        assertTrue(coordinator.renewPortal { _,_->good })
        assertEquals(1,writes)
        assertEquals(cloud,coordinator.currentSession)
    }

    private class FakeUcloudGateway(
        private val coursesHandler: suspend (TeachingSession) -> List<LearningCourse>,
        private val assignmentsHandler: suspend (TeachingSession, LearningCourse) -> List<LearningAssignment> = { _, _ -> emptyList() },
        private val detailHandler: suspend (TeachingSession, String) -> LearningAssignmentDetail = { _, id ->
            LearningAssignmentDetail(id = id, content = "detail-$id")
        }
    ) : UcloudApiGateway {
        override suspend fun listCurrentCourses(session: TeachingSession) = coursesHandler(session)
        override suspend fun listCourseAssignments(session: TeachingSession, course: LearningCourse) =
            assignmentsHandler(session, course)
        override suspend fun getAssignmentDetail(session: TeachingSession, assignmentId: String) =
            detailHandler(session, assignmentId)
    }

    private class FakeUcloudCacheStore : BuptUcloudCacheStore {
        val log = mutableListOf<String>()
        var readResult: Triple<String, List<LearningCourse>, List<LearningAssignment>>? = null

        override suspend fun save(
            account: String,
            fetchedAt: String,
            courses: List<LearningCourse>,
            assignments: List<LearningAssignment>
        ) {
            log.add("save:$account")
        }

        override suspend fun read(expectedAccount: String): Triple<String, List<LearningCourse>, List<LearningAssignment>>? {
            log.add("read:$expectedAccount")
            return readResult
        }

        override suspend fun clear() {
            log.add("clear")
            readResult = null
        }
    }

    @Test
    fun concurrentRefreshIsSerializedByMutexAndUpdatesConsumerSession(): Unit = runBlocking {
        val now = 1_700_000_000_000L
        val scope = CoroutineScope(coroutineContext[ContinuationInterceptor]!! + SupervisorJob())
        try {
            val idA = SchoolIdentity("2023210001", "张三", now, "bupt")
            val staleSession = TeachingSession(idA, "tok_old", "ref_old", now + 60_000L, "u1")
            val newSession = TeachingSession(idA, "tok_new", "ref_new", now + 3_600_000L, "u1")
            var refreshCalls = 0
            val gate = CompletableDeferred<Unit>()
            var consumerSession: TeachingSession? = staleSession

            val coordinator = TeachingSessionCoordinator(
                configured = { true },
                currentIdentity = { idA },
                currentGeneration = { 1 },
                currentSsoCookies = { emptyList() },
                refreshWithSession = { s ->
                    refreshCalls++
                    gate.await()
                    assertEquals("tok_old", s.access)
                    newSession
                },
                mintFromCookies = { null },
                readSavedPassword = { null },
                loginWithPassword = { _, _ -> null },
                persistSession = { _, _, _ -> },
                onSessionUpdated = { session, _, _ -> consumerSession = session },
                nowMs = { now }
            ).apply { setSession(staleSession) }

            val requests = (1..5).map { scope.async { coordinator.ensureFreshSession() } }
            repeat(4) { yield() }
            assertEquals(1, refreshCalls)

            gate.complete(Unit)
            val results = requests.awaitAll()
            assertTrue(results.all { it?.access == "tok_new" })
            assertEquals(1, refreshCalls)
            assertEquals("tok_new", consumerSession?.access)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun rejectionWithoutSavedPasswordUsesSsoAndRetriesSync(): Unit = runBlocking {
        val now = 1_700_000_000_000L
        val scope = CoroutineScope(coroutineContext[ContinuationInterceptor]!! + SupervisorJob())
        try {
            val idA = SchoolIdentity("2023210001", "张三", now, "bupt")
            // expiresAt is far in the future, yet server explicitly rejects tok_rejected
            val unexpiredRejected = TeachingSession(idA, "tok_rejected", "ref_1", now + 3_600_000L, "u1")
            val freshSession = TeachingSession(idA, "tok_fresh", "ref_2", now + 7_200_000L, "u1")
            var generation = 1
            var activeId: SchoolIdentity? = idA
            var refreshCount = 0

            val cache = FakeUcloudCacheStore()
            lateinit var repo: BuptUcloudRepository
            val coordinator = TeachingSessionCoordinator(
                configured = { true },
                currentIdentity = { activeId },
                currentGeneration = { generation },
                currentSsoCookies = {
                    listOf(PersistedSsoCookie("CASTGC", "tgt", "auth.bupt.edu.cn", "/", now + 100_000L))
                },
                refreshWithSession = { throw AssertionError("rejected token reused") },
                mintFromCookies = {
                    refreshCount++
                    if (refreshCount == 1) TeachingAuthOutcome(idA, freshSession, it) else null
                },
                readSavedPassword = { null },
                loginWithPassword = { _, _ -> null },
                persistSession = { _, _, _ -> },
                onSessionUpdated = { session, _, _ -> repo.updateSession(session) },
                nowMs = { now }
            ).apply { setSession(unexpiredRejected) }

            val api = FakeUcloudGateway(
                coursesHandler = { session ->
                    if (session.access == "tok_rejected") throw UcloudSessionRejected()
                    listOf(LearningCourse("c1", "编译原理", "陈老师"))
                },
                assignmentsHandler = { _, c ->
                    listOf(LearningAssignment("a1", c.id, c.name, "词法分析", "2026-12-28 23:59", "99"))
                }
            )
            repo = BuptUcloudRepository(null, scope, api, cache, isConfigured = { true })

            repo.bind(
                identity = idA,
                session = unexpiredRejected,
                autoSync = false,
                onRefreshSession = coordinator::ensureFreshSession
            )
            repeat(4) { yield() }

            // refreshExplicitly() must synchronize BuptUcloudRepository's consumer session too
            repo.sync(coordinator::ensureFreshSession)
            repeat(8) { yield() }

            assertEquals(1, refreshCount)
            assertEquals("tok_fresh", coordinator.currentSession?.access)
            assertEquals(1, repo.state.value.courses.size)
            assertEquals(1, repo.state.value.assignments.size)
            assertTrue(repo.state.value.status.contains("已同步"))

            // When all recovery fails during forced refresh, rejected local session must be cleared (never kept alive)
            coordinator.setSession(TeachingSession(idA, "tok_dead", "ref_dead", now + 3_600_000L, "u1"))
            val cleared = coordinator.ensureFreshSession(forceRefresh = true, rejectedAccessToken = "tok_dead")
            assertNull(cleared)
            assertNull(coordinator.currentSession)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun logoutDuringRefreshBlocksWritebackAndClearSerializesBeforeNextBind(): Unit = runBlocking {
        val now = 1_700_000_000_000L
        val scope = CoroutineScope(coroutineContext[ContinuationInterceptor]!! + SupervisorJob())
        try {
            val idA = SchoolIdentity("2023111111", "甲", now, "bupt")
            val idB = SchoolIdentity("2023222222", "乙", now, "bupt")
            val sessionA = TeachingSession(idA, "tok_a", "ref_a", now + 10_000L, "u1")
            var identity: SchoolIdentity? = idA
            var generation = 1
            val refreshGate = CompletableDeferred<Unit>()
            var persistedWrites = 0

            val coordinator = TeachingSessionCoordinator(
                configured = { true },
                currentIdentity = { identity },
                currentGeneration = { generation },
                currentSsoCookies = { emptyList() },
                refreshWithSession = {
                    refreshGate.await()
                    TeachingSession(idA, "tok_a_refreshed", "ref_a2", now + 3_600_000L, "u1")
                },
                mintFromCookies = { null },
                readSavedPassword = { null },
                loginWithPassword = { _, _ -> null },
                persistSession = { _, _, _ -> persistedWrites++ },
                onSessionUpdated = { _, _, _ -> },
                nowMs = { now }
            ).apply { setSession(sessionA) }

            val inFlight = scope.async { coordinator.refreshExplicitly() }
            repeat(3) { yield() }

            // User exits auth / switches school while refresh is in flight
            generation++
            identity = null
            coordinator.setSession(null)

            refreshGate.complete(Unit)
            assertEquals(RefreshSchoolSessionOutcome.Ignored, inFlight.await())
            assertEquals(0, persistedWrites)
            assertNull(coordinator.currentSession)

            // Verify BuptUcloudRepository clear -> immediate bind(idB) serializes cache clear strictly before read
            val cache = FakeUcloudCacheStore()
            val repo = BuptUcloudRepository(null, scope, FakeUcloudGateway({ emptyList() }), cache, isConfigured = { true })
            repo.clear()
            repo.bind(idB, null, autoSync = false)
            repeat(6) { yield() }

            assertEquals(listOf("clear", "read:2023222222"), cache.log)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun forcedRecoveryInvokesCookieClearHookAndRecoversFromPasswordWhenSessionNull(): Unit = runBlocking {
        val now = 1_700_000_000_000L
        val idA = SchoolIdentity("2023210001", "张三", now, "bupt")
        val recoveredSession = TeachingSession(idA, "tok_relogin", "", now + 3_600_000L, "u1")
        var clearedBeforeRecovery = 0

        val coordinator = TeachingSessionCoordinator(
            configured = { true },
            currentIdentity = { idA },
            currentGeneration = { 1 },
            currentSsoCookies = { emptyList() },
            refreshWithSession = { null },
            mintFromCookies = { null },
            readSavedPassword = { "secret_pwd" },
            loginWithPassword = { _, _ -> TeachingAuthOutcome(idA, recoveredSession, emptyList()) },
            persistSession = { _, _, _ -> },
            onSessionUpdated = { _, _, _ -> },
            nowMs = { now },
            clearCloudLogin = { clearedBeforeRecovery++ }
        )

        val result = coordinator.ensureFreshSession(forceRefresh = true, rejectedAccessToken = "tok_old")
        assertEquals(1, clearedBeforeRecovery)
        assertEquals("tok_relogin", result?.access)
        assertEquals("tok_relogin", coordinator.currentSession?.access)
    }

    @Test fun expiredOrDeniedSessionUsesOneCleanLoginForConcurrentRequests() = runBlocking {
        for (expired in listOf(true, false)) {
            val old = active.copy(access = "old", expiresAt = if (expired) 1000L else active.expiresAt)
            val steps = mutableListOf<String>()
            val service = TeachingSessionCoordinator(
                configured = { true }, currentIdentity = { account }, currentGeneration = { 1 },
                currentSsoCookies = { throw AssertionError("stale cookies read") },
                refreshWithSession = { throw AssertionError("stale refresh token used") },
                mintFromCookies = { throw AssertionError("unexpected SSO") },
                readSavedPassword = { "test" },
                clearCloudLogin = { steps.add("clean"); yield() },
                loginWithPassword = { user, password ->
                    assertEquals(account.studentId, user)
                    assertEquals("test", password)
                    steps.add("login")
                    TeachingAuthOutcome(account, active, emptyList())
                },
                verify = { steps.add("verify"); true },
                persistSession = { _, session, _ -> assertEquals(active, session); steps.add("save") },
                onSessionUpdated = { _, _, _ -> steps.add("publish") }, nowMs = { 1000L }
            )
            service.setSession(old)
            val results = List(5) { async { service.ensureFreshSession(!expired, if (expired) null else old.access) } }.awaitAll()
            assertTrue(results.all { it == active })
            assertEquals(listOf("clean", "login", "verify", "save", "publish"), steps)
        }
    }

    @Test fun offlineDenialWaitsForConnectivityBeforeCleaningAndLoggingIn() = runBlocking {
        var connected = false
        val service = recovery(savedPassword = "test", online = { connected })
        service.setSession(active.copy(access = "old"))
        assertNull(service.ensureFreshSession(true, "old"))
        assertTrue(service.awaitingNetwork())
        connected = true
        service.allowNetworkRetry()
        assertEquals(active, service.ensureFreshSession())
    }

    @Test fun rejectedCookieCannotOverwriteVerifiedRecovery() = runBlocking {
        val id = SchoolIdentity("2023123456", "测试", 1000L, "bupt")
        val old = TeachingSession(id, "old", "", 4000000L, "u")
        val fresh = old.copy(access = "fresh")
        val checked = mutableListOf<String>()
        val writes = mutableListOf<String?>()
        val coordinator = TeachingSessionCoordinator(
            configured = { true }, currentIdentity = { id }, currentGeneration = { 1 },
            currentSsoCookies = { listOf(PersistedSsoCookie("CASTGC", "test", "auth.bupt.edu.cn", "/", 900000L)) },
            refreshWithSession = { null }, mintFromCookies = { TeachingAuthOutcome(id, old, it) },
            readSavedPassword = { "test" }, loginWithPassword = { _, _ -> TeachingAuthOutcome(id, fresh, emptyList()) },
            persistSession = { _, value, _ -> writes.add(value?.access) }, onSessionUpdated = { _, _, _ -> },
            nowMs = { 1000L }, verify = { checked.add(it.access); true }
        )
        coordinator.setSession(old)
        assertEquals(fresh, coordinator.ensureFreshSession(true, old.access))
        assertEquals(listOf("fresh"), checked)
        assertEquals(listOf("fresh"), writes)
    }

    private val account = SchoolIdentity("2023123456", "测试", 1000L, "bupt")
    private val active = TeachingSession(account, "active", "refresh", 4000000L, "u")

    private fun recovery(
        refresh: suspend (TeachingSession) -> TeachingSession? = { null },
        cookies: suspend (List<PersistedSsoCookie>) -> TeachingAuthOutcome? = { null },
        savedPassword: String? = null,
        online: () -> Boolean = { true },
        save: suspend (TeachingSession?) -> Unit = {},
        event: (RecoveryEvent) -> Unit = {}
    ) = TeachingSessionCoordinator(
        configured = { true }, currentIdentity = { account }, currentGeneration = { 1 },
        currentSsoCookies = { listOf(PersistedSsoCookie("CASTGC", "test", "auth.bupt.edu.cn", "/", 900000L)) },
        refreshWithSession = refresh, mintFromCookies = cookies,
        readSavedPassword = { savedPassword }, loginWithPassword = { _, _ -> TeachingAuthOutcome(account, active, emptyList()) },
        persistSession = { _, session, _ -> save(session) }, onSessionUpdated = { _, _, _ -> },
        nowMs = { 1000L }, report = event, online = online
    )

    @Test fun wrongAccountRetryEndsLoadingWithoutFetchingOtherAccount(): Unit = runBlocking {
        val scope = CoroutineScope(coroutineContext[ContinuationInterceptor]!! + SupervisorJob())
        try {
            val requests = mutableListOf<String>()
            val gateway = FakeUcloudGateway({
                requests.add(it.identity.studentId)
                throw UcloudSessionRejected()
            })
            val repo = BuptUcloudRepository(null, scope, gateway, FakeUcloudCacheStore(), isConfigured = { true })
            repo.bind(account, active, autoSync = false)
            repeat(4) { yield() }
            repo.sync { forced, _ ->
                if (forced) active.copy(identity = account.copy(studentId = "other")) else active
            }
            repeat(8) { yield() }
            assertEquals(listOf(account.studentId), requests)
            assertTrue(!repo.state.value.busy)
        } finally {
            scope.cancel()
        }
    }

    @Test fun earlyRefreshWithoutNewTokenKeepsWorkingSessionUntilExpiry() = runBlocking {
        val nearExpiry = active.copy(expiresAt = 60_000L)
        val service = recovery(
            cookies = { throw AssertionError("premature SSO") },
            savedPassword = "test"
        )
        service.setSession(nearExpiry)
        assertEquals(nearExpiry, service.ensureFreshSession())
    }

    @Test fun switchDuringCleanupPreventsPasswordLogin() = runBlocking {
        lateinit var service: TeachingSessionCoordinator
        service = TeachingSessionCoordinator(
            configured = { true }, currentIdentity = { account }, currentGeneration = { 1 },
            currentSsoCookies = { emptyList() }, refreshWithSession = { null },
            mintFromCookies = { null }, readSavedPassword = { "test" },
            clearCloudLogin = { service.setSession(null) },
            loginWithPassword = { _, _ -> throw AssertionError("login after reset") },
            persistSession = { _, _, _ -> throw AssertionError("stale write") },
            onSessionUpdated = { _, _, _ -> }, nowMs = { 1000L }
        )
        service.setSession(active.copy(expiresAt = 1000L))
        assertNull(service.ensureFreshSession())
    }

    @Test fun manualRefreshFailureDoesNotEraseUsableSession() = runBlocking {
        val writes = mutableListOf<TeachingSession?>()
        val service = recovery(save = { writes.add(it) })
        service.setSession(active)
        assertEquals(RefreshSchoolSessionOutcome.Retained, service.refreshExplicitly())
        assertEquals(active, service.ensureFreshSession())
        assertTrue(writes.isEmpty())
    }

    @Test fun renewedLoginSupersedesInFlightRefreshForSameAccount() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val writes = mutableListOf<TeachingSession?>()
        val service = recovery(refresh = { gate.await(); active.copy(access = "late") }, save = { writes.add(it) })
        service.setSession(active)
        val pending = async { service.ensureFreshSession(forceRefresh = true) }
        yield()
        val replacement = active.copy(access = "manual")
        service.setSession(replacement)
        gate.complete(Unit)
        assertNull(pending.await())
        assertEquals(replacement, service.currentSession)
        assertTrue(writes.isEmpty())
    }

    @Test fun ssoTimeoutWithoutPasswordPreservesTimeoutAndBackoff() = runBlocking {
        val events = mutableListOf<RecoveryEvent>()
        val service = recovery(cookies = { throw TeachingWebTimeout() }, event = { events.add(it) })
        assertNull(service.ensureFreshSession())
        assertEquals(RecoveryEvent.TIMEOUT, events.last())
        assertTrue(service.awaitingNetwork())
    }

    @Test fun ssoTimeoutFallsBackToSavedPassword() = runBlocking {
        val service = recovery(cookies = { throw TeachingWebTimeout() }, savedPassword = "test")
        assertEquals(active, service.ensureFreshSession())
        assertTrue(!service.awaitingNetwork())
    }

    @Test fun persistenceFailureCannotClearExistingSession() = runBlocking {
        val writes = mutableListOf<TeachingSession?>()
        val service = recovery(refresh = { active.copy(access = "new") }, save = {
            writes.add(it)
            error("storage unavailable")
        })
        service.setSession(active)
        assertNull(service.ensureFreshSession(true))
        assertEquals(active, service.currentSession)
        assertEquals(1, writes.size)
    }

    @Test fun webTimeoutKeepsCauseAndBackoff() = runBlocking {
        val id = SchoolIdentity("2023123456", "测试", 1000L, "bupt")
        val events = mutableListOf<RecoveryEvent>()
        var attempts = 0
        val coordinator = TeachingSessionCoordinator(
            configured = { true }, currentIdentity = { id }, currentGeneration = { 1 },
            currentSsoCookies = { emptyList() }, refreshWithSession = { null },
            mintFromCookies = { null }, readSavedPassword = { "test" },
            loginWithPassword = { _, _ -> attempts++; throw TeachingWebTimeout() },
            persistSession = { _, _, _ -> error("unexpected write") },
            onSessionUpdated = { _, _, _ -> }, nowMs = { 1000L }, report = { events.add(it) }
        )
        assertNull(coordinator.ensureFreshSession())
        assertEquals(RecoveryEvent.TIMEOUT, events.last())
        assertNull(coordinator.ensureFreshSession())
        assertEquals(1, attempts)
    }

    @Test fun networkFailurePreservesCredentialsAndDelaysRetry() = runBlocking {
        var now = 1000L
        val id = SchoolIdentity("2023123456", "测试", now, "bupt")
        val old = TeachingSession(id, "old", "refresh", now, "u")
        var calls = 0
        val coordinator = TeachingSessionCoordinator(
            configured = { true }, currentIdentity = { id }, currentGeneration = { 1 },
            currentSsoCookies = { emptyList() },
            refreshWithSession = { throw AssertionError("expired token reused") },
            mintFromCookies = { null }, readSavedPassword = { "test" },
            loginWithPassword = { _, _ -> calls++; throw java.io.IOException() },
            persistSession = { _, _, _ -> error("unexpected write") }, onSessionUpdated = { _, _, _ -> },
            nowMs = { now }
        )
        coordinator.setSession(old)
        assertNull(coordinator.ensureFreshSession())
        assertNull(coordinator.ensureFreshSession())
        assertEquals(1, calls)
        assertEquals(old, coordinator.currentSession)
        now += 15000L
        assertTrue(coordinator.retryDue())
        assertNull(coordinator.ensureFreshSession())
        assertEquals(2, calls)
        assertEquals(60000L, retryDelay(1))
        assertEquals(300000L, retryDelay(4))
    }

    @Test fun permissionErrorsDoNotTriggerPasswordLogin() {
        assertEquals(false, BuptUcloudClient.sessionDenied(403, org.json.JSONObject().put("msg", "无权访问")))
        assertTrue(BuptUcloudClient.sessionDenied(200, org.json.JSONObject().put("msg", "请重新登录")))
        assertTrue(BuptUcloudClient.sessionDenied(403, org.json.JSONObject().put("error", "invalid_token")))
    }

    @Test fun deniedRefreshFallsThroughAndVerificationStopsRepeatedLogin() = runBlocking {
        val id = SchoolIdentity("2023123456", "测试", 1000L, "bupt")
        var attempts = 0
        val coordinator = TeachingSessionCoordinator(
            configured = { true }, currentIdentity = { id }, currentGeneration = { 1 },
            currentSsoCookies = { emptyList() }, refreshWithSession = { null },
            mintFromCookies = { null }, readSavedPassword = { "test" },
            loginWithPassword = { _, _ -> attempts++; error("BUPT-LOGIN-04") },
            persistSession = { _, _, _ -> }, onSessionUpdated = { _, _, _ -> }, nowMs = { 1000L }
        )
        coordinator.setSession(TeachingSession(id, "expired", "refresh", 1000L, "u"))
        assertEquals(RefreshSchoolSessionOutcome.Expired, coordinator.refreshExplicitly())
        assertTrue(coordinator.requiresInteraction())
        assertNull(coordinator.ensureFreshSession())
        assertEquals(1, attempts)
    }
}
