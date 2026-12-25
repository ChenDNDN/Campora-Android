package cn.campora.app.news

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

internal data class CampusNewsState(
    val schoolId: String = "none",
    val items: List<CampusNewsItem> = emptyList(),
    val sources: List<CampusNewsSourceDescriptor> = emptyList(),
    val errors: List<SourceSyncError> = emptyList(),
    val syncing: Boolean = false,
    val lastSyncedAt: Long = 0L
)

/** School-isolated campus news repository with incremental merge, content-hash update detection,
 *  atomic local JSON cache, per-source failure isolation, and AI summary caching.
 *  Strictly independent from AI provider clients and user API keys. */
internal class CampusNewsRepository(
    private val storageDir: File,
    private val registry: CampusNewsRegistry
) {
    private val mutex = Mutex()
    private val _state = MutableStateFlow(CampusNewsState())
    val state: StateFlow<CampusNewsState> = _state.asStateFlow()

    suspend fun loadSchool(schoolId: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val cached = readItems(schoolId)
            val descriptors = registry.resolveDescriptors(schoolId)
            _state.value = CampusNewsState(
                schoolId = schoolId,
                items = sortItems(cached),
                sources = descriptors,
                errors = emptyList(),
                syncing = false,
                lastSyncedAt = readMetaTimestamp(schoolId)
            )
        }
    }

    suspend fun sync(
        schoolId: String,
        onlySourceId: String? = null,
        forceRefresh: Boolean = false
    ): CampusNewsSyncResult = withContext(Dispatchers.IO) {
        val adapters = registry.resolveAdapters(schoolId).filter { adapter ->
            adapter.descriptor.type != CampusNewsSourceType.USER_IMPORT &&
                (onlySourceId == null || adapter.descriptor.sourceId == onlySourceId)
        }
        val descriptors = registry.resolveDescriptors(schoolId)
        _state.value = _state.value.copy(schoolId = schoolId, sources = descriptors, syncing = true)

        val request = CampusNewsSyncRequest(
            schoolId = schoolId,
            forceRefresh = forceRefresh,
            sourceIds = onlySourceId?.let { setOf(it) }.orEmpty()
        )
        val errors = mutableListOf<SourceSyncError>()
        val fetched = mutableListOf<CampusNewsItem>()

        supervisorScope {
            val jobs = adapters.map { adapter ->
                async {
                    try {
                        val page = adapter.fetch(request)
                        Result.success(adapter.descriptor to page)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: CampusNewsSourceException) {
                        Result.failure(e)
                    } catch (e: Throwable) {
                        Result.failure(
                            CampusNewsSourceException(
                                CampusNewsAvailability.FETCH_FAILED,
                                e.message ?: "获取失败，请稍后重试",
                                e
                            )
                        )
                    }
                }
            }
            val results = jobs.awaitAll()
            results.forEachIndexed { idx, res ->
                val desc = adapters[idx].descriptor
                res.onSuccess { (_, page) ->
                    fetched.addAll(page.items)
                }.onFailure { err ->
                    val typed = err as? CampusNewsSourceException
                    errors.add(
                        SourceSyncError(
                            sourceId = desc.sourceId,
                            sourceName = desc.name,
                            availability = typed?.availability ?: CampusNewsAvailability.FETCH_FAILED,
                            message = typed?.message ?: "暂不可用"
                        )
                    )
                }
            }
        }

        val now = System.currentTimeMillis()
        mutex.withLock {
            val existing = readItems(schoolId)
            val merged = mergeItems(existing, fetched)
            writeItems(schoolId, merged, now)
            val remainingErrors = if (onlySourceId != null) {
                _state.value.errors.filterNot { it.sourceId == onlySourceId } + errors
            } else errors
            _state.value = CampusNewsState(
                schoolId = schoolId,
                items = merged,
                sources = descriptors,
                errors = remainingErrors,
                syncing = false,
                lastSyncedAt = now
            )
            CampusNewsSyncResult(items = merged, errors = remainingErrors, syncedAt = now)
        }
    }

    suspend fun importText(
        schoolId: String,
        title: String,
        body: String,
        sourceName: String = "手动导入",
        sourceUrl: String = ""
    ): CampusNewsItem = withContext(Dispatchers.IO) {
        val item = registry.userImportAdapter(schoolId).importText(title, body, sourceName, sourceUrl)
        upsertManualItem(schoolId, item)
        item
    }

    suspend fun importFromUrl(schoolId: String, rawUrl: String): Result<CampusNewsItem> = withContext(Dispatchers.IO) {
        val res = registry.userImportAdapter(schoolId).importFromUrl(rawUrl)
        res.onSuccess { item -> upsertManualItem(schoolId, item) }
        res
    }

    suspend fun deleteItem(schoolId: String, itemId: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val remaining = readItems(schoolId).filterNot { it.id == itemId }
            writeItems(schoolId, remaining, readMetaTimestamp(schoolId))
            if (_state.value.schoolId == schoolId) {
                _state.value = _state.value.copy(items = remaining)
            }
        }
    }

    suspend fun getCachedSummary(cacheKey: String): CachedNewsSummary? = withContext(Dispatchers.IO) {
        mutex.withLock { readSummaryCache()[cacheKey] }
    }

    suspend fun saveCachedSummary(summary: CachedNewsSummary) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val map = readSummaryCache().toMutableMap()
            map[summary.cacheKey] = summary
            // Keep bounded cache size.
            val trimmed = map.values.sortedByDescending { it.generatedAt }.take(MAX_CACHED_SUMMARIES)
            writeSummaryCache(trimmed)
        }
    }

    suspend fun clearSummaryCache() = withContext(Dispatchers.IO) {
        mutex.withLock { summaryCacheFile().delete() }
    }

    private suspend fun upsertManualItem(schoolId: String, item: CampusNewsItem) {
        mutex.withLock {
            val merged = mergeItems(readItems(schoolId), listOf(item))
            val ts = readMetaTimestamp(schoolId).takeIf { it > 0L } ?: System.currentTimeMillis()
            writeItems(schoolId, merged, ts)
            if (_state.value.schoolId == schoolId) {
                _state.value = _state.value.copy(items = merged)
            }
        }
    }

    internal fun mergeItems(existing: List<CampusNewsItem>, incoming: List<CampusNewsItem>): List<CampusNewsItem> {
        val byId = LinkedHashMap<String, CampusNewsItem>()
        existing.forEach { byId[it.id] = it }
        for (item in incoming) {
            val prev = byId[item.id]
            if (prev == null) {
                byId[item.id] = item
            } else if (prev.contentHash != item.contentHash || prev.body.isNullOrBlank() && !item.body.isNullOrBlank()) {
                byId[item.id] = item.copy(
                    fetchedAt = prev.fetchedAt,
                    updatedAt = item.fetchedAt
                )
            }
        }
        return sortItems(byId.values.toList()).take(MAX_ITEMS_PER_SCHOOL)
    }

    private fun sortItems(items: List<CampusNewsItem>): List<CampusNewsItem> =
        items.sortedWith(compareByDescending<CampusNewsItem> { it.publishedAt }.thenByDescending { it.updatedAt })

    private fun schoolFile(schoolId: String): File {
        val safe = schoolId.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "none" }
        return File(storageDir, "$safe.json")
    }

    private fun summaryCacheFile(): File = File(storageDir, "summary_cache.json")

    private fun readItems(schoolId: String): List<CampusNewsItem> = runCatching {
        val file = schoolFile(schoolId)
        if (!file.exists()) return emptyList()
        val root = JSONObject(file.readText(Charsets.UTF_8))
        val arr = root.optJSONArray("items") ?: return emptyList()
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                add(itemFromJson(obj))
            }
        }
    }.getOrDefault(emptyList())

    private fun readMetaTimestamp(schoolId: String): Long = runCatching {
        val file = schoolFile(schoolId)
        if (!file.exists()) return 0L
        JSONObject(file.readText(Charsets.UTF_8)).optLong("syncedAt", 0L)
    }.getOrDefault(0L)

    private fun writeItems(schoolId: String, items: List<CampusNewsItem>, syncedAt: Long) {
        storageDir.mkdirs()
        val root = JSONObject()
            .put("schemaVersion", CampusNewsSourceDescriptor.CURRENT_SCHEMA_VERSION)
            .put("syncedAt", syncedAt)
            .put("items", JSONArray().apply { items.forEach { put(itemToJson(it)) } })
        atomicWrite(schoolFile(schoolId), root.toString())
    }

    private fun readSummaryCache(): Map<String, CachedNewsSummary> = runCatching {
        val file = summaryCacheFile()
        if (!file.exists()) return emptyMap()
        val arr = JSONArray(file.readText(Charsets.UTF_8))
        buildMap {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val key = obj.optString("cacheKey")
                if (key.isBlank()) continue
                val ids = obj.optJSONArray("coveredItemIds")?.let { a ->
                    (0 until a.length()).map { a.optString(it) }
                }.orEmpty()
                put(
                    key,
                    CachedNewsSummary(
                        cacheKey = key,
                        schoolId = obj.optString("schoolId"),
                        scopeLabel = obj.optString("scopeLabel"),
                        coveredItemIds = ids,
                        content = obj.optString("content"),
                        generatedAt = obj.optLong("generatedAt", 0L)
                    )
                )
            }
        }
    }.getOrDefault(emptyMap())

    private fun writeSummaryCache(entries: List<CachedNewsSummary>) {
        storageDir.mkdirs()
        val arr = JSONArray().apply {
            entries.forEach { s ->
                put(
                    JSONObject()
                        .put("cacheKey", s.cacheKey)
                        .put("schoolId", s.schoolId)
                        .put("scopeLabel", s.scopeLabel)
                        .put("coveredItemIds", JSONArray(s.coveredItemIds))
                        .put("content", s.content)
                        .put("generatedAt", s.generatedAt)
                )
            }
        }
        atomicWrite(summaryCacheFile(), arr.toString())
    }

    private fun itemToJson(item: CampusNewsItem): JSONObject = JSONObject()
        .put("id", item.id)
        .put("schoolId", item.schoolId)
        .put("sourceId", item.sourceId)
        .put("sourceName", item.sourceName)
        .put("sourceType", item.sourceType.name)
        .put("title", item.title)
        .put("publisher", item.publisher)
        .put("publishedAt", item.publishedAt)
        .put("sourceUrl", item.sourceUrl)
        .put("summary", item.summary)
        .put("body", item.body ?: JSONObject.NULL)
        .put("fetchedAt", item.fetchedAt)
        .put("updatedAt", item.updatedAt)
        .put("availability", item.availability.name)
        .put("authScope", item.authScope.name)
        .put("contentHash", item.contentHash)

    private fun itemFromJson(obj: JSONObject): CampusNewsItem = CampusNewsItem(
        id = obj.optString("id"),
        schoolId = obj.optString("schoolId"),
        sourceId = obj.optString("sourceId"),
        sourceName = obj.optString("sourceName"),
        sourceType = runCatching { CampusNewsSourceType.valueOf(obj.optString("sourceType")) }
            .getOrDefault(CampusNewsSourceType.OFFICIAL_WEBSITE),
        title = obj.optString("title"),
        publisher = obj.optString("publisher"),
        publishedAt = obj.optString("publishedAt"),
        sourceUrl = obj.optString("sourceUrl"),
        summary = obj.optString("summary"),
        body = obj.optString("body").takeIf { it.isNotBlank() && it != "null" },
        fetchedAt = obj.optLong("fetchedAt", 0L),
        updatedAt = obj.optLong("updatedAt", 0L),
        availability = runCatching { CampusNewsAvailability.valueOf(obj.optString("availability")) }
            .getOrDefault(CampusNewsAvailability.AVAILABLE),
        authScope = runCatching { CampusNewsAuthScope.valueOf(obj.optString("authScope")) }
            .getOrDefault(CampusNewsAuthScope.PUBLIC),
        contentHash = obj.optString("contentHash")
    )

    private fun atomicWrite(target: File, content: String) {
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(content, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(content, Charsets.UTF_8)
            tmp.delete()
        }
    }

    companion object {
        private const val MAX_ITEMS_PER_SCHOOL = 200
        private const val MAX_CACHED_SUMMARIES = 40
    }
}
