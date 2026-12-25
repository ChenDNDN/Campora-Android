package cn.campora.app.school.api

import cn.campora.app.feature.home.dailyDestinations
import cn.campora.app.school.CampusSchool
import cn.campora.app.school.CampusSchools
import cn.campora.app.school.SchoolAuthMode
import cn.campora.app.school.registry.SchoolRegistry
import org.json.JSONObject

/** Capability is about implemented business behavior, not the user's current permissions. */
internal enum class ServiceKind { PUBLIC, IDENTITY, ACADEMIC }

internal interface SchoolProvider {
    val school: CampusSchool
    val emblem: Int get() = 0
    val emblemTint: Long? get() = null
    val diagnostics: cn.campora.app.school.SchoolDiagnostics? get() = null
    val auth: SchoolAuthMode get() = SchoolAuthMode.UNAVAILABLE
    val capabilities: Map<String, ServiceKind> get() = emptyMap()
    val academicPortals: Map<String, String> get() = emptyMap()
    val externalLinks: Map<String, String> get() = emptyMap()
    val pages: SchoolPages? get() = null
    val webRoutes: Map<String, String> get() = emptyMap()
    val supportsMobileAcademic: Boolean get() = false
    val campusKey: String get() = "campus_" + school.id
    val channelKey: String get() = "daily_channels_" + school.id
    val defaultCampus: String get() = ""
    val referenceAsset: String? get() = null
    val slots: List<Pair<String, String>> get() = emptyList()
    val noticesUrl: String get() = ""
    val channels get() = dailyDestinations.filter { it.route in capabilities }
    fun assignmentSnapshot(state: AssignmentState): JSONObject? = null
    fun matchesCallback(uri: android.net.Uri): Boolean = false
    fun attachmentUrl(id: String): String = ""
    fun newsSources(): List<cn.campora.app.news.CampusNewsSourceDescriptor> = emptyList()
    fun newsAdapters(http: okhttp3.OkHttpClient): List<cn.campora.app.news.CampusNewsSourceAdapter> = emptyList()
    fun buses(reference: JSONObject, campus: String, day: java.time.LocalDate):
        List<cn.campora.app.reminder.ReminderEvent> = emptyList()
}

internal object SchoolProviders {
    private val guest = object : SchoolProvider {
        override val school get() = CampusSchools.none
    }
    fun resolve(id: String): SchoolProvider = SchoolRegistry.byId[id] ?: guest
}
