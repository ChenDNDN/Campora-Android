package cn.campora.app.design

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

class GlassTabIconTest {
    @Test fun selectedGlyphMatchesClassicLightForegroundAndHighlightPill() {
        val onSurface = CampusPalette.lightInk
        val classic = CampusPalette.tabInk(false, selected = true, glass = false, onSurface = onSurface)
        assertEquals(classic, CampusPalette.ink(false))
        assertEquals(Color(0xFF1C1C1E), classic)
        assertEquals(Color(0xFFE5E5EC), CampusPalette.selected(CampusPalette.background(false)))
    }
}
