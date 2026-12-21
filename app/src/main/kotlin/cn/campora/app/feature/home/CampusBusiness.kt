package cn.campora.app.feature.home

import cn.campora.app.school.api.*

import org.json.JSONObject
import cn.campora.app.navigation.*
import cn.campora.app.school.*

internal enum class CampusStage { NO_SCHOOL, SCHOOL_SELECTED, IDENTITY_RECORDED, ACADEMIC_CONNECTED }
internal enum class AccessGate { OPEN, LOADING, SELECT_SCHOOL, VERIFY_IDENTITY, CONNECT_ACADEMIC, SELECT_CAMPUS, UNSUPPORTED }

/** One context for all pages. QQ login is independent of campus identity and grants no academic access.
 * A stored school identity is not proof of a currently valid online SSO session. */
internal data class CampusBusinessContext(
    val provider:SchoolProvider,
    val campus:String,
    val identity:SchoolIdentity?,
    val qqSignedIn:Boolean,
    val schoolSessionLabel:String,
    val mobile:MobileAcademicState,
    val assignmentState:AssignmentState=AssignmentState(),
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
            schoolSessionLabel:String,mobile:MobileAcademicState,assignmentState:AssignmentState=AssignmentState()):CampusBusinessContext {
            val provider=SchoolProviders.resolve(school.id)
            val verified=identity?.takeIf { it.schoolId==provider.school.id && provider.school.id!="none" }
            val scoped=if(provider.supportsMobileAcademic && verified!=null && mobile.account==verified.studentId) mobile else MobileAcademicState()
            val scopedAssignments=if("assignments" in provider.capabilities && verified!=null && assignmentState.account==verified.studentId) assignmentState else AssignmentState()
            return CampusBusinessContext(provider,CampusSchools.selectedCampus(provider.school,campus),verified,qqSignedIn,
                if(verified==null) "未认证" else schoolSessionLabel,scoped,scopedAssignments)
        }
    }
}

internal object CampusBusinessPolicy {
    private fun baseRoute(route:String)=when {
        route.startsWith("course/") || route=="schedule/detail" -> "schedule"
        route=="services/detail" -> "services"
        else -> route
    }
    fun visibleGroups(context:CampusBusinessContext):List<BusinessGroup> =
        if(!context.ready) emptyList() else BusinessNavigation.groups.mapNotNull { group ->
            val entries=group.entries.filter { entry ->
                val kind=context.provider.capabilities[entry.route]
                kind != null
            }
            if(entries.isEmpty()) null else group.copy(entries=entries)
        }
    fun gate(context:CampusBusinessContext,route:String):AccessGate {
        val key=baseRoute(route)
        if(key in setOf("home","services","my")) return AccessGate.OPEN
        if(!context.ready) return AccessGate.LOADING
        if(context.stage==CampusStage.NO_SCHOOL) return AccessGate.SELECT_SCHOOL
        if(key.startsWith("school_web/")) return if(key in context.provider.webRoutes) AccessGate.OPEN else AccessGate.UNSUPPORTED
        val group=BusinessNavigation.groups.firstOrNull { it.route==key }
        if(group!=null) return if(visibleGroups(context).any { it.route==key }) AccessGate.OPEN else AccessGate.UNSUPPORTED
        if(key in setOf("rooms","map","bus") && context.provider.capabilities.containsKey(key) && context.campus.isBlank())
            return AccessGate.SELECT_CAMPUS
        return when(context.provider.capabilities[key]) {
            ServiceKind.PUBLIC -> AccessGate.OPEN
            ServiceKind.IDENTITY -> when {
                context.identity==null -> AccessGate.VERIFY_IDENTITY
                else -> AccessGate.OPEN
            }
            ServiceKind.ACADEMIC -> when {
                context.identity==null -> AccessGate.VERIFY_IDENTITY
                key == "rooms" && context.mobile.savedPassword && context.mobile.account == context.identity.studentId -> AccessGate.OPEN
                !context.mobile.connected && !context.mobile.hasResult(key, context.campus) -> AccessGate.CONNECT_ACADEMIC
                else -> AccessGate.OPEN
            }
            null -> AccessGate.UNSUPPORTED
        }
    }
    fun data(context:CampusBusinessContext):JSONObject {
        if (!context.ready) return JSONObject()
        val out=scopedAcademicData(context.mobile,context.school.id,context.identity,context.campus)
        if("assignments" in context.provider.capabilities && context.identity!=null && context.assignmentState.account==context.identity.studentId) {
            context.provider.assignmentSnapshot(context.assignmentState)?.let { out.put("assignmentSnapshot",it) }
        }
        return out
    }
    fun reference(context:CampusBusinessContext,reference:JSONObject):JSONObject =
        if(context.ready && context.provider.referenceAsset != null) reference else JSONObject()
    fun recoveryRoute(gate:AccessGate):String?=when(gate) {
        AccessGate.SELECT_SCHOOL -> "my/school"
        AccessGate.VERIFY_IDENTITY -> "my/auth"
        AccessGate.CONNECT_ACADEMIC -> "my/academic"
        AccessGate.SELECT_CAMPUS -> "my/school"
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
    fun requiresReset(previous:Pair<String,String?>,next:Pair<String,String?>):Boolean =
        previous.first!=next.first ||
            (previous.second!=null && previous.second!=next.second)
}
