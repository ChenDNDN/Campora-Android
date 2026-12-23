package cn.campora.app.feature.academic

import cn.campora.app.school.api.*

import org.json.JSONObject
import cn.campora.app.data.text
import cn.campora.app.design.CampusClock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

internal object AcademicAssignmentsLogic {
    fun courseOptions(syncedCourses: List<LearningCourse>, rows: List<JSONObject>): List<String> {
        val fromSync = syncedCourses.map { it.name.trim() }.filter { it.isNotBlank() }
        val fromItems = rows.map { it.text("course").trim() }.filter { it.isNotBlank() }
        return (fromSync + fromItems).distinct()
    }

    fun filterRows(
        rows: List<JSONObject>,
        statusFilter: String,
        selectedCourse: String,
        now: LocalDateTime = CampusClock.now().toLocalDateTime()
    ): List<JSONObject> =
        rows.filter { row ->
            AcademicLogic.assignmentMatches(row.text("status"), statusFilter) &&
                (selectedCourse.isBlank() || row.text("course") == selectedCourse)
        }.sortedWith { a, b ->
            val aPending = AcademicLogic.assignmentMatches(a.text("status"), "pending")
            val bPending = AcademicLogic.assignmentMatches(b.text("status"), "pending")
            // In "all", pending rows always stay above completed rows.
            if (statusFilter == "all" && aPending != bPending) {
                return@sortedWith if (aPending) -1 else 1
            }
            val aDue = parseDueDateTime(a.text("due"))
            val bDue = parseDueDateTime(b.text("due"))
            val dueCmp = if (aPending && bPending) {
                // Pending: calendar-day distance from today ascending (closest on top, undated last).
                val aDist = aDue?.let { kotlin.math.abs(ChronoUnit.DAYS.between(now.toLocalDate(), it.toLocalDate())) } ?: Long.MAX_VALUE
                val bDist = bDue?.let { kotlin.math.abs(ChronoUnit.DAYS.between(now.toLocalDate(), it.toLocalDate())) } ?: Long.MAX_VALUE
                aDist.compareTo(bDist)
            } else {
                // Completed: natural due-time descending (latest on top, earliest on bottom, undated last).
                when {
                    aDue == null && bDue == null -> 0
                    aDue == null -> 1
                    bDue == null -> -1
                    else -> bDue.compareTo(aDue)
                }
            }
            if (dueCmp != 0) dueCmp
            else {
                val rawCmp = a.text("due").ifBlank { "9999" }.compareTo(b.text("due").ifBlank { "9999" })
                if (rawCmp != 0) rawCmp else a.text("title").compareTo(b.text("title"))
            }
        }

    fun statusMeta(rawStatus: String): Pair<String, Boolean> = when (rawStatus.trim()) {
        "99", "" -> "未提交" to true
        "2" -> "已驳回" to true
        "0" -> "已提交" to false
        "1" -> "已批改" to false
        else -> "状态未提供" to false
    }

    private val dueDateRegex = Regex("(\\d{4})[-/.年](\\d{1,2})[-/.月](\\d{1,2})(?:[T\\s]+(\\d{1,2}):(\\d{2}))?")

    fun parseDueDateTime(raw: String): LocalDateTime? {
        val m = dueDateRegex.find(raw.trim()) ?: return null
        val y = m.groupValues[1].toIntOrNull() ?: return null
        val mo = m.groupValues[2].toIntOrNull() ?: return null
        val d = m.groupValues[3].toIntOrNull() ?: return null
        val hh = m.groupValues[4].toIntOrNull() ?: 23
        val mm = m.groupValues[5].toIntOrNull() ?: 59
        return runCatching { LocalDateTime.of(LocalDate.of(y, mo, d), LocalTime.of(hh.coerceIn(0, 23), mm.coerceIn(0, 59))) }.getOrNull()
    }

    /** Picks the most actionable pending assignment: soonest upcoming, else latest overdue, else undated. */
    fun nearestPending(
        rows: List<JSONObject>,
        now: LocalDateTime = CampusClock.now().toLocalDateTime()
    ): Pair<JSONObject, Boolean>? {
        val pending = rows.filter { AcademicLogic.assignmentMatches(it.text("status"), "pending") }
        if (pending.isEmpty()) return null
        val dated = pending.mapNotNull { row -> parseDueDateTime(row.text("due"))?.let { row to it } }
        val upcoming = dated.filter { !it.second.isBefore(now) }.minByOrNull { it.second }
        if (upcoming != null) return upcoming.first to false
        val overdue = dated.filter { it.second.isBefore(now) }.maxByOrNull { it.second }
        if (overdue != null) return overdue.first to true
        return pending.first() to false
    }

    fun mergeResources(
        detailLinks: List<LearningResource>,
        detailNames: List<String>,
        item: LearningAssignment?
    ): List<LearningResource> {
        if (detailLinks.isNotEmpty()) return detailLinks
        if (detailNames.isNotEmpty()) return detailNames.map { LearningResource("", it) }
        if (item == null) return emptyList()
        if (item.resourceLinks.isNotEmpty()) return item.resourceLinks
        return item.resources.map { LearningResource("", it) }
    }
}
