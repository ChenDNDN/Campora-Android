package cn.campora.app.news

import org.junit.Assert.assertTrue
import org.junit.Test

class NewsUrlSafetyValidatorTest {

    @Test
    fun rejectsNonHttpsAndEmbeddedCredentials() {
        assertTrue(NewsUrlSafetyValidator.validateHttpsUrl("http://example.com/a") is UrlValidationResult.Invalid)
        assertTrue(NewsUrlSafetyValidator.validateHttpsUrl("file:///etc/passwd") is UrlValidationResult.Invalid)
        assertTrue(NewsUrlSafetyValidator.validateHttpsUrl("javascript:alert(1)") is UrlValidationResult.Invalid)
        assertTrue(NewsUrlSafetyValidator.validateHttpsUrl("https://user:pass@example.com/a") is UrlValidationResult.Invalid)
    }

    @Test
    fun rejectsLoopbackPrivateAndLinkLocalHosts() {
        val blocked = listOf(
            "https://localhost/v1",
            "https://127.0.0.1/v1",
            "https://10.0.0.1/v1",
            "https://172.16.5.4/v1",
            "https://192.168.1.1/v1",
            "https://169.254.169.254/latest/meta-data",
            "https://[::1]/v1",
            "https://[fe80::1]/v1",
            "https://[fc00::1]/v1",
            "https://internal.local/v1"
        )
        blocked.forEach { url ->
            assertTrue("Expected blocked: $url", NewsUrlSafetyValidator.validateHttpsUrl(url) is UrlValidationResult.Invalid)
        }
    }

    @Test
    fun acceptsValidHttpsAndEnforcesAllowlist() {
        val ok = NewsUrlSafetyValidator.validateHttpsUrl("https://api.openai.com/v1")
        assertTrue(ok is UrlValidationResult.Valid)

        val allowed = NewsUrlSafetyValidator.validateHttpsUrl(
            "https://jwc.bupt.edu.cn/tzgg.htm",
            allowedHosts = setOf("bupt.edu.cn")
        )
        assertTrue(allowed is UrlValidationResult.Valid)

        val rejected = NewsUrlSafetyValidator.validateHttpsUrl(
            "https://evil.example.com/tzgg.htm",
            allowedHosts = setOf("bupt.edu.cn")
        )
        assertTrue(rejected is UrlValidationResult.Invalid)
    }
}
