package cn.campora.app.design

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class GlassBarTuningTest {
    @Test
    fun appearanceUsesGlasmioClearPresetWithoutAdaptiveColorScheme() {
        val appearance = glassBarAppearance()
        assertEquals(0f, appearance.resolvedGlassDiffusion, 1e-4f)
        assertFalse(appearance.adaptiveColorScheme)
        assertFalse("Dark glass patch should be removed", File("../gradle/glasmio-dark-glass.patch").exists())
    }

    @Test
    fun colorsUseNativeLightGlassContainerWithCamporaInk() {
        val light = glassBarColors()
        assertFalse(light.isDark)
        assertEquals(Color(0xFFF8F8FA).copy(alpha = 0.64f), light.container)
        assertEquals(CampusPalette.lightInk, light.content)
        assertEquals(CampusPalette.lightMuted, light.secondaryContent)
    }

    @Test
    fun scrollReducerRespectsThresholdsDirectionReversalAndReset() {
        val reducer = GlassBarScrollReducer(collapseThresholdPx = 100f, expandThresholdPx = 40f)
        assertFalse(reducer.compact)

        // Small downward scroll stays expanded
        assertFalse(reducer.onPostScroll(-60f))
        // Direction reversal clears downward accumulator
        assertFalse(reducer.onPostScroll(10f))
        assertFalse(reducer.onPostScroll(-60f))
        // Crossing threshold collapses
        assertTrue(reducer.onPostScroll(-45f))

        // Small upward scroll stays compact
        assertTrue(reducer.onPostScroll(25f))
        // Reversing downward clears upward accumulator
        assertTrue(reducer.onPostScroll(-10f))
        assertTrue(reducer.onPostScroll(25f))
        // Crossing expand threshold restores expanded state
        assertFalse(reducer.onPostScroll(20f))

        // Manual expand resets immediately
        assertTrue(reducer.onPostScroll(-120f))
        assertFalse(reducer.expand())
        assertFalse(reducer.compact)
    }
}
