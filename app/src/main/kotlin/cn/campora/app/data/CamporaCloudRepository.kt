package cn.campora.app.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

internal class CamporaCloudRepository(
    private val scope: CoroutineScope,
    private val client: CamporaCloudGateway = CamporaCloudClient(),
    context: Context? = null,
    private val clockMs: () -> Long = { System.nanoTime() / 1_000_000L }
) {
    private val appContext = context?.applicationContext
    private val prefs by lazy {
        appContext?.getSharedPreferences("campora_cloud_meta", Context.MODE_PRIVATE)
    }
    private val _state = MutableStateFlow(CamporaCloudMetaState())
    val state = _state.asStateFlow()
    @Volatile private var lastNoticesFetchMs = 0L
    @Volatile private var prefsLoaded = appContext == null
    private var noticesJob: Job? = null

    init {
        if (appContext != null) {
            scope.launch(Dispatchers.IO) {
                val saved = prefs?.getStringSet("dismissed_notice_ids", emptySet()).orEmpty().toSet()
                val cachedNotices = decodeNotices(prefs?.getString("cached_notices_json", null))
                val hasFetched = lastNoticesFetchMs > 0L
                val merged = _state.value.dismissedNoticeIds + saved
                val activeNotices = if (hasFetched) _state.value.notices else cachedNotices
                val finalIds = if (hasFetched) reconcileDismissed(activeNotices, merged) else merged
                prefsLoaded = true
                _state.value = _state.value.copy(
                    notices = activeNotices,
                    dismissedNoticeIds = finalIds
                )
                if (hasFetched && finalIds != saved) {
                    prefs?.edit()?.putStringSet("dismissed_notice_ids", finalIds)?.apply()
                }
            }
        }
    }

    private fun reconcileDismissed(items: List<CamporaCloudNotice>, dismissed: Set<String>): Set<String> {
        if (dismissed.isEmpty()) return emptySet()
        val activeKeys = items.filterNot { it.pinned }.mapTo(HashSet()) { it.dismissKey }
        return dismissed.intersect(activeKeys)
    }

    fun refreshStartup() {
        scope.launch {
            client.fetchAppVersion().onSuccess { info ->
                _state.value = _state.value.copy(versionInfo = info, versionError = "")
            }
        }
        refreshNoticesIfStale(minIntervalMs = 0L)
    }

    fun refreshNoticesIfStale(minIntervalMs: Long = 30_000L) {
        if (noticesJob?.isActive == true) return
        val now = clockMs()
        if (minIntervalMs > 0L && lastNoticesFetchMs > 0L && now - lastNoticesFetchMs < minIntervalMs) return
        noticesJob = scope.launch {
            client.fetchNotices().onSuccess { items ->
                lastNoticesFetchMs = clockMs()
                val cur = _state.value
                val nextDismissed = if (prefsLoaded) {
                    reconcileDismissed(items, cur.dismissedNoticeIds)
                } else {
                    cur.dismissedNoticeIds
                }
                _state.value = cur.copy(notices = items, dismissedNoticeIds = nextDismissed)
                if (appContext != null) {
                    val encoded = encodeNotices(items)
                    scope.launch(Dispatchers.IO) {
                        val editor = prefs?.edit()?.putString("cached_notices_json", encoded)
                        if (prefsLoaded && nextDismissed != cur.dismissedNoticeIds) {
                            editor?.putStringSet("dismissed_notice_ids", nextDismissed)
                        }
                        editor?.apply()
                    }
                }
            }
        }
    }

    fun checkVersionManually(onResult: (CamporaAppVersionInfo?, String) -> Unit = { _, _ -> }) {
        if (_state.value.checkingVersion) return
        _state.value = _state.value.copy(checkingVersion = true, versionError = "")
        scope.launch {
            client.fetchAppVersion()
                .onSuccess { info ->
                    _state.value = _state.value.copy(
                        versionInfo = info,
                        checkingVersion = false,
                        versionError = ""
                    )
                    onResult(info, "")
                }
                .onFailure {
                    val err = "暂时无法连接 Campora 服务器检查更新"
                    _state.value = _state.value.copy(checkingVersion = false, versionError = err)
                    onResult(null, err)
                }
        }
    }

    fun dismissNotice(id: String) {
        if (id.isBlank()) return
        val target = _state.value.notices.firstOrNull { it.id == id }
        if (target?.pinned == true) return
        val key = target?.dismissKey ?: id
        val next = _state.value.dismissedNoticeIds + key
        _state.value = _state.value.copy(dismissedNoticeIds = next)
        if (appContext != null) {
            scope.launch(Dispatchers.IO) {
                prefs?.edit()?.putStringSet("dismissed_notice_ids", next)?.apply()
            }
        }
    }

    private fun encodeNotices(items: List<CamporaCloudNotice>): String {
        val array = JSONArray()
        items.forEach { item ->
            array.put(
                JSONObject()
                    .put("id", item.id)
                    .put("title", item.title)
                    .put("content", item.content)
                    .put("level", item.level)
                    .put("pinned", item.pinned)
                    .put("published_at", item.publishedAtSec)
            )
        }
        return array.toString()
    }

    private fun decodeNotices(raw: String?): List<CamporaCloudNotice> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    val title = obj.optString("title").trim()
                    val content = obj.optString("content").trim()
                    if (id.isEmpty() || (title.isEmpty() && content.isEmpty())) continue
                    add(
                        CamporaCloudNotice(
                            id = id,
                            title = title,
                            content = content,
                            level = obj.optString("level", "info").ifBlank { "info" },
                            pinned = obj.optBoolean("pinned", false),
                            publishedAtSec = obj.optLong("published_at", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
