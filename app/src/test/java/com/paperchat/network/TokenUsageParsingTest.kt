package com.paperchat.network

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Test

class TokenUsageParsingTest {
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() = server.close()

    @Test
    fun openAiReadsFinalUsageChunkWithEmptyChoices() = runBlocking {
        server.enqueue(
            sse(
                """
                data: {"choices":[{"delta":{"content":"答案"}}],"usage":null}
                data: {"choices":[{"finish_reason":"stop"}],"usage":null}
                data: {"choices":[],"usage":{"prompt_tokens":12,"completion_tokens":7,"total_tokens":19}}
                data: [DONE]
                """.trimIndent(),
            ),
        )

        val events = openAi().streamChat(
            apiKey = "k",
            baseUrl = server.url("/v1").toString(),
            model = "m",
            messages = listOf(ChatApiMessage.Text("user", "hi")),
        ).toList()

        assertThat(events.filterIsInstance<ChatStreamEvent.Completed>().single().usage)
            .isEqualTo(TokenUsage(12, 7, 19))
        assertThat(server.takeRequest().body?.utf8().orEmpty())
            .contains("\"stream_options\":{\"include_usage\":true}")
    }

    @Test
    fun openAiNonStreamingReadsUsage() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .addHeader("Content-Type", "application/json")
                .body(
                    """{"choices":[{"finish_reason":"stop","message":{"content":"ok"}}],"usage":{"prompt_tokens":5,"completion_tokens":2,"total_tokens":7}}""",
                )
                .build(),
        )

        val events = openAi().streamChat(
            apiKey = "k",
            baseUrl = server.url("/v1").toString(),
            model = "m",
            messages = listOf(ChatApiMessage.Text("user", "hi")),
            streaming = false,
        ).toList()

        assertThat(events.filterIsInstance<ChatStreamEvent.Completed>().single().usage)
            .isEqualTo(TokenUsage(5, 2, 7))
    }

    @Test
    fun openAiFallsBackWhenStreamUsageIsUnsupported() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .code(400)
                .body("""{"error":{"message":"Unknown field stream_options"}}""")
                .build(),
        )
        server.enqueue(sse("data: {\"choices\":[{\"delta\":{\"content\":\"ok\"},\"finish_reason\":\"stop\"}]}\ndata: [DONE]"))

        val events = openAi().streamChat(
            apiKey = "k",
            baseUrl = server.url("/v1").toString(),
            model = "m",
            messages = listOf(ChatApiMessage.Text("user", "hi")),
        ).toList()

        assertThat(events.filterIsInstance<ChatStreamEvent.Failed>()).isEmpty()
        assertThat(events.filterIsInstance<ChatStreamEvent.Completed>().single().usage).isNull()
        assertThat(server.takeRequest().body?.utf8().orEmpty()).contains("stream_options")
        assertThat(server.takeRequest().body?.utf8().orEmpty()).doesNotContain("stream_options")
    }

    @Test
    fun responsesReadsUsageFromCompletedEvent() = runBlocking {
        server.enqueue(
            sse(
                """
                data: {"type":"response.output_text.delta","delta":"答案"}
                data: {"type":"response.completed","response":{"status":"completed","output":[],"usage":{"input_tokens":20,"output_tokens":8,"total_tokens":28}}}
                """.trimIndent(),
            ),
        )

        val events = DeepSeekResponsesClient(OkHttpClient()).streamChat(
            apiKey = "k",
            baseUrl = server.url("/").toString(),
            model = "m",
            messages = listOf(ChatApiMessage.Text("user", "hi")),
        ).toList()

        assertThat(events.filterIsInstance<ChatStreamEvent.Completed>().single().usage)
            .isEqualTo(TokenUsage(20, 8, 28))
    }

    @Test
    fun responsesNonStreamingReadsUsage() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .addHeader("Content-Type", "application/json")
                .body("""{"status":"completed","output":[],"usage":{"input_tokens":9,"output_tokens":3}}""")
                .build(),
        )

        val events = DeepSeekResponsesClient(OkHttpClient()).streamChat(
            apiKey = "k",
            baseUrl = server.url("/").toString(),
            model = "m",
            messages = listOf(ChatApiMessage.Text("user", "hi")),
            streaming = false,
        ).toList()

        assertThat(events.filterIsInstance<ChatStreamEvent.Completed>().single().usage)
            .isEqualTo(TokenUsage(9, 3, 12))
    }

    @Test
    fun anthropicUsesLatestCumulativeOutputUsage() = runBlocking {
        server.enqueue(
            sse(
                """
                data: {"type":"message_start","message":{"usage":{"input_tokens":30,"output_tokens":1}}}
                data: {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"答案"}}
                data: {"type":"message_delta","delta":{"stop_reason":"end_turn"},"usage":{"output_tokens":11}}
                data: {"type":"message_stop"}
                """.trimIndent(),
            ),
        )

        val events = AnthropicClient(OkHttpClient()).streamChat(
            apiKey = "k",
            baseUrl = "http://${server.hostName}:${server.port}",
            model = "m",
            messages = listOf(ChatApiMessage.Text("user", "hi")),
        ).toList()

        assertThat(events.filterIsInstance<ChatStreamEvent.Completed>().single().usage)
            .isEqualTo(TokenUsage(30, 11, 41))
    }

    private fun openAi() = ChatCompletionsClient(OkHttpClient())

    private fun sse(body: String) = MockResponse.Builder()
        .addHeader("Content-Type", "text/event-stream")
        .body(body)
        .build()
}
