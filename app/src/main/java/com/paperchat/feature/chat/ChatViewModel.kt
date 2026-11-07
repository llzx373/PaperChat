package com.paperchat.feature.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.paperchat.AppContainer
import com.paperchat.BuildConfig
import com.paperchat.data.ActiveProvider
import com.paperchat.data.CitationEntity
import com.paperchat.data.ConversationRepository
import com.paperchat.data.EnabledModel
import com.paperchat.data.MessageEntity
import com.paperchat.data.MessageRole
import com.paperchat.data.MessageStatus
import com.paperchat.data.ModelEntity
import com.paperchat.data.ProviderEntity
import com.paperchat.data.ProviderRepository
import com.paperchat.data.SearchCredentials
import com.paperchat.data.SearchMode
import com.paperchat.data.settings.SettingsStore
import com.paperchat.network.ChatApiMessage
import com.paperchat.network.ChatStreamEvent
import com.paperchat.network.LlmClientFactory
import com.paperchat.network.ProviderProtocol
import com.paperchat.network.ToolCall
import com.paperchat.network.search.IndexedResult
import com.paperchat.network.search.SearchConfig
import com.paperchat.network.search.SearchContext
import com.paperchat.network.search.SearchKind
import com.paperchat.network.search.SearchOutcome
import com.paperchat.network.search.SearchService
import com.paperchat.network.search.WEB_SEARCH_TOOL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.UUID

class ChatViewModel(
    private val repository: ConversationRepository,
    private val providerRepository: ProviderRepository,
    private val settingsStore: SettingsStore,
    private val clientFactory: LlmClientFactory,
    private val searchService: SearchService,
) : ViewModel() {

    private val _state = MutableStateFlow(ChatUiState())
    val state = _state.asStateFlow()

    private var currentConversationId: String? = null
    private var messagesJob: Job? = null
    private var citationsJob: Job? = null
    private var streamJob: Job? = null

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    init {
        viewModelScope.launch {
            val settings = withContext(Dispatchers.IO) {
                settingsStore.ensureBochaDebugKey(BuildConfig.BOCHA_API_KEY)
                providerRepository.seedIfNeeded(
                    deepSeekKey = BuildConfig.DEEPSEEK_API_KEY,
                    siliconFlowKey = BuildConfig.SILICONFLOW_API_KEY,
                )
                repository.stopStaleStreams()
                readSettings()
            }
            val active = withContext(Dispatchers.IO) { providerRepository.defaultActive() }
            _state.update {
                it.copy(
                    settings = settings,
                    activeProvider = active?.provider,
                    activeModel = active?.model,
                )
            }
            observeProviders()
            observeConversations()
        }
    }

    private fun readSettings(): ChatSettings = ChatSettings(
        bochaApiKey = settingsStore.bochaApiKey,
        searchProvider = settingsStore.searchProvider,
        searchCount = settingsStore.searchCount,
        fetchContent = settingsStore.searchFetch,
        defaultSearchMode = settingsStore.searchDefaultMode,
    )

    private fun observeProviders() {
        viewModelScope.launch {
            combine(
                providerRepository.observeProviders(),
                providerRepository.observeEnabledModels(),
            ) { providers, models -> providers to models }
                .collect { (providers, models) ->
                    _state.update { it.copy(providers = providers, enabledModels = models) }
                    resolveActiveForCurrentConversation()
                }
        }
    }

    private suspend fun resolveActiveForCurrentConversation() {
        val conversationId = currentConversationId ?: return
        val conversation = repository.getConversation(conversationId)
        val active = providerRepository.resolveActive(
            providerId = conversation?.providerId,
            modelId = conversation?.modelId,
        )
        _state.update { it.copy(activeProvider = active?.provider, activeModel = active?.model) }
    }

    private fun observeConversations() {
        viewModelScope.launch {
            repository.observeConversations().collect { conversations ->
                _state.update { it.copy(conversations = conversations) }

                val current = currentConversationId
                if (current == null || conversations.none { it.id == current }) {
                    val state = _state.value
                    val defaultActive = withContext(Dispatchers.IO) {
                        providerRepository.defaultActive()
                    }
                    val target = conversations.firstOrNull()
                        ?: repository.createConversation(
                            searchMode = state.settings.defaultSearchMode,
                            providerId = defaultActive?.provider?.id,
                            modelId = defaultActive?.model?.id,
                        )
                    selectConversation(target.id)
                } else {
                    val conversation = conversations.first { it.id == current }
                    _state.update {
                        it.copy(
                            title = conversation.title,
                            searchMode = conversation.searchMode,
                        )
                    }
                    resolveActiveForCurrentConversation()
                }
            }
        }
    }

    fun selectConversation(conversationId: String) {
        if (currentConversationId == conversationId) return
        currentConversationId = conversationId

        messagesJob?.cancel()
        citationsJob?.cancel()

        val conversation = _state.value.conversations.firstOrNull { it.id == conversationId }
        _state.update {
            it.copy(
                conversationId = conversationId,
                title = conversation?.title ?: "新纸",
                searchMode = conversation?.searchMode ?: SearchMode.AUTO,
                messages = emptyList(),
                citations = emptyMap(),
                error = null,
                searchNotice = null,
            )
        }

        messagesJob = viewModelScope.launch {
            repository.observeMessages(conversationId).collect { messages ->
                _state.update { it.copy(messages = messages) }
            }
        }

        citationsJob = viewModelScope.launch {
            repository.observeCitations(conversationId).collect { citations ->
                _state.update { it.copy(citations = citations.groupBy { citation -> citation.messageId }) }
            }
        }

        viewModelScope.launch { resolveActiveForCurrentConversation() }
    }

    fun newConversation() {
        if (_state.value.messages.isEmpty()) {
            _state.update { it.copy(input = "", error = null, searchNotice = null) }
            return
        }
        viewModelScope.launch {
            val state = _state.value
            val defaultActive = withContext(Dispatchers.IO) { providerRepository.defaultActive() }
            val conversation = repository.createConversation(
                searchMode = state.settings.defaultSearchMode,
                providerId = defaultActive?.provider?.id,
                modelId = defaultActive?.model?.id,
            )
            selectConversation(conversation.id)
            _state.update { it.copy(input = "", error = null, searchNotice = null) }
        }
    }

    fun deleteConversation(conversationId: String) {
        viewModelScope.launch {
            if (currentConversationId == conversationId) {
                streamJob?.cancelAndJoin()
                messagesJob?.cancel()
                citationsJob?.cancel()
                currentConversationId = null
                _state.update {
                    it.copy(
                        conversationId = null,
                        messages = emptyList(),
                        citations = emptyMap(),
                        title = "新纸",
                        isStreaming = false,
                        isSearching = false,
                        streamingMessageId = null,
                        streamingContent = "",
                    )
                }
            }
            repository.deleteConversation(conversationId)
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

        _state.update {
            it.copy(
                input = "",
                isStreaming = true,
                isSearching = false,
                error = null,
                searchNotice = null,
                streamingContent = "",
            )
        }

        viewModelScope.launch {
            val active = withContext(Dispatchers.IO) {
                providerRepository.resolveForSend(conversationId)
            }
            if (active == null) {
                _state.update {
                    it.copy(
                        isStreaming = false,
                        error = "请先在设置中添加并启用模型",
                    )
                }
                return@launch
            }
            if (
                active.apiKey.isBlank() &&
                ProviderProtocol.fromId(active.provider.protocol) != ProviderProtocol.OPENAI
            ) {
                _state.update {
                    it.copy(
                        isStreaming = false,
                        error = "请先在设置中填写 API Key",
                        activeProvider = active.provider,
                        activeModel = active.model,
                    )
                }
                return@launch
            }

            _state.update {
                it.copy(
                    activeProvider = active.provider,
                    activeModel = active.model,
                )
            }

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

                startStream(
                    active = active,
                    assistantId = assistant.id,
                    history = history,
                    settings = snapshot.settings,
                    mode = snapshot.searchMode,
                    userQuestion = text,
                )
            } catch (error: Exception) {
                _state.update {
                    it.copy(
                        isStreaming = false,
                        isSearching = false,
                        error = error.message ?: "发送失败",
                    )
                }
            }
        }
    }

    private fun startStream(
        active: ActiveProvider,
        assistantId: String,
        history: List<MessageEntity>,
        settings: ChatSettings,
        mode: String,
        userQuestion: String,
    ) {
        streamJob?.cancel()
        streamJob = viewModelScope.launch {
            val content = StringBuilder()
            val reasoning = StringBuilder()
            val searchContext = SearchContext()
            val searchCredentials = providerRepository.deepSeekSearchCredentials()
            val apiMessages = buildApiMessages(history, mode)
            var failure: String? = null
            var searchFailed = false
            var toolRounds = 0

            try {
                if (mode == SearchMode.FORCE) {
                    _state.update { it.copy(isSearching = true) }
                    val forced = runForcedSearch(
                        userQuestion = userQuestion,
                        settings = settings,
                        credentials = searchCredentials,
                        context = searchContext,
                    )
                    _state.update { it.copy(isSearching = false) }
                    if (forced.failed) searchFailed = true
                    apiMessages[0] = ChatApiMessage.Text(
                        role = "system",
                        content = forcedSystemPrompt(forced.resultsText),
                    )
                }

                while (true) {
                    val allowTools = mode == SearchMode.AUTO &&
                        active.model.supportsTools &&
                        toolRounds < MAX_TOOL_ROUNDS
                    val tools = if (allowTools) listOf(WEB_SEARCH_TOOL) else emptyList()
                    val provider = active.provider
                    val client = clientFactory.clientFor(ProviderProtocol.fromId(provider.protocol))

                    val roundContent = StringBuilder()
                    val roundReasoningItems = mutableListOf<JsonObject>()
                    var calls: List<ToolCall> = emptyList()
                    var roundFailure: String? = null

                    client.streamChat(
                        apiKey = active.apiKey,
                        baseUrl = provider.baseUrl,
                        model = active.model.apiName,
                        messages = apiMessages,
                        tools = tools,
                    ).collect { event ->
                        when (event) {
                            is ChatStreamEvent.Delta -> {
                                content.append(event.text)
                                roundContent.append(event.text)
                                _state.update { it.copy(streamingContent = content.toString()) }
                            }

                            is ChatStreamEvent.Reasoning -> {
                                reasoning.append(event.text)
                            }

                            is ChatStreamEvent.ReasoningItem -> {
                                roundReasoningItems += event.item
                            }

                            is ChatStreamEvent.ToolCallsReady -> {
                                calls = event.calls
                            }

                            is ChatStreamEvent.Failed -> {
                                roundFailure = event.message
                            }

                            is ChatStreamEvent.Completed -> Unit
                        }
                    }

                    if (roundFailure != null) {
                        failure = roundFailure
                        break
                    }
                    if (calls.isEmpty()) break

                    apiMessages += ChatApiMessage.Assistant(
                        content = roundContent.toString().ifBlank { null },
                        toolCalls = calls,
                        reasoningItems = roundReasoningItems,
                    )

                    _state.update { it.copy(isSearching = true) }
                    val execution = executeToolCalls(
                        calls = calls,
                        userQuestion = userQuestion,
                        settings = settings,
                        credentials = searchCredentials,
                        context = searchContext,
                    )
                    _state.update { it.copy(isSearching = false) }

                    if (execution.searchFailed) searchFailed = true
                    apiMessages += execution.messages
                    toolRounds++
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
                    repository.replaceCitations(
                        assistantId,
                        buildCitations(assistantId, searchContext.cited(content.toString())),
                    )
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
                if (searchFailed) {
                    _state.update {
                        it.copy(searchNotice = "搜索暂时不可用，已基于已有知识回答")
                    }
                }
            } catch (cancel: CancellationException) {
                withContext(NonCancellable) {
                    repository.replaceCitations(
                        assistantId,
                        buildCitations(assistantId, searchContext.cited(content.toString())),
                    )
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
                    repository.replaceCitations(
                        assistantId,
                        buildCitations(assistantId, searchContext.cited(content.toString())),
                    )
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
                        isSearching = false,
                        streamingMessageId = null,
                        streamingContent = "",
                    )
                }
            }
        }
    }

    private suspend fun executeToolCalls(
        calls: List<ToolCall>,
        userQuestion: String,
        settings: ChatSettings,
        credentials: SearchCredentials,
        context: SearchContext,
    ): ToolExecution {
        val searchCalls = calls
            .filter { it.name == WEB_SEARCH_NAME }
            .take(MAX_QUERIES_PER_ROUND)

        if (searchCalls.isEmpty()) {
            return ToolExecution(
                messages = calls.map {
                    ChatApiMessage.Tool(it.id, it.name, "不支持的工具：${it.name}")
                },
                searchFailed = false,
            )
        }

        val config = SearchConfig(
            kind = settings.searchKind,
            deepSeekApiKey = credentials.apiKey,
            deepSeekBaseUrl = credentials.baseUrl,
            bochaApiKey = settings.bochaApiKey,
            count = settings.searchCount,
            fetchContent = settings.fetchContent,
        )

        val queries = searchCalls.map { call ->
            extractQuery(call.arguments) ?: userQuestion.take(120)
        }

        val outcomes = coroutineScope {
            queries.map { query ->
                async { searchService.search(config, query, userQuestion) }
            }.awaitAll()
        }

        var anySuccess = false
        val perCall = searchCalls.indices.map { index ->
            when (val outcome = outcomes[index]) {
                is SearchOutcome.Success -> {
                    anySuccess = true
                    context.register(outcome.results)
                }

                is SearchOutcome.Failed -> emptyList()
            }
        }

        val newEntries = perCall.flatten()
        if (newEntries.isNotEmpty()) {
            val fetched = searchService.fetchTop(config, newEntries.map { it.result })
            if (fetched.isNotEmpty()) context.applyContent(fetched)
        }

        val maxChars = if (settings.fetchContent) 12_000 else 6_000
        val bodiesByCallId = searchCalls.indices.associate { index ->
            val call = searchCalls[index]
            val body = when (val outcome = outcomes[index]) {
                is SearchOutcome.Failed -> "search_unavailable: ${outcome.message}"
                is SearchOutcome.Success -> context.format(perCall[index], maxChars)
            }
            call.id to body
        }
        val executedIds = searchCalls.map { it.id }.toSet()

        val messages = calls.map { call ->
            val fallback = when {
                call.name == WEB_SEARCH_NAME && call.id !in executedIds ->
                    "本轮搜索次数已达上限，请基于已有结果回答。"

                else -> "不支持的工具：${call.name}"
            }
            ChatApiMessage.Tool(
                toolCallId = call.id,
                name = call.name,
                content = bodiesByCallId[call.id] ?: fallback,
            )
        }

        return ToolExecution(messages, !anySuccess)
    }

    private fun extractQuery(arguments: String): String? = runCatching {
        json.parseToJsonElement(arguments)
            .jsonObject["query"]
            ?.jsonPrimitive
            ?.contentOrNull
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    private fun buildCitations(
        messageId: String,
        cited: List<IndexedResult>,
    ): List<CitationEntity> = cited.map { (index, result) ->
        CitationEntity(
            id = UUID.randomUUID().toString(),
            messageId = messageId,
            idx = index,
            title = result.title.ifBlank { result.url },
            url = result.url,
            domain = result.domain.ifBlank { null },
            snippet = result.excerpt.take(320).ifBlank { null },
            provider = result.provider.id,
        )
    }

    fun stop() {
        streamJob?.cancel()
    }

    fun regenerate(assistantId: String) {
        val snapshot = _state.value
        if (snapshot.isStreaming) return
        val conversationId = snapshot.conversationId ?: return

        viewModelScope.launch {
            val active = withContext(Dispatchers.IO) {
                providerRepository.resolveForSend(conversationId)
            }
            if (active == null) {
                _state.update { it.copy(error = "请先在设置中添加并启用模型") }
                return@launch
            }
            if (
                active.apiKey.isBlank() &&
                ProviderProtocol.fromId(active.provider.protocol) != ProviderProtocol.OPENAI
            ) {
                _state.update { it.copy(error = "请先在设置中填写 API Key") }
                return@launch
            }

            val allMessages = repository.getMessages(conversationId)
            val index = allMessages.indexOfFirst { it.id == assistantId }
            if (index <= 0) return@launch

            val history = allMessages.subList(0, index)
            val userQuestion = history.lastOrNull { it.role == MessageRole.USER }
                ?.content
                .orEmpty()

            repository.deleteMessage(assistantId)
            val assistant = repository.addAssistantPlaceholder(conversationId)

            _state.update {
                it.copy(
                    streamingMessageId = assistant.id,
                    streamingContent = "",
                    isStreaming = true,
                    isSearching = false,
                    error = null,
                    searchNotice = null,
                    activeProvider = active.provider,
                    activeModel = active.model,
                )
            }
            startStream(
                active = active,
                assistantId = assistant.id,
                history = history,
                settings = snapshot.settings,
                mode = snapshot.searchMode,
                userQuestion = userQuestion,
            )
        }
    }

    fun cycleSearchMode() {
        setSearchMode(SearchMode.next(_state.value.searchMode))
    }

    fun setSearchMode(mode: String) {
        val normalized = when (mode) {
            SearchMode.FORCE, SearchMode.OFF -> mode
            else -> SearchMode.AUTO
        }
        _state.update { it.copy(searchMode = normalized) }
        val conversationId = currentConversationId ?: return
        viewModelScope.launch {
            repository.updateSearchMode(conversationId, normalized)
        }
    }

    fun setSearchProvider(kind: SearchKind) {
        val settings = _state.value.settings
        if (kind == SearchKind.BOCHA && settings.bochaApiKey.isBlank()) {
            _state.update { it.copy(error = "请先在设置中填写 Bocha API Key") }
            return
        }
        updateSearchPreferences(settings.copy(searchProvider = kind.id))
    }

    fun setSearchCount(count: Int) {
        updateSearchPreferences(
            _state.value.settings.copy(searchCount = count.coerceIn(3, 10)),
        )
    }

    private fun updateSearchPreferences(updated: ChatSettings) {
        _state.update { it.copy(settings = updated) }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                settingsStore.saveSearch(
                    provider = updated.searchProvider,
                    count = updated.searchCount,
                    fetchContent = updated.fetchContent,
                    defaultMode = updated.defaultSearchMode,
                    bochaKey = updated.bochaApiKey,
                )
            }
        }
    }

    fun selectModel(providerId: String, modelId: String) {
        val conversationId = currentConversationId ?: return
        viewModelScope.launch {
            val provider = providerRepository.getProvider(providerId) ?: return@launch
            val model = providerRepository.getModel(modelId) ?: return@launch
            if (!provider.enabled || !model.enabled || model.hidden || !model.available) {
                return@launch
            }
            repository.updateConversationModel(conversationId, providerId, modelId)
            _state.update {
                it.copy(
                    activeProvider = provider,
                    activeModel = model,
                )
            }
        }
    }

    fun saveSettings(updated: ChatSettings) {
        val normalized = updated.copy(
            bochaApiKey = updated.bochaApiKey.trim(),
            searchProvider = if (
                SearchKind.fromId(updated.searchProvider) == SearchKind.BOCHA &&
                updated.bochaApiKey.isBlank()
            ) {
                SearchKind.DEEPSEEK.id
            } else {
                SearchKind.fromId(updated.searchProvider).id
            },
            searchCount = updated.searchCount.coerceIn(3, 10),
            defaultSearchMode = when (updated.defaultSearchMode) {
                SearchMode.FORCE, SearchMode.OFF -> updated.defaultSearchMode
                else -> SearchMode.AUTO
            },
        )

        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                settingsStore.saveSearch(
                    provider = normalized.searchProvider,
                    count = normalized.searchCount,
                    fetchContent = normalized.fetchContent,
                    defaultMode = normalized.defaultSearchMode,
                    bochaKey = normalized.bochaApiKey,
                )
            }
            _state.update { it.copy(settings = normalized, error = null) }
        }
    }

    fun clearError() {
        _state.update { it.copy(error = null) }
    }

    fun clearSearchNotice() {
        _state.update { it.copy(searchNotice = null) }
    }

    private fun buildApiMessages(
        history: List<MessageEntity>,
        mode: String,
    ): MutableList<ChatApiMessage> {
        val turns = history
            .filter {
                (it.role == MessageRole.USER || it.role == MessageRole.ASSISTANT) &&
                    it.content.isNotBlank()
            }
            .takeLast(30)

        return mutableListOf<ChatApiMessage>().apply {
            add(ChatApiMessage.Text("system", systemPrompt(mode)))
            turns.forEach { add(ChatApiMessage.Text(it.role, it.content)) }
        }
    }

    private fun systemPrompt(mode: String): String = buildString {
        append("你是 PaperChat 中的 AI 助手，运行在用户的手机上。")
        append("请用简洁、结构化的 Markdown 回答，代码块标注语言。")
        append("不要编造事实；不确定时直接说明。回答语言与用户一致。")
        when (mode) {
            SearchMode.AUTO -> append("当问题需要最新或可核查的信息时，先调用 web_search 工具检索。")
            SearchMode.FORCE -> append("本次回答已自动检索网页。")
            else -> Unit
        }
        if (mode != SearchMode.OFF) {
            append("如果提供了搜索结果，必须基于这些结果回答，并在句末用 [1]、[2] 这样的编号标注引用。")
            append("不要编造来源；没有依据时明确说明。")
        }
    }

    private fun forcedSystemPrompt(resultsText: String): String = buildString {
        append(systemPrompt(SearchMode.FORCE))
        if (resultsText.isNotBlank()) {
            append("\n\n以下是本次自动检索的网页结果，请优先使用并用 [n] 标注引用：\n")
            append(resultsText)
        } else {
            append("\n\n本次搜索没有返回可用结果。请基于已有知识回答，并明确说明搜索不可用。")
        }
    }

    private suspend fun runForcedSearch(
        userQuestion: String,
        settings: ChatSettings,
        credentials: SearchCredentials,
        context: SearchContext,
    ): ForcedSearchResult {
        val config = SearchConfig(
            kind = settings.searchKind,
            deepSeekApiKey = credentials.apiKey,
            deepSeekBaseUrl = credentials.baseUrl,
            bochaApiKey = settings.bochaApiKey,
            count = settings.searchCount,
            fetchContent = settings.fetchContent,
        )

        return when (val outcome = searchService.search(config, userQuestion.take(120), userQuestion)) {
            is SearchOutcome.Failed -> ForcedSearchResult(resultsText = "", failed = true)

            is SearchOutcome.Success -> {
                val entries = context.register(outcome.results)
                if (entries.isNotEmpty()) {
                    val fetched = searchService.fetchTop(config, entries.map { it.result })
                    if (fetched.isNotEmpty()) context.applyContent(fetched)
                }
                val text = if (entries.isEmpty()) {
                    ""
                } else {
                    context.format(
                        entries = entries,
                        maxChars = if (settings.fetchContent) 12_000 else 6_000,
                    )
                }
                ForcedSearchResult(resultsText = text, failed = false)
            }
        }
    }

    private data class ToolExecution(
        val messages: List<ChatApiMessage.Tool>,
        val searchFailed: Boolean,
    )

    private data class ForcedSearchResult(
        val resultsText: String,
        val failed: Boolean,
    )

    companion object {
        private const val WEB_SEARCH_NAME = "web_search"
        private const val MAX_TOOL_ROUNDS = 3
        private const val MAX_QUERIES_PER_ROUND = 2

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                ChatViewModel(
                    repository = container.repository,
                    providerRepository = container.providerRepository,
                    settingsStore = container.settingsStore,
                    clientFactory = container.llmClientFactory,
                    searchService = container.searchService,
                )
            }
        }
    }
}
