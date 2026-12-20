package cn.campora.app.widget

import java.net.URLEncoder
import cn.campora.app.data.text
import cn.campora.app.feature.academic.AcademicLogic
import cn.campora.app.feature.academic.visibleCourses
import cn.campora.app.reminder.reminderZone
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import org.json.JSONObject

internal object CourseWidgetLogic {
    const val COUNTDOWN_WINDOW_MS = 90L * 60_000L
    const val BREAK_WINDOW_MS = 90L * 60_000L
    private const val PROGRESS_STEP_MS = 10L * 60_000L
    private val clockFmt = DateTimeFormatter.ofPattern("HH:mm")
    private val weekdayNames = listOf("一", "二", "三", "四", "五", "六", "日")

    fun extractLessons(data: JSONObject, zone: ZoneId = reminderZone): List<CourseWidgetLesson> {
        val schedule = data.optJSONObject("academicSchedule") ?: return emptyList()
        val monday = runCatching { LocalDate.parse(schedule.text("termStart")) }.getOrNull() ?: return emptyList()
        if (monday.dayOfWeek != DayOfWeek.MONDAY) return emptyList()
        val totalWeeks = schedule.optInt("weeks").coerceIn(0, 32)
        val result = ArrayList<CourseWidgetLesson>()
        for (week in 1..totalWeeks) {
            for (row in visibleCourses(data, week)) {
                val item = runCatching {
                    val day = AcademicLogic.courseDate(monday, week, row.getInt("day"))
                    val startMs = day.atTime(LocalTime.parse(row.text("start"))).atZone(zone).toInstant().toEpochMilli()
                    val endMs = day.atTime(LocalTime.parse(row.text("end"))).atZone(zone).toInstant().toEpochMilli()
                    val name = row.text("name").trim()
                    if (name.isBlank() || endMs <= startMs) null
                    else CourseWidgetLesson(
                        id = row.text("id").trim(),
                        name = name,
                        room = row.text("room").trim(),
                        startMs = startMs,
                        endMs = endMs
                    )
                }.getOrNull()
                if (item != null) result.add(item)
            }
        }
        return result.sortedBy { it.startMs }
    }

    fun evaluate(
        snapshot: CourseWidgetSnapshot,
        config: CourseWidgetConfig,
        nowMs: Long,
        zone: ZoneId = reminderZone
    ): CourseWidgetState {
        val cfg = config.normalized()
        if (!snapshot.connected) {
            return CourseWidgetState(
                phase = CourseWidgetPhase.UNCONNECTED,
                badgeLabel = "课程动态",
                badgeAccent = CourseWidgetAccent.NEUTRAL,
                title = "点击连接教务",
                timeText = "同步课表后自动显示",
                roomText = "",
                deepLinkRoute = "my/academic",
                nextTransitionMs = null
            )
        }

        val nowZdt = Instant.ofEpochMilli(nowMs).atZone(zone)
        val today = nowZdt.toLocalDate()
        val tomorrow = today.plusDays(1)
        val sorted = snapshot.lessons.sortedBy { it.startMs }
        val todayLessons = sorted.filter { localDate(it.startMs, zone) == today }
        val ongoing = todayLessons.firstOrNull { nowMs in it.startMs until it.endMs }
        val nextToday = todayLessons.firstOrNull { it.startMs > nowMs }
        val prevToday = todayLessons.lastOrNull { it.endMs <= nowMs }

        if (ongoing != null) {
            val startClock = clock(ongoing.startMs, zone)
            val endClock = clock(ongoing.endMs, zone)
            val percent = ((nowMs - ongoing.startMs) * 100L / (ongoing.endMs - ongoing.startMs).coerceAtLeast(1L))
                .toInt().coerceIn(0, 100)
            val showChrono = cfg.showCountdown && (ongoing.endMs - nowMs) in 1L..COUNTDOWN_WINDOW_MS
            val nextStep = if (cfg.showProgress) {
                val stepped = nowMs + PROGRESS_STEP_MS
                if (stepped < ongoing.endMs) stepped else ongoing.endMs
            } else ongoing.endMs
            return CourseWidgetState(
                phase = CourseWidgetPhase.IN_CLASS,
                lesson = ongoing,
                badgeLabel = "正在上课",
                badgeAccent = CourseWidgetAccent.SUCCESS,
                title = if (cfg.hideCourseName) "有一节课程" else ongoing.name,
                timeText = "$startClock – $endClock",
                roomText = maskedRoom(ongoing.room, cfg.hideRoom),
                roomChanged = false,
                showProgress = cfg.showProgress,
                progressPercent = percent,
                chronometerTargetMs = if (showChrono) ongoing.endMs else null,
                countdownPrefix = if (showChrono) "距下课" else "",
                staticStatusText = if (showChrono) "" else "$endClock 下课",
                deepLinkRoute = lessonRoute(ongoing),
                nextTransitionMs = minOf(ongoing.endMs, nextStep)
            )
        }

        if (nextToday != null) {
            val gapSincePrev = if (prevToday != null) nextToday.startMs - prevToday.endMs else Long.MAX_VALUE
            val isBreak = prevToday != null && gapSincePrev in 0L..BREAK_WINDOW_MS
            val rawRoomChanged = isBreak &&
                prevToday != null &&
                prevToday.room.isNotBlank() &&
                nextToday.room.isNotBlank() &&
                !prevToday.room.trim().equals(nextToday.room.trim(), ignoreCase = true)
            val roomChanged = rawRoomChanged && !cfg.hideRoom
            val startClock = clock(nextToday.startMs, zone)
            val endClock = clock(nextToday.endMs, zone)
            val msUntilStart = nextToday.startMs - nowMs
            val showChrono = cfg.showCountdown && msUntilStart in 1L..COUNTDOWN_WINDOW_MS
            val nextTick = when {
                msUntilStart > COUNTDOWN_WINDOW_MS && cfg.showCountdown ->
                    nextToday.startMs - COUNTDOWN_WINDOW_MS
                else -> nextToday.startMs
            }
            return CourseWidgetState(
                phase = if (isBreak) CourseWidgetPhase.BREAK else CourseWidgetPhase.UPCOMING_TODAY,
                lesson = nextToday,
                badgeLabel = if (isBreak) "课间休息" else "下一节课",
                badgeAccent = if (roomChanged) CourseWidgetAccent.WARNING else CourseWidgetAccent.SUCCESS,
                title = if (cfg.hideCourseName) "有一节课程" else nextToday.name,
                timeText = "$startClock – $endClock",
                roomText = maskedRoom(nextToday.room, cfg.hideRoom),
                roomChanged = roomChanged,
                showProgress = false,
                progressPercent = 0,
                chronometerTargetMs = if (showChrono) nextToday.startMs else null,
                countdownPrefix = if (showChrono) "距上课" else "",
                staticStatusText = if (showChrono) "" else "$startClock 开始",
                deepLinkRoute = lessonRoute(nextToday),
                nextTransitionMs = minOf(nextTick, nextMidnightMs(today, zone))
            )
        }

        val tomorrowFirst = if (cfg.showTomorrow) {
            sorted.firstOrNull { localDate(it.startMs, zone) == tomorrow && it.startMs > nowMs }
        } else null
        val future = sorted.firstOrNull {
            it.startMs > nowMs && (cfg.showTomorrow || localDate(it.startMs, zone) != tomorrow)
        }

        if (tomorrowFirst != null) {
            val startClock = clock(tomorrowFirst.startMs, zone)
            val endClock = clock(tomorrowFirst.endMs, zone)
            return CourseWidgetState(
                phase = CourseWidgetPhase.TOMORROW,
                lesson = tomorrowFirst,
                badgeLabel = if (todayLessons.isEmpty()) "今日无课" else "明日首节",
                badgeAccent = CourseWidgetAccent.NEUTRAL,
                title = if (cfg.hideCourseName) "明日有课" else tomorrowFirst.name,
                timeText = "$startClock – $endClock",
                roomText = maskedRoom(tomorrowFirst.room, cfg.hideRoom),
                staticStatusText = "明日 $startClock",
                deepLinkRoute = lessonRoute(tomorrowFirst),
                nextTransitionMs = nextMidnightMs(today, zone)
            )
        }

        if (future != null) {
            val futureDate = localDate(future.startMs, zone)
            val dateLabel = "${futureDate.monthValue}月${futureDate.dayOfMonth}日 周${weekdayNames[futureDate.dayOfWeek.value - 1]}"
            val startClock = clock(future.startMs, zone)
            val endClock = clock(future.endMs, zone)
            return CourseWidgetState(
                phase = CourseWidgetPhase.UPCOMING_FUTURE,
                lesson = future,
                badgeLabel = if (todayLessons.isEmpty()) "今日无课" else "课程已结束",
                badgeAccent = CourseWidgetAccent.NEUTRAL,
                title = if (cfg.hideCourseName) "下一次课程" else future.name,
                timeText = "$startClock – $endClock",
                roomText = maskedRoom(future.room, cfg.hideRoom),
                staticStatusText = dateLabel,
                deepLinkRoute = lessonRoute(future),
                nextTransitionMs = nextMidnightMs(today, zone)
            )
        }

        return CourseWidgetState(
            phase = CourseWidgetPhase.NO_MORE_COURSES,
            badgeLabel = if (todayLessons.isEmpty()) "今日无课" else "课程已结束",
            badgeAccent = CourseWidgetAccent.NEUTRAL,
            title = "当前无待上课程",
            timeText = "同步新课表后自动更新",
            roomText = "",
            deepLinkRoute = "schedule",
            nextTransitionMs = null
        )
    }

    private fun localDate(epochMs: Long, zone: ZoneId): LocalDate =
        Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate()

    private fun clock(epochMs: Long, zone: ZoneId): String =
        Instant.ofEpochMilli(epochMs).atZone(zone).format(clockFmt)

    private fun nextMidnightMs(today: LocalDate, zone: ZoneId): Long =
        today.plusDays(1).atStartOfDay(zone).plusSeconds(1).toInstant().toEpochMilli()

    private fun maskedRoom(room: String, hide: Boolean): String = when {
        hide -> if (room.isBlank()) "" else "教室已隐藏"
        else -> room.trim()
    }

    private fun lessonRoute(lesson: CourseWidgetLesson): String =
        if (lesson.id.isNotBlank()) "course/" + URLEncoder.encode(lesson.id, "UTF-8").replace("+", "%20") else "schedule"
}
