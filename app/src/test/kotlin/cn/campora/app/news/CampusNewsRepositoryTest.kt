package cn.campora.app.news

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CampusNewsRepositoryTest {
    @get:Rule val temp = TemporaryFolder()

    private class FakeAdapter(
        override val descriptor: CampusNewsSourceDescriptor,
        private val result: () -> CampusNewsPage
    ) : CampusNewsSourceAdapter {
        override suspend fun fetch(request: CampusNewsSyncRequest): CampusNewsPage = result()
    }

    private fun sampleItem(
        schoolId: String,
        source: CampusNewsSourceDescriptor,
        title: String,
        url: String,
        summary: String = "summary",
        date: String = "2026-12-25"
    ) = CampusNewsNormalizer.normalizeItem(
        schoolId = schoolId,
        source = source,
        title = title,
        publisher = source.name,
        publishedAt = date,
        sourceUrl = url,
        summary = summary
    )

    @Test
    fun isolatesFailingSourceAndMergesDeduplicates() = runBlocking {
        val okDesc = CampusNewsSourceDescriptor("s_ok", "demo", "官方源", CampusNewsSourceType.OFFICIAL_WEBSITE)
        val badDesc = CampusNewsSourceDescriptor("s_bad", "demo", "故障源", CampusNewsSourceType.FEED)
        val okItem1 = sampleItem("demo", okDesc, "通知一", "https://demo.edu.cn/1")
        val okItemDup = sampleItem("demo", okDesc, "通知一", "https://demo.edu.cn/1?utm_source=wechat")

        val registry = CampusNewsRegistry(
            http = OkHttpClient(),
            backendSyncEnabled = false,
            extraAdapterFactory = {
                listOf(
                    FakeAdapter(okDesc) { CampusNewsPage(listOf(okItem1, okItemDup)) },
                    FakeAdapter(badDesc) { throw CampusNewsSourceException(CampusNewsAvailability.SOURCE_UNAVAILABLE, "源不可用") }
                )
            }
        )
        val repo = CampusNewsRepository(temp.newFolder("news"), registry)
        val result = repo.sync("demo", forceRefresh = true)

        assertEquals(1, result.items.size)
        assertEquals("通知一", result.items.first().title)
        assertEquals(1, result.errors.size)
        assertEquals("s_bad", result.errors.first().sourceId)
    }

    @Test
    fun detectsContentUpdateAndCachesSummary() = runBlocking {
        val desc = CampusNewsSourceDescriptor("s1", "demo", "官方源", CampusNewsSourceType.OFFICIAL_WEBSITE)
        val registry = CampusNewsRegistry(OkHttpClient(), backendSyncEnabled = false)
        val repo = CampusNewsRepository(temp.newFolder("news2"), registry)

        val v1 = sampleItem("demo", desc, "竞赛通知", "https://demo.edu.cn/contest", summary = "初版")
        val v2 = sampleItem("demo", desc, "竞赛通知", "https://demo.edu.cn/contest", summary = "更新截止时间")
        val merged = repo.mergeItems(listOf(v1), listOf(v2))
        assertEquals(1, merged.size)
        assertEquals("更新截止时间", merged.first().summary)

        repo.saveCachedSummary(
            CachedNewsSummary("k1", "demo", "今日简报", listOf(v1.id), "缓存内容", 1234L)
        )
        assertEquals("缓存内容", repo.getCachedSummary("k1")?.content)
        repo.clearSummaryCache()
        assertTrue(repo.getCachedSummary("k1") == null)
    }

    @Test
    fun backendAdapterParsesVersionedJsonWithoutAiKey() {
        val adapter = CamporaBackendNewsAdapter(OkHttpClient(), "https://api.example.com", "demo", enabled = false)
        val json = """
            {
              "schema_version": 1,
              "synced_at": 1700000000000,
              "next_cursor": "c2",
              "items": [
                {
                  "school_id": "demo",
                  "source_id": "wx_1",
                  "source_name": "校团委公众号",
                  "source_type": "WECHAT_AUTHORIZED",
                  "title": "活动预告",
                  "publisher": "校团委",
                  "published_at": "2026-12-20",
                  "source_url": "https://example.com/wx/1",
                  "summary": "本周五举办",
                  "availability": "SUMMARY_ONLY",
                  "auth_scope": "USER_AUTHORIZED"
                }
              ]
            }
        """.trimIndent()
        val page = adapter.parseBackendPage(json, "demo")
        assertEquals(1, page.schemaVersion)
        assertEquals("c2", page.nextCursor)
        assertEquals(1, page.items.size)
        assertEquals(CampusNewsSourceType.WECHAT_AUTHORIZED, page.items.first().sourceType)
        assertEquals(CampusNewsAvailability.SUMMARY_ONLY, page.items.first().availability)
    }
}
