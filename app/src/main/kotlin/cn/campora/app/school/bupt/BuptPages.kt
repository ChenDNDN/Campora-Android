package cn.campora.app.school.bupt

import androidx.compose.runtime.Composable
import cn.campora.app.school.PersistedSsoCookie
import cn.campora.app.school.SchoolSessionManager
import cn.campora.app.school.api.SchoolDownload
import cn.campora.app.school.api.SchoolPages
import org.json.JSONObject

internal object BuptPages : SchoolPages {
    @Composable override fun BusPage(reference: JSONObject, campus: String, open: (String) -> Unit) =
        Bus(reference, campus, open)

    @Composable override fun MapPage(reference: JSONObject, campus: String) = CampusMap(reference, campus)

    @Composable override fun WebPage(
        route: String, webAssignmentId: String, schoolSsoCookies: List<PersistedSsoCookie>,
        session: SchoolSessionManager, open: (String) -> Unit,
        webDownloadHandler: (String) -> SchoolDownload, close: () -> Unit
    ) {
        when (route) {
            "school_web/assignments" -> BuptWebViewerPage("教学云作业",BuptWebSessionBridge.UCLOUD_ASSIGNMENTS_URL,schoolSsoCookies,open,session.assignmentCookieReceiver(),webDownloadHandler("教学云"),onRenewPortal=session::renewPortal,identity={ session.schoolIdentity.value }) { close() }
            "school_web/assignment_detail" -> BuptWebViewerPage("作业详情",BuptWebSessionBridge.assignmentWebUrl(webAssignmentId),schoolSsoCookies,open,session.assignmentCookieReceiver(),webDownloadHandler("教学云"),onRenewPortal=session::renewPortal,identity={ session.schoolIdentity.value }) { close() }
            "school_web/learning" -> BuptWebViewerPage("北邮教学云",BuptWebSessionBridge.UCLOUD_HOME_URL,schoolSsoCookies,open,session.assignmentCookieReceiver(),webDownloadHandler("教学云"),onRenewPortal=session::renewPortal,identity={ session.schoolIdentity.value }) { close() }
            "school_web/notices" -> BuptWebViewerPage("北邮校园通知",BuptWebSessionBridge.OFFICIAL_NOTICES_URL,schoolSsoCookies,open,onRenewPortal=session::renewPortal,onDownload=webDownloadHandler("校园通知")) { close() }
        }
    }
}
