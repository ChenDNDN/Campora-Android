package cn.campora.app.widget

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.SystemClock
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import cn.campora.app.MainActivity
import cn.campora.app.R
import cn.campora.app.reminder.reminderAction

internal class CourseGlanceWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(COMPACT_SIZE, WIDE_SIZE)
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val manager = GlanceAppWidgetManager(context)
        val appWidgetId = runCatching { manager.getAppWidgetId(id) }.getOrDefault(0)
        val nowMs = System.currentTimeMillis()
        val snapshot = CourseWidgetStore.readSnapshot(context)
        val config = CourseWidgetStore.readConfig(context, appWidgetId)
        val state = CourseWidgetLogic.evaluate(snapshot, config, nowMs)
        val systemDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val darkSurface = when (config.theme) {
            CourseWidgetTheme.SYSTEM -> systemDark
            CourseWidgetTheme.LIGHT -> false
            CourseWidgetTheme.DARK -> true
        }
        val lightInk = when (config.textTone) {
            CourseWidgetTextTone.AUTO -> darkSurface
            CourseWidgetTextTone.LIGHT -> true
            CourseWidgetTextTone.DARK -> false
        }
        val palette = resolvePalette(darkSurface, lightInk, config.opacityPercent, state.badgeAccent)
        val tapIntent = Intent(context, MainActivity::class.java)
            .setAction(reminderAction)
            .putExtra("destination", state.deepLinkRoute)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

        provideContent {
            GlanceTheme {
                val isCompact = LocalSize.current.width < 180.dp
                val rootModifier = GlanceModifier
                    .fillMaxSize()
                    .cornerRadius(android.R.dimen.system_app_widget_background_radius)
                    .then(
                        if (config.opacityPercent > 0) GlanceModifier.background(palette.surface)
                        else GlanceModifier.background(Color.Transparent)
                    )
                    .clickable(actionStartActivity(tapIntent))

                Box(modifier = rootModifier) {
                    if (isCompact) {
                        CompactCourseContent(context, state, palette, nowMs)
                    } else {
                        WideCourseContent(context, state, palette, nowMs)
                    }
                }
            }
        }
    }

    @Composable
    private fun CompactCourseContent(
        context: Context,
        state: CourseWidgetState,
        palette: WidgetGlancePalette,
        nowMs: Long
    ) {
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .padding(16.dp)
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = GlanceModifier
                        .size(7.dp)
                        .cornerRadius(99.dp)
                        .background(palette.accent)
                ) {}
                Spacer(GlanceModifier.width(6.dp))
                Text(
                    text = state.badgeLabel,
                    maxLines = 1,
                    style = TextStyle(
                        color = ColorProvider(if (state.badgeAccent == CourseWidgetAccent.NEUTRAL) palette.muted else palette.accent),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                )
            }
            Spacer(GlanceModifier.height(8.dp))
            Box(
                modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
                contentAlignment = Alignment.TopStart
            ) {
                Text(
                    text = state.title,
                    maxLines = 2,
                    style = TextStyle(
                        color = ColorProvider(palette.ink),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                )
            }
            StatusElement(context, state, palette, nowMs, compact = true)
            Spacer(GlanceModifier.height(3.dp))
            Text(
                text = state.timeText,
                maxLines = 1,
                style = TextStyle(color = ColorProvider(palette.muted), fontSize = 12.sp)
            )
            if (state.roomText.isNotBlank()) {
                Spacer(GlanceModifier.height(2.dp))
                Text(
                    text = if (state.roomChanged) "换 · ${state.roomText}" else state.roomText,
                    maxLines = 1,
                    style = TextStyle(
                        color = ColorProvider(if (state.roomChanged) palette.warning else palette.muted),
                        fontSize = 12.sp,
                        fontWeight = if (state.roomChanged) FontWeight.Medium else FontWeight.Normal
                    )
                )
            }
            if (state.showProgress) {
                Spacer(GlanceModifier.height(8.dp))
                LinearProgressIndicator(
                    progress = state.progressPercent.coerceIn(0, 100) / 100f,
                    modifier = GlanceModifier.fillMaxWidth().height(3.5.dp).cornerRadius(99.dp),
                    color = ColorProvider(palette.success),
                    backgroundColor = ColorProvider(palette.track)
                )
            }
        }
    }

    @Composable
    private fun WideCourseContent(
        context: Context,
        state: CourseWidgetState,
        palette: WidgetGlancePalette,
        nowMs: Long
    ) {
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .padding(horizontal = 18.dp, vertical = 16.dp)
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = GlanceModifier
                        .size(7.dp)
                        .cornerRadius(99.dp)
                        .background(palette.accent)
                ) {}
                Spacer(GlanceModifier.width(6.dp))
                Text(
                    text = state.badgeLabel,
                    maxLines = 1,
                    modifier = GlanceModifier.defaultWeight(),
                    style = TextStyle(
                        color = ColorProvider(if (state.badgeAccent == CourseWidgetAccent.NEUTRAL) palette.muted else palette.accent),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                )
                StatusElement(context, state, palette, nowMs, compact = false)
            }
            Box(
                modifier = GlanceModifier.fillMaxWidth().defaultWeight().padding(top = 8.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = state.title,
                    maxLines = 2,
                    style = TextStyle(
                        color = ColorProvider(palette.ink),
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold
                    )
                )
            }
            Row(
                modifier = GlanceModifier.fillMaxWidth().padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    provider = ImageProvider(R.drawable.system_widget_ic_clock),
                    contentDescription = null,
                    modifier = GlanceModifier.size(14.dp),
                    colorFilter = ColorFilter.tint(ColorProvider(palette.muted))
                )
                Spacer(GlanceModifier.width(5.dp))
                Text(
                    text = state.timeText,
                    maxLines = 1,
                    style = TextStyle(color = ColorProvider(palette.muted), fontSize = 13.sp)
                )
                if (state.roomText.isNotBlank()) {
                    Spacer(GlanceModifier.width(12.dp))
                    if (state.roomChanged) {
                        Box(
                            modifier = GlanceModifier
                                .cornerRadius(99.dp)
                                .background(palette.warningPill)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "换教室 · ${state.roomText}",
                                maxLines = 1,
                                style = TextStyle(
                                    color = ColorProvider(palette.warning),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            )
                        }
                    } else {
                        Image(
                            provider = ImageProvider(R.drawable.system_widget_ic_location),
                            contentDescription = null,
                            modifier = GlanceModifier.size(14.dp),
                            colorFilter = ColorFilter.tint(ColorProvider(palette.muted))
                        )
                        Spacer(GlanceModifier.width(5.dp))
                        Text(
                            text = state.roomText,
                            maxLines = 1,
                            style = TextStyle(color = ColorProvider(palette.muted), fontSize = 13.sp)
                        )
                    }
                }
            }
            if (state.showProgress) {
                Spacer(GlanceModifier.height(10.dp))
                LinearProgressIndicator(
                    progress = state.progressPercent.coerceIn(0, 100) / 100f,
                    modifier = GlanceModifier.fillMaxWidth().height(3.5.dp).cornerRadius(99.dp),
                    color = ColorProvider(palette.success),
                    backgroundColor = ColorProvider(palette.track)
                )
            }
        }
    }

    @Composable
    private fun StatusElement(
        context: Context,
        state: CourseWidgetState,
        palette: WidgetGlancePalette,
        nowMs: Long,
        compact: Boolean
    ) {
        val targetMs = state.chronometerTargetMs
        if (targetMs != null && targetMs > nowMs) {
            val baseElapsed = SystemClock.elapsedRealtime() + (targetMs - nowMs)
            val chronoViews = RemoteViews(context.packageName, R.layout.system_widget_chronometer).apply {
                setChronometer(R.id.widget_chronometer, baseElapsed, null, true)
                setChronometerCountDown(R.id.widget_chronometer, true)
                setTextColor(R.id.widget_chronometer, palette.accentArgb)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = if (compact) GlanceModifier.padding(top = 4.dp) else GlanceModifier
            ) {
                Text(
                    text = state.countdownPrefix,
                    maxLines = 1,
                    style = TextStyle(
                        color = ColorProvider(palette.accent),
                        fontSize = if (compact) 11.sp else 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                )
                Spacer(GlanceModifier.width(4.dp))
                AndroidRemoteViews(remoteViews = chronoViews)
            }
        } else if (state.staticStatusText.isNotBlank()) {
            Text(
                text = state.staticStatusText,
                maxLines = 1,
                modifier = if (compact) GlanceModifier.padding(top = 4.dp) else GlanceModifier,
                style = TextStyle(
                    color = ColorProvider(palette.muted),
                    fontSize = if (compact) 11.sp else 12.sp
                )
            )
        }
    }

    companion object {
        val COMPACT_SIZE = DpSize(110.dp, 110.dp)
        val WIDE_SIZE = DpSize(220.dp, 110.dp)
    }
}

private data class WidgetGlancePalette(
    val surface: Color,
    val ink: Color,
    val muted: Color,
    val success: Color,
    val warning: Color,
    val warningPill: Color,
    val track: Color,
    val accent: Color,
    val accentArgb: Int
)

private fun resolvePalette(
    darkSurface: Boolean,
    lightInk: Boolean,
    opacityPercent: Int,
    badgeAccent: CourseWidgetAccent
): WidgetGlancePalette {
    val alpha = opacityPercent.coerceIn(0, 100) / 100f
    val surface = (if (darkSurface) Color(0xFF1C1C1E) else Color.White).copy(alpha = alpha)
    val ink = if (lightInk) Color(0xFFF5F5F7) else Color(0xFF1C1C1E)
    val muted = if (lightInk) Color(0xFFA8A8B0) else Color(0xFF6E6E73)
    val success = if (lightInk) Color(0xFF52D18A) else Color(0xFF1F8E56)
    val warning = if (lightInk) Color(0xFFFFB340) else Color(0xFFC96A00)
    val warningPill = warning.copy(alpha = if (lightInk) 0.22f else 0.14f)
    val track = if (lightInk) Color(0x26FFFFFF) else Color(0x1A000000)
    val accent = when (badgeAccent) {
        CourseWidgetAccent.SUCCESS -> success
        CourseWidgetAccent.WARNING -> warning
        CourseWidgetAccent.NEUTRAL -> muted
    }
    val accentArgb = when (badgeAccent) {
        CourseWidgetAccent.SUCCESS -> if (lightInk) 0xFF52D18A.toInt() else 0xFF1F8E56.toInt()
        CourseWidgetAccent.WARNING -> if (lightInk) 0xFFFFB340.toInt() else 0xFFC96A00.toInt()
        CourseWidgetAccent.NEUTRAL -> if (lightInk) 0xFFA8A8B0.toInt() else 0xFF6E6E73.toInt()
    }
    return WidgetGlancePalette(
        surface = surface,
        ink = ink,
        muted = muted,
        success = success,
        warning = warning,
        warningPill = warningPill,
        track = track,
        accent = accent,
        accentArgb = accentArgb
    )
}
