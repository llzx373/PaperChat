package com.paperchat.data.reader

import com.paperchat.network.NetworkSecurity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.Buffer
import okio.BufferedSource
import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/** 直连抓取的结果。 */
sealed interface DirectFetchResult {
    data class Success(val document: ReaderDocument, val url: HttpUrl) : DirectFetchResult
    data class Failure(val reason: String) : DirectFetchResult
}

/**
 * R-07：设备直连抓取（DeepSeek 不可用时的回退）。
 *
 * 约束（逐条对应需求文档 FR-R07-02 / FR-R07-04）：
 * - 只有 `https` + 443；不跟随 `http` 跳转、不发 Cookie / Authorization / Referer；
 * - 连接 / 写 15s、读 30s；响应体上限 2MB；
 * - 只接受 `text/html`、`text/plain`、`application/xhtml+xml`；
 * - 最多 3 次重定向，每一跳重新校验协议、主机、端口与解析后的 IP；
 * - UA 固定 `PaperChat/<version>`，不带任何登录态。
 *
 * 复用 [NetworkSecurity.sharedClient]（不改全局客户端），仅在本客户端上调整超时与 DNS。
 */
class DirectPageFetcher(
    private val client: OkHttpClient = defaultClient(),
    private val policy: ReaderUrlPolicy = ReaderUrlPolicy(),
    private val userAgent: String = DEFAULT_USER_AGENT,
) {
    suspend fun fetch(url: HttpUrl, fallbackTitle: String? = null): DirectFetchResult =
        withContext(Dispatchers.IO) { loadHop(url, redirects = 0, fallbackTitle = fallbackTitle) }

    /** 单跳：校验 → 请求 → 结果或下一跳；最多递归 [MAX_REDIRECTS] + 1 层。 */
    private fun loadHop(
        current: HttpUrl,
        redirects: Int,
        fallbackTitle: String?,
    ): DirectFetchResult {
        ReaderUrls.rejectionForDirect(current, policy)?.let {
            return DirectFetchResult.Failure(it)
        }
        // 解析后校验（防 DNS 重绑定）：测试用 MockWebServer 只能监听本机，故宽松策略下跳过。
        if (!policy.allowLocalForTesting) {
            ReaderUrls.resolveRejection(current.host)?.let {
                return DirectFetchResult.Failure(it)
            }
        }

        val request = Request.Builder()
            .url(current)
            .header("User-Agent", userAgent)
            .header("Accept", "text/html,application/xhtml+xml,text/plain;q=0.9")
            .get()
            .build()

        val response = try {
            client.newCall(request).execute()
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: IOException) {
            return DirectFetchResult.Failure(describe(error))
        }

        val step = response.use { open -> handle(open, current, fallbackTitle) }
        return when (step) {
            is Step.Done -> step.result
            is Step.Follow -> if (redirects >= MAX_REDIRECTS) {
                DirectFetchResult.Failure("重定向次数过多（超过 $MAX_REDIRECTS 次）")
            } else {
                // 上一跳的 response 已经关闭，再发下一跳，避免占用连接。
                loadHop(step.next, redirects + 1, fallbackTitle)
            }
        }
    }

    /** 处理单跳响应：要么给出最终结果，要么给出下一跳地址。 */
    private fun handle(
        response: okhttp3.Response,
        current: HttpUrl,
        fallbackTitle: String?,
    ): Step {
        if (response.code in REDIRECT_CODES) {
            val location = response.header("Location")?.takeIf { it.isNotBlank() }
                ?: return Step.Done(
                    DirectFetchResult.Failure("HTTP ${response.code}：重定向缺少地址"),
                )
            val next = current.resolve(location)
                ?: return Step.Done(DirectFetchResult.Failure("重定向地址无效"))
            return Step.Follow(next)
        }
        if (!response.isSuccessful) {
            return Step.Done(DirectFetchResult.Failure("HTTP ${response.code}"))
        }

        val mediaType: MediaType? = response.body.contentType()
        if (mediaType != null) {
            val type = "${mediaType.type.lowercase()}/${mediaType.subtype.lowercase()}"
            if (type !in SUPPORTED_TYPES) {
                return Step.Done(DirectFetchResult.Failure("不支持的内容类型（$type）"))
            }
        }

        val bytes = try {
            readCapped(response.body.source())
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: IOException) {
            return Step.Done(DirectFetchResult.Failure(describe(error)))
        } ?: return Step.Done(DirectFetchResult.Failure("页面超过 2MB，已停止读取"))

        val document = HtmlReader.read(bytes, mediaType?.charset()?.name(), fallbackTitle)
            ?: return Step.Done(DirectFetchResult.Failure("正文为空"))
        return Step.Done(DirectFetchResult.Success(document, current))
    }

    /** 读到上限就返回 null，避免把整站吞进内存。 */
    private fun readCapped(source: BufferedSource): ByteArray? {
        val buffer = Buffer()
        var total = 0L
        while (true) {
            val read = source.read(buffer, CHUNK_BYTES)
            if (read == -1L) break
            total += read
            if (total > MAX_RESPONSE_BYTES) return null
        }
        return buffer.readByteArray()
    }

    private fun describe(error: IOException): String {
        val message = error.message.orEmpty()
        return when {
            error is UnknownHostException -> "无法解析域名"
            message.isBlank() -> "网络连接失败"
            message.contains("timeout", ignoreCase = true) -> "连接超时"
            else -> "网络连接失败：$message"
        }
    }

    private sealed interface Step {
        data class Follow(val next: HttpUrl) : Step
        data class Done(val result: DirectFetchResult) : Step
    }

    companion object {
        const val MAX_RESPONSE_BYTES = 2L * 1024L * 1024L
        const val MAX_REDIRECTS = 3
        const val DEFAULT_USER_AGENT = "PaperChat/reader"

        private const val CHUNK_BYTES = 8L * 1024L
        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
        private val SUPPORTED_TYPES = setOf("text/html", "text/plain", "application/xhtml+xml")

        /**
         * 直连专用客户端：共享 OkHttp 之上只改超时、关闭自动重定向、加上防 DNS 重绑定的解析器。
         *
         * 不在请求里携带 Cookie / Authorization / Referer；共享客户端没有 CookieJar，这里也不加。
         */
        fun defaultClient(): OkHttpClient = NetworkSecurity.sharedClient.newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .dns(ReaderDns)
            .build()
    }

    /**
     * 防 DNS 重绑定：真正建连前再看一次解析结果，任一地址落在本机 / 内网就拒绝。
     *
     * 与 [ReaderUrls.resolveRejection] 是两道互补的闸门：前者在请求前做，
     * 这里在连接时做，缩小「校验后 DNS 变成内网地址」的窗口。
     */
    internal object ReaderDns : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            if (ReaderUrls.isPrivateHost(hostname)) {
                throw UnknownHostException("$hostname 指向本机或内网地址")
            }
            val addresses = Dns.SYSTEM.lookup(hostname)
            if (addresses.any { ReaderUrls.isPrivateAddress(it) }) {
                throw UnknownHostException("$hostname 解析到本机或内网地址")
            }
            return addresses
        }
    }
}
