package com.paperchat.network

import com.google.common.truth.Truth.assertThat
import com.paperchat.data.settings.GenerationParams
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Test

class AnthropicClientTest {

    private lateinit var server: MockWebServer
    private val client = AnthropicClient(OkHttpClient())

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
    fun parsesTextAndThinkingBlocks() = runBlocking {
        server.enqueue(
            sse(
                """
                data: {"type":"content_block_start","index":0,"content_block":{"type":"thinking","thinking":"","signature":""}}
                data: {"type":"content_block_delta","index":0,"delta":{"type":"thinking_delta","thinking":"推理"}}
                data: {"type":"content_block_delta","index":0,"delta":{"type":"signature_delta","signature":"sig"}}
                data: {"type":"content_block_stop","index":0}
                data: {"type":"content_block_delta","index":1,"delta":{"type":"text_delta","text":"答案"}}
                data: {"type":"message_delta","delta":{"stop_reason":"end_turn"}}
                data: {"type":"message_stop"}
                """.trimIndent(),
            ),
        )

        val events = collect("claude")

        assertThat(events.filterIsInstance<ChatStreamEvent.Reasoning>().map { it.text })
            .containsExactly("推理")
        assertThat(events.filterIsInstance<ChatStreamEvent.ReasoningItem>().single().item.toString())
            .contains("\"signature\":\"sig\"")
        assertThat(events.filterIsInstance<ChatStreamEvent.Delta>().map { it.text })
            .containsExactly("答案")
        assertThat(events.filterIsInstance<ChatStreamEvent.Completed>().single().finishReason)
            .isEqualTo("end_turn")

        val request = server.takeRequest()
        assertThat(request.url.encodedPath).isEqualTo("/v1/messages")
        assertThat(request.headers["x-api-key"]).isEqualTo("k")
    }

    @Test
    fun emitsUsageFromMessageDelta() = runBlocking {
        server.enqueue(
            sse(
                """
                data: {"type":"message_start","message":{"usage":{"input_tokens":11,"output_tokens":0}}}
                data: {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"x"}}
                data: {"type":"message_delta","delta":{"stop_reason":"end_turn"},"usage":{"input_tokens":11,"output_tokens":4}}
                data: {"type":"message_stop"}
                """.trimIndent(),
            ),
        )

        val events = collect("m")

        val usages = events.filterIsInstance<ChatStreamEvent.UsageUpdated>()
        assertThat(usages).hasSize(2)
        assertThat(usages.last().usage.inputTokens).isEqualTo(11L)
        assertThat(usages.last().usage.outputTokens).isEqualTo(4L)
    }

    @Test
    fun acceptsDoneWithoutMessageStop() = runBlocking {
        server.enqueue(
            sse(
                """
                data: {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"答案"}}
                data: [DONE]
                """.trimIndent(),
            ),
        )

        val events = collect("m")

        assertThat(events.filterIsInstance<ChatStreamEvent.Delta>().map { it.text })
            .containsExactly("答案")
        assertThat(events.filterIsInstance<ChatStreamEvent.Completed>().single().finishReason).isNull()
        assertThat(events.filterIsInstance<ChatStreamEvent.Failed>()).isEmpty()
    }

    @Test
    fun parsesToolUseBlocks() = runBlocking {
        server.enqueue(
            sse(
                """
                data: {"type":"content_block_start","index":0,"content_block":{"type":"tool_use","id":"toolu_1","name":"web_search"}}
                data: {"type":"content_block_delta","index":0,"delta":{"type":"input_json_delta","partial_json":"{\"query\":\"ai\"}"}}
                data: {"type":"content_block_stop","index":0}
                data: {"type":"message_delta","delta":{"stop_reason":"tool_use"}}
                data: {"type":"message_stop"}
                """.trimIndent(),
            ),
        )

        val events = collect("m")
        val calls = events.filterIsInstance<ChatStreamEvent.ToolCallsReady>().single().calls

        assertThat(calls).hasSize(1)
        assertThat(calls.single().id).isEqualTo("toolu_1")
        assertThat(calls.single().name).isEqualTo("web_search")
        assertThat(calls.single().arguments).isEqualTo("{\"query\":\"ai\"}")
    }

    @Test
    fun sendsBase64ImageBlock() = runBlocking {
        server.enqueue(sse("data: {\"type\":\"message_stop\"}"))

        client.streamChat(
            apiKey = "k",
            baseUrl = "http://${server.hostName}:${server.port}",
            model = "claude",
            messages = listOf(
                ChatApiMessage.User(
                    text = "看图",
                    images = listOf(ApiImage("image/jpeg", "abc")),
                ),
            ),
        ).toList()

        val body = server.takeRequest().body?.utf8().orEmpty()
        assertThat(body).contains("\"type\":\"image\"")
        assertThat(body).contains("\"media_type\":\"image/jpeg\"")
        assertThat(body).contains("\"data\":\"abc\"")
    }

    @Test
    fun mapsServerError() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .code(500)
                .body("""{"error":{"message":"boom"}}""")
                .build(),
        )

        val events = collect("m")

        assertThat(events.filterIsInstance<ChatStreamEvent.Failed>().single().message)
            .isEqualTo("Anthropic 服务暂时不可用，请稍后重试")
    }

    @Test
    fun eofWithoutMessageStopFails() = runBlocking {
        server.enqueue(
            sse("data: {\"type\":\"content_block_delta\",\"index\":0,\"delta\":{\"type\":\"text_delta\",\"text\":\"partial\"}}"),
        )

        val events = collect("m")

        assertThat(events.filterIsInstance<ChatStreamEvent.Delta>().single().text)
            .isEqualTo("partial")
        assertThat(events.filterIsInstance<ChatStreamEvent.Failed>().single().message)
            .contains("连接中断")
        assertThat(events.filterIsInstance<ChatStreamEvent.Completed>()).isEmpty()
    }

    @Test
    fun nonStreamingResponseParsesContentAndOutputLimit() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .addHeader("Content-Type", "application/json")
                .body(
                    """{"stop_reason":"end_turn","content":[{"type":"thinking","thinking":"推理","signature":"sig"},{"type":"text","text":"完整答案"}]}""",
                )
                .build(),
        )

        val events = client.streamChat(
            apiKey = "k",
            baseUrl = "http://${server.hostName}:${server.port}",
            model = "m",
            messages = listOf(ChatApiMessage.Text("user", "hi")),
            maxOutputTokens = 8192,
            streaming = false,
        ).toList()

        assertThat(events.filterIsInstance<ChatStreamEvent.Delta>().single().text)
            .isEqualTo("完整答案")
        assertThat(events.filterIsInstance<ChatStreamEvent.Reasoning>().single().text)
            .isEqualTo("推理")
        assertThat(events.filterIsInstance<ChatStreamEvent.ReasoningItem>()).hasSize(1)
        assertThat(events.filterIsInstance<ChatStreamEvent.Completed>().single().finishReason)
            .isEqualTo("end_turn")
        val request = server.takeRequest()
        assertThat(request.headers["Accept"]).isEqualTo("application/json")
        val body = request.body?.utf8().orEmpty()
        assertThat(body).contains("\"stream\":false")
        assertThat(body).contains("\"max_tokens\":8192")
    }

    @Test
    fun sendsAnthropicThinkingBudgetWithoutUnsupportedFields() = runBlocking {
        server.enqueue(sse("data: {\"type\":\"message_stop\"}"))

        client.streamChat(
            apiKey = "k",
            baseUrl = "http://${server.hostName}:${server.port}",
            model = "m",
            messages = listOf(ChatApiMessage.Text("user", "hi")),
            generation = GenerationParams(
                temperature = 0.2f,
                topP = 0.6f,
                topK = 11,
                maxOutputTokens = 3456,
                frequencyPenalty = 0.1f,
                presencePenalty = 0.2f,
                reasoningEffort = "high",
                thinkingBudget = 2048,
            ),
        ).toList()

        val body = server.takeRequest().body?.utf8().orEmpty()
        assertThat(body).contains("\"temperature\":0.2")
        assertThat(body).contains("\"top_p\":0.6")
        assertThat(body).contains("\"top_k\":11")
        assertThat(body).contains("\"max_tokens\":3456")
        assertThat(body).contains("\"thinking\":{\"type\":\"enabled\",\"budget_tokens\":2048}")
        assertThat(body).doesNotContain("frequency_penalty")
        assertThat(body).doesNotContain("presence_penalty")
        assertThat(body).doesNotContain("reasoning_effort")
    }

    private suspend fun collect(model: String): List<ChatStreamEvent> =
        client.streamChat(
            apiKey = "k",
            baseUrl = "http://${server.hostName}:${server.port}",
            model = model,
            messages = listOf(ChatApiMessage.Text("user", "hi")),
        ).toList()

    private fun sse(body: String): MockResponse = MockResponse.Builder()
        .addHeader("Content-Type", "text/event-stream")
        .body(body + "\n\n")
        .build()
}
