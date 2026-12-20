package cn.campora.app.school.tust

import cn.campora.app.school.api.SchoolProvider
import cn.campora.app.school.CampusSchool
import cn.campora.app.school.SchoolAuthMode

internal object TustSchoolProvider : SchoolProvider {
    override val school = CampusSchool("tust","天津科技大学","",
        listOf("tust_binhai" to "滨海校区","tust_hexi" to "河西校区"),"tian",4)
    override val emblem get() = cn.campora.app.R.drawable.school_emblem_tust
    override val emblemTint get() = 0xFF17366AL
    override val diagnostics get() = TustDiagnostics
    override val auth = SchoolAuthMode.CHALLENGE
}
