package cn.campora.app.design

import org.junit.Assert.assertEquals
import org.junit.Test

class LaunchRevealMathTest {
    private val eps = 1e-4f

    @Test
    fun overlayAlphaFadesFromOneToZeroInPlace() {
        assertEquals(280, LaunchRevealMath.TOTAL_DURATION_MS)
        assertEquals(192, LaunchRevealMath.LOGO_SIZE_DP)
        assertEquals(1.0f, LaunchRevealMath.overlayAlpha(0f), eps)
        assertEquals(0.5f, LaunchRevealMath.overlayAlpha(140f), eps)
        assertEquals(0.0f, LaunchRevealMath.overlayAlpha(280f), eps)
        assertEquals(1.0f, LaunchRevealMath.overlayAlpha(-20f), eps)
        assertEquals(0.0f, LaunchRevealMath.overlayAlpha(500f), eps)
        assertEquals(0.5f, LaunchRevealMath.overlayAlpha(200f, 400f), eps)
        assertEquals(0.0f, LaunchRevealMath.overlayAlpha(0f, 0f), eps)
    }
}
