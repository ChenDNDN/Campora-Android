package cn.campora.app.widget

import android.content.Context
import org.json.JSONObject

internal object CourseWidgetStore {
    private const val PREFS_NAME = "course_widget_v1"
    private const val KEY_SNAPSHOT = "snapshot"
    private const val KEY_DEFAULT_CONFIG = "config_default"
    private const val KEY_CONFIG_PREFIX = "config_"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun readSnapshot(context: Context): CourseWidgetSnapshot {
        val raw = prefs(context).getString(KEY_SNAPSHOT, null) ?: return CourseWidgetSnapshot()
        return runCatching { CourseWidgetSnapshot.fromJson(JSONObject(raw)) }
            .getOrDefault(CourseWidgetSnapshot())
    }

    fun writeSnapshot(context: Context, snapshot: CourseWidgetSnapshot): Boolean {
        val existing = readSnapshot(context)
        if (existing.signature() == snapshot.signature()) return false
        prefs(context).edit().putString(KEY_SNAPSHOT, snapshot.toJson().toString()).apply()
        return true
    }

    fun clearSnapshot(context: Context) {
        prefs(context).edit().remove(KEY_SNAPSHOT).apply()
    }

    fun readDefaultConfig(context: Context): CourseWidgetConfig {
        val raw = prefs(context).getString(KEY_DEFAULT_CONFIG, null) ?: return CourseWidgetConfig()
        return runCatching { CourseWidgetConfig.fromJson(JSONObject(raw)) }
            .getOrDefault(CourseWidgetConfig())
    }

    fun writeDefaultConfig(context: Context, config: CourseWidgetConfig) {
        prefs(context).edit().putString(KEY_DEFAULT_CONFIG, config.normalized().toJson().toString()).apply()
    }

    fun readConfig(context: Context, appWidgetId: Int): CourseWidgetConfig {
        val p = prefs(context)
        val raw = p.getString(KEY_CONFIG_PREFIX + appWidgetId, null) ?: return readDefaultConfig(context)
        return runCatching { CourseWidgetConfig.fromJson(JSONObject(raw)) }
            .getOrDefault(readDefaultConfig(context))
    }

    fun writeConfig(context: Context, appWidgetId: Int, config: CourseWidgetConfig) {
        prefs(context).edit()
            .putString(KEY_CONFIG_PREFIX + appWidgetId, config.normalized().toJson().toString())
            .apply()
    }

    fun deleteConfig(context: Context, appWidgetId: Int) {
        prefs(context).edit().remove(KEY_CONFIG_PREFIX + appWidgetId).apply()
    }
}
