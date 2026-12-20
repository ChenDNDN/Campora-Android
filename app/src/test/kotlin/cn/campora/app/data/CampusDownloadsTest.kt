package cn.campora.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CampusDownloadsTest {
    @Test
    fun sessionChangeInvalidatesRetryAndPreservesFinishedFiles() {
        val item = CampusDownloadItem(
            "42", "notes.pdf", "application/pdf", "https://example.org/notes", "校内网页",
            requiresSession = true, referer = "https://example.org/", createdAtMs = 1L,
            status = DownloadStatus.DOWNLOADING
        )
        val cleared = item.withoutSession()
        assertEquals(DownloadStatus.CANCELLED, cleared.status)
        assertTrue(cleared.url.isEmpty() && cleared.referer.isEmpty())
        val saved = item.copy(status = DownloadStatus.COMPLETED, contentUri = "content://downloads/42")
        assertEquals(saved.contentUri, saved.withoutSession().contentUri)
        assertEquals(DownloadStatus.COMPLETED, saved.withoutSession().status)
    }

    @Test
    fun retryKeepsFinishedRecordAndReusesOnlyAnUnfinishedId() {
        val done = CampusDownloadItem("old", "notes.pdf", "application/pdf", "https://example.org/notes",
            "课程", contentUri = "content://downloads/42", createdAtMs = 1, status = DownloadStatus.COMPLETED)
        val fresh = done.retryItem("new", 2)
        assertEquals("new", fresh.id)
        assertEquals("", fresh.contentUri)
        assertEquals("content://downloads/42", done.contentUri)
        assertEquals("new", fresh.copy(status = DownloadStatus.FAILED).retryItem("third", 3).id)
    }

    @Test
    fun resolvesUtf8ContentDispositionAndFallbacks() {
        val name = CampusDownloadRules.resolveDownloadFileName(
            url = "https://ucloud.bupt.edu.cn/api/download?id=123",
            contentDisposition = "attachment; filename*=UTF-8''%E5%AE%9E%E9%AA%8C%E6%8A%A5%E5%91%8A.pdf",
            mimeType = "application/pdf"
        )
        assertEquals("实验报告.pdf", name)

        val quoted = CampusDownloadRules.resolveDownloadFileName(
            url = "https://mymob.bupt.edu.cn/file?a=1",
            contentDisposition = "attachment; filename=\"notice_2026.docx\"",
            mimeType = "application/octet-stream"
        )
        assertEquals("notice_2026.docx", quoted)

        val fallback = CampusDownloadRules.resolveDownloadFileName(
            url = "https://ucloud.bupt.edu.cn/res/1",
            contentDisposition = null,
            mimeType = "application/pdf",
            fallbackName = "作业要求"
        )
        assertEquals("作业要求.pdf", fallback)

        val percentInPlainFilename = CampusDownloadRules.resolveDownloadFileName(
            url = "https://apiucloud.bupt.edu.cn/blade-source/resource/download?resourceId=1",
            contentDisposition = "attachment; filename=\"%E5%AE%9E%E9%AA%8C%E6%8A%A5%E5%91%8A.pdf\"",
            mimeType = "application/pdf"
        )
        assertEquals("实验报告.pdf", percentInPlainFilename)

        val rfc5987WithLang = CampusDownloadRules.resolveDownloadFileName(
            url = "https://apiucloud.bupt.edu.cn/dl",
            contentDisposition = "attachment; filename*=UTF-8'zh-CN'C++%E7%BB%83%E4%B9%A0.pdf",
            mimeType = "application/pdf"
        )
        assertEquals("C++练习.pdf", rfc5987WithLang)

        val mojibakeHeader = String("实验报告.pdf".toByteArray(Charsets.UTF_8), Charsets.ISO_8859_1)
        val recoveredLatin1 = CampusDownloadRules.resolveDownloadFileName(
            url = "https://apiucloud.bupt.edu.cn/dl",
            contentDisposition = "attachment; filename=\"$mojibakeHeader\"",
            mimeType = "application/pdf"
        )
        assertEquals("实验报告.pdf", recoveredLatin1)

        val fallbackOverBrokenHeader = CampusDownloadRules.resolveDownloadFileName(
            url = "https://apiucloud.bupt.edu.cn/dl",
            contentDisposition = "attachment; filename=\"?????.pdf\"",
            mimeType = "application/pdf",
            fallbackName = "实验指导书.pdf"
        )
        assertEquals("实验指导书.pdf", fallbackOverBrokenHeader)
    }

    @Test
    fun sanitizesPathTraversalAndChecksSchemes() {
        assertEquals("download", CampusDownloadRules.sanitizeFileName(".."))
        assertFalse(CampusDownloadRules.sanitizeFileName("../../secret.pdf").contains('/'))
        assertFalse(CampusDownloadRules.sanitizeFileName("../../secret.pdf").contains('\\'))
        assertTrue(CampusDownloadRules.isAllowedDownloadUrl("https://ucloud.bupt.edu.cn/a.pdf"))
        assertFalse(CampusDownloadRules.isAllowedDownloadUrl("javascript:alert(1)"))
        assertTrue(CampusDownloadRules.isUnsupportedInlineUrl("blob:https://ucloud.bupt.edu.cn/uuid"))
        assertEquals("1.5 MB", CampusDownloadRules.formatBytes((1.5 * 1024 * 1024).toLong()))
    }
}
