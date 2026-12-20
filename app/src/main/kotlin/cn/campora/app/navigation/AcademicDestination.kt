package cn.campora.app.navigation

import android.net.Uri
import androidx.compose.runtime.Composable
import cn.campora.app.feature.academic.*
import cn.campora.app.feature.home.*
import cn.campora.app.school.SchoolSessionManager
import org.json.JSONObject

/** Identical access checks and data sources for the daily pager and detail routes. */
@Composable
internal fun AcademicDestination(
    route: String,
    business: CampusBusinessContext,
    data: JSONObject,
    reference: JSONObject,
    schools: SchoolSessionManager,
    open: (String) -> Unit,
    go: (String) -> Unit,
    download: (String, String) -> Unit
) {
    GatedBusiness(business, route, go) {
        val campus = business.campus
        val mobile = business.mobile
        val web = business.provider.webRoutes
        when (route) {
            "schedule", "schedule/detail" -> Schedule(data, open, go)
            "grades" -> Grades(data, mobile, schools.mobileAcademic, campus, open)
            "rooms" -> Rooms(data, campus, open, mobile = mobile, repo = schools.mobileAcademic)
            "bus" -> business.provider.pages?.BusPage(reference, campus, open)
            "map" -> business.provider.pages?.MapPage(reference, campus)
            "exams" -> AcademicExamsPage(data, mobile, schools.mobileAcademic, campus, open)
            "assignments" -> AcademicAssignmentsPage(
                data = data,
                ucloud = business.ucloud,
                open = open,
                onSyncUcloud = schools::syncAssignments,
                onLoadDetail = schools::loadAssignmentDetail,
                onOpenUcloudWeb = if ("school_web/ucloud" in web) {
                    { go("school_web/ucloud") }
                } else null,
                onOpenAssignmentWeb = if ("school_web/ucloud_assignment" in web) {
                    { id -> go("school_web/ucloud_assignment/" + Uri.encode(id)) }
                } else null,
                onDownloadAttachment = download
            )
        }
    }
}
