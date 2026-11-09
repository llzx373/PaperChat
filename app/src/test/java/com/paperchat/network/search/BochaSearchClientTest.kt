package com.paperchat.network.search

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Test

class BochaSearchClientTest {

    private lateinit var server: MockWebServer
    private val client = BochaSearchClient(OkHttpClient(), allowCleartext = true)

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.close()
    }

    @Test
    fun parsesWebPagesAndPublishedDate() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .body(
                    """
                    {"data":{"webPages":{"value":[
                      {"name":"标题","url":"https://example.com/a","snippet":"摘要","summary":"总结","siteName":"站点","datePublished":"2026-03-03"}
                    ]}}}
                    """.trimIndent(),
                )
                .build(),
        )

        val outcome = client.search(
            apiKey = "bocha-key",
            baseUrl = server.url("/").toString(),
            query = "新闻",
            count = 4,
            freshness = "oneWeek",
        )

        assertThat(outcome).isInstanceOf(SearchOutcome.Success::class.java)
        val result = (outcome as SearchOutcome.Success).results.single()
        assertThat(result.title).isEqualTo("标题")
        assertThat(result.excerpt).isEqualTo("总结")
        assertThat(result.siteName).isEqualTo("站点")
        assertThat(result.publishedAt).isEqualTo("2026-03-03")
        assertThat(result.provider).isEqualTo(SearchKind.BOCHA)

        val request = server.takeRequest()
        assertThat(request.url.encodedPath).isEqualTo("/v1/web-search")
        assertThat(request.headers["Authorization"]).isEqualTo("Bearer bocha-key")
        val body = request.body?.utf8().orEmpty()
        assertThat(body).contains("\"count\":4")
        assertThat(body).contains("\"freshness\":\"oneWeek\"")
    }

    @Test
    fun missingKeyFailsWithoutRequest() = runBlocking {
        val outcome = client.search(
            apiKey = "",
            baseUrl = server.url("/").toString(),
            query = "q",
            count = 3,
        )

        assertThat((outcome as SearchOutcome.Failed).message).isEqualTo("Bocha API Key 未配置")
        assertThat(server.requestCount).isEqualTo(0)
    }

    @Test
    fun cleartextEndpointIsRejectedByDefault() = runBlocking {
        val secureClient = BochaSearchClient(OkHttpClient())
        val outcome = secureClient.search(
            apiKey = "secret",
            baseUrl = "http://search.example.com",
            query = "q",
            count = 3,
        )

        assertThat((outcome as SearchOutcome.Failed).message).contains("HTTPS")
        assertThat(server.requestCount).isEqualTo(0)
    }
}
