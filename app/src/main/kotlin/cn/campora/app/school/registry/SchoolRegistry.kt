package cn.campora.app.school.registry

import cn.campora.app.feature.home.SchoolProvider
import cn.campora.app.school.bupt.BuptSchoolProvider
import cn.campora.app.school.tust.TustSchoolProvider

/** The sole registration point. A missing school never inherits another school's services. */
internal object SchoolRegistry {
    val providers = listOf(BuptSchoolProvider, TustSchoolProvider)
    val byId = providers.associateBy { it.school.id }.also {
        require(it.size == providers.size && "none" !in it)
    }
    fun forCampus(id: String): SchoolProvider? = providers.singleOrNull { provider ->
        provider.school.campuses.any { it.first == id }
    }
}
