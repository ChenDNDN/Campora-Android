package cn.campora.app.design

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassBarTuningTest {
    @Test
    fun appearanceUsesClearSmokedDarkAndRegularLight() {
        val light = glassBarAppearance(dark = false)
        val dark = glassBarAppearance(dark = true)
        assertEquals(0.42f, light.resolvedGlassDiffusion, 1e-4f)
        assertEquals(0.14f, dark.resolvedGlassDiffusion, 1e-4f)
        assertFalse(light.adaptiveColorScheme)
        assertFalse(dark.adaptiveColorScheme)
    }

    @Test
    fun colorsUseSmokedDarkGlassAndNativeLightContainerWithCamporaInk() {
        val light = glassBarColors(dark = false)
        val dark = glassBarColors(dark = true)
        assertEquals(Color(0xFFF8F8FA).copy(alpha = 0.64f), light.container)
        assertEquals(Color(0xFF0A0A0C).copy(alpha = 0.56f), dark.container)
        assertEquals(Color.White.copy(alpha = 0.08f), dark.subtleStroke)
        assertEquals(CampusPalette.lightInk, light.content)
        assertEquals(CampusPalette.darkInk, dark.content)
        assertEquals(CampusPalette.lightMuted, light.secondaryContent)
        assertEquals(CampusPalette.darkMuted, dark.secondaryContent)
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
