package cn.campora.app.feature.academic

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.campora.app.design.CampusClock
import cn.campora.app.design.CampusHintNote
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

private val hmFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private val spaceDateTimeSecondsFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
private val spaceDateTimeMinutesFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

/**
 * Formats an academic query timestamp into a compact human-readable label:
 * - Same day: `今天 HH:mm`
 * - Yesterday: `昨天 HH:mm`
 * - Earlier/other date: `M月d日 HH:mm`
 * - Blank: `尚未同步`
 * Falls back to the trimmed input if the string cannot be parsed.
 */
internal fun formatAcademicSyncTime(
    raw: String,
    now: ZonedDateTime = ZonedDateTime.now(CampusClock.zone)
): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return "尚未同步"

    val parsed = parseToZonedDateTime(trimmed) ?: return trimmed
    val localDate = parsed.toLocalDate()
    val today = now.toLocalDate()
    val hm = parsed.format(hmFormatter)
    return when {
        localDate == today -> "今天 $hm"
        localDate == today.minusDays(1) -> "昨天 $hm"
        else -> "${localDate.monthValue}月${localDate.dayOfMonth}日 $hm"
    }
}

private fun parseToZonedDateTime(value: String): ZonedDateTime? {
    runCatching { return OffsetDateTime.parse(value).atZoneSameInstant(CampusClock.zone) }
    runCatching { return ZonedDateTime.parse(value).withZoneSameInstant(CampusClock.zone) }
    runCatching { return Instant.parse(value).atZone(CampusClock.zone) }
    runCatching { return LocalDateTime.parse(value).atZone(CampusClock.zone) }
    runCatching { return LocalDateTime.parse(value, spaceDateTimeSecondsFormatter).atZone(CampusClock.zone) }
    runCatching { return LocalDateTime.parse(value, spaceDateTimeMinutesFormatter).atZone(CampusClock.zone) }
    return null
}

/**
 * Builds the standardized two-line Daily academic footer text:
 * - Line 1: `[statusPrefix]source · [detail] · 更新于 <shortTime>` (or `尚未同步`)
 * - Line 2: `<disclaimer>`
 */
internal fun buildAcademicFooterText(
    source: String,
    detail: String? = null,
    fetchedAt: String,
    statusPrefix: String = "",
    disclaimer: String,
    now: ZonedDateTime = ZonedDateTime.now(CampusClock.zone)
): String {
    val formatted = formatAcademicSyncTime(fetchedAt, now)
    val syncLabel = if (formatted == "尚未同步") "尚未同步" else "更新于 $formatted"
    val meta = listOfNotNull(
        source.takeIf { it.isNotBlank() },
        detail?.takeIf { it.isNotBlank() },
        syncLabel
    ).joinToString(" · ")
    return "$statusPrefix$meta\n$disclaimer"
}

/** Unified bottom footer note shared across Schedule, Assignments, Exams, and Empty Rooms pages. */
@Composable
internal fun AcademicFooterNote(
    source: String,
    detail: String? = null,
    fetchedAt: String,
    statusPrefix: String = "",
    disclaimer: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    val text = buildAcademicFooterText(
        source = source,
        detail = detail,
        fetchedAt = fetchedAt,
        statusPrefix = statusPrefix,
        disclaimer = disclaimer
    )
    CampusHintNote(
        text = text,
        color = color,
        fontSize = 12.sp,
        lineHeight = 18.sp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
}
