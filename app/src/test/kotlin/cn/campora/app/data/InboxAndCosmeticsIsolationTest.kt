package cn.campora.app.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class InboxAndCosmeticsIsolationTest {

    private class MemorySessionStore(
        private var current: QqSession? = null
    ) : QqSessionPersistence {
        override suspend fun consent(): Boolean = true
        override suspend fun setConsent(value: Boolean): Boolean = true
        override suspend fun save(session: QqSession): Boolean {
            current = session
            return true
        }
        override suspend fun read(): QqSession? = current
        override suspend fun clear(withdraw: Boolean): Boolean {
            current = null
            return true
        }
    }

    private class StubCloudGateway : CamporaCloudGateway {
        var loginHandler: suspend (String, String) -> Result<CamporaCloudAuthResult> = { _, _ ->
            Result.failure(IllegalStateException("unexpected login"))
        }
        var fetchInboxHandler: suspend (String) -> Result<UserInboxState> = {
            Result.success(UserInboxState(loaded = true))
        }
        var fetchCosmeticsHandler: suspend (String) -> Result<UserCosmeticsState> = {
            Result.success(UserCosmeticsState(loaded = true))
        }
        var markAllReadHandler: suspend (String) -> Result<UserInboxState> = {
            Result.success(UserInboxState(loaded = true))
        }
        var markReadHandler: suspend (String, Long) -> Result<UserInboxState> = { _, _ ->
            Result.success(UserInboxState(loaded = true))
        }
        var claimHandler: suspend (String, Long) -> Result<InboxClaimResult> = { _, _ ->
            Result.failure(IllegalStateException("unexpected claim"))
        }
        var deleteHandler: suspend (String, Long) -> Result<UserInboxState> = { _, _ ->
            Result.success(UserInboxState(loaded = true))
        }
        var equipHandler: suspend (String, String?, String?) -> Result<UserCosmeticsState> = { _, _, _ ->
            Result.success(UserCosmeticsState(loaded = true))
        }
        var fetchMeHandler: suspend (String) -> Result<CamporaCloudUser> = {
            Result.failure(IOException("not stubbed"))
        }

        override suspend fun registerWithEmail(email: String, password: String, nickname: String) =
            Result.failure<CamporaCloudAuthResult>(IllegalStateException("unused"))
        override suspend fun loginWithEmail(identifier: String, password: String) = loginHandler(identifier, password)
        override suspend fun syncQqLogin(accessToken: String) =
            Result.failure<CamporaCloudAuthResult>(IllegalStateException("unused"))
        override suspend fun bindEmail(token: String, email: String, password: String) =
            Result.failure<CamporaCloudUser>(IllegalStateException("unused"))
        override suspend fun bindQq(token: String, accessToken: String) =
            Result.failure<CamporaCloudUser>(IllegalStateException("unused"))
        override suspend fun unbindEmail(token: String) =
            Result.failure<CamporaCloudUser>(IllegalStateException("unused"))
        override suspend fun unbindQq(token: String) =
            Result.failure<CamporaCloudUser>(IllegalStateException("unused"))
        override suspend fun updateNickname(token: String, nickname: String) =
            Result.failure<CamporaCloudUser>(IllegalStateException("unused"))
        override suspend fun uploadAvatar(token: String, imageBase64: String) =
            Result.failure<CamporaCloudUser>(IllegalStateException("unused"))
        override suspend fun deleteAvatar(token: String) =
            Result.failure<CamporaCloudUser>(IllegalStateException("unused"))
        override suspend fun restoreQqAvatar(token: String) =
            Result.failure<CamporaCloudUser>(IllegalStateException("unused"))
        override suspend fun changePassword(token: String, currentPassword: String, newPassword: String) =
            Result.failure<Int>(IllegalStateException("unused"))
        override suspend fun fetchSessions(token: String) = Result.success(1 to 1)
        override suspend fun revokeOtherSessions(token: String) = Result.success(0)
        override suspend fun fetchMe(token: String) = fetchMeHandler(token)
        override suspend fun fetchCosmetics(token: String) = fetchCosmeticsHandler(token)
        override suspend fun updateCosmetics(token: String, ringId: String?, nameplateId: String?) =
            equipHandler(token, ringId, nameplateId)
        override suspend fun fetchInbox(token: String) = fetchInboxHandler(token)
        override suspend fun markAllInboxRead(token: String) = markAllReadHandler(token)
        override suspend fun markInboxRead(token: String, messageId: Long) = markReadHandler(token, messageId)
        override suspend fun claimInboxMessage(token: String, messageId: Long) = claimHandler(token, messageId)
        override suspend fun deleteInboxMessage(token: String, messageId: Long) = deleteHandler(token, messageId)
        override suspend fun logoutCloud(token: String): Boolean = true
        override suspend fun deleteCloudAccount(token: String) = Result.success(Unit)
        override suspend fun fetchAppVersion() =
            Result.failure<CamporaAppVersionInfo>(IllegalStateException("unused"))
        override suspend fun fetchNotices() = Result.success(emptyList<CamporaCloudNotice>())
    }

    private fun authResult(
        uid: String,
        userId: Long,
        token: String,
        nickname: String
    ): CamporaCloudAuthResult {
        val futureSec = System.currentTimeMillis() / 1000L + 3600L
        return CamporaCloudAuthResult(
            token = token,
            expiresAtSec = futureSec,
            user = CamporaCloudUser(
                userId = userId,
                accountUid = uid,
                nickname = nickname,
                avatarUrl = null,
                customAvatar = false,
                email = "$uid@example.com",
                qqBound = false,
                qqAvatarUrl = null
            )
        )
    }

    private fun sampleRing(id: String = "emerald") =
        AvatarRingItem(id = id, name = "翡翠", lightStartHex = "#0E4F43")

    private fun sampleMsg(id: Long, title: String, readAt: Long? = null, claimedAt: Long? = null, cosId: String? = null) =
        InboxMessage(
            id = id,
            senderName = "Campora 团队",
            title = title,
            content = "内容 $id",
            cosmeticId = cosId,
            cosmeticKind = if (cosId != null) "ring" else null,
            cosmeticName = if (cosId != null) "翡翠" else null,
            ring = if (cosId != null) sampleRing(cosId) else null,
            readAtSec = readAt,
            claimedAtSec = claimedAt,
            createdAtSec = 1000L
        )

    private suspend fun drain(steps: Int = 12) {
        repeat(steps) { yield() }
    }

    @Test
    fun logoutImmediatelyClearsInboxAndCosmetics() = runBlocking {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            val gw = StubCloudGateway()
            gw.loginHandler = { _, _ -> Result.success(authResult("10000001", 1L, "tokA", "A")) }
            gw.fetchInboxHandler = {
                Result.success(UserInboxState(items = listOf(sampleMsg(1L, "A-mail", cosId = "emerald")), unreadCount = 1, unclaimedCount = 1, loaded = true))
            }
            gw.fetchCosmeticsHandler = {
                Result.success(UserCosmeticsState(rings = listOf(sampleRing()), activeRingId = "emerald", loaded = true))
            }
            val repo = QqAccountRepository(app = null, scope = scope, store = MemorySessionStore(), cloudClient = gw)
            drain()
            repo.loginWithEmail("10000001@example.com", "pw123456") {}
            drain()
            repo.refreshInbox()
            repo.refreshCosmetics()
            drain()

            assertEquals("10000001", repo.inbox.value.ownerAccountUid)
            assertEquals(1, repo.inbox.value.items.size)
            assertTrue(repo.inbox.value.hasReminder)
            assertEquals("emerald", repo.cosmetics.value.activeRingId)

            repo.logout()
            // Immediate synchronous clearing without waiting for coroutines
            assertTrue(repo.inbox.value.items.isEmpty())
            assertFalse(repo.inbox.value.hasReminder)
            assertNull(repo.inbox.value.ownerAccountUid)
            assertTrue(repo.cosmetics.value.rings.isEmpty())
            assertNull(repo.cosmetics.value.activeRingId)
            assertNull(repo.cosmetics.value.ownerAccountUid)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun switchAccountNeverExposesAccountADataWhileAccountBLoadsOrFails() = runBlocking {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            val bGate = CompletableDeferred<Result<UserInboxState>>()
            val gw = StubCloudGateway()
            gw.loginHandler = { id, _ ->
                if (id.startsWith("10000001")) Result.success(authResult("10000001", 1L, "tokA", "A"))
                else Result.success(authResult("20000002", 2L, "tokB", "B"))
            }
            gw.fetchInboxHandler = { token ->
                if (token == "tokA") Result.success(UserInboxState(items = listOf(sampleMsg(1L, "A-secret")), unreadCount = 1, loaded = true))
                else bGate.await()
            }
            val repo = QqAccountRepository(app = null, scope = scope, store = MemorySessionStore(), cloudClient = gw)
            drain()
            repo.loginWithEmail("10000001@example.com", "pw123456") {}
            drain()
            repo.refreshInbox()
            drain()
            assertEquals("A-secret", repo.inbox.value.items.first().title)

            repo.logout()
            repo.loginWithEmail("20000002@example.com", "pw123456") {}
            drain()
            repo.refreshInbox()
            drain(4)

            // While B is loading, zero A data is visible
            assertEquals("20000002", repo.inbox.value.ownerAccountUid)
            assertTrue(repo.inbox.value.items.isEmpty())
            assertTrue(repo.inbox.value.loading)

            // Even if B fails, zero A data is visible and error is surfaced
            bGate.complete(Result.failure(IOException("network down")))
            drain()
            assertTrue(repo.inbox.value.items.isEmpty())
            assertFalse(repo.inbox.value.loaded)
            assertFalse(repo.inbox.value.loading)
            assertTrue(!repo.inbox.value.error.isNullOrBlank())

            // Retry succeeds and shows B's messages
            gw.fetchInboxHandler = {
                Result.success(UserInboxState(items = listOf(sampleMsg(2L, "B-hello")), unreadCount = 1, loaded = true))
            }
            repo.refreshInbox()
            drain()
            assertTrue(repo.inbox.value.loaded)
            assertNull(repo.inbox.value.error)
            assertEquals("B-hello", repo.inbox.value.items.single().title)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun staleAccountAResponseAfterAccountBLoginIsDiscarded() = runBlocking {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            val aGate = CompletableDeferred<Result<UserInboxState>>()
            val aCosGate = CompletableDeferred<Result<UserCosmeticsState>>()
            val gw = StubCloudGateway()
            gw.loginHandler = { id, _ ->
                if (id.startsWith("10000001")) Result.success(authResult("10000001", 1L, "tokA", "A"))
                else Result.success(authResult("20000002", 2L, "tokB", "B"))
            }
            gw.fetchInboxHandler = { token ->
                if (token == "tokA") aGate.await()
                else Result.success(UserInboxState(items = listOf(sampleMsg(2L, "B-mail")), loaded = true))
            }
            gw.fetchCosmeticsHandler = { token ->
                if (token == "tokA") aCosGate.await()
                else Result.success(UserCosmeticsState(rings = emptyList(), loaded = true))
            }
            val repo = QqAccountRepository(app = null, scope = scope, store = MemorySessionStore(), cloudClient = gw)
            drain()
            repo.loginWithEmail("10000001@example.com", "pw123456") {}
            drain()
            repo.refreshInbox()
            repo.refreshCosmetics()
            drain(4)

            repo.logout()
            repo.loginWithEmail("20000002@example.com", "pw123456") {}
            drain()
            repo.refreshInbox()
            repo.refreshCosmetics()
            drain()

            // Late responses for A arrive after B is active -> MUST be ignored
            aGate.complete(Result.success(UserInboxState(items = listOf(sampleMsg(99L, "A-late")), unreadCount = 1, loaded = true)))
            aCosGate.complete(Result.success(UserCosmeticsState(rings = listOf(sampleRing("a-ring")), activeRingId = "a-ring", loaded = true)))
            drain()

            assertEquals("20000002", repo.inbox.value.ownerAccountUid)
            assertEquals("B-mail", repo.inbox.value.items.single().title)
            assertEquals("20000002", repo.cosmetics.value.ownerAccountUid)
            assertNull(repo.cosmetics.value.activeRingId)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun earlierRefreshDoesNotOverwriteNewerClaimOrRead() = runBlocking {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            val staleRefreshGate = CompletableDeferred<Result<UserInboxState>>()
            val gw = StubCloudGateway()
            gw.loginHandler = { _, _ -> Result.success(authResult("10000001", 1L, "tokA", "A")) }
            gw.fetchInboxHandler = { staleRefreshGate.await() }
            gw.claimHandler = { _, msgId ->
                Result.success(
                    InboxClaimResult(
                        inbox = UserInboxState(items = listOf(sampleMsg(msgId, "Gift", readAt = 2000L, claimedAt = 2000L, cosId = "emerald")), unreadCount = 0, unclaimedCount = 0, loaded = true),
                        cosmetics = UserCosmeticsState(rings = listOf(sampleRing()), activeRingId = "emerald", loaded = true)
                    )
                )
            }
            val repo = QqAccountRepository(app = null, scope = scope, store = MemorySessionStore(), cloudClient = gw)
            drain()
            repo.loginWithEmail("10000001@example.com", "pw123456") {}
            drain()

            // Start slow refresh BEFORE claim
            repo.refreshInbox()
            drain(4)
            repo.claimInboxMessage(10L)
            drain()

            assertTrue(repo.inbox.value.items.single().isClaimed)
            assertEquals("emerald", repo.cosmetics.value.activeRingId)

            // Now the earlier stale refresh completes with unclaimed state -> must be ignored
            staleRefreshGate.complete(
                Result.success(UserInboxState(items = listOf(sampleMsg(10L, "Gift", cosId = "emerald")), unreadCount = 1, unclaimedCount = 1, loaded = true))
            )
            drain()
            assertTrue(repo.inbox.value.items.single().isClaimed)
            assertEquals(0, repo.inbox.value.unreadCount)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun readAllDeleteAndEquipWorkAndSameAccountTokenRefreshPreservesData() = runBlocking {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            val gw = StubCloudGateway()
            gw.loginHandler = { _, _ -> Result.success(authResult("10000001", 1L, "tokA", "A")) }
            gw.fetchInboxHandler = {
                Result.success(UserInboxState(items = listOf(sampleMsg(1L, "Hello")), unreadCount = 1, loaded = true))
            }
            gw.markAllReadHandler = {
                Result.success(UserInboxState(items = listOf(sampleMsg(1L, "Hello", readAt = 2000L)), unreadCount = 0, loaded = true))
            }
            gw.deleteHandler = { _, _ ->
                Result.success(UserInboxState(items = emptyList(), unreadCount = 0, loaded = true))
            }
            gw.equipHandler = { _, ringId, _ ->
                Result.success(UserCosmeticsState(rings = listOf(sampleRing()), activeRingId = ringId, loaded = true))
            }
            val repo = QqAccountRepository(app = null, scope = scope, store = MemorySessionStore(), cloudClient = gw)
            drain()
            repo.loginWithEmail("10000001@example.com", "pw123456") {}
            drain()
            repo.refreshInbox()
            drain()

            // Same-account profile refresh preserves inbox & cosmetics state
            repo.equipCosmetics("emerald", null)
            drain()
            assertEquals("emerald", repo.cosmetics.value.activeRingId)
            repo.markAllInboxRead()
            drain()
            assertEquals(0, repo.inbox.value.unreadCount)
            assertTrue(repo.inbox.value.items.single().isRead)

            // Same-account fetchMe success should NOT reset inbox or cosmetics
            gw.fetchMeHandler = {
                Result.success(authResult("10000001", 1L, "tokA", "A-renamed").user)
            }
            repo.refreshCloudProfile(silent = true)
            drain()
            assertEquals("10000001", repo.inbox.value.ownerAccountUid)
            assertEquals("emerald", repo.cosmetics.value.activeRingId)

            repo.deleteInboxMessage(1L)
            drain()
            assertTrue(repo.inbox.value.items.isEmpty())
        } finally {
            scope.cancel()
        }
    }
}
