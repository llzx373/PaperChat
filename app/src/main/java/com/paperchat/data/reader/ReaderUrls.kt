package com.paperchat.data.reader

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.InetAddress
import java.security.MessageDigest
import java.util.HexFormat

/**
 * 直连校验策略。
 *
 * [allowLocalForTesting] 只给单元测试用：MockWebServer 只能监听本机，无法满足
 * 「https + 443 + 公网地址」，测试注入宽松策略后仍会覆盖内容类型、大小、重定向与字符集。
 */
data class ReaderUrlPolicy(
    val allowLocalForTesting: Boolean = false,
)

/**
 * R-07：来源 URL 的解析、规范化与安全检查。
 *
 * 纯 JVM（只用 OkHttp 的 `HttpUrl` 与 `java.net`），阅读页入口、DeepSeek 抓取路径与直连路径
 * 共用同一套规则，避免三处各写一遍。
 */
object ReaderUrls {
    /** 阅读缓存 TTL：7 天。 */
    const val CACHE_TTL_MS = 7L * 24L * 60L * 60L * 1000L

    private const val DIRECT_PORT = 443

    /**
     * 解析成可阅读的网页地址：只允许 http / https，拒绝带用户名或密码的 URL。
     *
     * `file:`、`content:`、`intent:`、`javascript:`、`data:` 会被 [toHttpUrlOrNull] 直接判为 null。
     */
    fun parse(raw: String?): HttpUrl? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val url = trimmed.toHttpUrlOrNull() ?: return null
        if (url.scheme != "http" && url.scheme != "https") return null
        if (url.username.isNotEmpty() || url.password.isNotEmpty()) return null
        return url
    }

    /** 规范化：去掉 `#fragment`，保留查询参数，路径大小写不变。 */
    fun normalize(raw: String?): String? {
        val url = parse(raw) ?: return null
        return url.newBuilder().fragment(null).build().toString()
    }

    /** 缓存文件名：`sha256(规范化 URL)`，十六进制小写。 */
    fun cacheKey(normalizedUrl: String): String = HexFormat.of().formatHex(
        MessageDigest.getInstance("SHA-256")
            .digest(normalizedUrl.toByteArray(Charsets.UTF_8)),
    )

    /**
     * 阅读页入口校验：返回 null 表示可以进入阅读页，否则是给用户看的具体原因。
     *
     * [policy] 只影响测试用的宽松模式（允许本机地址），生产路径始终用默认策略。
     */
    fun rejectionForReader(
        raw: String?,
        policy: ReaderUrlPolicy = ReaderUrlPolicy(),
    ): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return "这个来源没有可读取的链接"
        val url = trimmed.toHttpUrlOrNull() ?: return "这个链接不是网页地址，无法在应用内读取"
        if (url.scheme != "http" && url.scheme != "https") {
            return "只支持 HTTP / HTTPS 网页链接"
        }
        if (url.username.isNotEmpty() || url.password.isNotEmpty()) {
            return "链接包含用户名或密码，已拒绝读取"
        }
        if (!policy.allowLocalForTesting && isPrivateHost(url.host)) {
            return "链接指向本机或内网地址，已拒绝读取"
        }
        return null
    }

    /** 发给供应商之前的最小校验：协议与用户信息，主机检查见 [rejectionForReader]。 */
    fun rejectionForFetch(url: HttpUrl): String? {
        if (url.scheme != "http" && url.scheme != "https") return "只支持 HTTP / HTTPS 网页链接"
        if (url.username.isNotEmpty() || url.password.isNotEmpty()) {
            return "链接包含用户名或密码，已拒绝读取"
        }
        return null
    }

    /** 设备直连校验：https + 443 + 非本机 / 内网；每一跳重定向都要重新调用。 */
    fun rejectionForDirect(
        url: HttpUrl,
        policy: ReaderUrlPolicy = ReaderUrlPolicy(),
    ): String? {
        rejectionForFetch(url)?.let { return it }
        if (policy.allowLocalForTesting) return null
        if (url.scheme != "https") return "应用内直连只支持 HTTPS，请用浏览器打开"
        if (url.port != DIRECT_PORT) return "应用内直连只支持 443 端口，请用浏览器打开"
        if (isPrivateHost(url.host)) return "链接指向本机或内网地址，已拒绝读取"
        return null
    }

    /**
     * 主机名是否为本机 / 内网：字面量直接判断，域名按规则匹配。
     *
     * 这里不做 DNS 解析，避免在 UI 线程上等网络；解析后的地址另由
     * [resolveRejection] 与直连客户端自带的 DNS 校验（防 DNS 重绑定）兜住。
     */
    fun isPrivateHost(host: String): Boolean {
        val normalized = host.trim().trim('[', ']').trimEnd('.').lowercase()
        if (normalized.isEmpty()) return true
        if (normalized == "localhost" || normalized.endsWith(".localhost")) return true
        if (normalized.endsWith(".local")) return true
        ipv4Literal(normalized)?.let { return isPrivateAddress(it) }
        ipv6Literal(normalized)?.let { return isPrivateAddress(it) }
        return false
    }

    /** 已解析地址是否属于本机 / 内网（127/8、10/8、172.16/12、192.168/16、169.254/16、::1、fc00::/7、fe80::/10）。 */
    fun isPrivateAddress(address: InetAddress): Boolean {
        if (address.isLoopbackAddress || address.isAnyLocalAddress ||
            address.isLinkLocalAddress || address.isSiteLocalAddress
        ) {
            return true
        }
        val bytes = address.address
        if (bytes.size == 4) {
            val first = bytes[0].toInt() and 0xFF
            val second = bytes[1].toInt() and 0xFF
            return when {
                first == 0 || first == 10 || first == 127 -> true
                first == 172 && second in 16..31 -> true
                first == 192 && second == 168 -> true
                first == 169 && second == 254 -> true
                else -> false
            }
        }
        if (bytes.size == 16) {
            val first = bytes[0].toInt() and 0xFF
            if (first == 0xFC || first == 0xFD) return true
            if (first == 0xFE && (bytes[1].toInt() and 0xC0) == 0x80) return true
            // IPv4-mapped ::ffff:a.b.c.d
            val mapped = bytes.copyOfRange(0, 10).all { it.toInt() == 0 } &&
                (bytes[10].toInt() and 0xFF) == 0xFF &&
                (bytes[11].toInt() and 0xFF) == 0xFF
            if (mapped) return isPrivateAddress(InetAddress.getByAddress(bytes.copyOfRange(12, 16)))
            return false
        }
        return false
    }

    /**
     * 解析后校验：任一地址落在本机 / 内网就拒绝（防 DNS 重绑定）。
     *
     * 解析失败时返回 null —— 那是网络错误，交给 OkHttp 报具体原因，不伪装成安全拦截。
     */
    fun resolveRejection(host: String): String? {
        if (isPrivateHost(host)) return "链接指向本机或内网地址，已拒绝读取"
        val addresses = runCatching { InetAddress.getAllByName(host) }.getOrNull() ?: return null
        return if (addresses.any { isPrivateAddress(it) }) {
            "链接解析到本机或内网地址，已拒绝读取"
        } else {
            null
        }
    }

    private fun ipv4Literal(host: String): InetAddress? {
        val parts = host.split('.')
        if (parts.size != 4) return null
        val bytes = ByteArray(4)
        parts.forEachIndexed { index, part ->
            if (part.isEmpty() || part.length > 3) return null
            val value = part.toIntOrNull() ?: return null
            if (value !in 0..255) return null
            bytes[index] = value.toByte()
        }
        return InetAddress.getByAddress(bytes)
    }

    private fun ipv6Literal(host: String): InetAddress? {
        if (':' !in host) return null
        if (!host.all { it.isDigit() || it in 'a'..'f' || it == ':' || it == '.' }) return null
        return runCatching { InetAddress.getByName(host) }.getOrNull()
    }
}
