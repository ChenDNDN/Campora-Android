package cn.campora.app.school.bupt

import cn.campora.app.school.api.MobileAcademicState
import cn.campora.app.school.api.MobileQuery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AcademicRefreshTest {
    @Test fun coldStartUsesDisplayOrder() {
        assertEquals(listOf("学期列表", "课程表", "考试安排", "学期考试成绩", "空闲教室"),
            MobileAcademicState().dueQueries().map { it.label })
    }

    @Test fun restoredTimersExpireIndependently() {
        val start = 1_800_000_000_000L
        val intervals = mapOf(MobileQuery.TERMS to 1440, MobileQuery.SCHEDULE to 360,
            MobileQuery.EXAMS to 120, MobileQuery.GRADES to 10)
        val state = MobileAcademicState(account = "12345", refreshedAt = intervals.mapValues { start },
            pendingQueries = setOf(MobileQuery.EXAMS))
        val restored = requireNotNull(MobileAcademicCache.restore(MobileAcademicCache.encode(state), "12345"))
        assertTrue(restored.pendingQueries.isEmpty())
        for ((kind, minutes) in intervals) {
            val due = start + minutes * 60_000L
            assertFalse(kind in restored.dueQueries(due - 1))
            assertTrue(kind in restored.dueQueries(due))
            assertTrue(kind in restored.dueQueries(start - 1))
        }
    }
}
