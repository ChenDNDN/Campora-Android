package cn.campora.app.news

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.time.LocalDate

/** Handles user-initiated article imports (pasted public URL, pasted text, or Android share intent).
 *  Never simulates WeChat login, never bypasses CAPTCHAs or anti-bot gates, and never fakes content. */
internal class UserImportNewsAdapter(
    private val http: OkHttpClient,
    schoolId: String
) : CampusNewsSourceAdapter {

    override val descriptor = CampusNewsSourceDescriptor(
        sourceId = "user_import",
        schoolId = schoolId,
        name = "手动导入",
        type = CampusNewsSourceType.USER_IMPORT,
        enabled = true,
        authScope = CampusNewsAuthScope.USER_IMPORTED
    )

    /** User imports are pushed explicitly rather than polled during bulk sync. */
    override suspend fun fetch(request: CampusNewsSyncRequest): CampusNewsPage =
        CampusNewsPage(items = emptyList(), nextCursor = null)

    fun importText(
        title: String,
        body: String,
        sourceName: String = "用户导入",
        sourceUrl: String = "",
        publishedAt: String = LocalDate.now().toString()
    ): CampusNewsItem {
        val cleanTitle = CampusNewsNormalizer.cleanText(title).ifBlank {
            CampusNewsNormalizer.summarize(body, 28).ifBlank { "导入文章" }
        }
        val desc = descriptor.copy(name = sourceName.ifBlank { "手动导入" })
        return CampusNewsNormalizer.normalizeItem(
            schoolId = descriptor.schoolId,
            source = desc,
            title = cleanTitle,
            publisher = desc.name,
            publishedAt = publishedAt,
            sourceUrl = sourceUrl.trim(),
            summary = CampusNewsNormalizer.summarize(body),
            body = body,
            availability = CampusNewsAvailability.AVAILABLE
        )
    }

    suspend fun importFromUrl(rawUrl: String): Result<CampusNewsItem> = withContext(Dispatchers.IO) {
        runCatching {
            val validation = NewsUrlSafetyValidator.validateHttpsUrl(rawUrl, resolveDns = true)
            if (validation is UrlValidationResult.Invalid) {
                throw CampusNewsSourceException(CampusNewsAvailability.FETCH_FAILED, validation.reason)
            }
            val safeUrl = (validation as UrlValidationResult.Valid).normalizedUrl
            val req = Request.Builder()
                .url(safeUrl)
                .header("User-Agent", "Campora-Android-NewsReader/1.0")
                .get()
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw CampusNewsSourceException(
                        CampusNewsAvailability.FETCH_FAILED,
                        "页面访问失败（HTTP ${resp.code}），请尝试直接粘贴正文"
                    )
                }
                val bytes = resp.body?.bytes() ?: ByteArray(0)
                if (bytes.size > MAX_HTML_BYTES) {
                    throw CampusNewsSourceException(
                        CampusNewsAvailability.FETCH_FAILED,
                        "页面内容过大，请直接粘贴文章正文"
                    )
                }
                val html = String(bytes, Charsets.UTF_8)
                parseHtmlArticle(html, safeUrl)
            }
        }
    }

    internal fun parseHtmlArticle(html: String, safeUrl: String): CampusNewsItem {
        val doc = Jsoup.parse(html, safeUrl)
        doc.select("script, style, noscript, iframe, nav, footer, header").remove()
        val metaTitle = doc.selectFirst("meta[property=og:title]")?.attr("content").orEmpty()
        val wechatTitle = doc.selectFirst("#activity-name")?.text().orEmpty()
        val title = listOf(wechatTitle, metaTitle, doc.title())
            .map { CampusNewsNormalizer.cleanText(it) }
            .firstOrNull { it.isNotBlank() }
            ?: "导入网页"
        val publisher = listOf(
            doc.selectFirst("#js_name")?.text().orEmpty(),
            doc.selectFirst("meta[property=og:site_name]")?.attr("content").orEmpty(),
            doc.selectFirst("meta[name=author]")?.attr("content").orEmpty()
        ).map { CampusNewsNormalizer.cleanText(it) }
            .firstOrNull { it.isNotBlank() }
            ?: "网页导入"
        val contentNode = doc.selectFirst("#js_content")
            ?: doc.selectFirst("article")
            ?: doc.selectFirst("main")
            ?: doc.body()
        val bodyText = contentNode?.let { node ->
            node.select("p, li, h1, h2, h3, h4, blockquote")
                .map { CampusNewsNormalizer.cleanText(it.text()) }
                .filter { it.isNotBlank() }
                .joinToString("\n")
                .ifBlank { CampusNewsNormalizer.cleanText(node.text()) }
        }.orEmpty()
        if (bodyText.length < 20) {
            throw CampusNewsSourceException(
                CampusNewsAvailability.SUMMARY_ONLY,
                "未能自动提取正文（可能受访问限制或需 JS 渲染），请直接粘贴正文导入"
            )
        }
        val desc = descriptor.copy(name = publisher)
        return CampusNewsNormalizer.normalizeItem(
            schoolId = descriptor.schoolId,
            source = desc,
            title = title,
            publisher = publisher,
            publishedAt = LocalDate.now().toString(),
            sourceUrl = safeUrl,
            summary = CampusNewsNormalizer.summarize(bodyText),
            body = bodyText.take(MAX_BODY_CHARS),
            availability = CampusNewsAvailability.AVAILABLE
        )
    }

    companion object {
        private const val MAX_HTML_BYTES = 1024 * 1024 // 1 MB safety limit
        private const val MAX_BODY_CHARS = 12_000
    }
}
