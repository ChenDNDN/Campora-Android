package cn.campora.app.feature.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenAiSseParserTest {

    @Test
    fun normalizesCompletionsUrl() {
        assertEquals("https://api.openai.com/v1/chat/completions", OpenAiSseParser.normalizeCompletionsUrl("https://api.openai.com/v1/"))
        assertEquals("https://api.openai.com/v1/chat/completions", OpenAiSseParser.normalizeCompletionsUrl("https://api.openai.com/v1/chat/completions"))
    }

    @Test
    fun parsesStreamingDeltaAndDone() {
        val line = """data: {"choices":[{"delta":{"content":"你好"}}]}"""
        assertEquals("你好", OpenAiSseParser.extractDelta(line))
        assertTrue(OpenAiSseParser.isDoneLine("data: [DONE]"))
        assertNull(OpenAiSseParser.extractDelta("data: [DONE]"))
        assertNull(OpenAiSseParser.extractDelta("data: {\"choices\":[{\"delta\":{}}]}"))
    }

    @Test
    fun mapsHttpErrorsToTypedKinds() {
        assertEquals(AiErrorKind.UNAUTHORIZED, OpenAiSseParser.mapHttpError(401))
        assertEquals(AiErrorKind.UNAUTHORIZED, OpenAiSseParser.mapHttpError(403))
        assertEquals(AiErrorKind.QUOTA_OR_RATE_LIMIT, OpenAiSseParser.mapHttpError(402))
        assertEquals(AiErrorKind.QUOTA_OR_RATE_LIMIT, OpenAiSseParser.mapHttpError(429))
        assertEquals(AiErrorKind.SERVER_ERROR, OpenAiSseParser.mapHttpError(502))
    }
}
