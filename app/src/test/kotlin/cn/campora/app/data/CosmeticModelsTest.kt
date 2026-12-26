package cn.campora.app.data

import org.junit.Assert.*
import org.junit.Test

class CosmeticModelsTest {
    @Test fun parseHandlesValidAndInvalidCosmetics() {
        val raw = """
            {
              "activeRingId": "emerald",
              "activeNameplateId": "missing",
              "rings": [
                {"id": "emerald", "name": "翡翠", "style": "gradient", "lightStart": "#0E4F43", "lightEnd": "#299D7C", "darkStart": "2EC492"},
                {"id": "bad", "name": "无效", "lightStart": "not-a-color"}
              ],
              "nameplates": [
                {"id": "pioneer", "name": "先驱", "label": "先行者", "style": "pill", "lightFg": "#0E4F43", "lightBg": "#E6F4EF"}
              ]
            }
        """.trimIndent()
        val state = CosmeticsCodec.parse(raw)
        assertTrue(state.loaded)
        assertEquals(1, state.rings.size)
        assertEquals("emerald", state.activeRingId)
        assertEquals(AvatarRingStyle.GRADIENT, state.activeRing?.style)
        assertEquals("#2EC492", state.activeRing?.darkStartHex)
        assertNull(state.activeNameplateId)
        assertEquals(1, state.nameplates.size)
        assertEquals("先行者", state.nameplates.first().label)
    }

    @Test fun encodeEquipSerializesNullsForUnequip() {
        val encoded = CosmeticsCodec.encodeEquip(null, "pioneer")
        assertTrue(encoded.contains("\"ringId\":null"))
        assertTrue(encoded.contains("\"nameplateId\":\"pioneer\""))
    }

    @Test fun parseLockedCosmeticsDeduplicatesAndNeverMatchesActive() {
        val raw = """
            {
              "activeRingId": "locked_only",
              "activeNameplateId": "locked_plate",
              "rings": [
                {"id": "emerald", "name": "翡翠", "style": "solid", "lightStart": "#0E4F43"}
              ],
              "lockedRings": [
                {"id": "emerald", "name": "重复翡翠", "style": "solid", "lightStart": "#0E4F43"},
                {"id": "locked_only", "name": "星夜", "style": "gradient", "lightStart": "#1F2937", "lightEnd": "#6366F1"}
              ],
              "nameplates": [],
              "lockedNameplates": [
                {"id": "locked_plate", "name": "创始者", "label": "创始者", "style": "pill", "lightFg": "#0E4F43", "lightBg": "#E6F4EF"}
              ]
            }
        """.trimIndent()
        val state = CosmeticsCodec.parse(raw)
        assertNull(state.activeRingId)
        assertNull(state.activeNameplateId)
        assertEquals(listOf("emerald"), state.rings.map { it.id })
        assertEquals(listOf("locked_only"), state.lockedRings.map { it.id })
        assertEquals(listOf("locked_plate"), state.lockedNameplates.map { it.id })
    }

    @Test fun parseOmitsLockedArraysForBackwardCompatibility() {
        val raw = """{"rings":[],"nameplates":[]}"""
        val state = CosmeticsCodec.parse(raw)
        assertTrue(state.lockedRings.isEmpty())
        assertTrue(state.lockedNameplates.isEmpty())
    }
}
