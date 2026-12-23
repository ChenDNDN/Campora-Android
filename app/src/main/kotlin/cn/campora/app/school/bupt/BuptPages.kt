package cn.campora.app.school.bupt

import androidx.compose.runtime.Composable
import cn.campora.app.school.PersistedSsoCookie
import cn.campora.app.school.SchoolSessionManager
import cn.campora.app.school.api.SchoolDownload
import cn.campora.app.school.api.SchoolPages
import org.json.JSONObject

internal object BuptPages : SchoolPages {
    override val assignmentUrl: (String) -> String = BuptWebSessionBridge::assignmentWebUrl
    @Composable override fun BusPage(reference: JSONObject, campus: String, open: (String) -> Unit) =
        Bus(reference, campus, open)

    @Composable override fun MapPage(reference: JSONObject, campus: String) = CampusMap(reference, campus)

    @Composable override fun WebPage(
        route: String, schoolSsoCookies: List<PersistedSsoCookie>,
        session: SchoolSessionManager, open: (String) -> Unit,
        webDownloadHandler: (String) -> SchoolDownload, close: () -> Unit
    ) {
        when {
            route == "school_web/notices" -> BuptWebViewerPage(
                title = "北邮校园通知",
                initialUrl = BuptWebSessionBridge.OFFICIAL_NOTICES_URL,
                ssoCookies = schoolSsoCookies,
                onOpenExternal = open,
                onDownload = webDownloadHandler("校园通知"),
                onRenewPortal = session::renewPortal,
                onClose = close
            )
            route == "school_web/ucloud" || route.startsWith("school_web/ucloud/") -> {
                val assignmentId = route.removePrefix("school_web/ucloud").removePrefix("/")
                    .let { android.net.Uri.decode(it) }
                BuptWebViewerPage(
                    title = if (assignmentId.isBlank()) "教学云" else "教学云作业",
                    initialUrl = if (assignmentId.isBlank()) BuptWebSessionBridge.UCLOUD_HOME_URL else BuptWebSessionBridge.assignmentWebUrl(assignmentId),
                    ssoCookies = schoolSsoCookies,
                    onOpenExternal = open,
                    onDownload = webDownloadHandler("教学云"),
                    onRenewPortal = {
                        session.renewTeachingCloudForWeb()
                    },
                    allowUcloudInApp = true,
                    onClose = close
                )
            }
        }
    }
}
