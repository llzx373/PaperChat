package com.paperchat.network

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Test

class ConnectionTesterTest {
    @Test
    fun connectionTestHonorsNonStreamingCapability() = runBlocking {
        var requestedStreaming: Boolean? = null
        val client = object : LlmClient {
            override fun streamChat(
                apiKey: String,
                baseUrl: String,
                model: String,
                messages: List<ChatApiMessage>,
                tools: List<ToolDefinition>,
                maxOutputTokens: Int,
                streaming: Boolean,
                generation: com.paperchat.data.settings.GenerationParams?,
            ): Flow<ChatStreamEvent> {
                requestedStreaming = streaming
                return flowOf(
                    ChatStreamEvent.Delta("ok"),
                    ChatStreamEvent.Completed("stop"),
                )
            }
        }
        val tester = ConnectionTester(LlmClientFactory(chatCompletions = client))

        val result = tester.test(
            protocol = ProviderProtocol.OPENAI,
            apiKey = "",
            baseUrl = "https://example.com/v1",
            model = "test-model",
            streaming = false,
        )

        assertThat(result.ok).isTrue()
        assertThat(requestedStreaming).isFalse()
    }
}
