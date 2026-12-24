package cn.campora.app.data

import org.json.JSONObject

internal data class InboxAttachment(
    val id: String,
    val kind: String,
    val name: String,
    val ring: AvatarRingItem? = null,
    val nameplate: NameplateItem? = null
)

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
    val attachments: List<InboxAttachment> = emptyList(),
    val expiresAtSec: Long? = null,
    val expired: Boolean = false,
    val readAtSec: Long? = null,
    val claimedAtSec: Long? = null,
    val createdAtSec: Long = 0L
) {
    val resolvedAttachments: List<InboxAttachment>
        get() = if (attachments.isNotEmpty()) attachments
        else if (!cosmeticId.isNullOrBlank()) listOf(
            InboxAttachment(
                id = cosmeticId,
                kind = cosmeticKind.orEmpty(),
                name = cosmeticName ?: cosmeticId,
                ring = ring,
                nameplate = nameplate
            )
        ) else emptyList()
    val isRead: Boolean get() = readAtSec != null && readAtSec > 0L
    val isClaimed: Boolean get() = claimedAtSec != null && claimedAtSec > 0L
    val hasAttachment: Boolean get() = resolvedAttachments.isNotEmpty()
    val canClaim: Boolean get() = hasAttachment && !isClaimed && !expired
    val canDelete: Boolean get() = !hasAttachment || isClaimed || expired
}

internal data class UserInboxState(
    val items: List<InboxMessage> = emptyList(),
    val unreadCount: Int = 0,
    val unclaimedCount: Int = 0,
    val loaded: Boolean = false,
    val loading: Boolean = false,
    val busy: Boolean = false,
    val error: String? = null,
    val ownerAccountUid: String? = null
) {
    val hasReminder: Boolean get() = unreadCount > 0 || unclaimedCount > 0

    fun belongsTo(accountKey: String?): Boolean =
        !accountKey.isNullOrBlank() && ownerAccountUid == accountKey

    fun forAccount(accountKey: String?): UserInboxState =
        if (belongsTo(accountKey)) this else UserInboxState()
}

internal data class InboxClaimResult(
    val inbox: UserInboxState,
    val cosmetics: UserCosmeticsState
)

internal object InboxCodec {
    private fun parseAttachment(cosObj: JSONObject): InboxAttachment? {
        val cosId = cosObj.optString("id").trim().takeIf { it.isNotEmpty() && it != "null" } ?: return null
        val cosKind = cosObj.optString("kind").trim().lowercase()
        val cosName = cosObj.optString("name").trim().ifBlank { cosId }
        if (cosKind == "ring") {
            val lightStart = CosmeticsCodec.normalizeHex(cosObj.optString("lightStart"))
            if (lightStart.isEmpty()) return null
            val ring = AvatarRingItem(
                id = cosId,
                name = cosName,
                style = AvatarRingStyle.fromWire(cosObj.optString("style")),
                lightStartHex = lightStart,
                lightEndHex = CosmeticsCodec.normalizeHex(cosObj.optString("lightEnd"), lightStart),
                darkStartHex = CosmeticsCodec.normalizeHex(cosObj.optString("darkStart"), lightStart),
                darkEndHex = CosmeticsCodec.normalizeHex(cosObj.optString("darkEnd"), lightStart)
            )
            return InboxAttachment(id = cosId, kind = "ring", name = cosName, ring = ring)
        }
        if (cosKind == "nameplate") {
            val lightFg = CosmeticsCodec.normalizeHex(cosObj.optString("lightFg"))
            if (lightFg.isEmpty()) return null
            val plate = NameplateItem(
                id = cosId,
                name = cosName,
                label = cosObj.optString("label").ifBlank { cosName },
                style = NameplateStyle.fromWire(cosObj.optString("style")),
                lightFgHex = lightFg,
                darkFgHex = CosmeticsCodec.normalizeHex(cosObj.optString("darkFg"), lightFg),
                lightEndFgHex = CosmeticsCodec.normalizeHex(cosObj.optString("lightEndFg"), lightFg),
                darkEndFgHex = CosmeticsCodec.normalizeHex(cosObj.optString("darkEndFg"), lightFg),
                lightBgHex = CosmeticsCodec.normalizeHex(cosObj.optString("lightBg")),
                darkBgHex = CosmeticsCodec.normalizeHex(cosObj.optString("darkBg"))
            )
            return InboxAttachment(id = cosId, kind = "nameplate", name = cosName, nameplate = plate)
        }
        return null
    }

    fun parse(rawJson: String): UserInboxState {
        val root = JSONObject(rawJson)
        val arr = root.optJSONArray("items")
        val items = buildList {
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optLong("id", 0L)
                    if (id <= 0L) continue
                    val cosArr = obj.optJSONArray("cosmetics")
                    val attachments = buildList {
                        if (cosArr != null) {
                            for (j in 0 until cosArr.length()) {
                                val cObj = cosArr.optJSONObject(j) ?: continue
                                parseAttachment(cObj)?.let(::add)
                            }
                        }
                    }
                    val cosId = obj.optString("cosmeticId").takeUnless { it.isBlank() || it == "null" }
                    val cosKind = obj.optString("cosmeticKind").takeUnless { it.isBlank() || it == "null" }
                    val cosObj = obj.optJSONObject("cosmetic")
                    val fallbackAtt = if (attachments.isEmpty() && cosObj != null && cosId != null && cosKind != null) {
                        val copy = JSONObject(cosObj.toString()).put("id", cosId).put("kind", cosKind)
                        parseAttachment(copy)
                    } else null
                    val finalAttachments = if (attachments.isNotEmpty()) attachments else listOfNotNull(fallbackAtt)
                    val first = finalAttachments.firstOrNull()
                    add(
                        InboxMessage(
                            id = id,
                            senderName = obj.optString("senderName").ifBlank { "Campora 团队" },
                            title = obj.optString("title"),
                            content = obj.optString("content"),
                            cosmeticId = first?.id ?: cosId,
                            cosmeticKind = first?.kind ?: cosKind,
                            cosmeticName = first?.name ?: cosObj?.optString("name")?.takeIf { it.isNotBlank() },
                            ring = first?.ring,
                            nameplate = first?.nameplate,
                            attachments = finalAttachments,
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
