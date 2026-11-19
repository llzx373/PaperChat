package com.paperchat.data.reader

import com.google.common.truth.Truth.assertThat
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Test
import java.net.InetAddress

/** R-07：URL 校验（协议、用户信息、私有 IP、端口、重定向）与缓存键规范化。 */
class ReaderUrlsTest {

    @Test
    fun allowsHttpAndHttpsOnly() {
        assertThat(ReaderUrls.rejectionForReader("https://example.com/a")).isNull()
        assertThat(ReaderUrls.rejectionForReader("http://example.com/a")).isNull()

        listOf(
            "file:///data/local/tmp/x.html",
            "content://com.example/x",
            "intent://scan/#Intent;scheme=zxing;end",
            "javascript:alert(1)",
            "data:text/html,<p>x</p>",
            "",
            "   ",
            "example.com/a",
        ).forEach { raw ->
            assertThat(ReaderUrls.rejectionForReader(raw)).isNotNull()
            assertThat(ReaderUrls.parse(raw)).isNull()
        }
    }

    @Test
    fun rejectsUrlsWithUserInfo() {
        assertThat(ReaderUrls.parse("https://user:pass@example.com/a")).isNull()
        assertThat(ReaderUrls.rejectionForReader("https://user:pass@example.com/a")).isNotNull()
        assertThat(ReaderUrls.rejectionForReader("https://user@example.com/a")).isNotNull()
    }

    @Test
    fun rejectsLocalAndPrivateHosts() {
        listOf(
            "http://localhost:8080/a",
            "http://router.local/a",
            "http://127.0.0.1/a",
            "http://127.9.9.9/a",
            "http://0.0.0.0/a",
            "http://10.0.0.5/a",
            "http://172.16.0.1/a",
            "http://172.31.255.254/a",
            "http://192.168.1.1/a",
            "http://169.254.1.1/a",
            "http://[::1]/a",
            "http://[fc00::1]/a",
            "http://[fe80::1]/a",
        ).forEach { raw ->
            assertThat(ReaderUrls.rejectionForReader(raw)).isNotNull()
            assertThat(ReaderUrls.isPrivateHost(raw.toHttpUrl().host)).isTrue()
        }

        assertThat(ReaderUrls.rejectionForReader("https://example.com/a")).isNull()
        assertThat(ReaderUrls.isPrivateHost("example.com")).isFalse()
        assertThat(ReaderUrls.isPrivateHost("172.32.0.1")).isFalse()
    }

    @Test
    fun directTransportRequiresHttpsAndPort443() {
        assertThat(ReaderUrls.rejectionForDirect("https://example.com/a".toHttpUrl())).isNull()
        assertThat(ReaderUrls.rejectionForDirect("http://example.com/a".toHttpUrl())).isNotNull()
        assertThat(ReaderUrls.rejectionForDirect("https://example.com:8443/a".toHttpUrl())).isNotNull()
    }

    @Test
    fun redirectHopsAreValidatedAgain() {
        // 第一跳合法，第二跳落回 http / 内网 / 非 443：每一跳都要重新校验。
        val start = "https://example.com/a".toHttpUrl()
        assertThat(ReaderUrls.rejectionForDirect(start)).isNull()

        val downgraded = start.resolve("http://example.com/b")!!
        assertThat(ReaderUrls.rejectionForDirect(downgraded)).isNotNull()

        val internal = start.resolve("https://192.168.0.2/b")!!
        assertThat(ReaderUrls.rejectionForDirect(internal)).isNotNull()

        val oddPort = start.resolve("https://example.com:8443/b")!!
        assertThat(ReaderUrls.rejectionForDirect(oddPort)).isNotNull()
    }

    @Test
    fun resolvesAddressesToPrivateRanges() {
        assertThat(ReaderUrls.isPrivateAddress(InetAddress.getByName("127.0.0.1"))).isTrue()
        assertThat(ReaderUrls.isPrivateAddress(InetAddress.getByName("10.1.2.3"))).isTrue()
        assertThat(ReaderUrls.isPrivateAddress(InetAddress.getByName("192.168.1.1"))).isTrue()
        assertThat(ReaderUrls.isPrivateAddress(InetAddress.getByName("169.254.0.1"))).isTrue()
        assertThat(ReaderUrls.isPrivateAddress(InetAddress.getByName("::1"))).isTrue()
        assertThat(ReaderUrls.isPrivateAddress(InetAddress.getByName("fc00::1"))).isTrue()
        assertThat(ReaderUrls.isPrivateAddress(InetAddress.getByName("fe80::1"))).isTrue()
        assertThat(ReaderUrls.isPrivateAddress(InetAddress.getByName("93.184.216.34"))).isFalse()
        assertThat(ReaderUrls.isPrivateAddress(InetAddress.getByName("2001:4860:4860::8888"))).isFalse()
    }

    @Test
    fun normalizeStripsFragmentAndKeepsQueryAndPathCase() {
        assertThat(ReaderUrls.normalize("https://Example.com/Path/To?q=1&b=2#frag"))
            .isEqualTo("https://example.com/Path/To?q=1&b=2")
        assertThat(ReaderUrls.normalize("https://example.com/A#x"))
            .isEqualTo("https://example.com/A")
        // 规范化不改路径大小写，也不丢查询参数。
        assertThat(ReaderUrls.normalize("https://example.com/A")).isNotEqualTo(
            ReaderUrls.normalize("https://example.com/a"),
        )
    }

    @Test
    fun cacheKeyIsStableSha256OfNormalizedUrl() {
        val normalized = ReaderUrls.normalize("https://example.com/a?b=1#frag")!!
        val key = ReaderUrls.cacheKey(normalized)

        assertThat(key).hasLength(64)
        assertThat(ReaderUrls.cacheKey(normalized)).isEqualTo(key)
        assertThat(ReaderUrls.cacheKey(ReaderUrls.normalize("https://example.com/a?b=2")!!))
            .isNotEqualTo(key)
        // fragment 不参与缓存键：同一个页面带不同锚点命中同一条缓存。
        assertThat(ReaderUrls.cacheKey(ReaderUrls.normalize("https://example.com/a?b=1#other")!!))
            .isEqualTo(key)
    }
}
