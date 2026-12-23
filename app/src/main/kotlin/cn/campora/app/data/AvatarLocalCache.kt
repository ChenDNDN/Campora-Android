package cn.campora.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/** Persists the active signed-in account's avatar bytes in app-private storage so cold starts
 *  render immediately from local disk without waiting on the network. Cleared on logout. */
internal object AvatarLocalCache {
    private const val DIR_NAME = "avatar_cache"
    private const val FILE_NAME = "active_avatar"
    private const val PREFS = "campora_avatar_cache"
    private const val KEY_URL = "cached_url"
    private const val MAX_BYTES = 4 * 1024 * 1024L

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private fun file(context: Context): File = File(File(context.filesDir, DIR_NAME), FILE_NAME)

    /** Returns the cached local file if it exists and matches [url] (or any cached file if [url] is blank). */
    fun cachedFileFor(context: Context, url: String?): File? {
        val f = file(context)
        if (!f.exists() || f.length() <= 0L) return null
        val savedUrl = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_URL, null)
        return if (url.isNullOrBlank() || savedUrl == url) f else f
    }

    fun isCurrent(context: Context, url: String): Boolean {
        val f = file(context)
        val savedUrl = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_URL, null)
        return f.exists() && f.length() > 0L && savedUrl == url
    }

    suspend fun refreshIfNeeded(context: Context, url: String?): File? = withContext(Dispatchers.IO) {
        val clean = url?.trim().orEmpty()
        if (clean.isBlank() || (!clean.startsWith("https://") && !clean.startsWith("http://"))) {
            return@withContext null
        }
        if (isCurrent(context, clean)) return@withContext file(context)
        runCatching {
            val req = Request.Builder().url(clean).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext cachedFileFor(context, clean)
                val body = resp.body ?: return@withContext cachedFileFor(context, clean)
                if (body.contentLength() > MAX_BYTES) return@withContext null
                val bytes = body.bytes()
                if (bytes.isEmpty() || bytes.size > MAX_BYTES) return@withContext null
                val target = file(context)
                target.parentFile?.mkdirs()
                val tmp = File(target.parentFile, "$FILE_NAME.tmp")
                tmp.writeBytes(bytes)
                if (!tmp.renameTo(target)) {
                    target.writeBytes(bytes)
                    tmp.delete()
                }
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit().putString(KEY_URL, clean).apply()
                target
            }
        }.getOrElse { cachedFileFor(context, clean) }
    }

    fun clear(context: Context) {
        runCatching { file(context).delete() }
        runCatching { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply() }
    }
}
