package cn.campora.app.feature.downloads

import cn.campora.app.data.CampusDownloadsRepository

internal class CampusDownloadHandler(private val downloads: CampusDownloadsRepository) {
    private val source = downloads.sessionGeneration

    fun webDownloadHandler(sourceLabel:String): (String, String, String, String, Long, String, String) -> Unit =
        { url, ua, cd, mime, len, cookie, referer ->
            if (source == downloads.sessionGeneration) downloads.enqueue(
                url=url,
                sourceLabel=sourceLabel,
                contentDisposition=cd,
                mimeType=mime,
                cookieHeader=cookie,
                referer=referer,
                userAgent=ua,
                totalBytesHint=len
            )
        }
    val attachmentDownloadHandler: (String, String) -> Unit = download@{ url, name ->
        if (source != downloads.sessionGeneration) return@download
        val cookie=runCatching { android.webkit.CookieManager.getInstance().getCookie(url).orEmpty() }.getOrDefault("")
        downloads.enqueue(
            url=url,
            sourceLabel="作业附件",
            fallbackFileName=name,
            cookieHeader=cookie
        )
    }
}
