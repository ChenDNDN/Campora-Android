package cn.campora.app.feature.academic

import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime
import cn.campora.app.data.objects
import cn.campora.app.data.text

internal data class RoomTag(
    val label: String,
    val capacity: String = ""
)

internal data class RoomBuildingGroup(
    val building: String,
    val rooms: List<RoomTag>
)

internal data class RoomPeriodSection(
    val key: String,
    val name: String,
    val time: String,
    val periodNum: Int?,
    val groups: List<RoomBuildingGroup>,
    val totalRooms: Int
)

internal object AcademicRoomsLogic {
    private val roomCapRegex = Regex("^(.+?)\\s*[（(](\\d{1,4})[)）]$")
    private val timeRegex = Regex("(\\d{1,2}:\\d{2})")
    private val numberRegex = Regex("\\d+")

    fun occupiedSlotsToday(data: JSONObject, today: LocalDate): Set<Int> {
        val schedule = data.optJSONObject("academicSchedule") ?: return emptySet()
        val start = runCatching { LocalDate.parse(schedule.text("termStart")) }.getOrNull() ?: return emptySet()
        val total = schedule.optInt("weeks", 1).coerceIn(1, 32)
        val week = AcademicLogic.week(start, today, total) ?: return emptySet()
        val dow = today.dayOfWeek.value
        val (courses, _) = visibleCourses(data, week)
        val out = linkedSetOf<Int>()
        courses.forEach { course ->
            if (course.optInt("day") == dow) {
                val s = course.optInt("startSlot", 0)
                val e = course.optInt("endSlot", s)
                if (s in 1..14 && e in s..14) {
                    for (slot in s..e) out.add(slot)
                }
            }
        }
        return out
    }

    fun hasTodaySchedule(data: JSONObject, today: LocalDate): Boolean {
        val schedule = data.optJSONObject("academicSchedule") ?: return false
        val start = runCatching { LocalDate.parse(schedule.text("termStart")) }.getOrNull() ?: return false
        val total = schedule.optInt("weeks", 1).coerceIn(1, 32)
        return AcademicLogic.week(start, today, total) != null
    }

    fun parsePeriodNumber(name: String): Int? = numberRegex.find(name)?.value?.toIntOrNull()

    fun isPeriodUpcoming(timeRange: String, nowTime: LocalTime, isToday: Boolean): Boolean {
        if (!isToday) return true
        val matches = timeRegex.findAll(timeRange).mapNotNull {
            runCatching { LocalTime.parse(it.groupValues[1].padStart(5, '0')) }.getOrNull()
        }.toList()
        val end = matches.lastOrNull() ?: return true
        return !nowTime.isAfter(end)
    }

    fun parseRoomTag(raw: String): Pair<String, RoomTag> {
        val clean = raw.trim()
        val capMatch = roomCapRegex.matchEntire(clean)
        val base = (capMatch?.groupValues?.get(1) ?: clean).trim()
        val cap = capMatch?.groupValues?.get(2).orEmpty()
        val dashIdx = base.indexOf('-')
        if (dashIdx > 0 && dashIdx < base.lastIndex) {
            val prefix = base.substring(0, dashIdx).trim()
            val roomCode = base.substring(dashIdx + 1).trim()
            val hasDescriptiveBuilding = prefix.any { Character.isLetter(it.code) }
            if (hasDescriptiveBuilding && prefix.isNotBlank() && roomCode.isNotBlank()) {
                return prefix to RoomTag(label = roomCode, capacity = cap)
            }
        }
        return "教学楼教室" to RoomTag(label = base, capacity = cap)
    }

    fun groupRoomsByBuilding(rawRooms: List<String>, query: String): List<RoomBuildingGroup> {
        val needle = query.trim()
        val grouped = linkedMapOf<String, MutableList<RoomTag>>()
        rawRooms.forEach { raw ->
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return@forEach
            val (building, tag) = parseRoomTag(trimmed)
            val matched = needle.isEmpty() ||
                trimmed.contains(needle, ignoreCase = true) ||
                building.contains(needle, ignoreCase = true) ||
                tag.label.contains(needle, ignoreCase = true)
            if (matched) {
                grouped.getOrPut(building) { mutableListOf() }.add(tag)
            }
        }
        return grouped.entries.map { (building, tags) -> RoomBuildingGroup(building, tags) }
    }

    fun buildSections(
        snapshot: JSONObject?,
        query: String,
        avoidBusy: Boolean,
        occupiedSlots: Set<Int>,
        upcomingOnly: Boolean,
        today: LocalDate,
        nowTime: LocalTime
    ): List<RoomPeriodSection> {
        if (snapshot == null) return emptyList()
        val snapshotDate = runCatching { LocalDate.parse(snapshot.text("date")) }.getOrNull()
        val isToday = snapshotDate == today
        return snapshot.optJSONArray("periods").objects().mapIndexedNotNull { idx, period ->
            val name = period.text("name").ifBlank { "第 ${idx + 1} 节" }
            val time = period.text("time")
            val num = parsePeriodNumber(name)
            // Only apply today's course schedule & current-time filter when the snapshot matches today.
            if (isToday && avoidBusy && num != null && num in occupiedSlots) return@mapIndexedNotNull null
            if (isToday && upcomingOnly && !isPeriodUpcoming(time, nowTime, true)) return@mapIndexedNotNull null
            val rawArr = period.optJSONArray("rooms") ?: return@mapIndexedNotNull null
            val rawList = (0 until rawArr.length()).map { rawArr.optString(it) }
            val groups = groupRoomsByBuilding(rawList, query)
            val count = groups.sumOf { it.rooms.size }
            if (count == 0) return@mapIndexedNotNull null
            RoomPeriodSection(
                key = "${name}|${time}|$idx",
                name = name,
                time = time,
                periodNum = num,
                groups = groups,
                totalRooms = count
            )
        }
    }

    /** Counts unique rooms across all visible periods keyed by campus + building + room code. */
    fun countUniqueRooms(campus: String, sections: List<RoomPeriodSection>): Int {
        val seen = hashSetOf<String>()
        sections.forEach { section ->
            section.groups.forEach { group ->
                group.rooms.forEach { room ->
                    seen.add("$campus|${group.building}|${room.label}")
                }
            }
        }
        return seen.size
    }
}
