package cn.campora.app.data

import org.json.JSONObject
import java.net.URI
import cn.campora.app.BuildConfig

internal class CamporaCloudApiException(
    val code: Int,
    val detail: String
) : Exception("cloud_http_${code}_$detail")

internal data class CamporaCloudUser(
    val userId: Long,
    val accountUid: String,
    val email: String = "",
    val qqBound: Boolean = false,
    val openId: String = "",
    val nickname: String = "",
    val avatarUrl: String? = null,
    val qqAvatarUrl: String? = null,
    val customAvatar: Boolean = false,
    val hasPassword: Boolean = false
)

internal data class CamporaCloudAuthResult(
    val token: String,
    val expiresAtSec: Long,
    val user: CamporaCloudUser
) {
    val userId: Long get() = user.userId
    val accountUid: String get() = user.accountUid
    val email: String get() = user.email
    val qqBound: Boolean get() = user.qqBound
    val openId: String get() = user.openId
    val nickname: String get() = user.nickname
    val avatarUrl: String? get() = user.avatarUrl
    val hasPassword: Boolean get() = user.hasPassword
}

internal enum class EmailAuthStartMode { PASSWORD, VERIFY_REGISTER, VERIFY_LOGIN }

internal data class EmailAuthStartResult(
    val mode: EmailAuthStartMode,
    val email: String,
    val cooldownSeconds: Int = 60
)

internal sealed interface EmailCodeVerifyResult {
    data class Authenticated(val auth: CamporaCloudAuthResult) : EmailCodeVerifyResult
    data class SetPassword(val email: String, val signupToken: String) : EmailCodeVerifyResult
}

internal data class PasswordPolicyStatus(
    val validLength: Boolean,
    val hasTwoCategories: Boolean,
    val notWeakOrEmail: Boolean
) {
    val ok: Boolean get() = validLength && hasTwoCategories && notWeakOrEmail
}

internal data class CamporaAppVersionInfo(
    val latestVersionName: String,
    val latestVersionCode: Int,
    val minSupportedVersionCode: Int,
    val forceUpdate: Boolean,
    val releaseNotes: String,
    val downloadUrl: String
) {
    fun hasUpdate(currentVersionCode: Int): Boolean = latestVersionCode > currentVersionCode
    fun requiresForceUpdate(currentVersionCode: Int): Boolean =
        forceUpdate && minSupportedVersionCode > currentVersionCode
}

internal data class CamporaCloudNotice(
    val id: String,
    val title: String,
    val content: String,
    val level: String = "info",
    val pinned: Boolean = false,
    val publishedAtSec: Long = 0L
) {
    val dismissKey: String get() = if (publishedAtSec > 0L) "$id:$publishedAtSec" else id
}

internal data class CamporaCloudMetaState(
    val versionInfo: CamporaAppVersionInfo? = null,
    val checkingVersion: Boolean = false,
    val versionError: String = "",
    val notices: List<CamporaCloudNotice> = emptyList(),
    val dismissedNoticeIds: Set<String> = emptySet()
) {
    val visibleNotices: List<CamporaCloudNotice>
        get() = notices.filter { it.pinned || (it.dismissKey !in dismissedNoticeIds && it.id !in dismissedNoticeIds) }
}

internal object CamporaCloudCodec {
    private val emailRegex = Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,63}$")
    private val weakPasswords = setOf(
        "12345678", "87654321", "123456789", "00000000", "88888888",
        "password", "password1", "qwerty12", "qwerty123"
    )

    fun evaluatePassword(password: String, email: String = ""): PasswordPolicyStatus {
        val validLength = password.length in 8..64
        val hasLetter = password.any { it.isLetter() }
        val hasDigit = password.any { it.isDigit() }
        val hasSymbol = password.any { !it.isLetterOrDigit() && !it.isWhitespace() }
        val hasTwoCategories = (if (hasLetter) 1 else 0) + (if (hasDigit) 1 else 0) + (if (hasSymbol) 1 else 0) >= 2
        val lower = password.lowercase()
        val localPart = email.substringBefore('@', "").trim().lowercase()
        val notWeakOrEmail = password.toSet().size > 1 &&
            lower !in weakPasswords &&
            !(localPart.length >= 4 && lower == localPart)
        return PasswordPolicyStatus(validLength, hasTwoCategories, notWeakOrEmail)
    }

    fun isValidEmail(raw: String): Boolean {
        val clean = raw.trim()
        return clean.length in 5..128 && emailRegex.matches(clean)
    }

    fun safeHttpsUrl(raw: String): String? = runCatching {
        val uri = URI(raw.trim())
        if (uri.scheme?.lowercase() != "https" || uri.host.isNullOrBlank() || uri.userInfo != null) null
        else uri.toASCIIString()
    }.getOrNull()

    fun safeAvatarUrl(raw: String): String? {
        val clean = raw.trim()
        if (clean.isEmpty()) return null
        QqSessionRules.avatar(clean)?.let { return it }
        return runCatching {
            val uri = URI(clean)
            val host = uri.host?.lowercase() ?: return null
            val apiHost = runCatching { URI(BuildConfig.CAMPORA_API_BASE_URL).host?.lowercase() }.getOrNull()
            val allowedHost = host == "api.campora.cn" || (apiHost != null && host == apiHost)
            val path = uri.path ?: return null
            if (uri.scheme?.lowercase() != "https" || uri.userInfo != null || !allowedHost) return null
            if (!path.startsWith("/v1/avatars/")) return null
            uri.toASCIIString()
        }.getOrNull()
    }

    fun parseErrorDetail(body: String): String = runCatching {
        JSONObject(body).optString("detail", "").trim()
    }.getOrDefault("")

    fun friendlyError(error: Throwable, fallback: String): String {
        val api = error as? CamporaCloudApiException ?: return fallback
        if (api.detail.startsWith("code_cooldown:")) {
            val sec = api.detail.removePrefix("code_cooldown:").toIntOrNull()?.coerceAtLeast(1) ?: 60
            return "发送过于频繁，请 $sec 秒后重试"
        }
        return when (api.detail) {
            "invalid_email" -> "邮箱格式不正确，请检查后重试"
            "invalid_password_length" -> "密码长度需为 8 至 64 位"
            "weak_password" -> "密码过于简单，请更换为更安全的组合"
            "password_needs_two_categories" -> "密码需至少包含字母、数字、符号中的两种"
            "invalid_current_password" -> "当前密码不正确"
            "password_not_set" -> "当前账户尚未设置邮箱密码"
            "email_service_not_configured", "email_send_failed" -> "邮件服务暂不可用，请稍后再试或使用 QQ 登录"
            "too_many_code_requests", "too_many_verify_attempts" -> "操作过于频繁，请稍后再试"
            "code_expired" -> "验证码已过期或失效，请重新发送"
            "invalid_code" -> "验证码不正确，请核对后重试"
            "invalid_signup_token", "signup_token_expired" -> "注册会话已过期，请重新验证邮箱"
            "avatar_too_large" -> "头像文件过大，请重新选择图片"
            "unsupported_avatar_format", "invalid_avatar_base64" -> "暂不支持该图片格式，请选择 JPG、PNG 或 WebP"
            "no_qq_avatar_available" -> "暂无可恢复的 QQ 头像，请重新授权 QQ 后重试"
            "email_already_registered" -> "该邮箱已注册 Campora 账户，请直接登录"
            "invalid_credentials" -> "邮箱、Campora ID 或密码不正确"
            "email_already_bound" -> "该邮箱已绑定其他 Campora 账户"
            "qq_already_bound" -> "该 QQ 已绑定其他 Campora 账户"
            "invalid_nickname" -> "昵称不能为空且不超过 64 个字符"
            "cannot_unbind_last_method" -> "请至少保留邮箱或 QQ 中的一种登录方式"
            "invalid_or_expired_token", "missing_bearer_token", "empty_bearer_token" -> "云端登录状态已失效，请重新登录"
            "qq_token_invalid", "qq_app_id_mismatch" -> "QQ 授权校验未通过，请重新授权"
            else -> fallback
        }
    }

    fun parseUser(user: JSONObject): CamporaCloudUser {
        val userId = user.getLong("id")
        val openId = user.optString("qq_openid", "").takeUnless { it == "null" }.orEmpty().trim()
        val rawUid = user.optString("account_uid", "").takeUnless { it == "null" }.orEmpty().trim()
        val accountUid = rawUid.ifBlank { "CMP-${userId.toString().padStart(6, '0')}" }
        val email = user.optString("email", "").takeUnless { it == "null" }.orEmpty().trim().lowercase()
        val qqBound = if (user.has("qq_bound")) user.optBoolean("qq_bound", openId.isNotBlank()) else openId.isNotBlank()
        val hasPassword = user.optBoolean("has_password", email.isNotBlank())
        require(userId > 0L && (openId.isNotBlank() || email.isNotBlank() || rawUid.isNotBlank()))
        val avatarUrl = safeAvatarUrl(user.optString("avatar_url", "").takeUnless { it == "null" }.orEmpty())
        val qqAvatarUrl = QqSessionRules.avatar(user.optString("qq_avatar_url", "").takeUnless { it == "null" }.orEmpty())
        val customAvatar = user.optBoolean("custom_avatar", avatarUrl?.contains("/v1/avatars/") == true)
        return CamporaCloudUser(
            userId = userId,
            accountUid = accountUid.take(32),
            email = email.take(128),
            qqBound = qqBound,
            openId = openId.take(256),
            nickname = user.optString("nickname", "").takeUnless { it == "null" }.orEmpty().trim().take(128),
            avatarUrl = avatarUrl,
            qqAvatarUrl = qqAvatarUrl,
            customAvatar = customAvatar,
            hasPassword = hasPassword
        )
    }

    fun parseUserEnvelope(raw: String): CamporaCloudUser {
        val json = JSONObject(raw)
        return parseUser(json.getJSONObject("user"))
    }

    fun parseAuthResult(raw: String): CamporaCloudAuthResult {
        val json = JSONObject(raw)
        val token = json.getString("token").trim()
        val expiresAtSec = json.getLong("expires_at")
        val user = parseUser(json.getJSONObject("user"))
        require(token.isNotBlank() && token.length <= 512 && expiresAtSec > 0L)
        return CamporaCloudAuthResult(
            token = token,
            expiresAtSec = expiresAtSec,
            user = user
        )
    }

    fun parseAppVersion(raw: String): CamporaAppVersionInfo {
        val json = JSONObject(raw)
        val latestName = json.getString("latestVersionName").trim()
        val latestCode = json.getInt("latestVersionCode")
        val minSupported = json.optInt("minSupportedVersionCode", 0)
        val force = json.optBoolean("forceUpdate", false)
        val notes = json.optString("releaseNotes").trim().take(1000)
        val url = safeHttpsUrl(json.optString("downloadUrl"))
            ?: "https://github.com/campora-team/campora-android/releases/latest"
        require(latestName.isNotBlank() && latestCode > 0)
        return CamporaAppVersionInfo(
            latestVersionName = latestName,
            latestVersionCode = latestCode,
            minSupportedVersionCode = minSupported,
            forceUpdate = force,
            releaseNotes = notes,
            downloadUrl = url
        )
    }

    fun parseNotices(raw: String): List<CamporaCloudNotice> {
        val json = JSONObject(raw)
        val arr = json.optJSONArray("items") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val id = item.optString("id").trim()
                val title = item.optString("title").trim()
                val content = item.optString("content").trim()
                if (id.isBlank() || (title.isBlank() && content.isBlank())) continue
                add(
                    CamporaCloudNotice(
                        id = id.take(64),
                        title = title.take(120),
                        content = content.take(500),
                        level = item.optString("level", "info").trim().lowercase(),
                        pinned = item.optBoolean("pinned", false) || item.optInt("pinned", 0) != 0,
                        publishedAtSec = item.optLong("published_at", 0L)
                    )
                )
            }
        }
    }
}
