package cn.campora.app.school.registry

import cn.campora.app.school.api.SchoolProvider
import cn.campora.app.school.bupt.BuptSchoolProvider
import cn.campora.app.school.tust.TustSchoolProvider

/** The sole registration point. A missing school never inherits another school's services. */
internal object SchoolRegistry {
    // Only applies to records written before explicit school selection was added.
    val legacyIdentitySchoolId get() = BuptSchoolProvider.school.id

    fun teaching(
        app: android.app.Application,
        scope: kotlinx.coroutines.CoroutineScope,
        store: cn.campora.app.school.SchoolIdentityStore,
        identity: kotlinx.coroutines.flow.MutableStateFlow<cn.campora.app.school.SchoolIdentity?>,
        cookies: kotlinx.coroutines.flow.MutableStateFlow<List<cn.campora.app.school.PersistedSsoCookie>>,
        label: kotlinx.coroutines.flow.MutableStateFlow<String>,
        generation: () -> Int
    ): Map<String, cn.campora.app.school.api.TeachingServices> = listOf(
        cn.campora.app.school.bupt.BuptTeachingServices(app, scope, store, identity, cookies, label, generation)
    ).associateBy { it.schoolId }.also { services ->
        require(services.keys.all { it in byId })
        require(providers.filter { it.supportsMobileAcademic ||
            it.auth == cn.campora.app.school.SchoolAuthMode.SINGLE_SIGN_ON || "assignments" in it.capabilities
        }.all { it.school.id in services })
    }

    fun challenges(app: android.app.Application): Map<String, cn.campora.app.school.api.ChallengeLogin> =
        mapOf(TustSchoolProvider.school.id to cn.campora.app.school.tust.TustLogin(app))

    val providers: List<SchoolProvider> = listOf(BuptSchoolProvider, TustSchoolProvider)
    val byId = providers.associateBy { it.school.id }.also {
        require(it.size == providers.size && "none" !in it)
    }
    fun forCampus(schoolId: String, campusId: String): SchoolProvider? =
        byId[schoolId]?.takeIf { provider -> provider.school.campuses.any { it.first == campusId } }
}
