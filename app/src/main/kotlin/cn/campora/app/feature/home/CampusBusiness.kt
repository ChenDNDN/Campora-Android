package cn.campora.app.feature.home

import cn.campora.app.school.api.*

import cn.campora.app.school.registry.SchoolRegistry

import org.json.JSONArray
import org.json.JSONObject
import cn.campora.app.navigation.*
import cn.campora.app.school.*

/** Capability is about implemented business behavior, not the user's current permissions. */
internal enum class ServiceKind { PUBLIC, IDENTITY, ACADEMIC, OFFLINE_BACKUP }
internal enum class CampusStage { NO_SCHOOL, SCHOOL_SELECTED, IDENTITY_RECORDED, ACADEMIC_CONNECTED }
internal enum class AccessGate { OPEN, LOADING, SELECT_SCHOOL, VERIFY_IDENTITY, CONNECT_ACADEMIC, SELECT_CAMPUS, OFFLINE_BACKUP_ONLY, UNSUPPORTED }

internal interface SchoolProvider {
    val school: CampusSchool
    val auth: SchoolAuthMode get() = SchoolAuthMode.UNAVAILABLE
    val capabilities: Map<String, ServiceKind> get() = emptyMap()
    val academicPortals: Map<String, String> get() = emptyMap()
    val externalLinks: Map<String, String> get() = emptyMap()
    val pages: cn.campora.app.school.api.SchoolPages? get() = null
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
    fun buses(reference: JSONObject, campus: String, day: java.time.LocalDate):
        List<cn.campora.app.reminder.ReminderEvent> = emptyList()
}

internal object SchoolProviders {
    private val guest = object : SchoolProvider {
        override val school get() = CampusSchools.none
    }
    fun resolve(id: String): SchoolProvider = SchoolRegistry.byId[id] ?: guest
}

/** One context for all pages. QQ login is independent of campus identity and grants no academic access.
 * A stored school identity is not proof of a currently valid online SSO session. */
internal data class CampusBusinessContext(
    val provider:SchoolProvider,
    val campus:String,
    val identity:SchoolIdentity?,
    val qqSignedIn:Boolean,
    val schoolSessionLabel:String,
    val mobile:MobileAcademicState,
    val ucloud:AssignmentState=AssignmentState(),
    val ready:Boolean=true
) {
    val school get()=provider.school
    val stage:CampusStage get()=when {
        school.id=="none" -> CampusStage.NO_SCHOOL
        identity==null -> CampusStage.SCHOOL_SELECTED
        mobile.connected -> CampusStage.ACADEMIC_CONNECTED
        else -> CampusStage.IDENTITY_RECORDED
    }
    val scopeKey:Pair<String,String?> get()=school.id to identity?.studentId
    companion object {
        fun resolve(school:CampusSchool,campus:String,identity:SchoolIdentity?,qqSignedIn:Boolean,
            schoolSessionLabel:String,mobile:MobileAcademicState,ucloud:AssignmentState=AssignmentState()):CampusBusinessContext {
            val provider=SchoolProviders.resolve(school.id)
            val verified=identity?.takeIf { it.schoolId==provider.school.id && provider.school.id!="none" }
            val scoped=if(provider.supportsMobileAcademic && verified!=null && mobile.account==verified.studentId) mobile else MobileAcademicState()
            val scopedUcloud=if("assignments" in provider.capabilities && verified!=null && ucloud.account==verified.studentId) ucloud else AssignmentState()
            return CampusBusinessContext(provider,CampusSchools.selectedCampus(provider.school,campus),verified,qqSignedIn,
                if(verified==null) "未认证" else schoolSessionLabel,scoped,scopedUcloud)
        }
    }
}

/** Imported Campora backups are explicitly viewed offline and never merged into live results. */
internal object CampusBusinessPolicy {
    private val archiveKeys=setOf("academicSchedule","academicDeletions","gradeSnapshot","examSnapshot",
        "assignmentSnapshot","classroomSnapshots","weatherSnapshots","posts")
    fun hasArchive(backup:JSONObject)=archiveKeys.any { key ->
        when(val value=backup.opt(key)) {
            is JSONObject -> value.length()>0
            is JSONArray -> value.length()>0
            else -> false
        }
    }
    private fun baseRoute(route:String)=when {
        route.startsWith("course/") || route=="schedule/detail" -> "schedule"
        route=="services/detail" -> "services"
        else -> route
    }
    fun visibleGroups(context:CampusBusinessContext,archive:Boolean):List<BusinessGroup> =
        if(!context.ready) emptyList() else BusinessNavigation.groups.mapNotNull { group ->
            val entries=group.entries.filter { entry ->
                val kind=context.provider.capabilities[entry.route]
                kind!=null && (kind!=ServiceKind.OFFLINE_BACKUP || archive)
            }
            if(entries.isEmpty()) null else group.copy(entries=entries)
        }
    fun gate(context:CampusBusinessContext,route:String,archive:Boolean):AccessGate {
        val key=baseRoute(route)
        if(key in setOf("home","services","my")) return AccessGate.OPEN
        if(!context.ready) return AccessGate.LOADING
        if(context.stage==CampusStage.NO_SCHOOL) return AccessGate.SELECT_SCHOOL
        if(key.startsWith("school_web/")) return if(key in context.provider.webRoutes) AccessGate.OPEN else AccessGate.UNSUPPORTED
        val group=BusinessNavigation.groups.firstOrNull { it.route==key }
        if(group!=null) return if(visibleGroups(context,archive).any { it.route==key }) AccessGate.OPEN else AccessGate.UNSUPPORTED
        if(key in setOf("rooms","map","bus","weather") && context.provider.capabilities.containsKey(key) && context.campus.isBlank())
            return AccessGate.SELECT_CAMPUS
        return when(context.provider.capabilities[key]) {
            ServiceKind.PUBLIC -> AccessGate.OPEN
            ServiceKind.IDENTITY -> when {
                archive -> AccessGate.OPEN
                context.identity==null -> AccessGate.VERIFY_IDENTITY
                else -> AccessGate.OPEN
            }
            ServiceKind.OFFLINE_BACKUP -> if(archive) AccessGate.OPEN else AccessGate.OFFLINE_BACKUP_ONLY
            ServiceKind.ACADEMIC -> when {
                archive -> AccessGate.OPEN
                context.identity==null -> AccessGate.VERIFY_IDENTITY
                !context.mobile.connected -> AccessGate.CONNECT_ACADEMIC
                else -> AccessGate.OPEN
            }
            null -> AccessGate.UNSUPPORTED
        }
    }
    /** An explicit archive grant never overrides the selected school. */
    fun data(context:CampusBusinessContext,backup:JSONObject,archive:Boolean):JSONObject {
        if(!context.ready || !context.provider.supportsMobileAcademic) return JSONObject()
        if(archive) return JSONObject().apply {
            archiveKeys.forEach { key ->
                when(val value=backup.opt(key)) {
                    is JSONObject -> put(key,JSONObject(value.toString()).apply { remove("mobileLive") })
                    is JSONArray -> put(key,JSONArray(value.toString()).apply {
                        for(i in 0 until length()) optJSONObject(i)?.remove("mobileLive")
                    })
                }
            }
        }
        val out=scopedAcademicData(context.mobile,context.school.id,context.identity,context.campus)
        if("assignments" in context.provider.capabilities && context.identity!=null && context.ucloud.account==context.identity.studentId) {
            context.provider.assignmentSnapshot(context.ucloud)?.let { out.put("assignmentSnapshot",it) }
        }
        return out
    }
    fun reference(context:CampusBusinessContext,reference:JSONObject):JSONObject =
        if(context.ready && context.provider.referenceAsset != null) reference else JSONObject()
    fun visibleMobile(context:CampusBusinessContext,archive:Boolean)=
        if(archive) MobileAcademicState() else context.mobile
    fun recoveryRoute(gate:AccessGate):String?=when(gate) {
        AccessGate.SELECT_SCHOOL -> "my/school"
        AccessGate.VERIFY_IDENTITY -> "my/auth"
        AccessGate.CONNECT_ACADEMIC -> "my/academic"
        AccessGate.SELECT_CAMPUS -> "my/school"
        AccessGate.OFFLINE_BACKUP_ONLY -> "archive"
        else -> null
    }
}

/** UI-agnostic navigation decisions, shared by buttons, restored routes and tests.
 * Reselecting a tab is a deliberate root reset; ordinary go() always pushes a new destination. */
internal object CampusNavigationPolicy {
    val tabRoots=listOf("home","schedule","services","my")
    // Links from content are independent full-screen pages, not bottom-tab selections.
    fun detailRoute(target:String)=when(target) {
        "schedule" -> "schedule/detail"
        "services" -> "services/detail"
        else -> target
    }
    fun showsMainChrome(activeTab:String,route:String)=activeTab==route && route in tabRoots
    fun shouldPush(current:String,target:String)=current!=target && BusinessNavigation.isInternal(target)
    fun backTab(current:String)=if(current=="home") null else "home"
    fun requiresReset(previous:Pair<String,String?>,next:Pair<String,String?>,previousArchive:Boolean,nextArchive:Boolean):Boolean =
        previous.first!=next.first || previousArchive!=nextArchive ||
            (previous.second!=null && previous.second!=next.second)
}
