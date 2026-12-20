package cn.campora.app.school.registry

import cn.campora.app.feature.home.SchoolProvider
import cn.campora.app.school.bupt.BuptSchoolProvider
import cn.campora.app.school.tust.TustSchoolProvider

/** The sole registration point. A missing school never inherits another school's services. */
internal object SchoolRegistry {
    fun teaching(
        app: android.app.Application,
        scope: kotlinx.coroutines.CoroutineScope,
        store: cn.campora.app.school.SchoolIdentityStore,
        identity: kotlinx.coroutines.flow.MutableStateFlow<cn.campora.app.school.SchoolIdentity?>,
        cookies: kotlinx.coroutines.flow.MutableStateFlow<List<cn.campora.app.school.PersistedSsoCookie>>,
        label: kotlinx.coroutines.flow.MutableStateFlow<String>,
        generation: () -> Int
    ): cn.campora.app.school.api.TeachingServices =
        cn.campora.app.school.bupt.BuptTeachingServices(app, scope, store, identity, cookies, label, generation)

    fun challenges(app: android.app.Application): Map<String, cn.campora.app.school.api.ChallengeLogin> =
        mapOf(TustSchoolProvider.school.id to cn.campora.app.school.tust.TustLogin(app))

    val providers: List<SchoolProvider> = listOf(BuptSchoolProvider, TustSchoolProvider)
    val byId = providers.associateBy { it.school.id }.also {
        require(it.size == providers.size && "none" !in it)
    }
    fun forCampus(id: String): SchoolProvider? = providers.singleOrNull { provider ->
        provider.school.campuses.any { it.first == id }
    }
}
