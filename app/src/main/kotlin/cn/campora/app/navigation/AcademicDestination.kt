package cn.campora.app.navigation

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
        val assignmentUrl = business.provider.pages?.assignmentUrl
        val context = androidx.compose.ui.platform.LocalContext.current
        val toast = cn.campora.app.design.LocalCampusToast.current
        fun browse(url: String) {
            if (!openInBrowser(context, url)) toast?.show("无法打开手机浏览器", isError = true)
        }
        when (route) {
            "schedule", "schedule/detail" -> Schedule(
                data = data,
                open = open,
                go = go
            )
            "grades" -> academic?.let { Grades(data, mobile, it, campus, open) }
            "rooms" -> Rooms(data, campus, open, mobile = mobile, repo = academic)
            "bus" -> business.provider.pages?.BusPage(reference, campus, open)
            "map" -> business.provider.pages?.MapPage(reference, campus)
            "exams" -> AcademicExamsPage(
                data = data,
                mobile = mobile,
                repo = academic,
                campus = campus,
                open = open
            )
            "assignments" -> AcademicAssignmentsPage(
                data = data,
                assignmentState = business.assignmentState,
                open = open,
                onSyncAssignments = schools::syncAssignments,
                onLoadDetail = schools::loadAssignmentDetail,
                onOpenLearningWeb = assignmentUrl?.let { url ->
                    if ("school_web/ucloud" in business.provider.webRoutes) {
                        { go("school_web/ucloud") }
                    } else {
                        { browse(url("")) }
                    }
                },
                onOpenAssignmentWeb = assignmentUrl?.let { url ->
                    if ("school_web/ucloud" in business.provider.webRoutes) {
                        { id ->
                            val encoded = android.net.Uri.encode(id)
                            go(if (encoded.isBlank()) "school_web/ucloud" else "school_web/ucloud/$encoded")
                        }
                    } else {
                        { id -> browse(url(id)) }
                    }
                },
                onDownloadAttachment = download
            )
        }
    }
}

internal fun openInBrowser(context: android.content.Context, url: String): Boolean {
    val uri = android.net.Uri.parse(url)
    if (uri.scheme != "https" || uri.host.isNullOrBlank()) return false
    return runCatching {
        context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, uri)
            .addCategory(android.content.Intent.CATEGORY_BROWSABLE))
    }.isSuccess
}
