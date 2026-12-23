package cn.campora.app

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import cn.campora.app.widget.CourseGlanceWidget
import cn.campora.app.widget.CourseWidgetEngine
import cn.campora.app.widget.CourseWidgetStore
import cn.campora.app.widget.courseWidgetTickAction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class CourseWidgetProvider : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CourseGlanceWidget()

    override fun onReceive(context: Context, intent: Intent) {
        if (ownsWidgetBroadcast(intent.action)) refreshAsync(context)
        else super.onReceive(context, intent)
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        requestTick(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        appWidgetIds.forEach { CourseWidgetStore.deleteConfig(context, it) }
        requestTick(context)
    }

    // Glance owns the original pending result. Give alarm maintenance a separate delivery.
    private fun requestTick(context: Context) {
        context.sendBroadcast(Intent(context, CourseWidgetProvider::class.java).setAction(courseWidgetTickAction))
    }

    private fun refreshAsync(context: Context) {
        val pending = goAsync() ?: return
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                CourseWidgetEngine.tick(appContext)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                android.util.Log.w("CourseWidgetProvider", "Unable to refresh course widget")
            } finally {
                pending.finish()
            }
        }
    }
}

internal fun ownsWidgetBroadcast(action: String?): Boolean = when (action) {
    courseWidgetTickAction,
    Intent.ACTION_BOOT_COMPLETED,
    Intent.ACTION_TIME_CHANGED,
    Intent.ACTION_TIMEZONE_CHANGED,
    Intent.ACTION_MY_PACKAGE_REPLACED,
    android.app.AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> true
    else -> false
}
