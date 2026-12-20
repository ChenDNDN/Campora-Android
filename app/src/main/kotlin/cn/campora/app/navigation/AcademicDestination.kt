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
        val academic = schools.academicFor(business.school.id)
        val web = business.provider.webRoutes
        when (route) {
            "schedule", "schedule/detail" -> Schedule(data, open, go)
            "grades" -> academic?.let { Grades(data, mobile, it, campus, open) }
            "rooms" -> Rooms(data, campus, open, mobile = mobile, repo = academic)
            "bus" -> business.provider.pages?.BusPage(reference, campus, open)
            "map" -> business.provider.pages?.MapPage(reference, campus)
            "exams" -> AcademicExamsPage(data, mobile, academic, campus, open)
            "assignments" -> AcademicAssignmentsPage(
                data = data,
                assignmentState = business.assignmentState,
                open = open,
                onSyncAssignments = schools::syncAssignments,
                onLoadDetail = schools::loadAssignmentDetail,
                onOpenLearningWeb = if ("school_web/assignments" in web) {
                    { go("school_web/assignments") }
                } else null,
                onOpenAssignmentWeb = if ("school_web/assignment_detail" in web) {
                    { id -> go("school_web/assignment_detail/" + Uri.encode(id)) }
                } else null,
                onDownloadAttachment = download
            )
        }
    }
}
