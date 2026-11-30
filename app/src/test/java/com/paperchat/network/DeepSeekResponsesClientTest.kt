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

class DeepSeekResponsesClientTest {

    private lateinit var server: MockWebServer
    private val client = DeepSeekResponsesClient(OkHttpClient())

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
    fun parsesTextReasoningAndCompletion() = runBlocking {
        server.enqueue(
            sse(
                """
                data: {"type":"response.reasoning_text.delta","delta":"先想一想"}
                data: {"type":"response.output_text.delta","delta":"答"}
                data: {"type":"response.output_text.delta","delta":"案"}
                data: {"type":"response.completed","response":{"status":"completed","output":[]}}
                """.trimIndent(),
            ),
        )

        val events = collect("responses-model")

        assertThat(events.filterIsInstance<ChatStreamEvent.Reasoning>().map { it.text })
            .containsExactly("先想一想")
        assertThat(events.filterIsInstance<ChatStreamEvent.Delta>().map { it.text })
            .containsExactly("答", "案")
            .inOrder()
        assertThat(events.filterIsInstance<ChatStreamEvent.Completed>().single().finishReason)
            .isEqualTo("completed")

        val request = server.takeRequest()
        assertThat(request.url.encodedPath).isEqualTo("/responses")
        assertThat(request.body?.utf8().orEmpty()).contains("\"model\":\"responses-model\"")
    }

    @Test
    fun parsesFunctionCallsFromCompletedResponse() = runBlocking {
        server.enqueue(
            sse(
                """
                data: {"type":"response.output_item.done","item":{"type":"function_call","call_id":"call_9","name":"web_search","arguments":"{\"query\":\"news\"}"}}
                data: {"type":"response.completed","response":{"status":"completed","output":[{"type":"function_call","call_id":"call_9","name":"web_search","arguments":"{\"query\":\"news\"}"}]}}
                """.trimIndent(),
            ),
        )

        val events = collect("m")
        val calls = events.filterIsInstance<ChatStreamEvent.ToolCallsReady>().single().calls

        assertThat(calls).hasSize(1)
        assertThat(calls.single().id).isEqualTo("call_9")
        assertThat(calls.single().name).isEqualTo("web_search")
        assertThat(calls.single().arguments).isEqualTo("{\"query\":\"news\"}")
    }

    @Test
    fun acceptsDoneWithoutCompletedEvent() = runBlocking {
        server.enqueue(
            sse(
                """
                data: {"type":"response.output_text.delta","delta":"答案"}
                data: [DONE]
                """.trimIndent(),
            ),
        )

        val events = collect("m")

        assertThat(events.filterIsInstance<ChatStreamEvent.Delta>().map { it.text })
            .containsExactly("答案")
        assertThat(events.filterIsInstance<ChatStreamEvent.Completed>()).hasSize(1)
        assertThat(events.filterIsInstance<ChatStreamEvent.Failed>()).isEmpty()
    }

    @Test
    fun acceptsCompletedEventWithoutStatus() = runBlocking {
        server.enqueue(sse("""data: {"type":"response.completed","response":{"output":[]}}"""))

        val events = collect("m")

        assertThat(events.filterIsInstance<ChatStreamEvent.Completed>()).hasSize(1)
        assertThat(events.filterIsInstance<ChatStreamEvent.Failed>()).isEmpty()
    }

    @Test
    fun sendsInputImagePart() = runBlocking {
        server.enqueue(sse("data: {\"type\":\"response.completed\",\"response\":{\"status\":\"completed\",\"output\":[]}}"))

        client.streamChat(
            apiKey = "k",
            baseUrl = server.url("/").toString(),
            model = "vision",
            messages = listOf(
                ChatApiMessage.User(
                    text = "看图",
                    images = listOf(ApiImage("image/jpeg", "img64")),
                ),
            ),
        ).toList()

        val body = server.takeRequest().body?.utf8().orEmpty()
        assertThat(body).contains("\"type\":\"input_text\"")
        assertThat(body).contains("\"type\":\"input_image\"")
        assertThat(body).contains("data:image/jpeg;base64,img64")
    }

    @Test
    fun mapsRateLimitError() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .code(429)
                .body("""{"error":{"message":"too many"}}""")
                .build(),
        )

        val events = collect("m")

        assertThat(events.filterIsInstance<ChatStreamEvent.Failed>().single().message)
            .isEqualTo("请求过于频繁，请稍后再试")
    }

    @Test
    fun eofWithoutCompletedResponseFails() = runBlocking {
        server.enqueue(sse("data: {\"type\":\"response.output_text.delta\",\"delta\":\"partial\"}"))

        val events = collect("m")

        assertThat(events.filterIsInstance<ChatStreamEvent.Delta>().single().text)
            .isEqualTo("partial")
        assertThat(events.filterIsInstance<ChatStreamEvent.Failed>().single().message)
            .contains("连接中断")
        assertThat(events.filterIsInstance<ChatStreamEvent.Completed>()).isEmpty()
    }

    @Test
    fun nonStreamingResponseParsesOutputAndOutputLimit() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .addHeader("Content-Type", "application/json")
                .body(
                    """{"status":"completed","output":[{"type":"message","content":[{"type":"output_text","text":"完整答案"}]}]}""",
                )
                .build(),
        )

        val events = client.streamChat(
            apiKey = "k",
            baseUrl = server.url("/").toString(),
            model = "m",
            messages = listOf(ChatApiMessage.Text("user", "hi")),
            maxOutputTokens = 16384,
            streaming = false,
        ).toList()

        assertThat(events.filterIsInstance<ChatStreamEvent.Delta>().single().text)
            .isEqualTo("完整答案")
        assertThat(events.filterIsInstance<ChatStreamEvent.Completed>().single().finishReason)
            .isEqualTo("completed")
        val request = server.takeRequest()
        assertThat(request.headers["Accept"]).isEqualTo("application/json")
        val body = request.body?.utf8().orEmpty()
        assertThat(body).contains("\"stream\":false")
        assertThat(body).contains("\"max_output_tokens\":16384")
    }

    @Test
    fun outputItemDoneDoesNotDuplicateStreamedMessageText() = runBlocking {
        server.enqueue(
            sse(
                """
                data: {"type":"response.output_text.delta","delta":"答"}
                data: {"type":"response.output_item.done","item":{"type":"message","content":[{"type":"output_text","text":"答"}]}}
                data: {"type":"response.completed","response":{"status":"completed","output":[]}}
                """.trimIndent(),
            ),
        )

        val events = collect("m")

        assertThat(events.filterIsInstance<ChatStreamEvent.Delta>().map { it.text })
            .containsExactly("答")
            .inOrder()
    }

    @Test
    fun sendsOnlyResponsesSupportedGenerationParameters() = runBlocking {
        server.enqueue(sse("data: {\"type\":\"response.completed\",\"response\":{\"status\":\"completed\",\"output\":[]}}"))

        client.streamChat(
            apiKey = "k",
            baseUrl = server.url("/").toString(),
            model = "m",
            messages = listOf(ChatApiMessage.Text("user", "hi")),
            generation = GenerationParams(
                temperature = 0.3f,
                topP = 0.5f,
                topK = 9,
                maxOutputTokens = 2345,
                frequencyPenalty = 0.1f,
                presencePenalty = 0.2f,
                reasoningEffort = "high",
                thinkingBudget = 1024,
            ),
        ).toList()

        val body = server.takeRequest().body?.utf8().orEmpty()
        assertThat(body).contains("\"temperature\":0.3")
        assertThat(body).contains("\"top_p\":0.5")
        assertThat(body).contains("\"max_output_tokens\":2345")
        assertThat(body).contains("\"reasoning\":{\"effort\":\"high\"}")
        assertThat(body).doesNotContain("frequency_penalty")
        assertThat(body).doesNotContain("presence_penalty")
        assertThat(body).doesNotContain("top_k")
        assertThat(body).doesNotContain("thinking")
    }

    private suspend fun collect(model: String): List<ChatStreamEvent> =
        client.streamChat(
            apiKey = "k",
            baseUrl = server.url("/").toString(),
            model = model,
            messages = listOf(ChatApiMessage.Text("user", "hi")),
        ).toList()

    private fun sse(body: String): MockResponse = MockResponse.Builder()
        .addHeader("Content-Type", "text/event-stream")
        .body(body + "\n\n")
        .build()
}
