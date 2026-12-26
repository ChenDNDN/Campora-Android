package cn.campora.app.design

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import cn.campora.app.R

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
        assertPrefixes("res/notification/drawable", "ic_stat_", "notif_")
        assertPrefixes("res/notification/values", "notif_")
        assertPrefixes("res/school/drawable", "school_")
        assertPrefixes("res/school/drawable-nodpi", "school_")
        assertPrefixes("res/theme/values", "theme_")
        assertFalse("res/theme/values-night must not exist in light-only app", File("src/main/res/theme/values-night").exists())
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

    @Test fun singleLightBrandMarkUsesSourcePathAndColorTokens() {
        val colorsDoc = xml("res/brand/values/brand_colors.xml")
        val colorNames = (0 until colorsDoc.getElementsByTagName("color").length).map { i ->
            (colorsDoc.getElementsByTagName("color").item(i) as Element).getAttribute("name")
        }.toSet()
        assertEquals(
            setOf("brand_bg_light", "brand_fg_light_left", "brand_fg_light_right"),
            colorNames
        )

        val pathsMap = stringResources("res/brand/values/brand_paths.xml")
        assertEquals(setOf("brand_path_canvas", "brand_path_mark_left", "brand_path_mark_right"), pathsMap.keys)
        assertFalse(File("src/main/res/brand/drawable/brand_artwork_dark.xml").exists())
        assertFalse(File("src/main/res/launcher/drawable/launcher_foreground_dark.xml").exists())

        fun logo(name: String, expectedColors: List<String>?): List<String> {
            val root = xml("res/brand/drawable/$name.xml")
            val intrinsic = if (expectedColors != null) "48dp" else "24dp"
            assertEquals(intrinsic, root.getAttribute("android:width"))
            assertEquals(intrinsic, root.getAttribute("android:height"))
            assertEquals("512", root.getAttribute("android:viewportWidth"))
            assertEquals("512", root.getAttribute("android:viewportHeight"))
            assertEquals(0, root.getElementsByTagName("group").length)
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

        assertEquals(
            listOf("@string/brand_path_canvas", "@string/brand_path_mark_left", "@string/brand_path_mark_right"),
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
        checkLayer("light", "brand_artwork_light")

        val icon = xml("res/launcher/mipmap-anydpi-v26/ic_launcher.xml")
        fun layer(tag: String) = (icon.getElementsByTagName(tag).item(0) as Element)
            .getAttribute("android:drawable")
        assertEquals("@color/brand_bg_light", layer("background"))
        assertEquals("@drawable/launcher_foreground_light", layer("foreground"))
        assertEquals("@drawable/launcher_foreground_mono", layer("monochrome"))
        assertFalse(File("src/main/res/launcher/mipmap-anydpi-v26/ic_launcher_light.xml").exists())
    }

    @Test fun mainActivityIsSoleLauncherEntryWithLightAdaptiveIcon() {
        val manifest = xml("AndroidManifest.xml")
        val app = manifest.getElementsByTagName("application").item(0) as Element
        assertEquals("@string/brand_app_name", app.getAttribute("android:label"))
        assertEquals("@mipmap/ic_launcher", app.getAttribute("android:icon"))
        assertEquals("@mipmap/ic_launcher", app.getAttribute("android:roundIcon"))
        assertEquals(0, app.getElementsByTagName("activity-alias").length)

        val activities = app.getElementsByTagName("activity")
        var foundMainLauncher = false
        for (i in 0 until activities.length) {
            val el = activities.item(i) as Element
            if (el.getAttribute("android:name") == ".MainActivity") {
                assertEquals("true", el.getAttribute("android:exported"))
                val filters = el.getElementsByTagName("intent-filter")
                assertTrue(filters.length >= 1)
                foundMainLauncher = true
            }
        }
        assertTrue("MainActivity must declare the LAUNCHER entry", foundMainLauncher)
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

    @Test fun exactLightBrandSvgPathsMatchOriginal() {
        val pathsMap = stringResources("res/brand/values/brand_paths.xml")
        val original = mapOf(
            "brand_path_mark_left" to "m 200.35352,108 -74.46094,74.46094 a 105,105 0 0 0 0,148.49218 105,105 0 0 0 148.49219,0 L 284,321.33789 V 244.9707 l -47.79883,47.79883 a 51,51 0 0 1 -72.125,0 51,51 0 0 1 0,-72.125 L 276.7207,108 Z",
            "brand_path_mark_right" to "m 311.64648,403.99968 74.46094,-74.46094 a 105,105 0 0 0 0,-148.49218 105,105 0 0 0 -148.49219,0 L 228,190.66179 v 76.36719 l 47.79883,-47.79883 a 51,51 0 0 1 72.125,0 51,51 0 0 1 0,72.125 L 235.2793,403.99968 Z"
        )
        original.forEach { (key, path) -> assertEquals(key, path, pathsMap.getValue(key)) }
    }
}
