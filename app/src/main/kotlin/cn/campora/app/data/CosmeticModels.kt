package cn.campora.app.data

import org.json.JSONObject

internal enum class AvatarRingStyle(val wire: String) {
    SOLID("solid"),
    GRADIENT("gradient");

    companion object {
        fun fromWire(value: String?): AvatarRingStyle =
            if (value?.trim()?.lowercase() == "gradient") GRADIENT else SOLID
    }
}

internal enum class NameplateStyle(val wire: String) {
    TEXT("text"),
    PILL("pill"),
    GRADIENT_TEXT("gradient_text");

    companion object {
        fun fromWire(value: String?): NameplateStyle = when (value?.trim()?.lowercase()) {
            "pill" -> PILL
            "gradient_text" -> GRADIENT_TEXT
            else -> TEXT
        }
    }
}

internal data class AvatarRingItem(
    val id: String,
    val name: String,
    val style: AvatarRingStyle = AvatarRingStyle.SOLID,
    val lightStartHex: String,
    val lightEndHex: String = lightStartHex,
    val darkStartHex: String = lightStartHex,
    val darkEndHex: String = darkStartHex
)

internal data class NameplateItem(
    val id: String,
    val name: String,
    val label: String,
    val style: NameplateStyle = NameplateStyle.PILL,
    val lightFgHex: String,
    val darkFgHex: String = lightFgHex,
    val lightEndFgHex: String = lightFgHex,
    val darkEndFgHex: String = darkFgHex,
    val lightBgHex: String = "",
    val darkBgHex: String = ""
)

internal data class UserCosmeticsState(
    val rings: List<AvatarRingItem> = emptyList(),
    val lockedRings: List<AvatarRingItem> = emptyList(),
    val activeRingId: String? = null,
    val nameplates: List<NameplateItem> = emptyList(),
    val lockedNameplates: List<NameplateItem> = emptyList(),
    val activeNameplateId: String? = null,
    val loaded: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
    val ownerAccountUid: String? = null
) {
    val activeRing: AvatarRingItem?
        get() = activeRingId?.let { id -> rings.firstOrNull { it.id == id } }

    val activeNameplate: NameplateItem?
        get() = activeNameplateId?.let { id -> nameplates.firstOrNull { it.id == id } }

    fun belongsTo(accountKey: String?): Boolean =
        !accountKey.isNullOrBlank() && ownerAccountUid == accountKey

    fun forAccount(accountKey: String?): UserCosmeticsState =
        if (belongsTo(accountKey)) this else UserCosmeticsState()
}

internal object CosmeticsCodec {
    private val hexRegex = Regex("^#?[0-9a-fA-F]{6}([0-9a-fA-F]{2})?$")

    fun normalizeHex(raw: String?, fallback: String = ""): String {
        val clean = raw?.trim().orEmpty()
        if (clean.isEmpty() || !hexRegex.matches(clean)) return fallback
        return if (clean.startsWith("#")) clean.uppercase() else "#${clean.uppercase()}"
    }

    fun parseColorArgb(raw: String?, fallbackArgb: Long): Long {
        val hex = normalizeHex(raw).removePrefix("#")
        if (hex.length != 6 && hex.length != 8) return fallbackArgb
        val full = if (hex.length == 6) "FF$hex" else hex
        return runCatching { full.toLong(16) }.getOrDefault(fallbackArgb)
    }

    private fun parseRings(arr: org.json.JSONArray?): List<AvatarRingItem> = buildList {
        if (arr == null) return@buildList
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id").trim()
            val name = obj.optString("name").trim()
            val lightStart = normalizeHex(obj.optString("lightStart"))
            if (id.isEmpty() || name.isEmpty() || lightStart.isEmpty()) continue
            val lightEnd = normalizeHex(obj.optString("lightEnd"), lightStart)
            val darkStart = normalizeHex(obj.optString("darkStart"), lightStart)
            val darkEnd = normalizeHex(obj.optString("darkEnd"), darkStart)
            add(
                AvatarRingItem(
                    id = id,
                    name = name,
                    style = AvatarRingStyle.fromWire(obj.optString("style")),
                    lightStartHex = lightStart,
                    lightEndHex = lightEnd,
                    darkStartHex = darkStart,
                    darkEndHex = darkEnd
                )
            )
        }
    }

    private fun parseNameplates(arr: org.json.JSONArray?): List<NameplateItem> = buildList {
        if (arr == null) return@buildList
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id").trim()
            val name = obj.optString("name").trim()
            val label = obj.optString("label").trim().ifBlank { name }
            val lightFg = normalizeHex(obj.optString("lightFg"))
            if (id.isEmpty() || name.isEmpty() || lightFg.isEmpty()) continue
            val darkFg = normalizeHex(obj.optString("darkFg"), lightFg)
            val lightEndFg = normalizeHex(obj.optString("lightEndFg"), lightFg)
            val darkEndFg = normalizeHex(obj.optString("darkEndFg"), darkFg)
            val lightBg = normalizeHex(obj.optString("lightBg"))
            val darkBg = normalizeHex(obj.optString("darkBg"), lightBg)
            add(
                NameplateItem(
                    id = id,
                    name = name,
                    label = label,
                    style = NameplateStyle.fromWire(obj.optString("style")),
                    lightFgHex = lightFg,
                    darkFgHex = darkFg,
                    lightEndFgHex = lightEndFg,
                    darkEndFgHex = darkEndFg,
                    lightBgHex = lightBg,
                    darkBgHex = darkBg
                )
            )
        }
    }

    fun parse(rawJson: String): UserCosmeticsState {
        val root = JSONObject(rawJson)
        val rings = parseRings(root.optJSONArray("rings"))
        val unlockedRingIds = rings.mapTo(mutableSetOf()) { it.id }
        val lockedRings = parseRings(root.optJSONArray("lockedRings"))
            .filter { it.id !in unlockedRingIds }
        val nameplates = parseNameplates(root.optJSONArray("nameplates"))
        val unlockedPlateIds = nameplates.mapTo(mutableSetOf()) { it.id }
        val lockedNameplates = parseNameplates(root.optJSONArray("lockedNameplates"))
            .filter { it.id !in unlockedPlateIds }
        val activeRingId = root.optString("activeRingId").takeUnless { it.isBlank() || it == "null" }
        val activeNameplateId = root.optString("activeNameplateId").takeUnless { it.isBlank() || it == "null" }
        return UserCosmeticsState(
            rings = rings,
            lockedRings = lockedRings,
            activeRingId = activeRingId?.takeIf { id -> rings.any { it.id == id } },
            nameplates = nameplates,
            lockedNameplates = lockedNameplates,
            activeNameplateId = activeNameplateId?.takeIf { id -> nameplates.any { it.id == id } },
            loaded = true
        )
    }

    fun encodeEquip(ringId: String?, nameplateId: String?): String {
        val obj = JSONObject()
        obj.put("ringId", ringId?.takeIf { it.isNotBlank() } ?: JSONObject.NULL)
        obj.put("nameplateId", nameplateId?.takeIf { it.isNotBlank() } ?: JSONObject.NULL)
        return obj.toString()
    }
}
