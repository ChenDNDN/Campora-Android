package cn.campora.app.school.api

import androidx.compose.runtime.Composable
import cn.campora.app.school.PersistedSsoCookie
import cn.campora.app.school.SchoolSessionManager
import org.json.JSONObject

internal typealias SchoolDownload = (String, String, String, String, Long, String, String) -> Unit

internal interface SchoolPages {
    val assignmentUrl: ((String) -> String)? get() = null
    @Composable fun BusPage(reference: JSONObject, campus: String, open: (String) -> Unit)
    @Composable fun MapPage(reference: JSONObject, campus: String)
    @Composable fun WebPage(
        route: String, schoolSsoCookies: List<PersistedSsoCookie>,
        session: SchoolSessionManager, open: (String) -> Unit,
        webDownloadHandler: (String) -> SchoolDownload, close: () -> Unit
    )
}
