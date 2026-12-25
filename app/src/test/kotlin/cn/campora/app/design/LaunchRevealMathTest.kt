package cn.campora.app.design

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LaunchRevealMathTest {
    private val eps = 1e-4f

    @Test
    fun revealProgressMatchesAllKeyframesAndInterpolatesLinearly() {
        assertEquals(0.00f, LaunchRevealMath.revealProgress(0f), eps)
        assertEquals(0.07f, LaunchRevealMath.revealProgress(80f), eps)
        assertEquals(0.23f, LaunchRevealMath.revealProgress(130f), eps)
        assertEquals(0.39f, LaunchRevealMath.revealProgress(175f), eps)
        assertEquals(0.55f, LaunchRevealMath.revealProgress(215f), eps)
        assertEquals(0.67f, LaunchRevealMath.revealProgress(265f), eps)
        assertEquals(0.78f, LaunchRevealMath.revealProgress(305f), eps)
        assertEquals(0.89f, LaunchRevealMath.revealProgress(345f), eps)
        assertEquals(1.00f, LaunchRevealMath.revealProgress(400f), eps)

        // Midpoint between 0ms (0.00) and 80ms (0.07)
        assertEquals(0.035f, LaunchRevealMath.revealProgress(40f), eps)
        // Clamping outside range
        assertEquals(0.00f, LaunchRevealMath.revealProgress(-25f), eps)
        assertEquals(1.00f, LaunchRevealMath.revealProgress(500f), eps)
    }

    @Test
    fun logoAlphaFadesLinearlyFrom0To130Ms() {
        assertEquals(1.0f, LaunchRevealMath.logoAlpha(0f), eps)
        assertEquals(0.5f, LaunchRevealMath.logoAlpha(65f), eps)
        assertEquals(0.0f, LaunchRevealMath.logoAlpha(130f), eps)
        assertEquals(0.0f, LaunchRevealMath.logoAlpha(250f), eps)
    }

    @Test
    fun frontYMovesLinearlyFrom40To310Ms() {
        val h = 2400f
        val r = 1080f
        assertEquals(0f, LaunchRevealMath.frontY(0f, h, r), eps)
        assertEquals(0f, LaunchRevealMath.frontY(40f, h, r), eps)
        assertEquals((h + r) * 0.5f, LaunchRevealMath.frontY(175f, h, r), 1e-2f)
        assertEquals(h + r, LaunchRevealMath.frontY(310f, h, r), eps)
        assertEquals(h + r, LaunchRevealMath.frontY(400f, h, r), eps)
    }

    @Test
    fun glowFadeInScalesFrom40To80MsAndProportionalDurationWorks() {
        assertEquals(0.0f, LaunchRevealMath.glowFadeIn(0f), eps)
        assertEquals(0.0f, LaunchRevealMath.glowFadeIn(40f), eps)
        assertEquals(0.5f, LaunchRevealMath.glowFadeIn(60f), eps)
        assertEquals(1.0f, LaunchRevealMath.glowFadeIn(80f), eps)
        assertEquals(1.0f, LaunchRevealMath.glowFadeIn(400f), eps)

        // Scaling total duration by 2x should match original mid-points at 2x time
        assertEquals(
            LaunchRevealMath.revealProgress(130f, 400f),
            LaunchRevealMath.revealProgress(260f, 800f),
            eps
        )
        assertEquals(
            LaunchRevealMath.logoAlpha(65f, 400f),
            LaunchRevealMath.logoAlpha(130f, 800f),
            eps
        )
        assertTrue(LaunchRevealMath.GLOW_PEAK_ALPHA_DARK > LaunchRevealMath.GLOW_PEAK_ALPHA_LIGHT)
    }

    @Test
    fun systemSplashThemeMatchesPresetAndAppAppearance() {
        assertEquals(
            cn.campora.app.R.style.AppTheme_SplashLight,
            resolveSystemSplashThemeRes(LaunchRevealPreset.LIGHT_ARC, "dark")
        )
        assertEquals(
            cn.campora.app.R.style.AppTheme_SplashDark,
            resolveSystemSplashThemeRes(LaunchRevealPreset.DARK_ARC, "light")
        )
        assertEquals(
            cn.campora.app.R.style.AppTheme_SplashLight,
            resolveSystemSplashThemeRes(LaunchRevealPreset.FOLLOW_SYSTEM, "light")
        )
        assertEquals(
            cn.campora.app.R.style.AppTheme_SplashDark,
            resolveSystemSplashThemeRes(LaunchRevealPreset.FOLLOW_SYSTEM, "dark")
        )
        assertEquals(
            android.content.res.Resources.ID_NULL,
            resolveSystemSplashThemeRes(LaunchRevealPreset.FOLLOW_SYSTEM, "system")
        )
    }
}
