package cn.campora.app.feature.ai

import cn.campora.app.news.NewsUrlSafetyValidator
import cn.campora.app.news.UrlValidationResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URI
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Wire-protocol abstraction so future Anthropic / Gemini adapters plug in without touching UI. */
internal interface AiProviderClient {
    fun streamChat(
        baseUrl: String,
        apiKey: String,
        model: String,
        messages: List<Pair<AiMessageRole, String>>
    ): Flow<AiStreamChunk>

    suspend fun testConnection(baseUrl: String, apiKey: String, model: String): AiDiagnosticResult

    suspend fun listModels(baseUrl: String, apiKey: String): Result<List<String>>

    suspend fun completeOnce(
        baseUrl: String,
        apiKey: String,
        model: String,
        messages: List<Pair<AiMessageRole, String>>
    ): Result<String>
}

/** Pure URL normalization, SSE/JSON parsing & error extraction helpers (unit-testable). */
internal object OpenAiSseParser {
    private val invisibleChars = Regex("[\\u0000-\\u001F\\u007F\\u200B-\\u200F\\uFEFF]")
    private val versionSegment = Regex(".*/(v\\d+(?:beta)?|compatible-mode|openai|api)(?:/.*)?$", RegexOption.IGNORE_CASE)

    fun cleanBaseUrl(baseUrl: String): String =
        baseUrl.replace(invisibleChars, "")
            .trim()
            .substringBefore('#')
            .trimEnd('/')

    fun normalizeCompletionsUrl(baseUrl: String): String =
        completionsCandidates(baseUrl).first()

    /** Returns ordered candidate endpoints so bare-host URLs automatically fall back on 404. */
    fun completionsCandidates(baseUrl: String): List<String> {
        val cleaned = cleanBaseUrl(baseUrl)
        if (cleaned.isEmpty()) return listOf("")
        if (cleaned.endsWith("/chat/completions", ignoreCase = true)) {
            return listOf(cleaned)
        }
        val path = runCatching { URI(cleaned).rawPath.orEmpty().trimEnd('/') }.getOrDefault("")
        return if (path.isNotEmpty() && versionSegment.matches(path)) {
            listOf("$cleaned/chat/completions")
        } else if (path.isEmpty()) {
            listOf("$cleaned/v1/chat/completions", "$cleaned/chat/completions")
        } else {
            listOf("$cleaned/chat/completions")
        }
    }

    fun modelsCandidates(baseUrl: String): List<String> {
        val cleaned = cleanBaseUrl(baseUrl)
        if (cleaned.isEmpty()) return listOf("")
        val base = cleaned.removeSuffix("/chat/completions").trimEnd('/')
        if (base.endsWith("/models", ignoreCase = true)) return listOf(base)
        val path = runCatching { URI(base).rawPath.orEmpty().trimEnd('/') }.getOrDefault("")
        return if (path.isEmpty()) {
            listOf("$base/v1/models", "$base/models")
        } else {
            listOf("$base/models")
        }
    }

    fun extractChunk(dataLine: String): AiStreamChunk? {
        val payload = dataLine.removePrefix("data:").trim()
        if (payload.isEmpty() || payload == "[DONE]") return null
        return runCatching {
            val root = JSONObject(payload)
            val choices = root.optJSONArray("choices") ?: return null
            if (choices.length() == 0) return null
            val delta = choices.optJSONObject(0)?.optJSONObject("delta") ?: return null
            val content = delta.optString("content").takeIf { it.isNotEmpty() && it != "null" }.orEmpty()
            val reasoning = delta.optString("reasoning_content")
                .ifBlank { delta.optString("reasoning") }
                .takeIf { it.isNotEmpty() && it != "null" }
                .orEmpty()
            if (content.isEmpty() && reasoning.isEmpty()) null else AiStreamChunk(content, reasoning)
        }.getOrNull()
    }

    fun extractDelta(dataLine: String): String? =
        extractChunk(dataLine)?.content?.takeIf { it.isNotEmpty() }

    /** Fallback parser when a gateway ignores `stream: true` and returns a plain JSON object. */
    fun extractNonStreamChunk(rawJson: String): AiStreamChunk? = runCatching {
        val root = JSONObject(rawJson)
        val choices = root.optJSONArray("choices") ?: return null
        if (choices.length() == 0) return null
        val msg = choices.optJSONObject(0)?.optJSONObject("message") ?: return null
        val content = msg.optString("content").takeIf { it.isNotEmpty() && it != "null" }.orEmpty()
        val reasoning = msg.optString("reasoning_content")
            .ifBlank { msg.optString("reasoning") }
            .takeIf { it.isNotEmpty() && it != "null" }
            .orEmpty()
        if (content.isEmpty() && reasoning.isEmpty()) null else AiStreamChunk(content, reasoning)
    }.getOrNull()

    fun extractModelIds(rawJson: String): List<String> = runCatching {
        val data = JSONObject(rawJson).optJSONArray("data") ?: return emptyList()
        buildList {
            for (i in 0 until data.length()) {
                val id = data.optJSONObject(i)?.optString("id")?.trim().orEmpty()
                if (id.isNotEmpty()) add(id)
            }
        }.distinct().sorted()
    }.getOrDefault(emptyList())

    /** Safely extracts concise human-readable error message from common gateway error shapes. */
    fun extractServerError(rawBody: String?): String? {
        if (rawBody.isNullOrBlank()) return null
        val parsed = runCatching {
            val root = JSONObject(rawBody)
            when (val err = root.opt("error")) {
                is JSONObject -> err.optString("message").ifBlank { err.optString("type") }
                is String -> err
                else -> ""
            }.ifBlank {
                root.optString("message")
                    .ifBlank { root.optString("detail") }
                    .ifBlank { root.optString("msg") }
            }
        }.getOrNull()?.trim().orEmpty()
        return parsed.takeIf { it.isNotEmpty() }?.take(200)
    }

    fun isDoneLine(dataLine: String): Boolean =
        dataLine.removePrefix("data:").trim() == "[DONE]"

    fun mapHttpError(code: Int): AiErrorKind = when (code) {
        400 -> AiErrorKind.BAD_REQUEST
        401 -> AiErrorKind.UNAUTHORIZED
        403 -> AiErrorKind.FORBIDDEN
        404 -> AiErrorKind.NOT_FOUND
        402, 429 -> AiErrorKind.QUOTA_OR_RATE_LIMIT
        in 500..599 -> AiErrorKind.SERVER_ERROR
        else -> AiErrorKind.UNKNOWN
    }
}

/** OpenAI-compatible Chat Completions SSE streaming client.
 *  Strictly validates HTTPS URLs via [NewsUrlSafetyValidator], sanitizes API keys, sets a clean
 *  User-Agent to avoid WAF 403 blocks, falls back cleanly on bare-host 404 or non-SSE JSON,
 *  and never logs API keys. */
internal class OpenAiCompatibleClient(
    baseHttp: OkHttpClient
) : AiProviderClient {

    private val streamHttp: OkHttpClient = baseHttp.newBuilder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    override fun streamChat(
        baseUrl: String,
        apiKey: String,
        model: String,
        messages: List<Pair<AiMessageRole, String>>
    ): Flow<AiStreamChunk> = flow {
        val cleanKey = AiConfigRepository.sanitizeApiKey(apiKey)
        val candidates = OpenAiSseParser.completionsCandidates(baseUrl).map(::validateEndpoint)
        val payload = JSONObject()
            .put("model", model.trim())
            .put("stream", true)
            .put("messages", JSONArray().apply {
                messages.forEach { (role, content) ->
                    put(
                        JSONObject()
                            .put("role", role.name.lowercase())
                            .put("content", content)
                    )
                }
            })
        val bodyBytes = payload.toString()

        var lastError: AiProviderException? = null
        for ((index, endpoint) in candidates.withIndex()) {
            val request = Request.Builder()
                .url(endpoint)
                .header("Authorization", "Bearer $cleanKey")
                .header("Accept", "text/event-stream, application/json")
                .header("User-Agent", CLIENT_USER_AGENT)
                .post(bodyBytes.toRequestBody(jsonMedia))
                .build()

            val response = awaitCall(streamHttp.newCall(request), endpoint)
            var shouldRetryFallback = false
            response.use { resp ->
                if (!resp.isSuccessful) {
                    val serverMsg = OpenAiSseParser.extractServerError(resp.body?.string())
                    val kind = OpenAiSseParser.mapHttpError(resp.code)
                    val detail = buildErrorDetail(kind, resp.code, serverMsg)
                    lastError = AiProviderException(kind, detail, endpoint = endpoint, httpCode = resp.code, serverMessage = serverMsg)
                    if (resp.code == 404 && index < candidates.lastIndex) {
                        shouldRetryFallback = true
                        return@use
                    }
                    throw lastError!!
                }
                val contentType = resp.header("Content-Type").orEmpty()
                if (contentType.contains("application/json", ignoreCase = true)) {
                    val raw = resp.body?.string().orEmpty()
                    val nonStream = OpenAiSseParser.extractNonStreamChunk(raw)
                    if (nonStream != null) {
                        emit(nonStream)
                    } else {
                        val serverMsg = OpenAiSseParser.extractServerError(raw)
                        if (serverMsg != null) {
                            throw AiProviderException(AiErrorKind.UNKNOWN, serverMsg, endpoint = endpoint, serverMessage = serverMsg)
                        }
                    }
                    return@flow
                }
                val source = resp.body?.source() ?: throw AiProviderException(AiErrorKind.SERVER_ERROR, endpoint = endpoint)
                while (!source.exhausted()) {
                    val line = source.readUtf8Line() ?: break
                    if (!line.startsWith("data:")) continue
                    if (OpenAiSseParser.isDoneLine(line)) break
                    val chunk = OpenAiSseParser.extractChunk(line)
                    if (chunk != null) emit(chunk)
                }
                return@flow
            }
            if (!shouldRetryFallback) break
        }
        throw lastError ?: AiProviderException(AiErrorKind.UNKNOWN)
    }.flowOn(Dispatchers.IO)

    override suspend fun testConnection(baseUrl: String, apiKey: String, model: String): AiDiagnosticResult =
        withContext(Dispatchers.IO) {
            val cleanKey = AiConfigRepository.sanitizeApiKey(apiKey)
            if (cleanKey.isBlank()) {
                return@withContext AiDiagnosticResult(ok = false, summary = "请先输入 API Key", endpoint = "")
            }
            val candidates = try {
                OpenAiSseParser.completionsCandidates(baseUrl).map(::validateEndpoint)
            } catch (e: AiProviderException) {
                return@withContext AiDiagnosticResult(ok = false, summary = e.detail, endpoint = e.endpoint)
            }

            // Minimal compatible payload: intentionally omit `max_tokens` because reasoning models (o1/o3/gpt-5) reject it.
            val payload = JSONObject()
                .put("model", model.trim())
                .put("stream", false)
                .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", "hi")))
            val bodyJson = payload.toString()

            var lastFailure: AiDiagnosticResult? = null
            for ((index, endpoint) in candidates.withIndex()) {
                val start = System.currentTimeMillis()
                val request = Request.Builder()
                    .url(endpoint)
                    .header("Authorization", "Bearer $cleanKey")
                    .header("Accept", "application/json")
                    .header("User-Agent", CLIENT_USER_AGENT)
                    .post(bodyJson.toRequestBody(jsonMedia))
                    .build()
                try {
                    val resp = awaitCall(streamHttp.newCall(request), endpoint)
                    resp.use {
                        val ms = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                        if (it.isSuccessful) {
                            return@withContext AiDiagnosticResult(
                                ok = true,
                                summary = "连接成功（${ms}ms）",
                                endpoint = endpoint,
                                httpCode = it.code,
                                latencyMs = ms
                            )
                        }
                        val serverMsg = OpenAiSseParser.extractServerError(it.body?.string())
                        val kind = OpenAiSseParser.mapHttpError(it.code)
                        val failure = AiDiagnosticResult(
                            ok = false,
                            summary = kind.userMessage,
                            endpoint = endpoint,
                            httpCode = it.code,
                            serverMessage = serverMsg,
                            latencyMs = ms
                        )
                        lastFailure = failure
                        if (it.code != 404 || index >= candidates.lastIndex) {
                            return@withContext failure
                        }
                    }
                } catch (e: AiProviderException) {
                    return@withContext AiDiagnosticResult(
                        ok = false,
                        summary = e.detail,
                        endpoint = endpoint,
                        httpCode = e.httpCode,
                        serverMessage = e.serverMessage
                    )
                }
            }
            lastFailure ?: AiDiagnosticResult(ok = false, summary = AiErrorKind.UNKNOWN.userMessage, endpoint = candidates.firstOrNull().orEmpty())
        }

    override suspend fun listModels(baseUrl: String, apiKey: String): Result<List<String>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleanKey = AiConfigRepository.sanitizeApiKey(apiKey)
                val candidates = OpenAiSseParser.modelsCandidates(baseUrl).map(::validateEndpoint)
                var lastErr: Throwable? = null
                for ((index, endpoint) in candidates.withIndex()) {
                    val req = Request.Builder()
                        .url(endpoint)
                        .header("Authorization", "Bearer $cleanKey")
                        .header("Accept", "application/json")
                        .header("User-Agent", CLIENT_USER_AGENT)
                        .get()
                        .build()
                    val resp = awaitCall(streamHttp.newCall(req), endpoint)
                    resp.use {
                        if (it.isSuccessful) {
                            val ids = OpenAiSseParser.extractModelIds(it.body?.string().orEmpty())
                            if (ids.isNotEmpty()) return@runCatching ids
                            throw AiProviderException(AiErrorKind.UNKNOWN, "服务商未返回可用模型列表，请手动输入模型名。", endpoint = endpoint)
                        }
                        val serverMsg = OpenAiSseParser.extractServerError(it.body?.string())
                        val kind = OpenAiSseParser.mapHttpError(it.code)
                        lastErr = AiProviderException(kind, buildErrorDetail(kind, it.code, serverMsg), endpoint = endpoint, httpCode = it.code, serverMessage = serverMsg)
                        if (it.code != 404 || index >= candidates.lastIndex) throw lastErr!!
                    }
                }
                throw lastErr ?: AiProviderException(AiErrorKind.UNKNOWN, "获取模型列表失败")
            }
        }

    override suspend fun completeOnce(
        baseUrl: String,
        apiKey: String,
        model: String,
        messages: List<Pair<AiMessageRole, String>>
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanKey = AiConfigRepository.sanitizeApiKey(apiKey)
            val candidates = OpenAiSseParser.completionsCandidates(baseUrl).map(::validateEndpoint)
            val payload = JSONObject()
                .put("model", model.trim())
                .put("stream", false)
                .put("messages", JSONArray().apply {
                    messages.forEach { (role, content) ->
                        put(JSONObject().put("role", role.name.lowercase()).put("content", content))
                    }
                })
            val bodyJson = payload.toString()
            var lastErr: Throwable? = null
            for ((index, endpoint) in candidates.withIndex()) {
                val req = Request.Builder()
                    .url(endpoint)
                    .header("Authorization", "Bearer $cleanKey")
                    .header("Accept", "application/json")
                    .header("User-Agent", CLIENT_USER_AGENT)
                    .post(bodyJson.toRequestBody(jsonMedia))
                    .build()
                val resp = awaitCall(streamHttp.newCall(req), endpoint)
                resp.use {
                    if (it.isSuccessful) {
                        val content = OpenAiSseParser.extractNonStreamChunk(it.body?.string().orEmpty())?.content.orEmpty().trim()
                        if (content.isNotEmpty()) return@runCatching content
                        throw AiProviderException(AiErrorKind.UNKNOWN, "空响应", endpoint = endpoint)
                    }
                    val serverMsg = OpenAiSseParser.extractServerError(it.body?.string())
                    val kind = OpenAiSseParser.mapHttpError(it.code)
                    lastErr = AiProviderException(kind, buildErrorDetail(kind, it.code, serverMsg), endpoint = endpoint, httpCode = it.code, serverMessage = serverMsg)
                    if (it.code != 404 || index >= candidates.lastIndex) throw lastErr!!
                }
            }
            throw lastErr ?: AiProviderException(AiErrorKind.UNKNOWN)
        }
    }

    private fun validateEndpoint(candidate: String): String {
        val result = NewsUrlSafetyValidator.validateHttpsUrl(candidate)
        if (result is UrlValidationResult.Invalid) {
            throw AiProviderException(AiErrorKind.INVALID_URL, result.reason, endpoint = candidate)
        }
        return (result as UrlValidationResult.Valid).normalizedUrl
    }

    private fun buildErrorDetail(kind: AiErrorKind, code: Int, serverMsg: String?): String =
        if (!serverMsg.isNullOrBlank()) "${kind.userMessage}\n服务商返回（HTTP $code）：$serverMsg"
        else "${kind.userMessage}（HTTP $code）"

    private suspend fun awaitCall(call: Call, endpoint: String): Response = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onResponse(call: Call, response: Response) {
                cont.resume(response)
            }

            override fun onFailure(call: Call, e: IOException) {
                if (cont.isCancelled) return
                val kind = when {
                    call.isCanceled() -> AiErrorKind.CANCELLED
                    e is UnknownHostException -> AiErrorKind.DNS_ERROR
                    e is SSLException -> AiErrorKind.TLS_ERROR
                    e is SocketTimeoutException -> AiErrorKind.TIMEOUT
                    else -> AiErrorKind.NETWORK
                }
                cont.resumeWithException(AiProviderException(kind, kind.userMessage, e, endpoint = endpoint))
            }
        })
    }

    companion object {
        private const val CLIENT_USER_AGENT = "Campora-Android/1.0 (OpenAI-Compatible)"
    }
}
