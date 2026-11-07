package com.paperchat.feature.chat

import com.paperchat.data.CitationEntity
import com.paperchat.data.ConversationEntity
import com.paperchat.data.EnabledModel
import com.paperchat.data.MessageEntity
import com.paperchat.data.ModelEntity
import com.paperchat.data.ProviderEntity
import com.paperchat.data.SearchMode
import com.paperchat.network.search.SearchKind

data class ChatSettings(
    val bochaApiKey: String = "",
    val searchProvider: String = SearchKind.DEEPSEEK.id,
    val searchCount: Int = 5,
    val fetchContent: Boolean = true,
    val defaultSearchMode: String = SearchMode.AUTO,
) {
    val searchKind: SearchKind
        get() = SearchKind.fromId(searchProvider)
}

data class ChatUiState(
    val conversationId: String? = null,
    val title: String = "PaperChat",
    val conversations: List<ConversationEntity> = emptyList(),
    val messages: List<MessageEntity> = emptyList(),
    val citations: Map<String, List<CitationEntity>> = emptyMap(),
    val providers: List<ProviderEntity> = emptyList(),
    val enabledModels: List<EnabledModel> = emptyList(),
    val activeProvider: ProviderEntity? = null,
    val activeModel: ModelEntity? = null,
    val input: String = "",
    val isStreaming: Boolean = false,
    val isSearching: Boolean = false,
    val streamingMessageId: String? = null,
    val streamingContent: String = "",
    val searchMode: String = SearchMode.AUTO,
    val settings: ChatSettings = ChatSettings(),
    val error: String? = null,
    val searchNotice: String? = null,
)
