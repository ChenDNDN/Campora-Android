package cn.campora.app.news

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/** Reserved adapter for future centralized Campora backend campus-news sync (`/v1/campus-news`).
 *
 *  Privacy contract:
 *  - This adapter NEVER reads, receives, stores, or forwards any user AI API Key.
 *  - Disabled by default (`enabled = false`) until the backend centralized sync endpoint is deployed.
 *  - Supports versioned schema evolution via `X-Campora-News-Schema` header and response `schema_version`. */
internal class CamporaBackendNewsAdapter(
    private val http: OkHttpClient,
    private val apiBaseUrl: String,
    schoolId: String,
    enabled: Boolean = false
) : CampusNewsSourceAdapter {

    override val descriptor = CampusNewsSourceDescriptor(
        sourceId = "campora_cloud_$schoolId",
        schoolId = schoolId,
        name = "Campora 官方资讯同步",
        type = CampusNewsSourceType.COMPLIANT_THIRD_PARTY_API,
        enabled = enabled,
        authScope = CampusNewsAuthScope.PUBLIC,
        schemaVersion = CampusNewsSourceDescriptor.CURRENT_SCHEMA_VERSION
    )

    override suspend fun fetch(request: CampusNewsSyncRequest): CampusNewsPage = withContext(Dispatchers.IO) {
        if (!descriptor.enabled) {
            throw CampusNewsSourceException(
                CampusNewsAvailability.SOURCE_UNAVAILABLE,
                "后端集中资讯同步服务尚未启用"
            )
        }
        val base = apiBaseUrl.trimEnd('/') + "/v1/campus-news"
        val check = NewsUrlSafetyValidator.validateHttpsUrl(base)
        if (check is UrlValidationResult.Invalid) {
            throw CampusNewsSourceException(CampusNewsAvailability.FETCH_FAILED, check.reason)
        }
        val urlBuilder = base.toHttpUrlOrNull()?.newBuilder()
            ?.addQueryParameter("school", request.schoolId)
            ?.addQueryParameter("limit", request.pageSize.coerceIn(1, 100).toString())
            ?: throw CampusNewsSourceException(CampusNewsAvailability.FETCH_FAILED, "资讯接口地址无效")
        if (!request.sinceCursor.isNullOrBlank()) {
            urlBuilder.addQueryParameter("cursor", request.sinceCursor)
        }
        val req = Request.Builder()
            .url(urlBuilder.build())
            .header(SCHEMA_HEADER, CampusNewsSourceDescriptor.CURRENT_SCHEMA_VERSION.toString())
            .get()
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                val availability = if (resp.code == 401 || resp.code == 403) {
                    CampusNewsAvailability.UNAUTHORIZED
                } else {
                    CampusNewsAvailability.SOURCE_UNAVAILABLE
                }
                throw CampusNewsSourceException(availability, "资讯同步服务暂不可用（HTTP ${resp.code}）")
            }
            val raw = resp.body?.string().orEmpty()
            parseBackendPage(raw, request.schoolId)
        }
    }

    internal fun parseBackendPage(rawJson: String, fallbackSchoolId: String): CampusNewsPage {
        val root = JSONObject(rawJson)
        val schemaVersion = root.optInt("schema_version", CampusNewsSourceDescriptor.CURRENT_SCHEMA_VERSION)
        val nextCursor = root.optString("next_cursor").takeIf { it.isNotBlank() && it != "null" }
        val syncedAt = root.optLong("synced_at", System.currentTimeMillis())
        val arr = root.optJSONArray("items")
        val items = buildList {
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val title = obj.optString("title").trim()
                    if (title.isBlank()) continue
                    val sourceType = runCatching {
                        CampusNewsSourceType.valueOf(obj.optString("source_type").uppercase())
                    }.getOrDefault(CampusNewsSourceType.OFFICIAL_WEBSITE)
                    val availability = runCatching {
                        CampusNewsAvailability.valueOf(obj.optString("availability").uppercase())
                    }.getOrDefault(CampusNewsAvailability.AVAILABLE)
                    val authScope = runCatching {
                        CampusNewsAuthScope.valueOf(obj.optString("auth_scope").uppercase())
                    }.getOrDefault(CampusNewsAuthScope.PUBLIC)
                    val sourceDesc = CampusNewsSourceDescriptor(
                        sourceId = obj.optString("source_id", descriptor.sourceId),
                        schoolId = obj.optString("school_id", fallbackSchoolId),
                        name = obj.optString("source_name", descriptor.name),
                        type = sourceType,
                        authScope = authScope,
                        schemaVersion = schemaVersion
                    )
                    add(
                        CampusNewsNormalizer.normalizeItem(
                            schoolId = sourceDesc.schoolId,
                            source = sourceDesc,
                            title = title,
                            publisher = obj.optString("publisher", sourceDesc.name),
                            publishedAt = obj.optString("published_at"),
                            sourceUrl = obj.optString("source_url"),
                            summary = obj.optString("summary"),
                            body = obj.optString("body").takeIf { it.isNotBlank() && it != "null" },
                            availability = availability,
                            fetchedAt = syncedAt
                        )
                    )
                }
            }
        }
        return CampusNewsPage(items = items, nextCursor = nextCursor, schemaVersion = schemaVersion, syncedAt = syncedAt)
    }

    companion object {
        const val SCHEMA_HEADER = "X-Campora-News-Schema"
    }
}
