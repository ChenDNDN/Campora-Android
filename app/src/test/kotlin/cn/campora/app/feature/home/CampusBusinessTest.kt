package cn.campora.app.feature.home

import cn.campora.app.school.api.*

import org.json.JSONObject
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import cn.campora.app.data.*
import cn.campora.app.school.*

class CampusBusinessTest {
    private val identity=SchoolIdentity("123456","测试用户",1L,"bupt")
    private val live=MobileAcademicState(account="123456",connected=true,
        schedule=JSONObject().put("mobileLive",true).put("marker","live"),
        rooms=mapOf("shahe" to JSONObject().put("marker","shahe"),"xitucheng" to JSONObject().put("marker","xitucheng")))
    private fun context(school:CampusSchool=CampusSchools.resolve("bupt"),who:SchoolIdentity?=identity,
        mobile:MobileAcademicState=live,qq:Boolean=false,campus:String="shahe")=
        CampusBusinessContext.resolve(school,campus,who,qq,"身份已记录",mobile)
    @Test fun roomsCanReconnectOnlyForMatchingSavedAccount() {
        val saved = MobileAcademicState(account=identity.studentId, savedPassword=true)
        assertEquals(AccessGate.OPEN, CampusBusinessPolicy.gate(context(mobile=saved),"rooms"))
        assertEquals(AccessGate.CONNECT_ACADEMIC, CampusBusinessPolicy.gate(context(mobile=saved.copy(account="other")),"rooms"))
        assertEquals(AccessGate.VERIFY_IDENTITY, CampusBusinessPolicy.gate(context(who=null,mobile=saved),"rooms"))
    }
    @Test fun schoolAndIdentityScopeRejectOtherAccountAndGuest() {
        val guest=context(CampusSchools.none)
        assertEquals(CampusStage.NO_SCHOOL,guest.stage)
        assertEquals(AccessGate.SELECT_SCHOOL,CampusBusinessPolicy.gate(guest,"schedule"))
        assertEquals(AccessGate.SELECT_SCHOOL,CampusBusinessPolicy.gate(guest,"schedule/detail"))
        assertEquals(AccessGate.OPEN,CampusBusinessPolicy.gate(guest,"services/detail"))
        assertEquals(AccessGate.SELECT_SCHOOL,CampusBusinessPolicy.gate(guest,"official_academic"))
        assertTrue(CampusBusinessPolicy.visibleGroups(guest).isEmpty())
        assertNull(guest.identity)
        val loading=context().copy(ready=false)
        assertEquals(AccessGate.LOADING,CampusBusinessPolicy.gate(loading,"schedule"))
        assertTrue(CampusBusinessPolicy.visibleGroups(loading).isEmpty())
        assertEquals(0,CampusBusinessPolicy.data(loading).length())
        val tust=context(CampusSchools.resolve("tust"),identity.copy(schoolId="tust"),live,campus="tust_binhai")
        assertEquals(CampusStage.IDENTITY_RECORDED,tust.stage)
        assertEquals(AccessGate.UNSUPPORTED,CampusBusinessPolicy.gate(tust,"map"))
        assertEquals(AccessGate.UNSUPPORTED,CampusBusinessPolicy.gate(tust,"schedule"))
        assertEquals(AccessGate.UNSUPPORTED,CampusBusinessPolicy.gate(tust,"schedule/detail"))
        assertFalse(tust.mobile.connected)
        val wrong=context(who=identity.copy(studentId="other"))
        assertEquals(CampusStage.IDENTITY_RECORDED,wrong.stage)
        assertEquals(AccessGate.CONNECT_ACADEMIC,CampusBusinessPolicy.gate(wrong,"grades"))
    }
    @Test fun qqDoesNotGrantSchoolPermissionAndPublicServicesRemainAvailable() {
        val guest=context(who=null,qq=true)
        assertTrue(guest.qqSignedIn)
        assertEquals(CampusStage.SCHOOL_SELECTED,guest.stage)
        assertEquals(AccessGate.VERIFY_IDENTITY,CampusBusinessPolicy.gate(guest,"schedule"))
        assertEquals(AccessGate.VERIFY_IDENTITY,CampusBusinessPolicy.gate(guest,"schedule/detail"))
        assertEquals(AccessGate.OPEN,CampusBusinessPolicy.gate(context(),"schedule/detail"))
        assertEquals(AccessGate.OPEN,CampusBusinessPolicy.gate(guest,"map"))
        assertEquals(AccessGate.OPEN,CampusBusinessPolicy.gate(guest,"official_cloud"))
        assertEquals(AccessGate.VERIFY_IDENTITY,CampusBusinessPolicy.gate(guest,"assignments"))
        assertEquals(AccessGate.OPEN,CampusBusinessPolicy.gate(context(),"assignments"))
        assertEquals(AccessGate.OPEN,CampusBusinessPolicy.gate(context(),"school_web/assignments"))
        assertEquals(AccessGate.UNSUPPORTED,CampusBusinessPolicy.gate(context(CampusSchools.resolve("tust"),identity.copy(schoolId="tust"),live,campus="tust_binhai"),"school_web/assignments"))
        assertEquals(AccessGate.SELECT_CAMPUS,CampusBusinessPolicy.gate(context(campus=""),"rooms"))
    }
    @Test fun coldStartRevealsReferenceOnlyWhenReadyAndCacheIsRouteSpecific() {
        val reference = JSONObject().put("places", JSONArray())
        val cached = context(mobile = live.copy(connected = false))
        assertEquals(0, CampusBusinessPolicy.reference(cached.copy(ready = false), reference).length())
        assertTrue(CampusBusinessPolicy.reference(cached, reference).has("places"))
        assertEquals(AccessGate.OPEN, CampusBusinessPolicy.gate(cached, "schedule"))
        assertEquals(AccessGate.OPEN, CampusBusinessPolicy.gate(cached, "rooms"))
        assertEquals(AccessGate.CONNECT_ACADEMIC, CampusBusinessPolicy.gate(cached, "grades"))
        assertEquals(AccessGate.CONNECT_ACADEMIC, CampusBusinessPolicy.gate(cached.copy(campus = "missing"), "rooms"))
    }

    @Test fun dataIsScopedToTheSelectedIdentityAndSchool() {
        assertEquals(0, CampusBusinessPolicy.data(context(CampusSchools.none)).length())
        assertEquals(0, CampusBusinessPolicy.data(context(CampusSchools.resolve("tust"))).length())
        assertEquals(0, CampusBusinessPolicy.data(context(who=identity.copy(studentId="other"))).length())
        val online=CampusBusinessPolicy.data(context())
        assertEquals("live",online.getJSONObject("academicSchedule").text("marker"))
        assertFalse(online.has("assignmentSnapshot"))
        assertEquals("shahe",online.getJSONArray("classroomSnapshots").getJSONObject(0).text("marker"))
        assertEquals(0,CampusBusinessPolicy.reference(context(CampusSchools.resolve("tust")),JSONObject().put("places",JSONArray())).length())
    }
    @Test fun onlyActualSchoolCapabilitiesAreListed() {
        val normal=CampusBusinessPolicy.visibleGroups(context()).flatMap { it.entries }.map { it.route }
        assertTrue("schedule" in normal && "map" in normal && "assignments" in normal)
        assertFalse("posts" in normal || "weather" in normal)
        assertTrue(CampusBusinessPolicy.visibleGroups(context(CampusSchools.resolve("tust"))).isEmpty())
        val syncedAssignments=AssignmentState(
            account="123456",
            configured=true,
            courses=listOf(LearningCourse("10","数据结构","张老师")),
            assignments=listOf(LearningAssignment("99","10","数据结构","第一次实验","2026-12-20 23:59","99")),
            fetchedAt="2026-12-15T20:00:00+08:00"
        )
        val withAssignments=CampusBusinessContext.resolve(CampusSchools.resolve("bupt"),"shahe",identity,false,"教学云会话已获取",live,syncedAssignments)
        val projected=CampusBusinessPolicy.data(withAssignments)
        assertTrue(projected.has("assignmentSnapshot"))
        assertEquals(1,projected.getJSONObject("assignmentSnapshot").getJSONArray("items").length())
    }
    @Test fun navigationContextResetsOnlyWhenNeeded() {
        assertFalse(CampusNavigationPolicy.requiresReset("bupt" to null,"bupt" to "a"))
        assertTrue(CampusNavigationPolicy.requiresReset("bupt" to "a","bupt" to null))
        assertTrue(CampusNavigationPolicy.requiresReset("bupt" to "a","bupt" to "b"))
        assertTrue(CampusNavigationPolicy.requiresReset("bupt" to "a","none" to null))
        assertTrue(CampusNavigationPolicy.shouldPush("exams","grades"))
        assertFalse(CampusNavigationPolicy.shouldPush("grades","grades"))
        assertFalse(CampusNavigationPolicy.shouldPush("home","tasks"))
        assertEquals("home",CampusNavigationPolicy.backTab("my"))
    }
}
