package cn.campora.app.news

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI
import java.util.Locale

internal sealed interface UrlValidationResult {
    data class Valid(val normalizedUrl: String, val host: String) : UrlValidationResult
    data class Invalid(val reason: String) : UrlValidationResult
}

/** Strict URL validator for external news fetches, custom sources, and BYOK AI endpoints.
 *  Blocks non-HTTPS schemes, embedded credentials, loopback/private/link-local hosts (SSRF defense),
 *  and optionally enforces an explicit host allowlist. */
internal object NewsUrlSafetyValidator {

    fun validateHttpsUrl(
        rawUrl: String,
        allowedHosts: Set<String> = emptySet(),
        resolveDns: Boolean = false
    ): UrlValidationResult {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return UrlValidationResult.Invalid("地址不能为空")
        val uri = runCatching { URI(trimmed) }.getOrNull()
            ?: return UrlValidationResult.Invalid("地址格式无效")
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (scheme != "https") {
            return UrlValidationResult.Invalid("仅允许 HTTPS 安全连接")
        }
        if (!uri.rawUserInfo.isNullOrEmpty()) {
            return UrlValidationResult.Invalid("地址不能包含嵌入凭据")
        }
        val host = uri.host?.trim()?.lowercase(Locale.ROOT)
            ?: return UrlValidationResult.Invalid("缺少有效主机名")
        if (isBlockedHostLiteral(host)) {
            return UrlValidationResult.Invalid("不允许访问本机或内网地址")
        }
        if (allowedHosts.isNotEmpty()) {
            val normalizedAllowed = allowedHosts.map { it.trim().lowercase(Locale.ROOT) }
            val matched = normalizedAllowed.any { allowed ->
                host == allowed || (allowed.startsWith("*.") && host.endsWith(allowed.removePrefix("*"))) || host.endsWith(".$allowed")
            }
            if (!matched) {
                return UrlValidationResult.Invalid("目标域名不在允许列表中")
            }
        }
        if (resolveDns) {
            val resolved = runCatching { InetAddress.getAllByName(host) }.getOrNull().orEmpty()
            if (resolved.any { isBlockedAddress(it) }) {
                return UrlValidationResult.Invalid("目标主机解析到受限内网地址")
            }
        }
        val port = uri.port
        if (port != -1 && port !in 1..65535) {
            return UrlValidationResult.Invalid("端口号无效")
        }
        return UrlValidationResult.Valid(uri.toASCIIString(), host)
    }

    internal fun isBlockedHostLiteral(rawHost: String): Boolean {
        val host = rawHost.trim().trimStart('[').trimEnd(']').lowercase(Locale.ROOT)
        if (host.isEmpty()) return true
        if (host == "localhost" || host.endsWith(".localhost") || host.endsWith(".local")) return true
        if (host == "0.0.0.0" || host == "::" || host == "::1") return true
        if (host.endsWith(".internal")) return true
        // Parse IPv4 literals without DNS lookup.
        val ipv4 = host.split('.')
        if (ipv4.size == 4 && ipv4.all { it.toIntOrNull() in 0..255 }) {
            val a = ipv4[0].toInt()
            val b = ipv4[1].toInt()
            return isBlockedIpv4Bytes(a, b)
        }
        // Parse IPv6 literal prefixes without DNS lookup.
        if (host.contains(':')) {
            val first = host.substringBefore(':').toIntOrNull(16) ?: return false
            // fc00::/7 (ULA), fe80::/10 (link-local), ::ffff: (mapped IPv4 checked below)
            if (first in 0xfc00..0xfdff) return true
            if (first in 0xfe80..0xfebf) return true
            if (host.startsWith("::ffff:")) {
                val mapped = host.removePrefix("::ffff:").split('.')
                if (mapped.size == 4 && mapped.all { it.toIntOrNull() in 0..255 }) {
                    return isBlockedIpv4Bytes(mapped[0].toInt(), mapped[1].toInt())
                }
            }
        }
        return false
    }

    private fun isBlockedIpv4Bytes(a: Int, b: Int): Boolean = when {
        a == 0 -> true                         // 0.0.0.0/8
        a == 10 -> true                        // 10.0.0.0/8
        a == 100 && b in 64..127 -> true       // 100.64.0.0/10 (CGNAT)
        a == 127 -> true                       // 127.0.0.0/8 (loopback)
        a == 169 && b == 254 -> true           // 169.254.0.0/16 (link-local / metadata)
        a == 172 && b in 16..31 -> true        // 172.16.0.0/12
        a == 192 && b == 168 -> true           // 192.168.0.0/16
        a >= 224 -> true                       // multicast / reserved
        else -> false
    }

    internal fun isBlockedAddress(addr: InetAddress): Boolean {
        if (addr.isAnyLocalAddress || addr.isLoopbackAddress || addr.isLinkLocalAddress ||
            addr.isSiteLocalAddress || addr.isMulticastAddress
        ) return true
        val bytes = addr.address
        return when (addr) {
            is Inet4Address -> isBlockedIpv4Bytes(bytes[0].toInt() and 0xff, bytes[1].toInt() and 0xff)
            is Inet6Address -> {
                val first = ((bytes[0].toInt() and 0xff) shl 8) or (bytes[1].toInt() and 0xff)
                first in 0xfc00..0xfdff || first in 0xfe80..0xfebf
            }
            else -> false
        }
    }
}
