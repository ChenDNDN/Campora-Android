package cn.campora.app.design

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import cn.campora.app.R
import cn.campora.app.reminder.*

class AppIconTest {
    private fun xml(path: String): Element = DocumentBuilderFactory.newInstance()
        .newDocumentBuilder().parse(File("src/main/$path")).documentElement

    private fun stringResources(path: String): Map<String, String> {
        val doc = xml(path)
        val nodes = doc.getElementsByTagName("string")
        return buildMap {
            for (i in 0 until nodes.length) {
                val el = nodes.item(i) as Element
                assertEquals("false", el.getAttribute("translatable"))
                put(el.getAttribute("name"), el.textContent.trim())
            }
        }
    }

    @Test fun resourceTreeFollowsSevenDomainsWithNonDrawableUiGlyphXml() {
        val resRoot = File("src/main/res")
        val expectedDomains = setOf("brand", "launcher", "notification", "school", "ui", "theme", "system")
        val actualEntries = resRoot.listFiles()?.map { it.name }?.toSet().orEmpty()
        assertEquals(expectedDomains, actualEntries)
        assertTrue(resRoot.listFiles()?.all { it.isDirectory } == true)

        // Ensure res/ui is registered as a standard Android resource domain, storing custom <glyph> XMLs under xml/.
        val gradleText = File("build.gradle.kts").readText()
        assertTrue("src/main/res/ui must be registered in Android res.directories", gradleText.contains("\"src/main/res/ui\""))
        assertFalse("res/ui/drawable must not exist so UI glyphs cannot be previewed as VectorDrawable", File("src/main/res/ui/drawable").exists())

        fun assertPrefixes(dirPath: String, vararg prefixes: String): List<File> {
            val dir = File("src/main/$dirPath")
            assertTrue("Missing $dirPath", dir.isDirectory)
            val files = dir.listFiles()?.filter { it.isFile }.orEmpty()
            assertTrue("Empty $dirPath", files.isNotEmpty())
            files.forEach { file ->
                assertTrue(
                    "${file.path} must start with one of ${prefixes.joinToString()}",
                    prefixes.any { file.name.startsWith(it) }
                )
            }
            return files
        }
        assertPrefixes("res/brand/drawable", "brand_")
        assertPrefixes("res/brand/values", "brand_")
        assertPrefixes("res/launcher/drawable", "launcher_")
        assertPrefixes("res/launcher/mipmap-anydpi-v26", "ic_launcher")
        assertPrefixes("res/launcher/values", "launcher_")
        assertPrefixes("res/notification/drawable", "ic_stat_", "notif_")
        assertPrefixes("res/notification/values", "notif_")
        assertPrefixes("res/school/drawable", "school_")
        assertPrefixes("res/school/drawable-nodpi", "school_")
        assertPrefixes("res/theme/values", "theme_")
        assertPrefixes("res/theme/values-night", "theme_")
        assertPrefixes("res/system/raw", "system_")
        assertPrefixes("res/system/xml", "system_")

        // All UI control icons live in res/ui/xml as custom <glyph> XML (packaged in APK res/, non-previewable as images).
        val uiGlyphs = assertPrefixes("res/ui/xml", "ui_ic_")
        assertEquals(30, uiGlyphs.size)
        assertFalse(uiGlyphs.any { it.name == "ui_ic_settings_exchange.xml" })
        uiGlyphs.forEach { file ->
            val root = xml("res/ui/xml/${file.name}")
            assertEquals("glyph", root.tagName)
            assertTrue(root.getAttribute("w").toFloat() > 0f)
            assertTrue(root.getAttribute("h").toFloat() > 0f)
            assertEquals("24", root.getAttribute("vw"))
            assertEquals("24", root.getAttribute("vh"))
            val paths = root.getElementsByTagName("path")
            assertTrue("${file.name} must contain at least one <path>", paths.length >= 1)
            for (i in 0 until paths.length) {
                val d = (paths.item(i) as Element).getAttribute("d")
                assertTrue("${file.name} path[$i] missing d", d.isNotBlank())
            }
        }
        assertEquals(R.xml.ui_ic_tab_home, ClassicTabVectors.resId("home"))
        assertEquals(R.xml.ui_ic_tab_schedule, ClassicTabVectors.resId("schedule"))
        assertEquals(R.xml.ui_ic_tab_services, ClassicTabVectors.resId("services"))
        assertEquals(R.xml.ui_ic_tab_my, ClassicTabVectors.resId("my"))

        val assetsRoot = File("src/main/assets")
        assertEquals(setOf("legal", "school"), assetsRoot.listFiles()?.map { it.name }?.toSet())
        assertTrue(File("src/main/assets/school/bupt/campus_reference.json").isFile)
        assertTrue(File("src/main/assets/school/bupt/map_shahe.png").isFile)
        assertTrue(File("src/main/assets/school/bupt/map_xitucheng.jpg").isFile)
    }

    @Test fun allBrandMarksUseSingleSourcePathAndColorTokens() {
        val colorsDoc = xml("res/brand/values/brand_colors.xml")
        val colorNames = (0 until colorsDoc.getElementsByTagName("color").length).map { i ->
            (colorsDoc.getElementsByTagName("color").item(i) as Element).getAttribute("name")
        }.toSet()
        assertEquals(
            setOf(
                "brand_bg_dark", "brand_fg_dark_left", "brand_fg_dark_right",
                "brand_bg_light", "brand_fg_light_left", "brand_fg_light_right"
            ),
            colorNames
        )

        val pathsMap = stringResources("res/brand/values/brand_paths.xml")
        assertEquals(setOf("brand_path_canvas", "brand_path_mark_left", "brand_path_mark_right",
            "brand_path_mark_dark_left", "brand_path_mark_dark_right"), pathsMap.keys)

        fun logo(name: String, expectedColors: List<String>?): List<String> {
            val root = xml("res/brand/drawable/$name.xml")
            val intrinsic = if (expectedColors != null) "48dp" else "24dp"
            assertEquals(intrinsic, root.getAttribute("android:width"))
            assertEquals(intrinsic, root.getAttribute("android:height"))
            assertEquals("512", root.getAttribute("android:viewportWidth"))
            assertEquals("512", root.getAttribute("android:viewportHeight"))
            val groups = root.getElementsByTagName("group")
            assertEquals(0, groups.length)
            val paths = root.getElementsByTagName("path")
            assertEquals(if (expectedColors != null) 3 else 2, paths.length)
            return List(paths.length) { i ->
                val path = paths.item(i) as Element
                val fill = path.getAttribute("android:fillColor")
                if (expectedColors != null) assertEquals(expectedColors[i], fill)
                else assertEquals("#FFFFFFFF", fill)
                path.getAttribute("android:pathData")
            }
        }

        val expectedArtworkPaths = listOf(
            "@string/brand_path_canvas",
            "@string/brand_path_mark_left",
            "@string/brand_path_mark_right"
        )
        assertEquals(
            expectedArtworkPaths.map { it.replace("mark_", "mark_dark_") },
            logo(
                "brand_artwork_dark",
                listOf("@color/brand_bg_dark", "@color/brand_fg_dark_left", "@color/brand_fg_dark_right")
            )
        )
        assertEquals(
            expectedArtworkPaths,
            logo(
                "brand_artwork_light",
                listOf("@color/brand_bg_light", "@color/brand_fg_light_left", "@color/brand_fg_light_right")
            )
        )
        assertEquals(
            listOf("@string/brand_path_mark_left", "@string/brand_path_mark_right"),
            logo("brand_mark_mono", null)
        )
    }

    @Test fun adaptiveLayersUseTheSameInsetExactlyOnce() {
        fun checkLayer(style: String, artwork: String) {
            val layer = xml("res/launcher/drawable/launcher_foreground_$style.xml")
            assertEquals("inset", layer.tagName)
            assertEquals("16.6667%", layer.getAttribute("android:inset"))
            assertEquals("@drawable/$artwork", layer.getAttribute("android:drawable"))
        }
        checkLayer("mono", "brand_mark_mono")
        for ((style, name) in listOf("dark" to "ic_launcher", "light" to "ic_launcher_light")) {
            val icon = xml("res/launcher/mipmap-anydpi-v26/$name.xml")
            fun layer(tag: String) = (icon.getElementsByTagName(tag).item(0) as Element)
                .getAttribute("android:drawable")
            assertEquals("@color/brand_bg_$style", layer("background"))
            assertEquals("@drawable/launcher_foreground_$style", layer("foreground"))
            assertEquals("@drawable/launcher_foreground_mono", layer("monochrome"))
            checkLayer(style, "brand_artwork_$style")
        }
    }

    @Test fun packageAndDefaultLauncherShareAdaptiveIcon() {
        fun checkIcons(node: Element, resource: String) {
            assertEquals(resource, node.getAttribute("android:icon"))
            assertEquals(resource, node.getAttribute("android:roundIcon"))
        }
        val app = xml("AndroidManifest.xml").getElementsByTagName("application").item(0) as Element
        assertEquals("@string/brand_app_name", app.getAttribute("android:label"))
        checkIcons(app, "@mipmap/ic_launcher_light")
        val aliases = app.getElementsByTagName("activity-alias")
        val expected = mapOf(
            ".LauncherLight" to ("ic_launcher_light" to "@style/AppTheme.SplashLight"),
            ".LauncherDark" to ("ic_launcher" to "@style/AppTheme.SplashLight"),
            ".LauncherLightSplashDark" to ("ic_launcher_light" to "@style/AppTheme.SplashDark"),
            ".LauncherDarkSplashDark" to ("ic_launcher" to "@style/AppTheme.SplashDark")
        )
        assertEquals(expected.size, aliases.length)
        for (i in 0 until aliases.length) {
            val alias = aliases.item(i) as Element
            val (iconName, themeRef) = expected.getValue(alias.getAttribute("android:name"))
            checkIcons(alias, "@mipmap/$iconName")
            assertEquals(themeRef, alias.getAttribute("android:theme"))
        }
    }

    @Test fun launcherAliasMatrixAndTransitionsCoverAllFourPairs() {
        assertEquals("cn.campora.app.LauncherLight", resolveLauncherAlias(AppIconOption.LIGHT, LaunchRevealPreset.LIGHT))
        assertEquals("cn.campora.app.LauncherDark", resolveLauncherAlias(AppIconOption.DARK, LaunchRevealPreset.LIGHT))
        assertEquals("cn.campora.app.LauncherLightSplashDark", resolveLauncherAlias(AppIconOption.LIGHT, LaunchRevealPreset.DARK))
        assertEquals("cn.campora.app.LauncherDarkSplashDark", resolveLauncherAlias(AppIconOption.DARK, LaunchRevealPreset.DARK))

        assertNull(resolveLauncherTransition("cn.campora.app.LauncherLight", AppIconOption.LIGHT, LaunchRevealPreset.LIGHT))
        assertNull(resolveLauncherTransition("cn.campora.app.LauncherDarkSplashDark", AppIconOption.DARK, LaunchRevealPreset.DARK))

        val transition = resolveLauncherTransition("cn.campora.app.LauncherLight", AppIconOption.LIGHT, LaunchRevealPreset.DARK)
        assertNotNull(transition)
        assertEquals("cn.campora.app.LauncherLightSplashDark", transition!!.enableAlias)
        assertEquals(3, transition.disableAliases.size)
        assertFalse(transition.enableAlias in transition.disableAliases)
    }

    @Test fun splashThemesDeclareExplicitBackgroundsAndIcons() {
        val doc = xml("res/theme/values/theme_styles.xml")
        val styles = (0 until doc.getElementsByTagName("style").length)
            .map { doc.getElementsByTagName("style").item(it) as Element }
            .associateBy { it.getAttribute("name") }

        fun styleItems(name: String): Map<String, String> {
            val el = requireNotNull(styles[name]) { "Missing style $name" }
            return (0 until el.getElementsByTagName("item").length)
                .map { el.getElementsByTagName("item").item(it) as Element }
                .associate { it.getAttribute("name") to it.textContent.trim() }
        }

        val light = styleItems("AppTheme.SplashLight")
        assertEquals("@color/brand_bg_light", light["android:windowBackground"])
        assertEquals("@color/brand_bg_light", light["android:windowSplashScreenBackground"])
        assertEquals("@drawable/launcher_foreground_light", light["android:windowSplashScreenAnimatedIcon"])

        val dark = styleItems("AppTheme.SplashDark")
        assertEquals("@color/brand_bg_dark", dark["android:windowBackground"])
        assertEquals("@color/brand_bg_dark", dark["android:windowSplashScreenBackground"])
        assertEquals("@drawable/launcher_foreground_dark", dark["android:windowSplashScreenAnimatedIcon"])
        assertEquals("false", dark["android:windowLightStatusBar"])
    }

    @Test fun notificationSmallIconReusesBrandPathsWithCenteredShift() {
        val stat = xml("res/notification/drawable/ic_stat_campora.xml")
        assertEquals("24dp", stat.getAttribute("android:width"))
        assertEquals("24dp", stat.getAttribute("android:height"))
        assertEquals("768", stat.getAttribute("android:viewportWidth"))
        assertEquals("768", stat.getAttribute("android:viewportHeight"))
        val groups = stat.getElementsByTagName("group")
        assertEquals(1, groups.length)
        val group = groups.item(0) as Element
        assertEquals("128", group.getAttribute("android:translateX"))
        assertEquals("128", group.getAttribute("android:translateY"))
        val statPaths = group.getElementsByTagName("path")
        assertEquals(2, statPaths.length)
        assertEquals("#FFFFFFFF", (statPaths.item(0) as Element).getAttribute("android:fillColor"))
        assertEquals("#FFFFFFFF", (statPaths.item(1) as Element).getAttribute("android:fillColor"))
        assertEquals("@string/brand_path_mark_left", (statPaths.item(0) as Element).getAttribute("android:pathData"))
        assertEquals("@string/brand_path_mark_right", (statPaths.item(1) as Element).getAttribute("android:pathData"))

        val reminderCode = File("src/main/kotlin/cn/campora/app/reminder/ReminderEngine.kt").readText()
        assertTrue(reminderCode.contains("setSmallIcon(R.drawable.ic_stat_campora)"))
    }

    @Test fun exactBrandSvgPathsMatchBothOriginals() {
        val pathsMap = stringResources("res/brand/values/brand_paths.xml")
        // Preserve the canvas-relative paths including all fractional coordinates and arc segments.
        val original = mapOf(
            "brand_path_mark_left" to "m 200.35352,108 -74.46094,74.46094 a 105,105 0 0 0 0,148.49218 105,105 0 0 0 148.49219,0 L 284,321.33789 V 244.9707 l -47.79883,47.79883 a 51,51 0 0 1 -72.125,0 51,51 0 0 1 0,-72.125 L 276.7207,108 Z",
            "brand_path_mark_right" to "m 311.64648,403.99968 74.46094,-74.46094 a 105,105 0 0 0 0,-148.49218 105,105 0 0 0 -148.49219,0 L 228,190.66179 v 76.36719 l 47.79883,-47.79883 a 51,51 0 0 1 72.125,0 51,51 0 0 1 0,72.125 L 235.2793,403.99968 Z",
            "brand_path_mark_dark_left" to "m 200.35352,108 -74.46094,74.46094 a 105,105 0 0 0 0,148.49218 105,105 0 0 0 148.49217,0 L 284,321.33789 V 244.9707 l -47.79883,47.79883 a 51,51 0 0 1 -72.125,0 51,51 0 0 1 0,-72.125 L 276.7207,108 Z",
            "brand_path_mark_dark_right" to "m 311.6465,403.99968 74.4609,-74.46094 a 105,105 0 0 0 0,-148.49218 105,105 0 0 0 -148.49217,0 L 228,190.66179 v 76.36719 l 47.79885,-47.79883 a 51,51 0 0 1 72.125,0 51,51 0 0 1 0,72.125 L 235.2793,403.99968 Z",
        )
        original.forEach { (key, path) -> assertEquals(key, path, pathsMap.getValue(key)) }
    }

    @Test fun superXUsesOriginalArtworkForBothStyles() {
        assertEquals(R.drawable.brand_artwork_dark, AppIconOption.DARK.artworkRes)
        assertEquals(R.drawable.brand_artwork_light, AppIconOption.LIGHT.artworkRes)
        assertEquals(R.string.launcher_icon_dark, AppIconOption.DARK.labelRes)
        assertEquals(R.string.launcher_icon_light, AppIconOption.LIGHT.labelRes)
    }

    @Test fun fromIdDefaultsToLight() {
        assertEquals(AppIconOption.LIGHT, AppIconOption.fromId(null))
        assertEquals(AppIconOption.LIGHT, AppIconOption.fromId(""))
        assertEquals(AppIconOption.LIGHT, AppIconOption.fromId("unknown"))
        assertEquals(AppIconOption.DARK, AppIconOption.fromId("dark"))
        assertEquals(AppIconOption.LIGHT, AppIconOption.fromId("light"))
    }

    @Test fun transitionNoOpWhenAlreadyActive() {
        assertNull(resolveIconTransition(AppIconOption.DARK, AppIconOption.DARK))
        assertNull(resolveIconTransition(AppIconOption.LIGHT, AppIconOption.LIGHT))
    }

    @Test fun transitionEnablesDesiredAndDisablesOthers() {
        val toLight = resolveIconTransition(AppIconOption.DARK, AppIconOption.LIGHT)
        assertNotNull(toLight)
        assertEquals(AppIconOption.LIGHT.aliasClassName, toLight!!.enableAlias)
        assertEquals(listOf(AppIconOption.DARK.aliasClassName), toLight.disableAliases)
        assertFalse(toLight.enableAlias in toLight.disableAliases)

        val toDark = resolveIconTransition(AppIconOption.LIGHT, AppIconOption.DARK)
        assertNotNull(toDark)
        assertEquals(AppIconOption.DARK.aliasClassName, toDark!!.enableAlias)
        assertEquals(listOf(AppIconOption.LIGHT.aliasClassName), toDark.disableAliases)
        assertFalse(toDark.enableAlias in toDark.disableAliases)

        assertTrue(AppIconOption.entries.map { it.aliasClassName }.distinct().size == AppIconOption.entries.size)
    }
}
