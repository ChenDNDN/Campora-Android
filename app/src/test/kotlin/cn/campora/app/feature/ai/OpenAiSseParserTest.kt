package cn.campora.app.feature.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenAiSseParserTest {

    @Test
    fun normalizesCompletionsAndModelsCandidates() {
        assertEquals(
            listOf("https://api.openai.com/v1/chat/completions"),
            OpenAiSseParser.completionsCandidates("https://api.openai.com/v1/")
        )
        assertEquals(
            listOf("https://open.bigmodel.cn/api/paas/v4/chat/completions"),
            OpenAiSseParser.completionsCandidates("https://open.bigmodel.cn/api/paas/v4")
        )
        assertEquals(
            listOf("https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions"),
            OpenAiSseParser.completionsCandidates("https://dashscope.aliyuncs.com/compatible-mode/v1")
        )
        assertEquals(
            listOf("https://proxy.example.com/v1/chat/completions", "https://proxy.example.com/chat/completions"),
            OpenAiSseParser.completionsCandidates("https://proxy.example.com")
        )
        assertEquals(
            listOf("https://api.openai.com/v1/models"),
            OpenAiSseParser.modelsCandidates("https://api.openai.com/v1/chat/completions")
        )
        assertEquals(
            listOf("https://proxy.example.com/v1/models", "https://proxy.example.com/models"),
            OpenAiSseParser.modelsCandidates("https://proxy.example.com")
        )
    }

    @Test
    fun sanitizesApiKeyPrefixesAndInvisibleChars() {
        assertEquals("sk-test123", AiConfigRepository.sanitizeApiKey("  Bearer sk-test123\n"))
        assertEquals("sk-test123", AiConfigRepository.sanitizeApiKey("bearer bearer sk-test123\u200B"))
        assertEquals("sk-abc", AiConfigRepository.sanitizeApiKey("\uFEFF sk-abc \r\n"))
    }

    @Test
    fun parsesStreamingContentReasoningAndDone() {
        val line = """data: {"choices":[{"delta":{"content":"你好"}}]}"""
        assertEquals("你好", OpenAiSseParser.extractDelta(line))
        val reasoningLine = """data: {"choices":[{"delta":{"reasoning_content":"先分析问题"}}]}"""
        val chunk = OpenAiSseParser.extractChunk(reasoningLine)
        assertEquals("", chunk?.content)
        assertEquals("先分析问题", chunk?.reasoning)
        assertTrue(OpenAiSseParser.isDoneLine("data: [DONE]"))
        assertNull(OpenAiSseParser.extractDelta("data: [DONE]"))
        assertNull(OpenAiSseParser.extractChunk("data: {\"choices\":[{\"delta\":{}}]}"))
    }

    @Test
    fun parsesNonStreamJsonFallbackAndModelsList() {
        val raw = """{"choices":[{"message":{"content":"直接返回","reasoning_content":"思考"}}]}"""
        val chunk = OpenAiSseParser.extractNonStreamChunk(raw)
        assertEquals("直接返回", chunk?.content)
        assertEquals("思考", chunk?.reasoning)

        val models = OpenAiSseParser.extractModelIds("""{"data":[{"id":"gpt-4o"},{"id":"deepseek-chat"},{"id":"gpt-4o"}]}""")
        assertEquals(listOf("deepseek-chat", "gpt-4o"), models)
    }

    @Test
    fun extractsServerErrorsAndMapsHttpStatus() {
        assertEquals("Invalid API key", OpenAiSseParser.extractServerError("""{"error":{"message":"Invalid API key"}}"""))
        assertEquals("Model not found", OpenAiSseParser.extractServerError("""{"detail":"Model not found"}"""))
        assertEquals("Bad request", OpenAiSseParser.extractServerError("""{"message":"Bad request"}"""))
        assertEquals(AiErrorKind.BAD_REQUEST, OpenAiSseParser.mapHttpError(400))
        assertEquals(AiErrorKind.UNAUTHORIZED, OpenAiSseParser.mapHttpError(401))
        assertEquals(AiErrorKind.FORBIDDEN, OpenAiSseParser.mapHttpError(403))
        assertEquals(AiErrorKind.NOT_FOUND, OpenAiSseParser.mapHttpError(404))
        assertEquals(AiErrorKind.QUOTA_OR_RATE_LIMIT, OpenAiSseParser.mapHttpError(402))
        assertEquals(AiErrorKind.QUOTA_OR_RATE_LIMIT, OpenAiSseParser.mapHttpError(429))
        assertEquals(AiErrorKind.SERVER_ERROR, OpenAiSseParser.mapHttpError(502))
    }
}
