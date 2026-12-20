package cn.campora.app.widget

import org.json.JSONArray
import org.json.JSONObject

internal enum class CourseWidgetTheme(val id: String, val label: String) {
    SYSTEM("system", "跟随系统"),
    LIGHT("light", "浅色"),
    DARK("dark", "深色");

    companion object {
        fun fromId(value: String?): CourseWidgetTheme =
            entries.firstOrNull { it.id == value } ?: SYSTEM
    }
}

internal enum class CourseWidgetTextTone(val id: String, val label: String) {
    AUTO("auto", "自动"),
    LIGHT("light", "浅色文字"),
    DARK("dark", "深色文字");

    companion object {
        fun fromId(value: String?): CourseWidgetTextTone =
            entries.firstOrNull { it.id == value } ?: AUTO
    }
}

internal data class CourseWidgetConfig(
    val theme: CourseWidgetTheme = CourseWidgetTheme.SYSTEM,
    val opacityPercent: Int = 100,
    val textTone: CourseWidgetTextTone = CourseWidgetTextTone.AUTO,
    val showProgress: Boolean = true,
    val showCountdown: Boolean = true,
    val showTomorrow: Boolean = true,
    val hideCourseName: Boolean = false,
    val hideRoom: Boolean = false
) {
    fun normalized(): CourseWidgetConfig = copy(
        opacityPercent = opacityPercent.coerceIn(0, 100)
    )

    fun toJson(): JSONObject = JSONObject()
        .put("theme", theme.id)
        .put("opacity", opacityPercent.coerceIn(0, 100))
        .put("textTone", textTone.id)
        .put("showProgress", showProgress)
        .put("showCountdown", showCountdown)
        .put("showTomorrow", showTomorrow)
        .put("hideCourseName", hideCourseName)
        .put("hideRoom", hideRoom)

    companion object {
        fun fromJson(json: JSONObject?): CourseWidgetConfig {
            if (json == null) return CourseWidgetConfig()
            return CourseWidgetConfig(
                theme = CourseWidgetTheme.fromId(json.optString("theme")),
                opacityPercent = json.optInt("opacity", 100).coerceIn(0, 100),
                textTone = CourseWidgetTextTone.fromId(json.optString("textTone")),
                showProgress = json.optBoolean("showProgress", true),
                showCountdown = json.optBoolean("showCountdown", true),
                showTomorrow = json.optBoolean("showTomorrow", true),
                hideCourseName = json.optBoolean("hideCourseName", false),
                hideRoom = json.optBoolean("hideRoom", false)
            )
        }
    }
}

internal data class CourseWidgetLesson(
    val id: String,
    val name: String,
    val room: String,
    val startMs: Long,
    val endMs: Long
) {
    fun toJson(): JSONArray = JSONArray()
        .put(id.take(256))
        .put(name.take(128))
        .put(room.take(128))
        .put(startMs)
        .put(endMs)

    companion object {
        fun fromJson(array: JSONArray?): CourseWidgetLesson? {
            if (array == null || array.length() < 5) return null
            val name = array.optString(1).trim()
            val start = array.optLong(3, -1L)
            val end = array.optLong(4, -1L)
            if (name.isBlank() || start <= 0L || end <= start) return null
            return CourseWidgetLesson(
                id = array.optString(0).trim(),
                name = name,
                room = array.optString(2).trim(),
                startMs = start,
                endMs = end
            )
        }
    }
}

internal data class CourseWidgetSnapshot(
    val connected: Boolean = false,
    val schoolId: String = "",
    val scopeHash: String = "",
    val updatedAtMs: Long = 0L,
    val lessons: List<CourseWidgetLesson> = emptyList()
) {
    fun signature(): String = buildString {
        append(connected).append('|').append(schoolId).append('|').append(scopeHash).append('|')
        lessons.forEach {
            append(it.id).append(',').append(it.name).append(',').append(it.room)
                .append(',').append(it.startMs).append(',').append(it.endMs).append(';')
        }
    }

    fun toJson(): JSONObject {
        val list = JSONArray()
        lessons.forEach { list.put(it.toJson()) }
        return JSONObject()
            .put("connected", connected)
            .put("schoolId", schoolId)
            .put("scopeHash", scopeHash)
            .put("updatedAtMs", updatedAtMs)
            .put("lessons", list)
    }

    companion object {
        fun fromJson(json: JSONObject?): CourseWidgetSnapshot {
            if (json == null) return CourseWidgetSnapshot()
            val raw = json.optJSONArray("lessons")
            val lessons = if (raw == null) emptyList() else {
                (0 until raw.length()).mapNotNull { CourseWidgetLesson.fromJson(raw.optJSONArray(it)) }
                    .sortedBy { it.startMs }
            }
            return CourseWidgetSnapshot(
                connected = json.optBoolean("connected", false),
                schoolId = json.optString("schoolId"),
                scopeHash = json.optString("scopeHash"),
                updatedAtMs = json.optLong("updatedAtMs", 0L),
                lessons = lessons
            )
        }
    }
}

internal enum class CourseWidgetPhase {
    UNCONNECTED,
    IN_CLASS,
    BREAK,
    UPCOMING_TODAY,
    TOMORROW,
    UPCOMING_FUTURE,
    NO_MORE_COURSES
}

internal enum class CourseWidgetAccent {
    NEUTRAL,
    SUCCESS,
    WARNING
}

internal data class CourseWidgetState(
    val phase: CourseWidgetPhase,
    val lesson: CourseWidgetLesson? = null,
    val badgeLabel: String,
    val badgeAccent: CourseWidgetAccent,
    val title: String,
    val timeText: String,
    val roomText: String,
    val roomChanged: Boolean = false,
    val showProgress: Boolean = false,
    val progressPercent: Int = 0,
    val chronometerTargetMs: Long? = null,
    val countdownPrefix: String = "",
    val staticStatusText: String = "",
    val deepLinkRoute: String = "schedule",
    val nextTransitionMs: Long? = null
)
