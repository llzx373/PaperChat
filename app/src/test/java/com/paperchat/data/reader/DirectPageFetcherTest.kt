package com.paperchat.data.reader

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okio.Buffer
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.nio.charset.Charset
import java.util.concurrent.TimeUnit

/**
 * R-07：设备直连。MockWebServer 只能监听本机，因此注入宽松策略；
 * 协议 / 端口 / 私有地址的真实拦截由 [ReaderUrlsTest] 覆盖。
 */
class DirectPageFetcherTest {

    private lateinit var server: MockWebServer
    private lateinit var fetcher: DirectPageFetcher

    private val client = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .readTimeout(2, TimeUnit.SECONDS)
        .build()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        fetcher = DirectPageFetcher(
            client = client,
            policy = ReaderUrlPolicy(allowLocalForTesting = true),
            userAgent = "PaperChat/test",
        )
    }

    @After
    fun tearDown() {
        server.close()
    }

    @Test
    fun extractsHtmlOnSuccess() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .setHeader("Content-Type", "text/html; charset=utf-8")
                .body("<html><head><title>页面标题</title></head><body><p>正文第一段</p></body></html>")
                .build(),
        )

        val result = fetcher.fetch(server.url("/post"))

        val success = result as DirectFetchResult.Success
        assertThat(success.document.title).isEqualTo("页面标题")
        assertThat(success.document.text).isEqualTo("正文第一段")
    }

    @Test
    fun reportsHttpStatusFor404() = runBlocking {
        server.enqueue(MockResponse.Builder().code(404).body("not found").build())

        val result = fetcher.fetch(server.url("/missing"))

        assertThat((result as DirectFetchResult.Failure).reason).isEqualTo("HTTP 404")
    }

    @Test
    fun followsAtMostThreeRedirects() = runBlocking {
        server.enqueue(
            MockResponse.Builder().code(302).setHeader("Location", "/hop1").build(),
        )
        server.enqueue(
            MockResponse.Builder().code(302).setHeader("Location", "/hop2").build(),
        )
        server.enqueue(
            MockResponse.Builder()
                .setHeader("Content-Type", "text/html")
                .body("<p>最后一跳</p>")
                .build(),
        )

        val result = fetcher.fetch(server.url("/start"))

        val success = result as DirectFetchResult.Success
        assertThat(success.document.text).isEqualTo("最后一跳")
        assertThat(success.url.encodedPath).isEqualTo("/hop2")
        assertThat(server.requestCount).isEqualTo(3)
    }

    @Test
    fun rejectsFourthRedirect() = runBlocking {
        repeat(4) { hop ->
            server.enqueue(
                MockResponse.Builder().code(302).setHeader("Location", "/hop${hop + 1}").build(),
            )
        }

        val result = fetcher.fetch(server.url("/start"))

        val failure = result as DirectFetchResult.Failure
        assertThat(failure.reason).contains("重定向次数过多")
    }

    @Test
    fun stopsAtTwoMegabyteBody() = runBlocking {
        val huge = "<p>" + "a".repeat((DirectPageFetcher.MAX_RESPONSE_BYTES + 1_000).toInt()) + "</p>"
        server.enqueue(
            MockResponse.Builder()
                .setHeader("Content-Type", "text/html")
                .body(huge)
                .build(),
        )

        val result = fetcher.fetch(server.url("/huge"))

        val failure = result as DirectFetchResult.Failure
        assertThat(failure.reason).contains("2MB")
    }

    @Test
    fun rejectsUnsupportedContentType() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .setHeader("Content-Type", "application/pdf")
                .body("%PDF-1.7")
                .build(),
        )

        val result = fetcher.fetch(server.url("/doc.pdf"))

        val failure = result as DirectFetchResult.Failure
        assertThat(failure.reason).contains("不支持的内容类型")
    }

    @Test
    fun decodesGb18030Body() = runBlocking {
        val html = "<html><head><title>中文标题</title></head><body><p>中文正文</p></body></html>"
        server.enqueue(
            MockResponse.Builder()
                .setHeader("Content-Type", "text/html; charset=gb18030")
                .body(Buffer().write(html.toByteArray(Charset.forName("GB18030"))))
                .build(),
        )

        val result = fetcher.fetch(server.url("/gb"))

        val success = result as DirectFetchResult.Success
        assertThat(success.document.title).isEqualTo("中文标题")
        assertThat(success.document.text).isEqualTo("中文正文")
    }

    @Test
    fun sendsFixedUserAgentAndNoCredentials() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .setHeader("Content-Type", "text/html")
                .body("<p>正文</p>")
                .build(),
        )

        fetcher.fetch(server.url("/privacy"))

        val request = server.takeRequest()
        assertThat(request.headers["User-Agent"]).isEqualTo("PaperChat/test")
        assertThat(request.headers["Cookie"]).isNull()
        assertThat(request.headers["Authorization"]).isNull()
        assertThat(request.headers["Referer"]).isNull()
    }

    @Test
    fun bodyWithoutContentTypeIsTreatedAsHtml() = runBlocking {
        server.enqueue(MockResponse.Builder().body("<p>没有类型</p>").build())

        val result = fetcher.fetch(server.url("/plain"))

        assertThat((result as DirectFetchResult.Success).document.text).isEqualTo("没有类型")
    }
}
