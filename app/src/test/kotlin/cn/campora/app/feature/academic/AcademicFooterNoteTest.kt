package cn.campora.app.feature.academic

import cn.campora.app.design.CampusClock
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZonedDateTime

class AcademicFooterNoteTest {
    private val now = ZonedDateTime.of(2026, 12, 25, 13, 30, 0, 0, CampusClock.zone)

    @Test
    fun formatAcademicSyncTimeHandlesTodayYesterdayOlderBlankAndInvalid() {
        assertEquals("尚未同步", formatAcademicSyncTime("", now))
        assertEquals("今天 09:05", formatAcademicSyncTime("2026-12-25T09:05:42+08:00", now))
        assertEquals("昨天 22:18", formatAcademicSyncTime("2026-12-24 22:18:10", now))
        assertEquals("12月20日 08:00", formatAcademicSyncTime("2026-12-20T08:00", now))
        assertEquals("刚刚", formatAcademicSyncTime("刚刚", now))
    }

    @Test
    fun buildAcademicFooterTextFormatsTwoStandardLines() {
        assertEquals(
            "学校移动教务 · 2026-2027-1 · 更新于 今天 09:05\n课程信息仅供参考，请以学校官方教务系统为准。",
            buildAcademicFooterText(
                source = "学校移动教务",
                detail = "2026-2027-1",
                fetchedAt = "2026-12-25T09:05:12+08:00",
                disclaimer = "课程信息仅供参考，请以学校官方教务系统为准。",
                now = now
            )
        )
        assertEquals(
            "最近一次刷新失败 · 本地缓存 · 尚未同步\n考试时间与考场安排仅供参考，请以学校官方教务系统为准。",
            buildAcademicFooterText(
                source = "本地缓存",
                detail = "",
                fetchedAt = "",
                statusPrefix = "最近一次刷新失败 · ",
                disclaimer = "考试时间与考场安排仅供参考，请以学校官方教务系统为准。",
                now = now
            )
        )
    }
}
