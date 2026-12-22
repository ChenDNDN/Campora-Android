package cn.campora.app.school.api

import cn.campora.app.school.SchoolIdentity
import cn.campora.app.school.api.SchoolProviders
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

internal enum class MobileQuery(val label:String) {
    TERMS("学期列表"), SCHEDULE("课程表"), EXAMS("考试安排"), GRADES("学期考试成绩"), ROOMS("空闲教室")
}

internal enum class AcademicStartup { RESTORING, CONNECTED, DISCONNECTED, ERROR }

internal data class MobileAcademicState(
    val account:String?=null,val connected:Boolean=false,val busy:Boolean=false,val loginSucceeded:Boolean=false,val status:String="",
    val schedule:JSONObject?=null,val grades:JSONObject?=null,val exams:JSONObject?=null,
    val rooms:Map<String,JSONObject> = emptyMap(),val terms:List<String> = emptyList(),
    val savedPassword:Boolean=false,val autoRefresh:Boolean=true,
    val restoring: Boolean = false, val restoreFailed: Boolean = false,
    val pendingQueries: Set<MobileQuery> = emptySet(),
    val refreshedAt: Map<MobileQuery, Long> = emptyMap(),
    val activeQueries:Set<MobileQuery> = emptySet(),val completedQueries:Set<MobileQuery> = emptySet(),
    val failedQueries:Set<MobileQuery> = emptySet(),val gradeTerm:String="",val examTerm:String="",val currentGradeTerm:String="",
    val roomErrors:Map<String,String> = emptyMap(),
    val queryingCampuses:Set<String> = emptySet(),
    val examReports:Map<String,JSONObject> = emptyMap()
) {
    val startup: AcademicStartup get() = when {
        restoring -> AcademicStartup.RESTORING
        connected -> AcademicStartup.CONNECTED
        restoreFailed -> AcademicStartup.ERROR
        else -> AcademicStartup.DISCONNECTED
    }

    fun hasResult(route: String, campus: String): Boolean = when (route) {
        "schedule" -> schedule != null
        "grades" -> grades != null
        "exams" -> exams != null
        "rooms" -> rooms.containsKey(campus)
        else -> false
    }
}

internal interface AcademicProvider {
    val state: StateFlow<MobileAcademicState>
    fun bind(identity: SchoolIdentity?)
    fun connect(account: String, password: String, campus: String, savePassword: Boolean = false)
    fun savePassword(password: String)
    fun forgetPassword()
    fun setAutoRefresh(enabled: Boolean)
    fun foreground(active: Boolean)
    suspend fun disconnect(clearIdentity: Boolean = false)
    fun requestDisconnect()
    fun ensureCampus(campus: String)
    fun query(kind: MobileQuery, term: String, campus: String)
    fun refresh(campus: String)
}

internal fun scopedAcademicData(mobile:MobileAcademicState,schoolId:String,identity:SchoolIdentity?,campus:String):JSONObject {
    if(!SchoolProviders.resolve(schoolId).supportsMobileAcademic || identity?.schoolId!=schoolId || mobile.account!=identity.studentId) return JSONObject()
    return JSONObject().apply {
        mobile.schedule?.let { put("academicSchedule",it) }
        mobile.grades?.let { put("gradeSnapshot",it) }
        mobile.exams?.let { put("examSnapshot",it) }
        mobile.rooms[campus]?.let { room -> put("classroomSnapshots",JSONArray(listOf(room))) }
    }
}
