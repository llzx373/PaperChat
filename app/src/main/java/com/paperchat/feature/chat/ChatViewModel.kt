package com.paperchat.feature.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.paperchat.AppContainer
import com.paperchat.BuildConfig
import com.paperchat.data.ConversationRepository
import com.paperchat.data.MessageEntity
import com.paperchat.data.MessageRole
import com.paperchat.data.MessageStatus
import com.paperchat.data.settings.SettingsStore
import com.paperchat.network.ChatStreamEvent
import com.paperchat.network.ChatTurn
import com.paperchat.network.DeepSeekClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ChatViewModel(
    private val repository: ConversationRepository,
    private val settingsStore: SettingsStore,
    private val client: DeepSeekClient,
) : ViewModel() {

    private val _state = MutableStateFlow(ChatUiState())
    val state = _state.asStateFlow()

    private var currentConversationId: String? = null
    private var messagesJob: Job? = null
    private var streamJob: Job? = null

    init {
        loadSettings()
        observeConversations()
    }

    private fun loadSettings() {
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                settingsStore.ensureDebugKey(BuildConfig.DEEPSEEK_API_KEY)
                ChatSettings(
                    apiKey = settingsStore.apiKey,
                    model = settingsStore.model,
                    baseUrl = settingsStore.baseUrl,
                )
            }
            _state.update { it.copy(settings = loaded) }
        }
    }

    private fun observeConversations() {
        viewModelScope.launch {
            repository.observeConversations().collect { conversations ->
                _state.update { it.copy(conversations = conversations) }

                val current = currentConversationId
                if (current == null || conversations.none { it.id == current }) {
                    val target = conversations.firstOrNull() ?: repository.createConversation()
                    selectConversation(target.id)
                } else {
                    val title = conversations.first { it.id == current }.title
                    _state.update { it.copy(title = title) }
                }
            }
        }
    }

    fun selectConversation(conversationId: String) {
        if (currentConversationId == conversationId) return
        currentConversationId = conversationId
        messagesJob?.cancel()
        messagesJob = viewModelScope.launch {
            repository.observeMessages(conversationId).collect { messages ->
                val title = _state.value.conversations
                    .firstOrNull { it.id == conversationId }
                    ?.title
                    ?: "新纸"
                _state.update {
                    it.copy(
                        conversationId = conversationId,
                        messages = messages,
                        title = title,
                    )
                }
            }
        }
    }

    fun newConversation() {
        if (_state.value.messages.isEmpty()) {
            _state.update { it.copy(input = "", error = null) }
            return
        }
        viewModelScope.launch {
            val conversation = repository.createConversation()
            selectConversation(conversation.id)
            _state.update { it.copy(input = "", error = null) }
        }
    }

    fun deleteConversation(conversationId: String) {
        viewModelScope.launch {
            repository.deleteConversation(conversationId)
            if (currentConversationId == conversationId) {
                streamJob?.cancel()
                currentConversationId = null
                messagesJob?.cancel()
                _state.update {
                    it.copy(
                        conversationId = null,
                        messages = emptyList(),
                        title = "新纸",
                        isStreaming = false,
                        streamingMessageId = null,
                        streamingContent = "",
                    )
                }
            }
        }
    }

    fun updateInput(value: String) {
        _state.update { it.copy(input = value, error = null) }
    }

    fun send() {
        val snapshot = _state.value
        val text = snapshot.input.trim()
        if (text.isEmpty() || snapshot.isStreaming) return

        val conversationId = snapshot.conversationId ?: return
        if (snapshot.settings.apiKey.isBlank()) {
            _state.update { it.copy(error = "请先在设置中填写 DeepSeek API Key") }
            return
        }

        _state.update { it.copy(input = "", isStreaming = true, error = null) }

        viewModelScope.launch {
            try {
                repository.addUserMessage(conversationId, text)
                if (
                    snapshot.messages.isEmpty() ||
                    snapshot.title == "新纸" ||
                    snapshot.title.isBlank()
                ) {
                    repository.renameConversation(conversationId, text.take(40))
                }

                val history = repository.getMessages(conversationId)
                val assistant = repository.addAssistantPlaceholder(conversationId)

                _state.update {
                    it.copy(
                        streamingMessageId = assistant.id,
                        streamingContent = "",
                        isStreaming = true,
                    )
                }

                startStream(conversationId, assistant.id, history)
            } catch (error: Exception) {
                _state.update {
                    it.copy(
                        isStreaming = false,
                        error = error.message ?: "发送失败",
                    )
                }
            }
        }
    }

    private fun startStream(
        conversationId: String,
        assistantId: String,
        history: List<MessageEntity>,
    ) {
        streamJob?.cancel()
        streamJob = viewModelScope.launch {
            val content = StringBuilder()
            val reasoning = StringBuilder()
            var failure: String? = null

            try {
                val settings = _state.value.settings
                client.streamChat(
                    apiKey = settings.apiKey,
                    baseUrl = settings.baseUrl,
                    model = settings.model,
                    turns = buildTurns(history),
                ).collect { event ->
                    when (event) {
                        is ChatStreamEvent.Delta -> {
                            content.append(event.text)
                            _state.update { it.copy(streamingContent = content.toString()) }
                        }

                        is ChatStreamEvent.Reasoning -> {
                            reasoning.append(event.text)
                        }

                        is ChatStreamEvent.Failed -> {
                            failure = event.message
                        }
                    }
                }

                if (failure == null && content.isEmpty()) {
                    failure = "没有收到回复，请重试"
                }

                val status = if (failure == null) {
                    MessageStatus.COMPLETED
                } else {
                    MessageStatus.FAILED
                }

                withContext(NonCancellable) {
                    repository.updateAssistant(
                        messageId = assistantId,
                        content = content.toString(),
                        reasoning = reasoning.toString(),
                        status = status,
                        error = failure,
                    )
                }

                if (failure != null) {
                    _state.update { it.copy(error = failure) }
                }
            } catch (cancel: CancellationException) {
                withContext(NonCancellable) {
                    repository.updateAssistant(
                        messageId = assistantId,
                        content = content.toString(),
                        reasoning = reasoning.toString(),
                        status = MessageStatus.STOPPED,
                    )
                }
                throw cancel
            } catch (error: Exception) {
                withContext(NonCancellable) {
                    repository.updateAssistant(
                        messageId = assistantId,
                        content = content.toString(),
                        reasoning = reasoning.toString(),
                        status = MessageStatus.FAILED,
                        error = error.message,
                    )
                }
                _state.update { it.copy(error = error.message ?: "生成失败") }
            } finally {
                _state.update {
                    it.copy(
                        isStreaming = false,
                        streamingMessageId = null,
                        streamingContent = "",
                    )
                }
            }
        }
    }

    fun stop() {
        streamJob?.cancel()
    }

    fun regenerate(assistantId: String) {
        if (_state.value.isStreaming) return
        val conversationId = _state.value.conversationId ?: return

        viewModelScope.launch {
            val allMessages = repository.getMessages(conversationId)
            val index = allMessages.indexOfFirst { it.id == assistantId }
            if (index <= 0) return@launch

            val history = allMessages.subList(0, index)
            repository.deleteMessage(assistantId)
            val assistant = repository.addAssistantPlaceholder(conversationId)

            _state.update {
                it.copy(
                    streamingMessageId = assistant.id,
                    streamingContent = "",
                    isStreaming = true,
                    error = null,
                )
            }
            startStream(conversationId, assistant.id, history)
        }
    }

    fun saveSettings(apiKey: String, model: String, baseUrl: String) {
        val normalizedModel = model.trim().ifBlank { SettingsStore.DEFAULT_MODEL }
        val normalizedBaseUrl = baseUrl.trim().trimEnd('/')
            .ifBlank { SettingsStore.DEFAULT_BASE_URL }

        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                settingsStore.save(apiKey, normalizedModel, normalizedBaseUrl)
            }
            _state.update {
                it.copy(
                    settings = ChatSettings(
                        apiKey = apiKey.trim(),
                        model = normalizedModel,
                        baseUrl = normalizedBaseUrl,
                    ),
                    error = null,
                )
            }
        }
    }

    fun clearError() {
        _state.update { it.copy(error = null) }
    }

    private fun buildTurns(history: List<MessageEntity>): List<ChatTurn> {
        val recent = history
            .filter {
                (it.role == MessageRole.USER || it.role == MessageRole.ASSISTANT) &&
                    it.content.isNotBlank()
            }
            .takeLast(30)
            .map { ChatTurn(role = it.role, content = it.content) }

        return listOf(ChatTurn(role = "system", content = SYSTEM_PROMPT)) + recent
    }

    companion object {
        private const val SYSTEM_PROMPT =
            "你是 PaperChat 中的 AI 助手，运行在用户的手机上。" +
                "请用简洁、结构化的 Markdown 回答，代码块标注语言。" +
                "不要编造事实；不确定时直接说明。回答语言与用户一致。"

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                ChatViewModel(
                    repository = container.repository,
                    settingsStore = container.settingsStore,
                    client = container.deepSeekClient,
                )
            }
        }
    }
}
