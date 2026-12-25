package cn.campora.app.feature.ai

import cn.campora.app.news.NewsUrlSafetyValidator
import cn.campora.app.news.UrlValidationResult
import kotlinx.coroutines.CancellationException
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
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Wire-protocol abstraction so future Anthropic / Gemini adapters plug in without touching UI. */
internal interface AiProviderClient {
    fun streamChat(
        baseUrl: String,
        apiKey: String,
        model: String,
        messages: List<Pair<AiMessageRole, String>>
    ): Flow<String>

    suspend fun testConnection(baseUrl: String, apiKey: String, model: String): Result<Long>
}

/** Pure SSE parsing & HTTP error mapping helpers (unit-testable without Android or network). */
internal object OpenAiSseParser {
    fun normalizeCompletionsUrl(baseUrl: String): String {
        val trimmed = baseUrl.trim().trimEnd('/')
        return if (trimmed.endsWith("/chat/completions")) trimmed else "$trimmed/chat/completions"
    }

    fun extractDelta(dataLine: String): String? {
        val payload = dataLine.removePrefix("data:").trim()
        if (payload.isEmpty() || payload == "[DONE]") return null
        return runCatching {
            val root = JSONObject(payload)
            val choices = root.optJSONArray("choices") ?: return null
            if (choices.length() == 0) return null
            val choice = choices.optJSONObject(0) ?: return null
            val delta = choice.optJSONObject("delta")
            val content = delta?.optString("content").orEmpty()
            content.takeIf { it.isNotEmpty() && it != "null" }
        }.getOrNull()
    }

    fun isDoneLine(dataLine: String): Boolean =
        dataLine.removePrefix("data:").trim() == "[DONE]"

    fun mapHttpError(code: Int): AiErrorKind = when (code) {
        401, 403 -> AiErrorKind.UNAUTHORIZED
        402, 429 -> AiErrorKind.QUOTA_OR_RATE_LIMIT
        in 500..599 -> AiErrorKind.SERVER_ERROR
        400, 404 -> AiErrorKind.UNKNOWN
        else -> AiErrorKind.UNKNOWN
    }
}

/** OpenAI-compatible Chat Completions SSE streaming client.
 *  Strictly validates HTTPS URLs via [NewsUrlSafetyValidator], never logs API keys, and
 *  cancels the underlying OkHttp [Call] immediately when the collector cancels. */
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
    ): Flow<String> = flow {
        val endpoint = validateEndpoint(baseUrl)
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
        val request = Request.Builder()
            .url(endpoint)
            .header("Authorization", "Bearer $apiKey")
            .header("Accept", "text/event-stream")
            .post(payload.toString().toRequestBody(jsonMedia))
            .build()

        val call = streamHttp.newCall(request)
        val response = awaitCall(call)
        response.use { resp ->
            if (!resp.isSuccessful) {
                throw AiProviderException(OpenAiSseParser.mapHttpError(resp.code))
            }
            val source = resp.body?.source() ?: throw AiProviderException(AiErrorKind.SERVER_ERROR)
            while (!source.exhausted()) {
                val line = source.readUtf8Line() ?: break
                if (!line.startsWith("data:")) continue
                if (OpenAiSseParser.isDoneLine(line)) break
                val delta = OpenAiSseParser.extractDelta(line)
                if (delta != null) emit(delta)
            }
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun testConnection(baseUrl: String, apiKey: String, model: String): Result<Long> =
        withContext(Dispatchers.IO) {
            runCatching {
                val start = System.currentTimeMillis()
                val endpoint = validateEndpoint(baseUrl)
                val payload = JSONObject()
                    .put("model", model.trim())
                    .put("stream", false)
                    .put("max_tokens", 8)
                    .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", "ping")))
                val request = Request.Builder()
                    .url(endpoint)
                    .header("Authorization", "Bearer $apiKey")
                    .post(payload.toString().toRequestBody(jsonMedia))
                    .build()
                val resp = awaitCall(streamHttp.newCall(request))
                resp.use {
                    if (!it.isSuccessful) {
                        throw AiProviderException(OpenAiSseParser.mapHttpError(it.code))
                    }
                }
                (System.currentTimeMillis() - start).coerceAtLeast(1L)
            }
        }

    private fun validateEndpoint(baseUrl: String): String {
        val candidate = OpenAiSseParser.normalizeCompletionsUrl(baseUrl)
        val result = NewsUrlSafetyValidator.validateHttpsUrl(candidate)
        if (result is UrlValidationResult.Invalid) {
            throw AiProviderException(AiErrorKind.INVALID_URL, result.reason)
        }
        return (result as UrlValidationResult.Valid).normalizedUrl
    }

    private suspend fun awaitCall(call: Call): Response = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onResponse(call: Call, response: Response) {
                cont.resume(response)
            }

            override fun onFailure(call: Call, e: IOException) {
                if (cont.isCancelled) return
                val kind = when {
                    call.isCanceled() -> AiErrorKind.CANCELLED
                    e is SocketTimeoutException -> AiErrorKind.TIMEOUT
                    else -> AiErrorKind.NETWORK
                }
                cont.resumeWithException(AiProviderException(kind, kind.userMessage, e))
            }
        })
    }
}
