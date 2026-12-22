package cn.campora.app.feature.academic

import java.time.LocalDate
import java.time.LocalDateTime
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AcademicLogicTest {
    private val start = LocalDate.of(2026, 9, 7)

    @Test fun weekBoundaries() {
        assertEquals(1, AcademicLogic.week(start, start, 20))
        assertEquals(1, AcademicLogic.week(start, start.plusDays(6), 20))
        assertEquals(2, AcademicLogic.week(start, start.plusDays(7), 20))
        assertNull(AcademicLogic.week(start, start.minusDays(1), 20))
        assertEquals(20, AcademicLogic.week(start, start.plusDays(139), 20))
        assertNull(AcademicLogic.week(start, start.plusDays(140), 20))
    }

    @Test fun invalidTermStartRejected() {
        assertTrue(runCatching { AcademicLogic.week(start.plusDays(1), start, 20) }.isFailure)
    }

    @Test fun courseDate() {
        assertEquals(start.plusDays(20), AcademicLogic.courseDate(start, 3, 7))
    }

    @Test fun slots() {
        assertTrue(AcademicLogic.validSlots(1, 2, "08:00", "09:35"))
        assertFalse(AcademicLogic.validSlots(3, 2, "08:00", "09:35"))
        assertFalse(AcademicLogic.validSlots(1, 2, "24:00", "25:35"))
        assertFalse(AcademicLogic.validSlots(1, 2, "10:00", "09:35"))
    }

    @Test fun assignmentFilters() {
        assertTrue(AcademicLogic.assignmentMatches("99", "pending"))
        assertTrue(AcademicLogic.assignmentMatches("2", "pending"))
        assertTrue(AcademicLogic.assignmentMatches("0", "done"))
        assertTrue(AcademicLogic.assignmentMatches("1", "done"))
        assertFalse(AcademicLogic.assignmentMatches("unknown", "done"))
        assertTrue(AcademicLogic.assignmentMatches("unknown", "all"))
    }

    @Test fun assignmentSortingUsesCalendarDayDistance() {
        val now = LocalDateTime.of(2026, 12, 22, 23, 0)
        val rows = listOf(
            JSONObject().put("title", "tomorrow-morning").put("status", "99").put("due", "2026-12-23 08:00"),
            JSONObject().put("title", "today-morning").put("status", "99").put("due", "2026-12-22 08:00"),
            JSONObject().put("title", "done-today").put("status", "0").put("due", "2026-12-22 09:00"),
            JSONObject().put("title", "two-days-later").put("status", "99").put("due", "2026-12-24 10:00")
        )
        assertEquals(
            listOf("today-morning", "tomorrow-morning", "two-days-later", "done-today"),
            AcademicAssignmentsLogic.filterRows(rows, "all", "", now).map { it.getString("title") }
        )
    }
}
