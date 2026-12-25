package cn.campora.app.news

import java.net.URI
import java.security.MessageDigest
import java.util.Locale

/** Unified adapter contract implemented by official sites, RSS/Atom/JSON feeds,
 *  authorized WeChat data sources, compliant third-party APIs, and user imports. */
internal interface CampusNewsSourceAdapter {
    val descriptor: CampusNewsSourceDescriptor
    suspend fun fetch(request: CampusNewsSyncRequest): CampusNewsPage
}

/** Exception carrying an explicit [CampusNewsAvailability] status for independent source reporting. */
internal class CampusNewsSourceException(
    val availability: CampusNewsAvailability,
    message: String,
    cause: Throwable? = null
) : Exception(message, cause)

/** Deterministic normalization, deduplication IDs, and content hashing shared by all sources. */
internal object CampusNewsNormalizer {
    private val whitespace = Regex("\\s+")
    private val dateRegex = Regex("(\\d{4})[-/.年](\\d{1,2})[-/.月](\\d{1,2})")

    fun canonicalId(
        schoolId: String,
        sourceId: String,
        sourceUrl: String,
        title: String,
        publishedAt: String = ""
    ): String {
        val urlKey = normalizeUrlForKey(sourceUrl)
        val seed = if (urlKey.isNotBlank()) {
            "$schoolId|url|$urlKey"
        } else {
            "$schoolId|$sourceId|${cleanText(title).lowercase(Locale.ROOT)}|${normalizeDate(publishedAt)}"
        }
        return sha256Hex(seed).take(24)
    }

    fun contentHash(title: String, summary: String, body: String?): String =
        sha256Hex("${cleanText(title)}\n${cleanText(summary)}\n${cleanText(body.orEmpty())}")

    fun cleanText(raw: String): String =
        raw.replace('\u00A0', ' ').replace(whitespace, " ").trim()

    fun normalizeDate(raw: String): String {
        val match = dateRegex.find(raw) ?: return cleanText(raw).take(20)
        val (y, m, d) = match.destructured
        return "%s-%02d-%02d".format(Locale.ROOT, y, m.toInt(), d.toInt())
    }

    fun summarize(text: String, maxChars: Int = 180): String {
        val cleaned = cleanText(text)
        return if (cleaned.length <= maxChars) cleaned else cleaned.take(maxChars).trimEnd() + "…"
    }

    fun normalizeItem(
        schoolId: String,
        source: CampusNewsSourceDescriptor,
        title: String,
        publisher: String,
        publishedAt: String,
        sourceUrl: String,
        summary: String,
        body: String? = null,
        availability: CampusNewsAvailability = CampusNewsAvailability.AVAILABLE,
        fetchedAt: Long = System.currentTimeMillis()
    ): CampusNewsItem {
        val cleanTitle = cleanText(title)
        val cleanPublisher = cleanText(publisher).ifBlank { source.name }
        val cleanDate = normalizeDate(publishedAt)
        val cleanBody = body?.let { cleanMultiline(it) }?.takeIf { it.isNotBlank() }
        val cleanSummary = cleanText(summary).ifBlank { cleanBody?.let { summarize(it) }.orEmpty() }
        val id = canonicalId(schoolId, source.sourceId, sourceUrl, cleanTitle, cleanDate)
        val hash = contentHash(cleanTitle, cleanSummary, cleanBody)
        return CampusNewsItem(
            id = id,
            schoolId = schoolId,
            sourceId = source.sourceId,
            sourceName = source.name,
            sourceType = source.type,
            title = cleanTitle,
            publisher = cleanPublisher,
            publishedAt = cleanDate,
            sourceUrl = sourceUrl.trim(),
            summary = cleanSummary,
            body = cleanBody,
            fetchedAt = fetchedAt,
            updatedAt = fetchedAt,
            availability = availability,
            authScope = source.authScope,
            contentHash = hash
        )
    }

    fun cleanMultiline(raw: String): String =
        raw.lines()
            .map { cleanText(it) }
            .filter { it.isNotBlank() }
            .joinToString("\n")

    private fun normalizeUrlForKey(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return ""
        return runCatching {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase(Locale.ROOT).orEmpty()
            val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
            val path = uri.rawPath.orEmpty().trimEnd('/')
            val query = uri.rawQuery?.let { q ->
                q.split('&')
                    .filterNot { it.startsWith("utm_") || it.startsWith("from=") || it.startsWith("isappinstalled=") }
                    .sorted()
                    .joinToString("&")
            }.orEmpty()
            if (host.isBlank()) "" else "$scheme://$host$path${if (query.isNotBlank()) "?$query" else ""}"
        }.getOrDefault(trimmed.lowercase(Locale.ROOT))
    }

    internal fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return buildString(digest.size * 2) {
            for (b in digest) {
                val v = b.toInt() and 0xff
                append("0123456789abcdef"[v ushr 4])
                append("0123456789abcdef"[v and 0x0f])
            }
        }
    }
}
