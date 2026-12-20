package cn.campora.app.school.api

import org.json.JSONArray
import org.json.JSONObject

internal data class LearningResource(
    val id: String,
    val name: String
) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("name", name)

    companion object {
        fun fromJson(o: JSONObject): LearningResource? {
            val id = o.optString("id").trim().ifBlank { o.optString("resourceId").trim() }
            val name = o.optString("name").trim().ifBlank { o.optString("resourceName").trim() }
            if (name.isBlank()) return null
            return LearningResource(id, name)
        }
    }
}

internal data class LearningCourse(
    val id: String,
    val name: String,
    val teachers: String
) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("name", name).put("teachers", teachers)
    companion object {
        fun fromJson(o: JSONObject): LearningCourse? {
            val id = o.optString("id").trim()
            val name = o.optString("name").trim()
            if (id.isBlank() || name.isBlank()) return null
            return LearningCourse(id, name, o.optString("teachers").trim())
        }
    }
}

internal data class LearningAssignment(
    val id: String,
    val siteId: String,
    val course: String,
    val title: String,
    val due: String,
    val status: String,
    val chapter: String = "",
    val content: String = "",
    val resources: List<String> = emptyList(),
    val resourceLinks: List<LearningResource> = emptyList()
) {
    fun toSnapshotItem(): JSONObject = JSONObject()
        .put("id", id)
        .put("siteId", siteId)
        .put("course", course)
        .put("title", title)
        .put("due", due)
        .put("status", status)
        .put("chapter", chapter)
        .put("content", content)
        .put("resources", JSONArray(resources))
        .apply {
            if (resourceLinks.isNotEmpty()) {
                put("resourceLinks", JSONArray().apply { resourceLinks.forEach { put(it.toJson()) } })
            }
        }

    companion object {
        fun fromSnapshotItem(o: JSONObject): LearningAssignment? {
            val id = o.optString("id").trim()
            val title = o.optString("title").trim()
            if (id.isBlank() || title.isBlank()) return null
            val resArr = o.optJSONArray("resources")
            val resList = if (resArr == null) emptyList() else (0 until resArr.length()).mapNotNull {
                resArr.optString(it).trim().takeIf { s -> s.isNotEmpty() }
            }
            val linkArr = o.optJSONArray("resourceLinks")
            val links = if (linkArr == null) emptyList() else (0 until linkArr.length()).mapNotNull {
                linkArr.optJSONObject(it)?.let(LearningResource::fromJson)
            }
            return LearningAssignment(
                id = id,
                siteId = o.optString("siteId").trim(),
                course = o.optString("course").trim(),
                title = title,
                due = o.optString("due").trim(),
                status = o.optString("status").trim(),
                chapter = o.optString("chapter").trim(),
                content = o.optString("content").trim(),
                resources = resList,
                resourceLinks = links
            )
        }
    }
}

internal data class LearningAssignmentDetail(
    val id: String,
    val content: String,
    val comment: String = "",
    val score: String = "",
    val resources: List<String> = emptyList(),
    val resourceLinks: List<LearningResource> = emptyList()
)

internal data class AssignmentState(
    val account: String? = null,
    val configured: Boolean = true,
    val busy: Boolean = false,
    val status: String = "",
    val courses: List<LearningCourse> = emptyList(),
    val assignments: List<LearningAssignment> = emptyList(),
    val fetchedAt: String = "",
    val details: Map<String, LearningAssignmentDetail> = emptyMap(),
    val loadingDetailIds: Set<String> = emptySet()
)
