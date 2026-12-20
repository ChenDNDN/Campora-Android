package cn.campora.app.school.bupt

import cn.campora.app.school.api.*

import cn.campora.app.feature.home.*
import cn.campora.app.school.*
import cn.campora.app.reminder.*
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime

internal object BuptSchoolProvider : SchoolProvider {
    override val school = CampusSchool("bupt","北京邮电大学","https://ucloud.bupt.edu.cn/",
    listOf("shahe" to "沙河校区","xitucheng" to "西土城路校区"),"bei",5)
    val archiveV1 = SchoolArchive(
        school.id, school.campuses.map { it.first }.toSet(),
        "bupt-undergraduate", "bupt-mobile-classrooms",
        mapOf("assignments" to "bupt-ucloud", "grades" to "bupt-mobile-grades", "exams" to "bupt-mobile-exams")
    )
    override val supportsMobileAcademic=true
    override val capabilities=mapOf(
        "schedule" to ServiceKind.ACADEMIC,"grades" to ServiceKind.ACADEMIC,
        "exams" to ServiceKind.ACADEMIC,"rooms" to ServiceKind.ACADEMIC,
        "assignments" to ServiceKind.IDENTITY,"weather" to ServiceKind.OFFLINE_BACKUP,"posts" to ServiceKind.OFFLINE_BACKUP,
        "map" to ServiceKind.PUBLIC,"bus" to ServiceKind.PUBLIC,"notices" to ServiceKind.PUBLIC,
        "official_academic" to ServiceKind.PUBLIC,"official_cloud" to ServiceKind.PUBLIC,
        "library" to ServiceKind.PUBLIC,"dining" to ServiceKind.PUBLIC
    )
    override val academicPortals=mapOf(
        "schedule" to "https://jwgl.bupt.edu.cn/","grades" to "https://jwgl.bupt.edu.cn/",
        "exams" to "https://jwgl.bupt.edu.cn/","assignments" to "https://ucloud.bupt.edu.cn/",
        "rooms" to "https://jwglweixin.bupt.edu.cn/sjd/#/restClassroom"
    )
    override val emblem get() = cn.campora.app.R.drawable.school_emblem_bupt
    override val diagnostics get() = BuptDiagnostics
    override val auth = SchoolAuthMode.SINGLE_SIGN_ON
    override val defaultCampus = "shahe"
    override val campusKey = "campus"
    override val channelKey = "daily_channels"
    override val referenceAsset = "school/bupt/campus_reference.json"
    override val slots get() = MobileAcademicModels.slots
    override val pages get() = BuptPages
    override val webRoutes = mapOf(
        "school_web/ucloud" to "教学云作业",
        "school_web/ucloud_assignment" to "作业详情",
        "school_web/ucloud_home" to "北邮教学云",
        "school_web/notices" to "北邮校园通知"
    )
    override val externalLinks = mapOf(
        "official_academic" to academicPortals.getValue("schedule"),
        "official_cloud" to school.teachingCloudUrl,
        "library" to "https://lib.bupt.edu.cn/",
        "dining" to "https://hq.bupt.edu.cn/"
    )
    override val noticesUrl get() = BuptWebSessionBridge.OFFICIAL_NOTICES_URL
    override fun assignmentSnapshot(state: AssignmentState): JSONObject? =
        if (state.account != null && state.fetchedAt.isNotBlank())
            BuptUcloudClient.toAssignmentSnapshotJson(state.assignments, state.fetchedAt)
        else null
    override fun attachmentUrl(id: String) = BuptUcloudClient.resourceDownloadUrl(id)
    override fun matchesCallback(uri: android.net.Uri) = SchoolCas.matchesCallback(uri)

    override fun buses(reference:JSONObject,campus:String,day:LocalDate):List<ReminderEvent> {
        val rows=reference.optJSONObject("busSchedule")?.optJSONArray(campus) ?: return emptyList()
        val west=campus=="xitucheng"
        return listOf(day,day.plusDays(1)).flatMap { date ->
            busTrips(rows,date.dayOfWeek.value).map { (time,_) ->
                val start=date.atTime(LocalTime.parse(time)).atZone(reminderZone).toInstant().toEpochMilli()
                ReminderEvent(ReminderKind.BUS,if(west) "西土城路 → 沙河" else "沙河 → 西土城路",
                    if(west) "教三楼西侧" else "学生活动中心南侧",start,start)
            }
        }
    }
}
