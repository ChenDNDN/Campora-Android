package cn.campora.app.school.bupt

import android.app.Application
import android.net.Uri
import cn.campora.app.school.*
import cn.campora.app.school.api.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

internal class BuptTeachingServices(
    app: Application,
    scope: CoroutineScope,
    schoolStore: SchoolIdentityStore,
    private val _schoolIdentity: MutableStateFlow<SchoolIdentity?>,
    private val _schoolSsoCookies: MutableStateFlow<List<PersistedSsoCookie>>,
    private val _schoolSessionState: MutableStateFlow<String>,
    generation: () -> Int
) : TeachingServices {
    override val schoolId = BuptSchoolProvider.school.id
    override val academic = MobileAcademicRepository(app, scope)
    private val events = ArrayDeque<Pair<Long, RecoveryEvent>>()
    private fun record(event: RecoveryEvent) {
        val now = System.currentTimeMillis()
        while (events.isNotEmpty() && now - events.first().first > 86_400_000L) events.removeFirst()
        events.addLast(now to event)
        while (events.size > 60) events.removeFirst()
        assignments.recoveryHint = when (event) {
            RecoveryEvent.BAD_PASSWORD, RecoveryEvent.VERIFY, RecoveryEvent.NETWORK,
            RecoveryEvent.INVALID, RecoveryEvent.NO_PASSWORD, RecoveryEvent.TIMEOUT -> event.label
            else -> null
        }
        if (event != RecoveryEvent.REFRESH && event != RecoveryEvent.LOGIN && event != RecoveryEvent.SSO)
            _schoolSessionState.value = event.label
    }
    override val supportsDiagnostics = true
    override fun diagnostics(): String = listOf(events.filter { System.currentTimeMillis() - it.first in 0L..86_400_000L }
        .joinToString("\n") { (time, event) ->
            java.time.Instant.ofEpochMilli(time).atZone(java.time.ZoneId.systemDefault()).toLocalTime()
                .withNano(0).toString() + " " + event.label
        }, TeachingWebLog.summary()).filter { it.isNotBlank() }.joinToString("\n").ifEmpty { "暂无教学云恢复记录" }

    private val assignments = BuptUcloudRepository(app, scope)
    override val state = assignments.state
    private val schoolFlow=SchoolLoginFlow()
    private val teachingCoordinator=TeachingSessionCoordinator(
        configured={ true },
        currentIdentity={ _schoolIdentity.value },
        currentGeneration=generation,
        currentSsoCookies={ _schoolSsoCookies.value },
        refreshWithSession={ existing ->
            if(TeachingCloud.configured && existing.refresh.isNotBlank()) TeachingCloud.refresh(existing) else null
        },
        mintFromCookies={ cookies ->
            val oauth = try {
                if (TeachingCloud.configured) SchoolLoginFlow().mintFromSavedCookies(cookies) else null
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: java.io.IOException) { throw e }
            catch (_: Exception) { null }
            if(oauth!=null) {
                TeachingAuthOutcome(oauth.identity,oauth.session,oauth.ssoCookies)
            } else {
                val id=_schoolIdentity.value?.takeIf { it.schoolId=="bupt" }
                val bridged=if(id!=null) BuptWebSessionBridge.mintUcloudSessionViaWebView(app,id,cookies,true) { record(RecoveryEvent.TIMEOUT) } else null
                if(id!=null && bridged!=null) TeachingAuthOutcome(id,bridged,cookies) else null
            }
        },
        readSavedPassword={ studentId -> withContext(Dispatchers.IO) { schoolStore.readAuthPassword("bupt",studentId) } },
        loginWithPassword={ studentId,pwd ->
            val flow = SchoolLoginFlow()
            flow.prepare()
            val outcome = flow.login(studentId,pwd)
            val resolvedSession = outcome.session ?: BuptWebSessionBridge.mintUcloudSessionViaWebView(
                app,
                outcome.identity,
                outcome.ssoCookies,
                forceRefresh = true, onTimeout = { record(RecoveryEvent.TIMEOUT) }
            )
            TeachingAuthOutcome(outcome.identity, resolvedSession, outcome.ssoCookies)
        },
        persistSession={ identity,session,cookies ->
            val expected = generation()
            withContext(Dispatchers.IO) {
                check(schoolStore.updateSessionIfCurrent(identity, session, cookies) { expected == generation() })
            }
        },
        onSessionUpdated={ updated,newCookies,label ->
            if(newCookies!=null) {
                _schoolSsoCookies.value=newCookies
                BuptWebSessionBridge.syncCookies(newCookies)
            }
            updated?.let { _schoolIdentity.value=it.identity }
            assignments.updateSession(updated)

            label?.let { _schoolSessionState.value=it }
        },
        onBeforeForcedRecovery={ BuptWebSessionBridge.clearUcloudCookies() },
        verify = assignments::validateSession,
        report = ::record
    )

    override suspend fun acceptWeb(candidate: TeachingSession, expected: TeachingSession?) =
        teachingCoordinator.acceptWeb(candidate, expected)
    override fun requiresInteraction() = teachingCoordinator.requiresInteraction()
    override fun retryDue() = teachingCoordinator.retryDue()
    override fun awaitingNetwork() = teachingCoordinator.awaitingNetwork()
    override fun allowNetworkRetry() = teachingCoordinator.allowNetworkRetry()
    override val currentSession get() = teachingCoordinator.currentSession
    override val configured get() = SchoolCas.configured
    override fun setSession(session: TeachingSession?) = teachingCoordinator.setSession(session)
    override fun updateSession(session: TeachingSession?) = assignments.updateSession(session)
    override fun syncCookies(cookies: List<PersistedSsoCookie>) = BuptWebSessionBridge.syncCookies(cookies)
    override fun clearAssignmentCookies() = BuptWebSessionBridge.clearUcloudCookies()
    override fun sessionFromAssignmentCookies(id: SchoolIdentity, token: String, userId: String) =
        BuptWebSessionBridge.sessionFromUcloudCookies(id, token, userId)
    override fun shouldRefresh(expiresAt: Long, now: Long) = shouldRefreshTeachingSession(expiresAt, now)
    override fun bind(identity: SchoolIdentity, session: TeachingSession?, autoSync: Boolean, onRefreshSession: SessionRefresh) =
        assignments.bind(identity, session, autoSync, onRefreshSession)
    override fun sync(refresh: SessionRefresh) = assignments.sync(refresh)
    override fun loadDetail(assignmentId: String, refresh: SessionRefresh) = assignments.loadDetail(assignmentId, refresh)
    override fun clear() { events.clear(); TeachingWebLog.clear(); assignments.clear() }
    override fun clearLogin() = schoolFlow.clear()
    override suspend fun clearAll() = BuptWebSessionBridge.clearAll()
    override fun loginUrl(state: String, renew: Boolean) = SchoolCas.loginUrl(state, renew)
    override fun matchesCallback(uri: Uri) = SchoolCas.matchesCallback(uri)
    override suspend fun validate(ticket: String, state: String) = SchoolCas.validate(ticket, state)
    override suspend fun login(username: String, password: String): TeachingAuthOutcome {
        schoolFlow.prepare()
        val result = schoolFlow.login(username, password)
        return TeachingAuthOutcome(result.identity, result.session, result.ssoCookies)
    }
    override suspend fun ensureFreshSession(forceRefresh: Boolean, rejectedAccessToken: String?) =
        teachingCoordinator.ensureFreshSession(forceRefresh, rejectedAccessToken)
    override suspend fun renewPortal() = teachingCoordinator.renewPortal { account, password ->
        val flow = SchoolLoginFlow()
        try {
            flow.prepare()
            val result = flow.login(account, password)
            TeachingAuthOutcome(result.identity, result.session, result.ssoCookies)
        } finally { flow.clear() }
    }
    override suspend fun refreshExplicitly() = teachingCoordinator.refreshExplicitly()
}
