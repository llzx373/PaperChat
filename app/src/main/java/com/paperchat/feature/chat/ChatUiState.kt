package com.paperchat.feature.chat

import com.paperchat.data.CitationEntity
import com.paperchat.data.ConversationEntity
import com.paperchat.data.MessageEntity
import com.paperchat.data.SearchMode
import com.paperchat.network.ConnectionTestResult
import com.paperchat.network.ProviderConfig
import com.paperchat.network.ProviderKind
import com.paperchat.network.search.SearchKind

data class ChatSettings(
    val providerKind: String = ProviderKind.DEEPSEEK.id,
    val providers: Map<String, ProviderConfig> = ProviderKind.entries.associate {
        it.id to ProviderConfig.defaultFor(it)
    },
    val bochaApiKey: String = "",
    val searchProvider: String = SearchKind.DEEPSEEK.id,
    val searchCount: Int = 5,
    val fetchContent: Boolean = true,
    val defaultSearchMode: String = SearchMode.AUTO,
) {
    val activeProvider: ProviderConfig
        get() = providers[providerKind] ?: ProviderConfig.defaultFor(ProviderKind.fromId(providerKind))

    val deepSeekProvider: ProviderConfig
        get() = providers[ProviderKind.DEEPSEEK.id] ?: ProviderConfig.defaultFor(ProviderKind.DEEPSEEK)

    val searchKind: SearchKind
        get() = SearchKind.fromId(searchProvider)
}

sealed interface ConnectionTestState {
    data object Idle : ConnectionTestState
    data object Testing : ConnectionTestState
    data class Finished(val result: ConnectionTestResult) : ConnectionTestState
}

data class ChatUiState(
    val conversationId: String? = null,
    val title: String = "PaperChat",
    val conversations: List<ConversationEntity> = emptyList(),
    val messages: List<MessageEntity> = emptyList(),
    val citations: Map<String, List<CitationEntity>> = emptyMap(),
    val input: String = "",
    val isStreaming: Boolean = false,
    val isSearching: Boolean = false,
    val streamingMessageId: String? = null,
    val streamingContent: String = "",
    val searchMode: String = SearchMode.AUTO,
    val settings: ChatSettings = ChatSettings(),
    val connectionTest: ConnectionTestState = ConnectionTestState.Idle,
    val error: String? = null,
    val searchNotice: String? = null,
)
