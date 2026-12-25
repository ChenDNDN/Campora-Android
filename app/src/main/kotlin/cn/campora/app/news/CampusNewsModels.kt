package cn.campora.app.news

/** Unified source classification for decoupled campus news aggregation.
 *  Adding a new source type requires only an adapter implementing [CampusNewsSourceAdapter]. */
internal enum class CampusNewsSourceType {
    OFFICIAL_WEBSITE,
    FEED,
    WECHAT_AUTHORIZED,
    COMPLIANT_THIRD_PARTY_API,
    USER_IMPORT
}

/** Availability state returned honestly when content cannot be retrieved or requires permission. */
internal enum class CampusNewsAvailability {
    AVAILABLE,
    SUMMARY_ONLY,
    UNAUTHORIZED,
    SOURCE_UNAVAILABLE,
    FETCH_FAILED
}

/** Access/authorization scope of a campus news source or item. */
internal enum class CampusNewsAuthScope {
    PUBLIC,
    CAMPUS_NETWORK,
    USER_AUTHORIZED,
    USER_IMPORTED
}

/** Descriptor for an independently registered, toggleable, and replaceable news source. */
internal data class CampusNewsSourceDescriptor(
    val sourceId: String,
    val schoolId: String,
    val name: String,
    val type: CampusNewsSourceType,
    val enabled: Boolean = true,
    val authScope: CampusNewsAuthScope = CampusNewsAuthScope.PUBLIC,
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

/** Normalized campus news record shared across adapters, caches, UI, and AI context builder. */
internal data class CampusNewsItem(
    val id: String,
    val schoolId: String,
    val sourceId: String,
    val sourceName: String,
    val sourceType: CampusNewsSourceType,
    val title: String,
    val publisher: String,
    val publishedAt: String,
    val sourceUrl: String,
    val summary: String,
    val body: String? = null,
    val fetchedAt: Long,
    val updatedAt: Long,
    val availability: CampusNewsAvailability,
    val authScope: CampusNewsAuthScope,
    val contentHash: String
)

/** Reserved incremental sync & pagination request contract. */
internal data class CampusNewsSyncRequest(
    val schoolId: String,
    val sinceCursor: String? = null,
    val pageSize: Int = 30,
    val forceRefresh: Boolean = false,
    val sourceIds: Set<String> = emptySet()
)

/** Standardized page returned by any [CampusNewsSourceAdapter]. */
internal data class CampusNewsPage(
    val items: List<CampusNewsItem>,
    val nextCursor: String? = null,
    val schemaVersion: Int = CampusNewsSourceDescriptor.CURRENT_SCHEMA_VERSION,
    val syncedAt: Long = System.currentTimeMillis()
)

/** Independent failure report so one broken source never blocks or corrupts other sources. */
internal data class SourceSyncError(
    val sourceId: String,
    val sourceName: String,
    val availability: CampusNewsAvailability,
    val message: String
)

/** Aggregated sync outcome across all enabled adapters for a school. */
internal data class CampusNewsSyncResult(
    val items: List<CampusNewsItem>,
    val errors: List<SourceSyncError>,
    val syncedAt: Long
)

/** Cached AI summary / briefing entry bound to specific source item IDs and generation time. */
internal data class CachedNewsSummary(
    val cacheKey: String,
    val schoolId: String,
    val scopeLabel: String,
    val coveredItemIds: List<String>,
    val content: String,
    val generatedAt: Long
)
