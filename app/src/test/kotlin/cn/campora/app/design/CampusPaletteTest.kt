package cn.campora.app.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

class CampusPaletteTest {
    @Test fun lightPaletteRemainsNeutralAndBorderless() {
        assertEquals(Color(0xFFF2F2F7), CampusPalette.lightBackground)
        assertEquals(Color.White, CampusPalette.lightCard)
        assertEquals(Color.White, CampusPalette.lightPanel)
        assertEquals(Color(0xFFE5E5EA), CampusPalette.lightControl)
        assertEquals(Color(0xFFE5E5EC), CampusPalette.lightSelected)
        assertEquals(Color(0xFF1C1C1E), CampusPalette.lightAccent)
        assertEquals(Color.Transparent, CampusPalette.cardBorder(false))
        assertNull(CampusPalette.cardBorderBrush(false))
        assertEquals(CampusPalette.lightSelected, CampusPalette.selected(CampusPalette.lightBackground))
        // Compatibility helpers always resolve to light mode tokens
        assertEquals(CampusPalette.lightBackground, CampusPalette.background(true))
        assertEquals(CampusPalette.lightCard, CampusPalette.card(true))
        assertEquals(CampusPalette.lightInk, CampusPalette.ink(true))
    }

    @Test fun glassLensLabelsAndIconsUseUnifiedLightPaletteInk() {
        val light = glassBarColors(false)
        assertEquals(CampusPalette.lightInk, light.accent)
        assertEquals(CampusPalette.lightInk, light.content)
        assertEquals(CampusPalette.lightMuted, light.secondaryContent)
        assertFalse(light.isDark)
        assertEquals(Color(0xFF1C1C1E), CampusPalette.accent(false))
        assertEquals(Color(0xFF86868B), CampusPalette.tabInk(false, false, true, CampusPalette.lightInk))
        assertEquals(CampusPalette.lightInk, CampusPalette.tabInk(false, true, true, CampusPalette.lightInk))
        assertEquals(CampusPalette.lightInk, CampusPalette.tabInk(false, true, false, CampusPalette.lightInk))
    }

    @Test fun glassBarUsesNativeClearPresetAndLightPalette() {
        val appearance = glassBarAppearance()
        assertEquals(0f, appearance.resolvedGlassDiffusion, 1e-4f)
        assertTrue(appearance.usesBackdrop)
        assertTrue(appearance.liquidGlassEnabled)
        assertFalse(appearance.adaptiveColorScheme)
        val colors = glassBarColors()
        assertEquals(CampusPalette.lightInk, colors.accent)
        assertEquals(CampusPalette.lightInk, colors.content)
        assertEquals(CampusPalette.lightMuted, colors.secondaryContent)
        assertEquals(Color(0xFFF8F8FA).copy(alpha = 0.64f), colors.container)
    }

    @Test fun neutralLightSurfaceHierarchyRemainsOrderedAndAccessible() {
        assertTrue(CampusPalette.lightCard.luminance() > CampusPalette.lightBackground.luminance())
        assertTrue(CampusPalette.lightBackground.luminance() > CampusPalette.lightSelected.luminance())
        assertTrue(CampusPalette.lightSelected.luminance() >= CampusPalette.lightControl.luminance())
        assertTrue((CampusPalette.lightCard.luminance() + .05f) / (CampusPalette.lightMuted.luminance() + .05f) >= 4.5f)
    }

    @Test fun settingsCapsuleUsesSmallAndLargeGeometry() {
        assertEquals(54.dp, SettingsCapsule.smallHeight)
        assertEquals(70.dp, SettingsCapsule.largeHeight)
        assertEquals(27.dp, SettingsCapsule.corner)
        assertEquals(SettingsCapsule.smallHeight, SettingsCapsule.rowHeight(false))
        assertEquals(SettingsCapsule.largeHeight, SettingsCapsule.rowHeight(true))
    }

    @Test fun themeColorsXmlContainsOnlyLightPaletteTokens() {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/res/theme/values/theme_colors.xml")).documentElement
        val nodes = doc.getElementsByTagName("color")
        val xmlColors = buildMap {
            for (i in 0 until nodes.length) {
                val el = nodes.item(i) as Element
                put(el.getAttribute("name"), el.textContent.trim().uppercase())
            }
        }
        assertFalse(xmlColors.keys.any { it.startsWith("theme_dark_") })
        fun hex(color: Color) = String.format("#%08X", color.toArgb())
        val expected = mapOf(
            "theme_light_background" to hex(CampusPalette.lightBackground),
            "theme_light_card" to hex(CampusPalette.lightCard),
            "theme_light_panel" to hex(CampusPalette.lightPanel),
            "theme_light_control" to hex(CampusPalette.lightControl),
            "theme_light_selected" to hex(CampusPalette.lightSelected),
            "theme_light_ink" to hex(CampusPalette.lightInk),
            "theme_light_muted" to hex(CampusPalette.lightMuted),
            "theme_light_inactive_glyph" to hex(CampusPalette.lightInactiveGlyph),
            "theme_light_outline" to hex(CampusPalette.lightOutline),
            "theme_light_outline_strong" to hex(CampusPalette.lightOutlineStrong),
            "theme_light_accent" to hex(CampusPalette.lightAccent),
            "theme_light_on_accent" to hex(CampusPalette.lightOnAccent),
            "theme_light_accent_container" to hex(CampusPalette.lightAccentContainer),
            "theme_light_on_accent_container" to hex(CampusPalette.lightOnAccentContainer),
            "theme_light_glass_nav_accent" to hex(CampusPalette.glassNavigationAccent(false))
        )
        assertEquals(expected, xmlColors)
    }
}
