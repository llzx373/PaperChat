package com.paperchat.feature.chat

import com.paperchat.data.ConversationEntity
import com.paperchat.data.MessageEntity

data class ChatSettings(
    val apiKey: String = "",
    val model: String = "deepseek-flash",
    val baseUrl: String = "https://api.deepseek.com",
)

data class ChatUiState(
    val conversationId: String? = null,
    val title: String = "PaperChat",
    val conversations: List<ConversationEntity> = emptyList(),
    val messages: List<MessageEntity> = emptyList(),
    val input: String = "",
    val isStreaming: Boolean = false,
    val streamingMessageId: String? = null,
    val streamingContent: String = "",
    val settings: ChatSettings = ChatSettings(),
    val error: String? = null,
)
