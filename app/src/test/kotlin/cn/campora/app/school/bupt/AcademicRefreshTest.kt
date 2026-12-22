package cn.campora.app.school.bupt

import cn.campora.app.school.api.MobileAcademicState
import cn.campora.app.school.api.MobileQuery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AcademicRefreshTest {
    @Test fun coldStartSkipsRoomsAndUsesDisplayOrder() {
        assertEquals(listOf("学期列表", "课程表", "考试安排", "学期考试成绩"),
            MobileAcademicState().dueQueries().map { it.label })
        assertEquals(listOf("学期列表", "课程表", "考试安排", "学期考试成绩", "空闲教室"),
            MobileAcademicState().dueQueries(includeRooms = true).map { it.label })
    }

    @Test fun restoredTimersExpireAtTwoHoursAndRoomsOncePerCalendarDay() {
        val zone = java.time.ZoneId.of("Asia/Shanghai")
        val day = java.time.LocalDate.of(2027, 1, 15)
        val start = day.atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
        val nonRooms = listOf(MobileQuery.TERMS, MobileQuery.SCHEDULE, MobileQuery.EXAMS, MobileQuery.GRADES)
        val roomSnapshot = org.json.JSONObject()
            .put("date", day.toString())
            .put("periods", org.json.JSONArray().put("1"))
        val state = MobileAcademicState(
            account = "12345",
            refreshedAt = (nonRooms + MobileQuery.ROOMS).associateWith { start },
            rooms = mapOf("shahe" to roomSnapshot, "xitucheng" to roomSnapshot),
            pendingQueries = setOf(MobileQuery.EXAMS)
        )
        val restored = requireNotNull(MobileAcademicCache.restore(MobileAcademicCache.encode(state), "12345"))
        assertTrue(restored.pendingQueries.isEmpty())
        assertTrue(MobileQuery.ROOMS in restored.completedQueries)
        for (kind in nonRooms) {
            val due = start + 120 * 60_000L
            assertFalse(kind in restored.dueQueries(due - 1))
            assertTrue(kind in restored.dueQueries(due))
            assertTrue(kind in restored.dueQueries(start - 1))
        }
        assertFalse(MobileQuery.ROOMS in restored.dueQueries(start + 10 * 60 * 60_000L, includeRooms = true))
        val nextDay = day.plusDays(1).atStartOfDay(java.time.ZoneId.of("Asia/Shanghai")).toInstant().toEpochMilli()
        assertTrue(MobileQuery.ROOMS in restored.dueQueries(nextDay, includeRooms = true))
    }
}
