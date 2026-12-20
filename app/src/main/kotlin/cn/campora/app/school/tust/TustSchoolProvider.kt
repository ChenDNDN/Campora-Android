package cn.campora.app.school.tust

import cn.campora.app.feature.home.SchoolProvider
import cn.campora.app.school.CampusSchool
import cn.campora.app.school.SchoolAuthMode

internal object TustSchoolProvider : SchoolProvider {
    override val school = CampusSchool("tust","天津科技大学","",
        listOf("tust_binhai" to "滨海校区","tust_hexi" to "河西校区"),"tian",4)
    override val auth = SchoolAuthMode.CHALLENGE
}
