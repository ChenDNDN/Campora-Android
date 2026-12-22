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
    fun explicitServerRejectionForcesRefreshOfUnexpiredTokenAndRetriesSync(): Unit = runBlocking {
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
                refreshWithSession = { s ->
                    refreshCount++
                    if (s.access == "tok_rejected") freshSession else null
                },
                mintFromCookies = { null },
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
            onBeforeForcedRecovery = { clearedBeforeRecovery++ }
        )

        val result = coordinator.ensureFreshSession(forceRefresh = true, rejectedAccessToken = "tok_old")
        assertEquals(1, clearedBeforeRecovery)
        assertEquals("tok_relogin", result?.access)
        assertEquals("tok_relogin", coordinator.currentSession?.access)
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
        assertEquals(false, coordinator.acceptWeb(old, fresh))
        assertEquals(listOf("fresh"), checked)
        assertEquals(listOf("fresh"), writes)
    }

    @Test fun networkFailurePreservesCredentialsAndDelaysRetry() = runBlocking {
        var now = 1000L
        val id = SchoolIdentity("2023123456", "测试", now, "bupt")
        val old = TeachingSession(id, "old", "refresh", now, "u")
        var calls = 0
        val coordinator = TeachingSessionCoordinator(
            configured = { true }, currentIdentity = { id }, currentGeneration = { 1 },
            currentSsoCookies = { emptyList() },
            refreshWithSession = { calls++; throw java.io.IOException() },
            mintFromCookies = { null }, readSavedPassword = { null }, loginWithPassword = { _, _ -> null },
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
