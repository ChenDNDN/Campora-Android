package cn.campora.app.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import cn.campora.app.CourseWidgetProvider
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

internal const val courseWidgetTickAction = "cn.campora.app.ACTION_COURSE_WIDGET_TICK"

internal object CourseWidgetEngine {
    private val lock = Mutex()
    private val widget = CourseGlanceWidget()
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
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            lock.withLock {
                val manager = GlanceAppWidgetManager(appContext)
                val glanceId = runCatching { manager.getGlanceIdBy(appWidgetId) }.getOrNull()
                if (glanceId != null) {
                    widget.update(appContext, glanceId)
                } else {
                    widget.updateAll(appContext)
                }
                scheduleNextAlarm(appContext, CourseWidgetStore.readSnapshot(appContext), System.currentTimeMillis())
            }
        }
    }

    fun renderAllNow(context: Context) {
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            tick(appContext)
        }
    }

    private suspend fun refreshLocked(context: Context, snapshot: CourseWidgetSnapshot) {
        val ids = installedIds(context)
        val nowMs = System.currentTimeMillis()
        if (ids.isEmpty()) {
            cancelAlarm(context)
            return
        }
        widget.updateAll(context)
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
}
