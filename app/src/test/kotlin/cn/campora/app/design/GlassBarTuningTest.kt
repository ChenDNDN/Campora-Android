package cn.campora.app.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassBarTuningTest {
    @Test
    fun liquidGlassSpecUsesSmokedObsidianDarkAndCrispLight() {
        val light = liquidGlassBarSpec(dark = false)
        val dark = liquidGlassBarSpec(dark = true)
        // Dark surface must remain deeply low-luminance (no forced AGSL black-lift graying).
        assertTrue(dark.surfaceColor.luminance() < 0.02f)
        assertEquals(Color(0xFF0B0B0E).copy(alpha = 0.52f), dark.surfaceColor)
        assertEquals(Color(0xFFF8F8FA).copy(alpha = 0.62f), light.surfaceColor)
        // Press highlight in dark mode stays restrained relative to light mode.
        assertTrue(dark.pressHighlightColor.alpha < light.pressHighlightColor.alpha)
        assertTrue(dark.blurRadiusDp < light.blurRadiusDp)
    }

    @Test
    fun chromaticDispersionIsEnabledOnlyWhileLensIsPressedOrDragged() {
        val light = liquidGlassBarSpec(dark = false)
        val dark = liquidGlassBarSpec(dark = true)
        assertFalse(light.restingChromaticAberration)
        assertFalse(dark.restingChromaticAberration)
        assertTrue(light.lensChromaticAberration)
        assertTrue(dark.lensChromaticAberration)
    }

    @Test
    fun scrollReducerRespectsThresholdsDirectionReversalAndReset() {
        val reducer = GlassBarScrollReducer(collapseThresholdPx = 100f, expandThresholdPx = 40f)
        assertFalse(reducer.compact)
        assertFalse(reducer.onPostScroll(-60f))
        assertFalse(reducer.onPostScroll(10f))
        assertFalse(reducer.onPostScroll(-60f))
        assertTrue(reducer.onPostScroll(-45f))
        assertTrue(reducer.onPostScroll(25f))
        assertTrue(reducer.onPostScroll(-10f))
        assertTrue(reducer.onPostScroll(25f))
        assertFalse(reducer.onPostScroll(20f))
        assertTrue(reducer.onPostScroll(-120f))
        assertFalse(reducer.expand())
        assertFalse(reducer.compact)
    }
}
