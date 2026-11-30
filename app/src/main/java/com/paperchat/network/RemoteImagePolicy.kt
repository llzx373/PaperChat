package com.paperchat.network

import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import java.net.InetAddress
import java.net.UnknownHostException

/**
 * Markdown 图片等“内容里的远程图片”的统一放行规则。
 *
 * 来源阅读页的 SSRF 校验只管阅读页自己的抓取；模型回答里的图片由 Coil 直接请求，
 * 必须单独限制：只允许 HTTPS、拒绝用户信息、拒绝本机/内网地址，并在 DNS 解析与
 * 每一次网络请求（含重定向）上再次校验。LLM 供应商端点仍可指向本机（Ollama 等），
 * 因此不能把这套规则加到全局 sharedClient 上。
 */
object RemoteImagePolicy {
    private val ipv4Pattern = Regex("""\d{1,3}(?:\.\d{1,3}){3}""")

    fun isAllowed(url: String): Boolean {
        if (url.startsWith("data:image/", ignoreCase = true)) return true
        val parsed = url.toHttpUrlOrNull() ?: return false
        if (!parsed.isHttps) return false
        if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) return false

        val host = parsed.host.trim('[', ']').lowercase()
        if (host.isBlank()) return false
        if (host == "localhost" || host.endsWith(".localhost") ||
            host.endsWith(".local") || host.endsWith(".internal") ||
            host.endsWith(".lan") || host.endsWith(".home")
        ) {
            return false
        }
        if (looksLikeIpLiteral(host)) return !isBlockedAddress(host)
        return true
    }

    /** 给 Coil 使用的专用客户端：DNS 与每次网络请求都套用同一套规则。 */
    fun secureClient(base: OkHttpClient): OkHttpClient = base.newBuilder()
        .dns(BlockingDns(base.dns))
        .addNetworkInterceptor(
            Interceptor { chain ->
                val url = chain.request().url
                if (!isAllowed(url.toString())) {
                    throw UnknownHostException("blocked image host: ${url.host}")
                }
                chain.proceed(chain.request())
            },
        )
        .build()

    private fun looksLikeIpLiteral(host: String): Boolean =
        host.contains(':') || ipv4Pattern.matches(host)

    private fun isBlockedAddress(host: String): Boolean =
        runCatching { InetAddress.getByName(host) }
            .map(::isBlockedAddress)
            .getOrDefault(true)

    internal fun isBlockedAddress(address: InetAddress): Boolean {
        if (address.isAnyLocalAddress || address.isLoopbackAddress ||
            address.isLinkLocalAddress || address.isSiteLocalAddress ||
            address.isMulticastAddress
        ) {
            return true
        }
        val bytes = address.address
        if (bytes.size == 4) {
            val first = bytes[0].toInt() and 0xFF
            val second = bytes[1].toInt() and 0xFF
            val third = bytes[2].toInt() and 0xFF
            if (first == 0) return true
            if (first == 100 && second in 64..127) return true
            if (first == 198 && (second == 18 || second == 19)) return true
            if (first == 192 && second == 0 && third == 0) return true
        } else if (bytes.size == 16) {
            val first = bytes[0].toInt() and 0xFF
            if ((first and 0xFE) == 0xFC) return true
        }
        return false
    }

    private class BlockingDns(private val delegate: Dns) : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val addresses = delegate.lookup(hostname)
            if (addresses.any(::isBlockedAddress)) {
                throw UnknownHostException("private image host: $hostname")
            }
            return addresses
        }
    }
}
