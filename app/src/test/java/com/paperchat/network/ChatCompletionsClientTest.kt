package com.paperchat.network

import com.google.common.truth.Truth.assertThat
import com.paperchat.data.settings.GenerationParams
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Test

class ChatCompletionsClientTest {

    private lateinit var server: MockWebServer
    private val client = ChatCompletionsClient(OkHttpClient())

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
    fun parsesTextStreamAndSendsRequest() = runBlocking {
        server.enqueue(
            sse(
                """
                data: {"choices":[{"delta":{"content":"你"}}]}
                data: {"choices":[{"delta":{"content":"好"}}]}
                data: {"choices":[{"finish_reason":"stop"}]}
                data: [DONE]
                """.trimIndent(),
            ),
        )

        val events = collect("chat-model")

        assertThat(events.filterIsInstance<ChatStreamEvent.Delta>().map { it.text })
            .containsExactly("你", "好")
            .inOrder()
        assertThat(events.filterIsInstance<ChatStreamEvent.Completed>().single().finishReason)
            .isEqualTo("stop")

        val request = server.takeRequest()
        assertThat(request.url.encodedPath).isEqualTo("/v1/chat/completions")
        assertThat(request.headers["Authorization"]).isEqualTo("Bearer test-key")
        val body = request.body?.utf8().orEmpty()
        assertThat(body).contains("\"model\":\"chat-model\"")
        assertThat(body).contains("\"stream\":true")
        assertThat(body).contains("\"role\":\"user\"")
    }

    @Test
    fun accumulatesIncrementalToolCalls() = runBlocking {
        server.enqueue(
            sse(
                """
                data: {"choices":[{"delta":{"tool_calls":[{"index":0,"id":"call_1","function":{"name":"web_search","arguments":"{\"query\":"}}]}}]}
                data: {"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":"\"kotlin\"}"}}]}}]}
                data: {"choices":[{"finish_reason":"tool_calls"}]}
                data: [DONE]
                """.trimIndent(),
            ),
        )

        val events = collect("m")
        val calls = events.filterIsInstance<ChatStreamEvent.ToolCallsReady>().single().calls

        assertThat(calls).hasSize(1)
        assertThat(calls.single().id).isEqualTo("call_1")
        assertThat(calls.single().name).isEqualTo("web_search")
        assertThat(calls.single().arguments).isEqualTo("{\"query\":\"kotlin\"}")
    }

    @Test
    fun sendsMultimodalImagePayload() = runBlocking {
        server.enqueue(sse("data: [DONE]"))

        client.streamChat(
            apiKey = "test-key",
            baseUrl = server.url("/v1").toString(),
            model = "vision",
            messages = listOf(
                ChatApiMessage.User(
                    text = "看图",
                    images = listOf(ApiImage("image/jpeg", "abc123")),
                ),
            ),
        ).toList()

        val body = server.takeRequest().body?.utf8().orEmpty()
        assertThat(body).contains("\"type\":\"image_url\"")
        assertThat(body).contains("data:image/jpeg;base64,abc123")
        assertThat(body).contains("\"type\":\"text\"")
    }

    @Test
    fun mapsHttpErrorsToReadableMessages() = runBlocking {
        val cases = listOf(
            401 to "密钥无效或没有权限，请检查设置",
            402 to "账户余额不足，请前往服务商充值",
            429 to "请求过于频繁，请稍后再试",
            500 to "服务暂时不可用，请稍后重试",
        )

        cases.forEach { (code, expected) ->
            server.enqueue(
                MockResponse.Builder()
                    .code(code)
                    .body("""{"error":{"message":"provider detail"}}""")
                    .build(),
            )
            val events = collect("m")
            assertThat(events.filterIsInstance<ChatStreamEvent.Failed>().single().message)
                .isEqualTo(expected)
        }
    }

    @Test
    fun cancellingAfterFirstDeltaDoesNotHang() = runBlocking {
        server.enqueue(
            sse(
                """
                data: {"choices":[{"delta":{"content":"first"}}]}
                data: {"choices":[{"delta":{"content":"second"}}]}
                data: [DONE]
                """.trimIndent(),
            ),
        )

        val events = withTimeout(3_000) {
            client.streamChat(
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                model = "m",
                messages = listOf(ChatApiMessage.Text("user", "hi")),
            ).take(1).toList()
        }

        assertThat(events).hasSize(1)
        assertThat(events.single()).isEqualTo(ChatStreamEvent.Delta("first"))
    }

    @Test
    fun emitsUsageUpdateBeforeDone() = runBlocking {
        server.enqueue(
            sse(
                """
                data: {"choices":[{"delta":{"content":"hi"}}],"usage":{"prompt_tokens":10,"completion_tokens":2,"total_tokens":12}}
                data: [DONE]
                """.trimIndent(),
            ),
        )

        val events = collect("m")

        val usage = events.filterIsInstance<ChatStreamEvent.UsageUpdated>().single().usage
        assertThat(usage.inputTokens).isEqualTo(10L)
        assertThat(usage.outputTokens).isEqualTo(2L)
        assertThat(usage.totalTokens).isEqualTo(12L)
    }

    @Test
    fun streamErrorEventFailsInsteadOfCompleting() = runBlocking {
        server.enqueue(
            sse(
                """
                data: {"choices":[{"delta":{"content":"partial"}}]}
                data: {"error":{"message":"quota"}}
                data: [DONE]
                """.trimIndent(),
            ),
        )

        val events = collect("m")

        assertThat(events.filterIsInstance<ChatStreamEvent.Failed>().single().message)
            .isEqualTo("quota")
        assertThat(events.filterIsInstance<ChatStreamEvent.Completed>()).isEmpty()
    }

    @Test
    fun eofWithoutTerminalEventFailsInsteadOfCompleting() = runBlocking {
        server.enqueue(sse("data: {\"choices\":[{\"delta\":{\"content\":\"partial\"}}]}"))

        val events = collect("m")

        assertThat(events.filterIsInstance<ChatStreamEvent.Delta>().single().text)
            .isEqualTo("partial")
        assertThat(events.filterIsInstance<ChatStreamEvent.Failed>().single().message)
            .contains("连接中断")
        assertThat(events.filterIsInstance<ChatStreamEvent.Completed>()).isEmpty()
    }

    @Test
    fun nonStreamingResponseUsesConfiguredOutputLimit() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .addHeader("Content-Type", "application/json")
                .body(
                    """{"choices":[{"finish_reason":"stop","message":{"content":"完整答案","reasoning_content":"推理"}}]}""",
                )
                .build(),
        )

        val events = client.streamChat(
            apiKey = "test-key",
            baseUrl = server.url("/v1").toString(),
            model = "m",
            messages = listOf(ChatApiMessage.Text("user", "hi")),
            maxOutputTokens = 8192,
            streaming = false,
        ).toList()

        assertThat(events.filterIsInstance<ChatStreamEvent.Delta>().single().text)
            .isEqualTo("完整答案")
        assertThat(events.filterIsInstance<ChatStreamEvent.Reasoning>().single().text)
            .isEqualTo("推理")
        assertThat(events.filterIsInstance<ChatStreamEvent.Completed>().single().finishReason)
            .isEqualTo("stop")
        val request = server.takeRequest()
        assertThat(request.headers["Accept"]).isEqualTo("application/json")
        val body = request.body?.utf8().orEmpty()
        assertThat(body).contains("\"stream\":false")
        assertThat(body).contains("\"max_tokens\":8192")
    }

    @Test
    fun sendsAllSupportedGenerationParameters() = runBlocking {
        server.enqueue(sse("data: [DONE]"))

        client.streamChat(
            apiKey = "k",
            baseUrl = server.url("/v1").toString(),
            model = "m",
            messages = listOf(ChatApiMessage.Text("user", "hi")),
            generation = GenerationParams(
                temperature = 0.2f,
                topP = 0.4f,
                topK = 7,
                maxOutputTokens = 1234,
                frequencyPenalty = 0.1f,
                presencePenalty = 0.2f,
                reasoningEffort = "high",
                thinkingBudget = 999,
            ),
        ).toList()

        val body = server.takeRequest().body?.utf8().orEmpty()
        assertThat(body).contains("\"temperature\":0.2")
        assertThat(body).contains("\"top_p\":0.4")
        assertThat(body).contains("\"top_k\":7")
        assertThat(body).contains("\"max_tokens\":1234")
        assertThat(body).contains("\"frequency_penalty\":0.1")
        assertThat(body).contains("\"presence_penalty\":0.2")
        assertThat(body).contains("\"reasoning_effort\":\"high\"")
        assertThat(body).doesNotContain("budget_tokens")
    }

    private suspend fun collect(model: String): List<ChatStreamEvent> =
        client.streamChat(
            apiKey = "test-key",
            baseUrl = server.url("/v1").toString(),
            model = model,
            messages = listOf(ChatApiMessage.Text("user", "hi")),
        ).toList()

    private fun sse(body: String): MockResponse = MockResponse.Builder()
        .addHeader("Content-Type", "text/event-stream")
        .body(body + "\n\n")
        .build()
}
