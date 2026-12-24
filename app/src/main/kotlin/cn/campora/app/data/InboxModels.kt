package cn.campora.app.data

import org.json.JSONObject

internal data class InboxMessage(
    val id: Long,
    val senderName: String,
    val title: String,
    val content: String,
    val cosmeticId: String? = null,
    val cosmeticKind: String? = null,
    val cosmeticName: String? = null,
    val ring: AvatarRingItem? = null,
    val nameplate: NameplateItem? = null,
    val expiresAtSec: Long? = null,
    val expired: Boolean = false,
    val readAtSec: Long? = null,
    val claimedAtSec: Long? = null,
    val createdAtSec: Long = 0L
) {
    val isRead: Boolean get() = readAtSec != null && readAtSec > 0L
    val isClaimed: Boolean get() = claimedAtSec != null && claimedAtSec > 0L
    val hasAttachment: Boolean get() = !cosmeticId.isNullOrBlank()
    val canClaim: Boolean get() = hasAttachment && !isClaimed && !expired
    val canDelete: Boolean get() = !hasAttachment || isClaimed || expired
}

internal data class UserInboxState(
    val items: List<InboxMessage> = emptyList(),
    val unreadCount: Int = 0,
    val unclaimedCount: Int = 0,
    val loaded: Boolean = false,
    val busy: Boolean = false
) {
    val hasReminder: Boolean get() = unreadCount > 0 || unclaimedCount > 0
}

internal data class InboxClaimResult(
    val inbox: UserInboxState,
    val cosmetics: UserCosmeticsState
)

internal object InboxCodec {
    fun parse(rawJson: String): UserInboxState {
        val root = JSONObject(rawJson)
        val arr = root.optJSONArray("items")
        val items = buildList {
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optLong("id", 0L)
                    if (id <= 0L) continue
                    val cosId = obj.optString("cosmeticId").takeUnless { it.isBlank() || it == "null" }
                    val cosKind = obj.optString("cosmeticKind").takeUnless { it.isBlank() || it == "null" }
                    val cosObj = obj.optJSONObject("cosmetic")
                    var ring: AvatarRingItem? = null
                    var plate: NameplateItem? = null
                    val cosName = cosObj?.optString("name")?.takeIf { it.isNotBlank() }
                    if (cosObj != null && cosId != null) {
                        if (cosKind == "ring") {
                            val lightStart = CosmeticsCodec.normalizeHex(cosObj.optString("lightStart"))
                            if (lightStart.isNotEmpty()) {
                                ring = AvatarRingItem(
                                    id = cosId,
                                    name = cosName ?: cosId,
                                    style = AvatarRingStyle.fromWire(cosObj.optString("style")),
                                    lightStartHex = lightStart,
                                    lightEndHex = CosmeticsCodec.normalizeHex(cosObj.optString("lightEnd"), lightStart),
                                    darkStartHex = CosmeticsCodec.normalizeHex(cosObj.optString("darkStart"), lightStart),
                                    darkEndHex = CosmeticsCodec.normalizeHex(cosObj.optString("darkEnd"), lightStart)
                                )
                            }
                        } else if (cosKind == "nameplate") {
                            val lightFg = CosmeticsCodec.normalizeHex(cosObj.optString("lightFg"))
                            if (lightFg.isNotEmpty()) {
                                val nm = cosName ?: cosId
                                plate = NameplateItem(
                                    id = cosId,
                                    name = nm,
                                    label = cosObj.optString("label").ifBlank { nm },
                                    style = NameplateStyle.fromWire(cosObj.optString("style")),
                                    lightFgHex = lightFg,
                                    darkFgHex = CosmeticsCodec.normalizeHex(cosObj.optString("darkFg"), lightFg),
                                    lightEndFgHex = CosmeticsCodec.normalizeHex(cosObj.optString("lightEndFg"), lightFg),
                                    darkEndFgHex = CosmeticsCodec.normalizeHex(cosObj.optString("darkEndFg"), lightFg),
                                    lightBgHex = CosmeticsCodec.normalizeHex(cosObj.optString("lightBg")),
                                    darkBgHex = CosmeticsCodec.normalizeHex(cosObj.optString("darkBg"))
                                )
                            }
                        }
                    }
                    add(
                        InboxMessage(
                            id = id,
                            senderName = obj.optString("senderName").ifBlank { "Campora 团队" },
                            title = obj.optString("title"),
                            content = obj.optString("content"),
                            cosmeticId = cosId,
                            cosmeticKind = cosKind,
                            cosmeticName = cosName,
                            ring = ring,
                            nameplate = plate,
                            expiresAtSec = obj.optLong("expiresAt", 0L).takeIf { it > 0L },
                            expired = obj.optBoolean("expired", false),
                            readAtSec = obj.optLong("readAt", 0L).takeIf { it > 0L },
                            claimedAtSec = obj.optLong("claimedAt", 0L).takeIf { it > 0L },
                            createdAtSec = obj.optLong("createdAt", 0L)
                        )
                    )
                }
            }
        }
        return UserInboxState(
            items = items,
            unreadCount = root.optInt("unreadCount", items.count { !it.isRead }),
            unclaimedCount = root.optInt("unclaimedCount", items.count { it.canClaim }),
            loaded = true
        )
    }

    fun parseClaimResult(rawJson: String): InboxClaimResult {
        val root = JSONObject(rawJson)
        val inbox = parse(root.optJSONObject("inbox")?.toString() ?: "{}")
        val cosmetics = CosmeticsCodec.parse(root.optJSONObject("cosmetics")?.toString() ?: "{}")
        return InboxClaimResult(inbox = inbox, cosmetics = cosmetics)
    }
}
