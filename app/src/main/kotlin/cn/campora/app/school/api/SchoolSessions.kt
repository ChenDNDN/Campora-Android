package cn.campora.app.school.api

import android.net.Uri
import cn.campora.app.school.*
import kotlinx.coroutines.flow.StateFlow

internal data class TeachingAuthOutcome(
    val identity: SchoolIdentity,
    val session: TeachingSession?,
    val ssoCookies: List<PersistedSsoCookie> = emptyList()
)

internal sealed interface RefreshSchoolSessionOutcome {
    data class Refreshed(val session: TeachingSession) : RefreshSchoolSessionOutcome
    data class Recovered(val session: TeachingSession) : RefreshSchoolSessionOutcome
    data object Expired : RefreshSchoolSessionOutcome
    data object NetworkError : RefreshSchoolSessionOutcome
    data object Ignored : RefreshSchoolSessionOutcome
}

internal interface VerificationMethod {
    val label: String
    val numericOtp: Boolean
    val canRequestCode: Boolean
    fun validCode(code: String): Boolean
}

internal interface ChallengeLogin {
    val method: VerificationMethod?
    suspend fun start(username: String, password: String): SchoolIdentity?
    suspend fun sendSms()
    suspend fun complete(code: String): SchoolIdentity
    fun clear()
}

internal typealias SessionRefresh = suspend (Boolean, String?) -> TeachingSession?

internal interface TeachingServices {
    suspend fun acceptWeb(candidate: TeachingSession, expected: TeachingSession?): Boolean = false
    val supportsDiagnostics: Boolean get() = false
    fun diagnostics(): String = ""
    fun requiresInteraction(): Boolean = false
    fun retryDue(): Boolean = false
    fun awaitingNetwork(): Boolean = false
    fun allowNetworkRetry() {}

    val schoolId: String
    val academic: AcademicProvider
    val state: StateFlow<AssignmentState>
    val currentSession: TeachingSession?
    val configured: Boolean
    fun setSession(session: TeachingSession?)
    fun updateSession(session: TeachingSession?)
    fun syncCookies(cookies: List<PersistedSsoCookie>)
    fun clearAssignmentCookies()
    fun sessionFromAssignmentCookies(id: SchoolIdentity, token: String, userId: String): TeachingSession?
    fun shouldRefresh(expiresAt: Long, now: Long): Boolean
    fun bind(identity: SchoolIdentity, session: TeachingSession?, autoSync: Boolean, onRefreshSession: SessionRefresh)
    fun sync(refresh: SessionRefresh)
    fun loadDetail(assignmentId: String, refresh: SessionRefresh)
    fun clear()
    fun clearLogin()
    suspend fun clearAll()
    fun loginUrl(state: String, renew: Boolean): String
    fun matchesCallback(uri: Uri): Boolean
    suspend fun validate(ticket: String, state: String): SchoolIdentity
    suspend fun login(username: String, password: String): TeachingAuthOutcome
    suspend fun ensureFreshSession(forceRefresh: Boolean, rejectedAccessToken: String?): TeachingSession?
    suspend fun renewPortal(): Boolean = false
    suspend fun refreshExplicitly(): RefreshSchoolSessionOutcome
}
