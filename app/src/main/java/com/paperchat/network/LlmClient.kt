package com.paperchat.network

import kotlinx.coroutines.flow.Flow
import com.paperchat.data.settings.GenerationParams
import kotlinx.serialization.json.JsonObject

data class ToolCall(
    val id: String,
    val name: String,
    val arguments: String,
)

data class ToolDefinition(
    val name: String,
    val description: String,
    val parameters: JsonObject,
)

data class ApiImage(
    val mimeType: String,
    val base64: String,
)

sealed interface ChatApiMessage {
    data class Text(val role: String, val content: String) : ChatApiMessage

    data class User(
        val text: String,
        val images: List<ApiImage> = emptyList(),
    ) : ChatApiMessage

    data class Assistant(
        val content: String?,
        val toolCalls: List<ToolCall>,
        val reasoningItems: List<JsonObject> = emptyList(),
    ) : ChatApiMessage

    data class Tool(
        val toolCallId: String,
        val name: String,
        val content: String,
    ) : ChatApiMessage
}

sealed interface ChatStreamEvent {
    data class Delta(val text: String) : ChatStreamEvent
    data class Reasoning(val text: String) : ChatStreamEvent
    data class ReasoningItem(val item: JsonObject) : ChatStreamEvent
    data class ToolCallsReady(val calls: List<ToolCall>) : ChatStreamEvent
    /** 供应商在流中途回报的用量；停止/失败时也要能记账。 */
    data class UsageUpdated(val usage: TokenUsage) : ChatStreamEvent
    data class Completed(val finishReason: String?, val usage: TokenUsage? = null) : ChatStreamEvent
    data class Failed(val message: String) : ChatStreamEvent
}

interface LlmClient {
    fun streamChat(
        apiKey: String,
        baseUrl: String,
        model: String,
        messages: List<ChatApiMessage>,
        tools: List<ToolDefinition> = emptyList(),
        maxOutputTokens: Int = 4096,
        streaming: Boolean = true,
        generation: GenerationParams? = null,
    ): Flow<ChatStreamEvent>
}
