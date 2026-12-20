package cn.campora.app.school

import cn.campora.app.feature.home.CampusBusinessContext
import cn.campora.app.feature.home.DailyChannelPolicy
import cn.campora.app.feature.home.campusName
import cn.campora.app.school.api.*
import cn.campora.app.school.registry.SchoolRegistry
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class SchoolBoundaryTest {
    @Test fun schoolImplementationsHaveOneRegistrationPoint() {
        val root = File("src/main/kotlin/cn/campora/app")
        assertTrue(root.isDirectory)
        val schools = SchoolRegistry.byId.keys
        val implementationDirs = File(root, "school").listFiles().orEmpty()
            .filter { it.isDirectory && it.name !in setOf("api", "registry") }
            .map { it.name }.toSet()
        assertEquals(schools, implementationDirs)
        val files = root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        for (file in files) {
            val path = file.relativeTo(root).invariantSeparatorsPath
            val source = file.readText()
            val expected = "cn.campora.app" + path.substringBeforeLast('/', "")
                .split('/').filter { it.isNotEmpty() }.joinToString("") { ".$it" }
            assertEquals(path, expected, source.lineSequence().first { it.startsWith("package ") }.removePrefix("package ").trim())
            if (path == "school/registry/SchoolRegistry.kt") continue
            for (school in schools) {
                if (path.startsWith("school/$school/")) continue
                for (marker in listOf("cn.campora.app.school.$school.", "school/$school/", ".$school.edu.cn", "\"$school\"", "school_emblem_$school")) {
                    assertFalse("$path depends on $marker", source.contains(marker))
                }
            }
        }
    }

    @Test fun registeredSchoolsOwnTheirSettingsAndResources() {
        val providers = SchoolRegistry.providers
        assertEquals(providers.size, providers.map { it.campusKey }.distinct().size)
        assertEquals(providers.size, providers.map { it.channelKey }.distinct().size)
        for (provider in providers) {
            assertSame(provider, SchoolProviders.resolve(provider.school.id))
            assertTrue(provider.externalLinks.keys.all { it in provider.capabilities })
            if (provider.supportsMobileAcademic) assertTrue(provider.slots.isNotEmpty())
            provider.referenceAsset?.let {
                assertTrue(it.startsWith("school/${provider.school.id}/"))
                assertTrue(File("src/main/assets", it).isFile)
            }
            for ((id, label) in provider.school.campuses) {
                assertSame(provider, SchoolRegistry.forCampus(provider.school.id, id))
                assertEquals(label, campusName(provider, id))
                assertNull(SchoolRegistry.forCampus("none", id))
            }
        }
        assertEquals("未选择校区", campusName(SchoolProviders.resolve("none"), "unknown"))
    }

    @Test fun authenticationAndChannelsFailClosed() {
        val unknown = SchoolProviders.resolve("unknown")
        assertEquals(SchoolAuthMode.UNAVAILABLE, unknown.auth)
        assertTrue(unknown.externalLinks.isEmpty())
        assertTrue(unknown.webRoutes.isEmpty())
        val bupt = SchoolProviders.resolve("bupt")
        val tust = SchoolProviders.resolve("tust")
        assertEquals(SchoolAuthMode.SINGLE_SIGN_ON, bupt.auth)
        assertEquals(SchoolAuthMode.CHALLENGE, tust.auth)
        assertEquals(listOf("bus", "schedule"), DailyChannelPolicy.forSchool("bus,schedule", bupt).map { it.route })
        for (provider in listOf(unknown, tust)) {
            assertTrue(DailyChannelPolicy.forSchool("bus,schedule", provider).isEmpty())
            assertTrue(provider.attachmentUrl("42").isEmpty())
        }
    }

    @Test fun identicalStudentNumbersDoNotCrossSchools() {
        val other = CampusBusinessContext.resolve(
            CampusSchools.resolve("tust"), "tust_hexi", SchoolIdentity("1234", "sample", 1L, "bupt"),
            false, "", MobileAcademicState(account = "1234", connected = true), AssignmentState(account = "1234")
        )
        assertNull(other.identity)
        assertNull(other.assignmentState.account)
        assertFalse(other.mobile.connected)
    }
}
