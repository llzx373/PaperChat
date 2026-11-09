package com.paperchat.network.search

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class SearchServiceTest {

    private lateinit var server: MockWebServer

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
    fun timeoutReturnsReadableFailure() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .body("""{"results":[]}""")
                .bodyDelay(300, TimeUnit.MILLISECONDS)
                .build(),
        )

        val service = SearchService(
            deepSeek = DeepSeekSearchClient(OkHttpClient(), allowCleartext = true),
            bocha = BochaSearchClient(OkHttpClient()),
        )
        val outcome = service.search(config(timeoutMs = 50), "q", "q")

        assertThat((outcome as SearchOutcome.Failed).message).isEqualTo("搜索超时，请稍后再试")
    }

    @Test
    fun oneQueryCanFailWhileAnotherSucceeds() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .body("""{"results":[{"title":"A","url":"https://a.example.com"}]}""")
                .build(),
        )
        server.enqueue(
            MockResponse.Builder()
                .code(500)
                .body("""{"error":{"message":"boom"}}""")
                .build(),
        )

        val service = SearchService(
            deepSeek = DeepSeekSearchClient(OkHttpClient(), allowCleartext = true),
            bocha = BochaSearchClient(OkHttpClient()),
        )
        val config = config()

        assertThat(service.search(config, "first", "q")).isInstanceOf(SearchOutcome.Success::class.java)
        assertThat(service.search(config, "second", "q")).isInstanceOf(SearchOutcome.Failed::class.java)
    }

    @Test
    fun allFailuresStayIndependent() = runBlocking {
        repeat(2) {
            server.enqueue(
                MockResponse.Builder()
                    .code(503)
                    .body("""{"error":{"message":"down"}}""")
                    .build(),
            )
        }

        val service = SearchService(
            deepSeek = DeepSeekSearchClient(OkHttpClient(), allowCleartext = true),
            bocha = BochaSearchClient(OkHttpClient()),
        )
        val config = config()

        repeat(2) {
            assertThat(service.search(config, "q$it", "q")).isInstanceOf(SearchOutcome.Failed::class.java)
        }
    }

    @Test
    fun fetchTopOnlyRunsForDeepSeekWithContentEnabled() = runBlocking {
        val service = SearchService(
            deepSeek = DeepSeekSearchClient(OkHttpClient(), allowCleartext = true),
            bocha = BochaSearchClient(OkHttpClient()),
        )
        val results = listOf(
            SearchResult(
                title = "A",
                url = "https://a.example.com",
                snippet = "s",
                provider = SearchKind.DEEPSEEK,
            ),
        )

        val skipped = service.fetchTop(
            config(fetchContent = false),
            results,
        )
        val bocha = service.fetchTop(
            config(kind = SearchKind.BOCHA),
            results,
        )

        assertThat(skipped).isEmpty()
        assertThat(bocha).isEmpty()
        assertThat(server.requestCount).isEqualTo(0)
    }

    private fun config(
        kind: SearchKind = SearchKind.DEEPSEEK,
        timeoutMs: Long = 2_000,
        fetchContent: Boolean = true,
    ) = SearchConfig(
        kind = kind,
        deepSeekApiKey = "key",
        deepSeekBaseUrl = server.url("/").toString(),
        bochaApiKey = "bocha",
        bochaBaseUrl = server.url("/").toString(),
        count = 3,
        fetchContent = fetchContent,
        timeoutMs = timeoutMs,
        freshness = "noLimit",
    )
}
