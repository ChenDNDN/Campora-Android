package cn.campora.app.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.SystemClock
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import cn.campora.app.CourseWidgetProvider
import cn.campora.app.MainActivity
import cn.campora.app.R
import cn.campora.app.reminder.reminderAction
import java.security.MessageDigest
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

internal const val courseWidgetTickAction = "cn.campora.app.ACTION_COURSE_WIDGET_TICK"

internal object CourseWidgetEngine {
    private val lock = Mutex()
    private const val ALARM_REQUEST_CODE = 12801

    private fun providerComponent(context: Context): ComponentName =
        ComponentName(context, CourseWidgetProvider::class.java)

    fun installedIds(context: Context): IntArray = runCatching {
        AppWidgetManager.getInstance(context).getAppWidgetIds(providerComponent(context))
    }.getOrDefault(IntArray(0))

    fun scopeHash(scopeKey: Pair<String, String?>): String =
        if (scopeKey.first.isBlank() || scopeKey.second.isNullOrBlank()) ""
        else MessageDigest.getInstance("SHA-256")
            .digest(scopeKey.toString().toByteArray())
            .joinToString("") { "%02x".format(it) }

    private fun alarmIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        ALARM_REQUEST_CODE,
        Intent(context, CourseWidgetProvider::class.java).setAction(courseWidgetTickAction),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    suspend fun sync(
        context: Context,
        schoolId: String,
        scopeKey: Pair<String, String?>,
        connected: Boolean,
        keepWhileBusy: Boolean,
        data: JSONObject
    ) = lock.withLock {
        val hash = scopeHash(scopeKey)
        val existing = CourseWidgetStore.readSnapshot(context)
        if (keepWhileBusy && !connected && existing.connected && existing.scopeHash == hash && hash.isNotBlank()) {
            refreshLocked(context, existing)
            return@withLock
        }
        val nextSnapshot = if (connected && hash.isNotBlank() && data.has("academicSchedule")) {
            CourseWidgetSnapshot(
                connected = true,
                schoolId = schoolId,
                scopeHash = hash,
                updatedAtMs = System.currentTimeMillis(),
                lessons = CourseWidgetLogic.extractLessons(data)
            )
        } else {
            CourseWidgetSnapshot(connected = false, schoolId = "", scopeHash = "", updatedAtMs = 0L)
        }
        val changed = CourseWidgetStore.writeSnapshot(context, nextSnapshot)
        if (changed) {
            refreshLocked(context, nextSnapshot)
        } else {
            scheduleNextAlarm(context, nextSnapshot, System.currentTimeMillis())
        }
    }

    suspend fun endSession(context: Context) = lock.withLock {
        CourseWidgetStore.clearSnapshot(context)
        cancelAlarm(context)
        refreshLocked(context, CourseWidgetSnapshot())
    }

    suspend fun tick(context: Context) = lock.withLock {
        refreshLocked(context, CourseWidgetStore.readSnapshot(context))
    }

    fun renderInstanceNow(context: Context, appWidgetId: Int) {
        val manager = AppWidgetManager.getInstance(context)
        val snapshot = CourseWidgetStore.readSnapshot(context)
        val nowMs = System.currentTimeMillis()
        val config = CourseWidgetStore.readConfig(context, appWidgetId)
        manager.updateAppWidget(appWidgetId, buildResponsiveViews(context, appWidgetId, snapshot, config, nowMs))
        scheduleNextAlarm(context, snapshot, nowMs)
    }

    fun renderAllNow(context: Context) {
        val ids = installedIds(context)
        val snapshot = CourseWidgetStore.readSnapshot(context)
        val nowMs = System.currentTimeMillis()
        if (ids.isEmpty()) {
            cancelAlarm(context)
            return
        }
        val manager = AppWidgetManager.getInstance(context)
        ids.forEach { id ->
            val config = CourseWidgetStore.readConfig(context, id)
            manager.updateAppWidget(id, buildResponsiveViews(context, id, snapshot, config, nowMs))
        }
        scheduleNextAlarm(context, snapshot, nowMs)
    }

    private fun refreshLocked(context: Context, snapshot: CourseWidgetSnapshot) {
        val ids = installedIds(context)
        val nowMs = System.currentTimeMillis()
        if (ids.isEmpty()) {
            cancelAlarm(context)
            return
        }
        val manager = AppWidgetManager.getInstance(context)
        ids.forEach { id ->
            val config = CourseWidgetStore.readConfig(context, id)
            manager.updateAppWidget(id, buildResponsiveViews(context, id, snapshot, config, nowMs))
        }
        scheduleNextAlarm(context, snapshot, nowMs)
    }

    private fun cancelAlarm(context: Context) {
        context.getSystemService(AlarmManager::class.java)?.cancel(alarmIntent(context))
    }

    private fun scheduleNextAlarm(context: Context, snapshot: CourseWidgetSnapshot, nowMs: Long) {
        val ids = installedIds(context)
        if (ids.isEmpty() || !snapshot.connected) {
            cancelAlarm(context)
            return
        }
        val nextMs = ids.toList().mapNotNull { id ->
            val config = CourseWidgetStore.readConfig(context, id)
            CourseWidgetLogic.evaluate(snapshot, config, nowMs).nextTransitionMs
        }.minOrNull()
        val alarm = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = alarmIntent(context)
        alarm.cancel(pending)
        if (nextMs == null || nextMs <= nowMs) return
        val safeAt = maxOf(nextMs, nowMs + 1_000L)
        try {
            if (alarm.canScheduleExactAlarms()) {
                alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, safeAt, pending)
            } else {
                alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, safeAt, pending)
            }
        } catch (_: SecurityException) {
            alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, safeAt, pending)
        }
    }

    private fun isSystemDark(context: Context): Boolean =
        (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    private fun resolveDarkSurface(context: Context, theme: CourseWidgetTheme): Boolean = when (theme) {
        CourseWidgetTheme.SYSTEM -> isSystemDark(context)
        CourseWidgetTheme.LIGHT -> false
        CourseWidgetTheme.DARK -> true
    }

    private fun resolveLightInk(darkSurface: Boolean, tone: CourseWidgetTextTone): Boolean = when (tone) {
        CourseWidgetTextTone.AUTO -> darkSurface
        CourseWidgetTextTone.LIGHT -> true
        CourseWidgetTextTone.DARK -> false
    }

    private fun buildResponsiveViews(
        context: Context,
        appWidgetId: Int,
        snapshot: CourseWidgetSnapshot,
        config: CourseWidgetConfig,
        nowMs: Long
    ): RemoteViews {
        val state = CourseWidgetLogic.evaluate(snapshot, config, nowMs)
        val compact = bindLayout(context, appWidgetId, R.layout.system_widget_course_compact, true, state, config, nowMs)
        val wide = bindLayout(context, appWidgetId, R.layout.system_widget_course_wide, false, state, config, nowMs)
        return if (Build.VERSION.SDK_INT >= 31) {
            RemoteViews(
                mapOf(
                    SizeF(110f, 110f) to compact,
                    SizeF(220f, 110f) to wide
                )
            )
        } else {
            wide
        }
    }

    private fun bindLayout(
        context: Context,
        appWidgetId: Int,
        layoutId: Int,
        compact: Boolean,
        state: CourseWidgetState,
        config: CourseWidgetConfig,
        nowMs: Long
    ): RemoteViews {
        val rv = RemoteViews(context.packageName, layoutId)
        val darkSurface = resolveDarkSurface(context, config.theme)
        val lightInk = resolveLightInk(darkSurface, config.textTone)

        val bgRgb = if (darkSurface) Color.rgb(0x1C, 0x1C, 0x1E) else Color.WHITE
        val ink = if (lightInk) Color.rgb(0xF5, 0xF5, 0xF7) else Color.rgb(0x1C, 0x1C, 0x1E)
        val muted = if (lightInk) Color.rgb(0xA8, 0xA8, 0xB0) else Color.rgb(0x6E, 0x6E, 0x73)
        val success = if (lightInk) Color.rgb(0x52, 0xD1, 0x8A) else Color.rgb(0x1F, 0x8E, 0x56)
        val warning = if (lightInk) Color.rgb(0xFF, 0xB3, 0x40) else Color.rgb(0xC9, 0x6A, 0x00)
        val accentColor = when (state.badgeAccent) {
            CourseWidgetAccent.SUCCESS -> success
            CourseWidgetAccent.WARNING -> warning
            CourseWidgetAccent.NEUTRAL -> muted
        }

        val alphaByte = (config.opacityPercent.coerceIn(0, 100) * 255) / 100
        if (alphaByte == 0) {
            rv.setViewVisibility(R.id.widget_bg, View.INVISIBLE)
        } else {
            rv.setViewVisibility(R.id.widget_bg, View.VISIBLE)
            rv.setInt(R.id.widget_bg, "setColorFilter", bgRgb)
            rv.setInt(R.id.widget_bg, "setImageAlpha", alphaByte)
        }

        rv.setInt(R.id.widget_dot, "setColorFilter", accentColor)
        rv.setTextViewText(R.id.widget_badge, state.badgeLabel)
        rv.setTextColor(R.id.widget_badge, if (state.badgeAccent == CourseWidgetAccent.NEUTRAL) muted else accentColor)

        rv.setTextViewText(R.id.widget_title, state.title)
        rv.setTextColor(R.id.widget_title, ink)

        rv.setTextViewText(R.id.widget_time, state.timeText)
        rv.setTextColor(R.id.widget_time, muted)

        if (!compact) {
            rv.setInt(R.id.widget_time_icon, "setColorFilter", muted)
        }

        val chronoTarget = state.chronometerTargetMs
        if (chronoTarget != null && chronoTarget > nowMs) {
            val baseElapsed = SystemClock.elapsedRealtime() + (chronoTarget - nowMs)
            rv.setViewVisibility(R.id.widget_countdown_row, View.VISIBLE)
            rv.setViewVisibility(R.id.widget_static_status, View.GONE)
            rv.setTextViewText(R.id.widget_countdown_prefix, state.countdownPrefix)
            rv.setTextColor(R.id.widget_countdown_prefix, accentColor)
            rv.setChronometer(R.id.widget_chronometer, baseElapsed, null, true)
            rv.setChronometerCountDown(R.id.widget_chronometer, true)
            rv.setTextColor(R.id.widget_chronometer, accentColor)
        } else if (state.staticStatusText.isNotBlank()) {
            rv.setViewVisibility(R.id.widget_countdown_row, View.GONE)
            rv.setViewVisibility(R.id.widget_static_status, View.VISIBLE)
            rv.setTextViewText(R.id.widget_static_status, state.staticStatusText)
            rv.setTextColor(R.id.widget_static_status, muted)
        } else {
            rv.setViewVisibility(R.id.widget_countdown_row, View.GONE)
            rv.setViewVisibility(R.id.widget_static_status, View.GONE)
        }

        if (state.roomText.isBlank()) {
            rv.setViewVisibility(R.id.widget_room_group, View.GONE)
            if (!compact) rv.setViewVisibility(R.id.widget_room_pill, View.GONE)
        } else if (!compact && state.roomChanged) {
            rv.setViewVisibility(R.id.widget_room_group, View.GONE)
            rv.setViewVisibility(R.id.widget_room_pill, View.VISIBLE)
            rv.setInt(R.id.widget_room_pill_bg, "setColorFilter", warning)
            rv.setInt(R.id.widget_room_pill_bg, "setImageAlpha", if (lightInk) 56 else 36)
            rv.setTextViewText(R.id.widget_room_pill_text, "换教室 · ${state.roomText}")
            rv.setTextColor(R.id.widget_room_pill_text, warning)
        } else {
            rv.setViewVisibility(R.id.widget_room_group, View.VISIBLE)
            if (!compact) {
                rv.setViewVisibility(R.id.widget_room_pill, View.GONE)
                rv.setInt(R.id.widget_room_icon, "setColorFilter", if (state.roomChanged) warning else muted)
            }
            val label = if (compact && state.roomChanged) "换 · ${state.roomText}" else state.roomText
            rv.setTextViewText(R.id.widget_room, label)
            rv.setTextColor(R.id.widget_room, if (state.roomChanged) warning else muted)
        }

        if (state.showProgress) {
            rv.setViewVisibility(R.id.widget_progress, View.VISIBLE)
            rv.setProgressBar(R.id.widget_progress, 100, state.progressPercent.coerceIn(0, 100), false)
            if (Build.VERSION.SDK_INT >= 31) {
                rv.setColorStateList(R.id.widget_progress, "setProgressTintList", ColorStateList.valueOf(success))
                rv.setColorStateList(
                    R.id.widget_progress,
                    "setProgressBackgroundTintList",
                    ColorStateList.valueOf(if (lightInk) 0x26FFFFFF else 0x1A000000)
                )
            }
        } else {
            rv.setViewVisibility(R.id.widget_progress, View.GONE)
        }

        val tapIntent = Intent(context, MainActivity::class.java)
            .setAction(reminderAction)
            .putExtra("destination", state.deepLinkRoute)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val tapPending = PendingIntent.getActivity(
            context,
            appWidgetId * 31 + state.deepLinkRoute.hashCode(),
            tapIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        rv.setOnClickPendingIntent(R.id.widget_root, tapPending)
        return rv
    }
}
