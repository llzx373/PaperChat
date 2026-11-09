package com.paperchat.network.search

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Test

class DeepSeekSearchClientTest {

    private lateinit var server: MockWebServer
    private val client = DeepSeekSearchClient(OkHttpClient(), allowCleartext = true)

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
    fun parsesAndSortsResultsByScore() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .body(
                    """
                    {"results":[
                      {"title":"低分","url":"https://low.example.com","snippet":"低","date":"2026-01-01","rerank_score":0.2},
                      {"title":"高分","url":"https://high.example.com","snippet":"高","datePublished":"2026-02-02","rerank_score":0.9}
                    ]}
                    """.trimIndent(),
                )
                .build(),
        )

        val outcome = client.search(
            apiKey = "key",
            baseUrl = server.url("/").toString(),
            query = "kotlin",
            originalQuestion = "原始问题",
            count = 5,
        )

        assertThat(outcome).isInstanceOf(SearchOutcome.Success::class.java)
        val results = (outcome as SearchOutcome.Success).results
        assertThat(results.map { it.title }).containsExactly("高分", "低分").inOrder()
        assertThat(results[0].publishedAt).isEqualTo("2026-02-02")
        assertThat(results[0].provider).isEqualTo(SearchKind.DEEPSEEK)

        val request = server.takeRequest()
        assertThat(request.url.encodedPath).isEqualTo("/v1/tools/search")
        assertThat(request.headers["Authorization"]).isEqualTo("Bearer key")
        val body = request.body?.utf8().orEmpty()
        assertThat(body).contains("\"query\":\"kotlin\"")
        assertThat(body).contains("\"ori_question\":\"原始问题\"")
        assertThat(body).contains("\"need_content\":false")
    }

    @Test
    fun fetchesPageContent() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .body("""{"content":"页面正文"}""")
                .build(),
        )

        val content = client.fetchContent(
            apiKey = "key",
            baseUrl = server.url("/").toString(),
            url = "https://example.com/post",
        )

        assertThat(content).isEqualTo("页面正文")
        val request = server.takeRequest()
        assertThat(request.url.encodedPath).isEqualTo("/v1/tools/fetch")
        assertThat(request.body?.utf8().orEmpty()).contains("https://example.com/post")
    }

    @Test
    fun mapsUnauthorizedError() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .code(401)
                .body("""{"error":{"message":"bad key"}}""")
                .build(),
        )

        val outcome = client.search(
            apiKey = "bad",
            baseUrl = server.url("/").toString(),
            query = "q",
            originalQuestion = null,
            count = 3,
        )

        assertThat((outcome as SearchOutcome.Failed).message).isEqualTo("密钥无效，请检查服务商设置")
    }

    @Test
    fun cleartextEndpointIsRejectedByDefault() = runBlocking {
        val secureClient = DeepSeekSearchClient(OkHttpClient())
        val outcome = secureClient.search(
            apiKey = "secret",
            baseUrl = "http://search.example.com",
            query = "q",
            originalQuestion = null,
            count = 3,
        )

        assertThat((outcome as SearchOutcome.Failed).message).contains("HTTPS")
        assertThat(server.requestCount).isEqualTo(0)
    }
}
