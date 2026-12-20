package cn.campora.app.widget

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CourseWidgetLogicTest {
    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")
    private val monday = LocalDate.of(2026, 12, 21)

    private fun ms(day: LocalDate, hour: Int, minute: Int): Long =
        day.atTime(LocalTime.of(hour, minute)).atZone(zone).toInstant().toEpochMilli()

    private fun lesson(id: String, name: String, room: String, day: LocalDate, sh: Int, sm: Int, eh: Int, em: Int) =
        CourseWidgetLesson(id, name, room, ms(day, sh, sm), ms(day, eh, em))

    @Test fun unconnectedStateRoutesToAcademicConnection() {
        val state = CourseWidgetLogic.evaluate(
            CourseWidgetSnapshot(connected = false),
            CourseWidgetConfig(),
            ms(monday, 9, 0),
            zone
        )
        assertEquals(CourseWidgetPhase.UNCONNECTED, state.phase)
        assertEquals("点击连接教务", state.title)
        assertEquals("my/academic", state.deepLinkRoute)
        assertNull(state.nextTransitionMs)
    }

    @Test fun ongoingLessonShowsProgressAndCountdown() {
        val l = lesson("c1", "线性代数", "S203", monday, 10, 0, 12, 0)
        val state = CourseWidgetLogic.evaluate(
            CourseWidgetSnapshot(connected = true, lessons = listOf(l)),
            CourseWidgetConfig(),
            ms(monday, 11, 0),
            zone
        )
        assertEquals(CourseWidgetPhase.IN_CLASS, state.phase)
        assertEquals("正在上课", state.badgeLabel)
        assertTrue(state.showProgress)
        assertEquals(50, state.progressPercent)
        assertEquals(l.endMs, state.chronometerTargetMs)
        assertEquals("距下课", state.countdownPrefix)
        assertEquals("course/c1", state.deepLinkRoute)
        assertNotNull(state.nextTransitionMs)
    }

    @Test fun breakWithDifferentRoomHighlightsRoomChange() {
        val prev = lesson("c1", "大学英语", "S201", monday, 8, 0, 9, 35)
        val next = lesson("c2", "线性代数", "S203", monday, 10, 0, 11, 35)
        val state = CourseWidgetLogic.evaluate(
            CourseWidgetSnapshot(connected = true, lessons = listOf(prev, next)),
            CourseWidgetConfig(),
            ms(monday, 9, 45),
            zone
        )
        assertEquals(CourseWidgetPhase.BREAK, state.phase)
        assertTrue(state.roomChanged)
        assertEquals(CourseWidgetAccent.WARNING, state.badgeAccent)
        assertEquals("S203", state.roomText)
        assertEquals(next.startMs, state.chronometerTargetMs)
    }

    @Test fun breakWithSameRoomDoesNotHighlightChange() {
        val prev = lesson("c1", "大学英语", "S201", monday, 8, 0, 9, 35)
        val next = lesson("c2", "线性代数", "s201", monday, 10, 0, 11, 35)
        val state = CourseWidgetLogic.evaluate(
            CourseWidgetSnapshot(connected = true, lessons = listOf(prev, next)),
            CourseWidgetConfig(),
            ms(monday, 9, 45),
            zone
        )
        assertEquals(CourseWidgetPhase.BREAK, state.phase)
        assertFalse(state.roomChanged)
        assertEquals(CourseWidgetAccent.SUCCESS, state.badgeAccent)
    }

    @Test fun privacyMasksCourseAndSuppressesRoomChange() {
        val prev = lesson("c1", "大学英语", "S201", monday, 8, 0, 9, 35)
        val next = lesson("c2", "线性代数", "S203", monday, 10, 0, 11, 35)
        val state = CourseWidgetLogic.evaluate(
            CourseWidgetSnapshot(connected = true, lessons = listOf(prev, next)),
            CourseWidgetConfig(hideCourseName = true, hideRoom = true),
            ms(monday, 9, 45),
            zone
        )
        assertEquals("有一节课程", state.title)
        assertEquals("教室已隐藏", state.roomText)
        assertFalse(state.roomChanged)
    }

    @Test fun farUpcomingTodayUsesStaticStartTimeUntilWindow() {
        val next = lesson("c1", "大学英语", "S201", monday, 14, 0, 15, 35)
        val now = ms(monday, 10, 0)
        val state = CourseWidgetLogic.evaluate(
            CourseWidgetSnapshot(connected = true, lessons = listOf(next)),
            CourseWidgetConfig(),
            now,
            zone
        )
        assertEquals(CourseWidgetPhase.UPCOMING_TODAY, state.phase)
        assertNull(state.chronometerTargetMs)
        assertEquals("14:00 开始", state.staticStatusText)
        assertEquals(next.startMs - CourseWidgetLogic.COUNTDOWN_WINDOW_MS, state.nextTransitionMs)
    }

    @Test fun tomorrowToggleControlsAfterClassDisplay() {
        val today = lesson("c1", "大学英语", "S201", monday, 8, 0, 9, 35)
        val tomorrow = lesson("c2", "工科数学分析", "N101", monday.plusDays(1), 8, 0, 9, 35)
        val snapshot = CourseWidgetSnapshot(connected = true, lessons = listOf(today, tomorrow))

        val shown = CourseWidgetLogic.evaluate(snapshot, CourseWidgetConfig(showTomorrow = true), ms(monday, 18, 0), zone)
        assertEquals(CourseWidgetPhase.TOMORROW, shown.phase)
        assertEquals("明日 08:00", shown.staticStatusText)

        val hidden = CourseWidgetLogic.evaluate(snapshot, CourseWidgetConfig(showTomorrow = false), ms(monday, 18, 0), zone)
        assertEquals(CourseWidgetPhase.NO_MORE_COURSES, hidden.phase)
        assertEquals("当前无待上课程", hidden.title)
    }

    @Test fun futureCourseOnLaterDayShowsDateWithoutFabricatingHoliday() {
        val future = lesson("c3", "操作系统", "N202", monday.plusDays(3), 10, 0, 11, 35)
        val state = CourseWidgetLogic.evaluate(
            CourseWidgetSnapshot(connected = true, lessons = listOf(future)),
            CourseWidgetConfig(),
            ms(monday, 12, 0),
            zone
        )
        assertEquals(CourseWidgetPhase.UPCOMING_FUTURE, state.phase)
        assertEquals("12月24日 周四", state.staticStatusText)
    }

    @Test fun configJsonRoundTripClampsOpacity() {
        val raw = CourseWidgetConfig(
            theme = CourseWidgetTheme.DARK,
            opacityPercent = 140,
            textTone = CourseWidgetTextTone.LIGHT,
            showProgress = false,
            showCountdown = false,
            showTomorrow = false,
            hideCourseName = true,
            hideRoom = true
        ).toJson()
        val parsed = CourseWidgetConfig.fromJson(raw)
        assertEquals(CourseWidgetTheme.DARK, parsed.theme)
        assertEquals(100, parsed.opacityPercent)
        assertEquals(CourseWidgetTextTone.LIGHT, parsed.textTone)
        assertFalse(parsed.showProgress)
        assertFalse(parsed.showCountdown)
        assertFalse(parsed.showTomorrow)
        assertTrue(parsed.hideCourseName)
        assertTrue(parsed.hideRoom)
    }

    @Test fun extractLessonsReadsAcademicScheduleJson() {
        val course = JSONObject()
            .put("id", "alg-1")
            .put("name", "线性代数与几何")
            .put("room", "S203")
            .put("day", 1)
            .put("startSlot", 3)
            .put("start", "10:00")
            .put("end", "11:35")
            .put("weeks", JSONArray().put(1).put(2))
        val schedule = JSONObject()
            .put("termStart", "2026-12-21")
            .put("weeks", 2)
            .put("courses", JSONArray().put(course))
        val data = JSONObject().put("academicSchedule", schedule)
        val lessons = CourseWidgetLogic.extractLessons(data, zone)
        assertEquals(2, lessons.size)
        assertEquals("alg-1", lessons.first().id)
        assertEquals(ms(monday, 10, 0), lessons.first().startMs)
        assertEquals(ms(monday.plusWeeks(1), 10, 0), lessons.last().startMs)
    }
}
