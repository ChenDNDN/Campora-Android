package cn.campora.app.school.bupt

import cn.campora.app.data.text
import cn.campora.app.school.api.MobileQuery
import cn.campora.app.school.api.MobileAcademicState
import org.json.JSONArray
import org.json.JSONObject

/** Only projected academic results belong here. Session credentials live in a separate record. */
internal object MobileAcademicCache {
    fun encode(state: MobileAcademicState): JSONObject {
        val account = requireNotNull(state.account)
        require(account.isNotBlank())
        return JSONObject().apply {
            put("school", BuptSchoolProvider.school.id)
            put("account", account)
            put("schedule", state.schedule)
            put("grades", state.grades)
            put("exams", state.exams)
            put("rooms", JSONObject(state.rooms))
            put("refreshedAt", JSONObject(state.refreshedAt.mapKeys { it.key.name }))
            put("terms", JSONArray(state.terms))
            put("currentGradeTerm", state.currentGradeTerm)
            put("examReports", JSONObject(state.examReports))
        }
    }

    fun restore(data: JSONObject, account: String): MobileAcademicState? {
        if (account.isBlank() || data.text("school") != BuptSchoolProvider.school.id ||
            data.text("account") != account) return null

        fun cached(value: JSONObject?) = value?.let { JSONObject(it.toString()).put("mobileLive", false) }
        fun reports(key: String): Map<String, JSONObject> {
            val values = data.optJSONObject(key) ?: return emptyMap()
            return buildMap {
                for (id in values.keys()) cached(values.optJSONObject(id))?.let { put(id, it) }
            }
        }
        val terms = data.optJSONArray("terms")
        val restoredRefreshedAt = buildMap {
            val times = data.optJSONObject("refreshedAt")
            for (kind in MobileQuery.entries) {
                val time = times?.optLong(kind.name) ?: 0L
                if (time > 0L) put(kind, time)
            }
        }
        return MobileAcademicState(
            account = account,
            refreshedAt = restoredRefreshedAt,
            completedQueries = restoredRefreshedAt.keys,
            schedule = cached(data.optJSONObject("schedule")),
            grades = cached(data.optJSONObject("grades")),
            exams = cached(data.optJSONObject("exams")),
            rooms = reports("rooms").filterKeys { id -> BuptSchoolProvider.school.campuses.any { it.first == id } },
            examReports = reports("examReports"),
            terms = if (terms == null) emptyList() else List(terms.length()) { terms.getString(it) },
            currentGradeTerm = data.text("currentGradeTerm"),
            status = "已恢复上次同步结果"
        )
    }
}
