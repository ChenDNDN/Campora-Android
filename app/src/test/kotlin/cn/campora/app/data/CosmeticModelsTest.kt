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
}
