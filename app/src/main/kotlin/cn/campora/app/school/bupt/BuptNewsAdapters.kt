package cn.campora.app.school.bupt

import cn.campora.app.news.CampusNewsAuthScope
import cn.campora.app.news.CampusNewsAvailability
import cn.campora.app.news.CampusNewsNormalizer
import cn.campora.app.news.CampusNewsPage
import cn.campora.app.news.CampusNewsSourceAdapter
import cn.campora.app.news.CampusNewsSourceDescriptor
import cn.campora.app.news.CampusNewsSourceException
import cn.campora.app.news.CampusNewsSourceType
import cn.campora.app.news.CampusNewsSyncRequest
import cn.campora.app.news.NewsUrlSafetyValidator
import cn.campora.app.news.UrlValidationResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup

/** BUPT-specific public official notice source descriptors and Jsoup adapters.
 *  Strictly isolated in `cn.campora.app.school.bupt`; never referenced from common news or AI code.
 *  Never logs in, never bypasses campus intranet or anti-bot restrictions, and never fakes items. */
internal object BuptNewsSources {
    private const val SCHOOL_ID = "bupt"

    val jwc = CampusNewsSourceDescriptor(
        sourceId = "bupt_jwc",
        schoolId = SCHOOL_ID,
        name = "北邮教务部",
        type = CampusNewsSourceType.OFFICIAL_WEBSITE,
        enabled = true,
        authScope = CampusNewsAuthScope.PUBLIC
    )

    val xsc = CampusNewsSourceDescriptor(
        sourceId = "bupt_xsc",
        schoolId = SCHOOL_ID,
        name = "北邮学生处",
        type = CampusNewsSourceType.OFFICIAL_WEBSITE,
        enabled = true,
        authScope = CampusNewsAuthScope.PUBLIC
    )

    val hq = CampusNewsSourceDescriptor(
        sourceId = "bupt_hq",
        schoolId = SCHOOL_ID,
        name = "北邮后勤处",
        type = CampusNewsSourceType.OFFICIAL_WEBSITE,
        enabled = true,
        authScope = CampusNewsAuthScope.PUBLIC
    )

    val all: List<CampusNewsSourceDescriptor> = listOf(jwc, xsc, hq)

    fun adapters(http: OkHttpClient): List<CampusNewsSourceAdapter> = listOf(
        BuptOfficialSiteAdapter(http, jwc, "https://jwc.bupt.edu.cn/tzgg.htm", "jwc.bupt.edu.cn"),
        BuptOfficialSiteAdapter(http, xsc, "https://xsc.bupt.edu.cn/tzgg.htm", "xsc.bupt.edu.cn"),
        BuptOfficialSiteAdapter(http, hq, "https://hq.bupt.edu.cn/tzgg.htm", "hq.bupt.edu.cn")
    )
}

internal class BuptOfficialSiteAdapter(
    private val http: OkHttpClient,
    override val descriptor: CampusNewsSourceDescriptor,
    private val listUrl: String,
    private val allowedHost: String
) : CampusNewsSourceAdapter {

    override suspend fun fetch(request: CampusNewsSyncRequest): CampusNewsPage = withContext(Dispatchers.IO) {
        val check = NewsUrlSafetyValidator.validateHttpsUrl(listUrl, allowedHosts = setOf(allowedHost))
        if (check is UrlValidationResult.Invalid) {
            throw CampusNewsSourceException(CampusNewsAvailability.SOURCE_UNAVAILABLE, check.reason)
        }
        val safeUrl = (check as UrlValidationResult.Valid).normalizedUrl
        val req = Request.Builder()
            .url(safeUrl)
            .header("User-Agent", "Campora-Android-NewsReader/1.0")
            .get()
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw CampusNewsSourceException(
                    CampusNewsAvailability.SOURCE_UNAVAILABLE,
                    "${descriptor.name}暂不可访问（HTTP ${resp.code}），可能需要校内网络或稍后重试"
                )
            }
            val html = resp.body?.string().orEmpty()
            val items = parseNoticeList(html, safeUrl).take(request.pageSize.coerceIn(1, 50))
            if (items.isEmpty()) {
                throw CampusNewsSourceException(
                    CampusNewsAvailability.SOURCE_UNAVAILABLE,
                    "${descriptor.name}页面结构暂无法解析，可尝试手动导入链接或正文"
                )
            }
            CampusNewsPage(items = items)
        }
    }

    internal fun parseNoticeList(html: String, baseUrl: String) = buildList {
        val doc = Jsoup.parse(html, baseUrl)
        val links = doc.select("ul li a, .list li a, .news_list li a, table a")
        for (a in links) {
            val title = CampusNewsNormalizer.cleanText(a.attr("title").ifBlank { a.text() })
            if (title.length < 6) continue
            val href = a.absUrl("href").trim()
            if (href.isBlank() || !href.startsWith("https://")) continue
            val hostCheck = NewsUrlSafetyValidator.validateHttpsUrl(href, allowedHosts = setOf("bupt.edu.cn"))
            if (hostCheck is UrlValidationResult.Invalid) continue
            val rowText = CampusNewsNormalizer.cleanText(a.parent()?.text().orEmpty())
            val date = CampusNewsNormalizer.normalizeDate(rowText)
            add(
                CampusNewsNormalizer.normalizeItem(
                    schoolId = descriptor.schoolId,
                    source = descriptor,
                    title = title,
                    publisher = descriptor.name,
                    publishedAt = date,
                    sourceUrl = href,
                    summary = "",
                    body = null,
                    availability = CampusNewsAvailability.SUMMARY_ONLY
                )
            )
        }
    }.distinctBy { it.id }
}
