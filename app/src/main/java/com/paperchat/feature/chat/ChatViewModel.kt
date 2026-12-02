package com.paperchat.feature.chat

import android.database.sqlite.SQLiteCantOpenDatabaseException
import android.database.sqlite.SQLiteDatabaseCorruptException
import android.net.Uri
import android.util.Base64
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.paperchat.AppContainer
import com.paperchat.BuildConfig
import com.paperchat.data.ActiveProvider
import com.paperchat.data.AttachmentEntity
import com.paperchat.data.AttachmentKind
import com.paperchat.data.CitationKind
import com.paperchat.data.CitationEntity
import com.paperchat.data.ClarificationEntity
import com.paperchat.data.ContextCapsuleEntity
import com.paperchat.data.ConversationBundle
import com.paperchat.data.ConversationRepository
import com.paperchat.data.DraftDao
import com.paperchat.data.EnabledModel
import com.paperchat.data.toDraftAttachment
import com.paperchat.data.toEntity
import com.paperchat.data.ExpertDraft
import com.paperchat.data.ExpertEntity
import com.paperchat.data.ExpertRepository
import com.paperchat.data.ExpertResult
import com.paperchat.data.ExpertRule
import com.paperchat.data.ExcerptCreateResult
import com.paperchat.data.ExcerptRepository
import com.paperchat.data.MessageEntity
import com.paperchat.data.MessageRole
import com.paperchat.data.MessageStatus
import com.paperchat.data.ModelEntity
import com.paperchat.data.ProviderEntity
import com.paperchat.data.ProviderRepository
import com.paperchat.data.SearchCredentials
import com.paperchat.data.SearchMode
import com.paperchat.data.StorageManager
import com.paperchat.data.StorageUsage
import com.paperchat.data.attachments.AttachmentProcessor
import com.paperchat.data.attachments.DraftAttachment
import com.paperchat.data.attachments.ImportOutcome
import com.paperchat.data.clarify.ClarifyAnswer
import com.paperchat.data.clarify.ClarifyMode
import com.paperchat.data.clarify.ClarifyProtocol
import com.paperchat.data.clarify.ClarifyResult
import com.paperchat.data.clarify.ClarifyStatus
import com.paperchat.data.context.CAPSULE_SUMMARY_PREFIX
import com.paperchat.data.context.CONTINUATION_NUDGE
import com.paperchat.data.context.ContextComposer
import com.paperchat.data.context.ContextOverflow
import com.paperchat.data.context.ContextUsage
import com.paperchat.data.context.ContextUsageEstimator
import com.paperchat.data.history.HistoryCitationText
import com.paperchat.data.history.HistoryQueryResult
import com.paperchat.data.history.HistorySearch
import com.paperchat.data.history.HistorySourceContext
import com.paperchat.data.history.IndexedHistoryHit
import com.paperchat.data.noticeText
import com.paperchat.data.pdf.PdfDocumentSource
import com.paperchat.data.pdf.PdfPageAttachResult
import com.paperchat.data.pdf.PdfPageImageLimit
import com.paperchat.data.pdf.PdfReaderRules
import com.paperchat.data.pdf.PdfReaderSource
import com.paperchat.data.prompt.SystemPromptBuilder
import com.paperchat.data.reader.ReaderArticle
import com.paperchat.data.reader.ReaderArticleAttachResult
import com.paperchat.data.reader.ReaderArticleRules
import com.paperchat.data.settings.DarkMode
import com.paperchat.data.settings.FontScale
import com.paperchat.data.settings.GenerationOverrides
import com.paperchat.data.settings.GenerationParams
import com.paperchat.data.settings.MemoryText
import com.paperchat.data.settings.MotionScale
import com.paperchat.data.settings.PaperTone
import com.paperchat.data.settings.SettingsStore
import com.paperchat.data.settings.normalizeMinRounds
import com.paperchat.data.usage.ConversationUsage
import com.paperchat.data.usage.UsageKind
import com.paperchat.network.TokenUsage
import com.paperchat.data.usage.UsageRecorder
import com.paperchat.data.usage.UsageRepository
import com.paperchat.data.usage.UsageRequest
import com.paperchat.data.usage.UsageSession
import com.paperchat.data.usage.withCosts
import com.paperchat.network.ApiImage
import com.paperchat.network.ChatApiMessage
import com.paperchat.network.ChatStreamEvent
import com.paperchat.network.LlmClientFactory
import com.paperchat.network.NetworkSecurity
import com.paperchat.network.NetworkStatus
import com.paperchat.network.ProviderProtocol
import com.paperchat.network.ToolCall
import com.paperchat.network.map.AmapWebClient
import com.paperchat.network.map.MapOutcome
import com.paperchat.network.map.MapPlace
import com.paperchat.network.map.MapRouteMode
import com.paperchat.network.map.RouteSnapshot
import com.paperchat.network.map.TRANSIT_CITY_REQUIRED
import com.paperchat.network.map.mapZoomForSpan
import com.paperchat.network.search.SearchConfig
import com.paperchat.network.search.SearchContext
import com.paperchat.network.search.IndexedSource
import com.paperchat.network.search.GEOCODE_TOOL
import com.paperchat.network.search.HISTORY_SEARCH_NAME
import com.paperchat.network.search.HISTORY_SEARCH_TOOL
import com.paperchat.network.search.parseGeocodeRequest
import com.paperchat.network.search.parseHistorySearchRequest
import com.paperchat.network.search.MAP_SEARCH_TOOL
import com.paperchat.network.search.ROUTE_PLAN_TOOL
import com.paperchat.network.search.SourceItem
import com.paperchat.network.search.SearchKind
import com.paperchat.network.search.SearchOutcome
import com.paperchat.network.search.SearchProviderPolicy
import com.paperchat.network.search.SearchService
import com.paperchat.network.search.WEB_SEARCH_TOOL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.util.UUID

class ChatViewModel(
    private val repository: ConversationRepository,
    private val providerRepository: ProviderRepository,
    private val expertRepository: ExpertRepository,
    private val settingsStore: SettingsStore,
    private val clientFactory: LlmClientFactory,
    private val searchService: SearchService,
    private val amapWebClient: AmapWebClient,
    private val storageManager: StorageManager,
    private val attachmentProcessor: AttachmentProcessor,
    private val networkStatus: NetworkStatus,
    private val usageRecorder: UsageRecorder? = null,
    private val usageRepository: UsageRepository? = null,
    private val excerptRepository: ExcerptRepository? = null,
    private val draftDao: DraftDao? = null,
    private val libraryRepository: com.paperchat.data.library.LibraryRepository? = null,
    private val recoverLocalData: () -> Unit = {},
    private val onMapPrivacyChanged: (Boolean) -> Unit = {},
) : ViewModel() {

    private val _state = MutableStateFlow(ChatUiState())
    val state = _state.asStateFlow()
    val appearanceState = state
        .map { ChatAppearanceState(ready = it.ready, settings = it.settings) }
        .distinctUntilChanged()

    private var currentConversationId: String? = null
    private var currentExpertId: String? = null
    private var messagesJob: Job? = null
    private var messageLimit = INITIAL_MESSAGE_LIMIT
    private var citationsJob: Job? = null
    private var attachmentsJob: Job? = null
    private var streamJob: Job? = null
    private var conversationSearchJob: Job? = null
    private var capsulesJob: Job? = null
    private var usageJob: Job? = null
    private var contextUsageJob: Job? = null
    private var compactJob: Job? = null
    private var clarifyJob: Job? = null
    private var clarificationsJob: Job? = null
    private var analyzingSourceText: String? = null
    private var clearingConversations = false
    // R-12：换模型重答的连点保护。写库到 isStreaming=true 之间有一段窗口，这里同步占位。
    private var modelSwitchInFlight = false

    // R-04：草稿文本的防抖 / 串行写入器。会话尚未创建时 schedule/flush 直接跳过，
    // 由会话创建后的补写负责。
    private val draftSaver = DraftSaver(
        scope = viewModelScope,
        writer = { snapshot -> persistDraft(snapshot) },
    )
    private var draftRestoreJob: Job? = null
    private var draftNoticeJob: Job? = null
    // 切换会话中断生成后的瞬态提示：3 秒后自动清除，切走时立刻取消，避免残留到新会话。
    private var conversationNoticeJob: Job? = null

    // 草稿附件记录与文件的写入串行化：保证「先删记录再删文件」的顺序不被并发打乱。
    private val draftMutex = Mutex()

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    init {
        viewModelScope.launch {
            var initError: String? = null
            val boot = try {
                withContext(Dispatchers.IO) {
                    settingsStore.ensureBochaDebugKey(BuildConfig.BOCHA_API_KEY)
                    providerRepository.seedIfNeeded(
                        deepSeekKey = BuildConfig.DEEPSEEK_API_KEY,
                        siliconFlowKey = BuildConfig.SILICONFLOW_API_KEY,
                    )
                    expertRepository.seedBuiltIns()
                    repository.stopStaleStreams()
                    usageRecorder?.markInterrupted()
                    attachmentProcessor.cleanupOrphans(repository.allAttachmentPaths())
                    // R-06：资料目录单独清理，只删不在 library_documents 里的文件；
                    // 文件缺失的资料保留元数据（页面显示「文件丢失」），不自动删除。
                    libraryRepository?.cleanupOrphans()
                    val deepSeekKeyConfigured = providerRepository.deepSeekSearchCredentials()
                        .apiKey.isNotBlank()
                    BootState(
                        settings = readSettings(deepSeekKeyConfigured),
                        onboardingDone = settingsStore.onboardingDone,
                        storageUsage = StorageUsage(),
                        searchHistory = settingsStore.searchHistory,
                    )
                }
            } catch (error: Exception) {
                initError = error.message ?: "初始化失败"
                BootState(
                    settings = ChatSettings(),
                    onboardingDone = true,
                    storageUsage = StorageUsage(),
                    databaseRecoveryRequired = isDatabaseFailure(error),
                )
            }
            val active = runCatching {
                withContext(Dispatchers.IO) { providerRepository.defaultActive() }
            }.getOrNull()
            _state.update {
                it.copy(
                    settings = boot.settings,
                    activeProvider = active?.provider,
                    activeModel = active?.model,
                        activeServiceReady = isServiceReady(active),
                    isOnline = networkStatus.isOnline(),
                    showOnboarding = !boot.onboardingDone,
                    showMapPrivacyPrompt = boot.onboardingDone &&
                        MapCapability.isEnabled &&
                        !boot.settings.amapPrivacyDecided &&
                        !boot.databaseRecoveryRequired,
                    storageUsage = boot.storageUsage,
                    searchHistory = boot.searchHistory,
                    error = initError,
                    databaseRecoveryRequired = boot.databaseRecoveryRequired,
                    ready = true,
                )
            }
            if (!boot.databaseRecoveryRequired) {
                observeProviders()
                observeExperts()
                observeConversations()
                refreshStorageUsage()
            }
        }
    }

    private fun isDatabaseFailure(error: Throwable): Boolean =
        generateSequence(error) { it.cause }.any { cause ->
            // 只把真正无法打开的库视为损坏。SQLiteFullException / SQLiteDatabaseLockedException
            // 同样继承 SQLException，但它们是可恢复的存储状态，不能触发不可逆的清库。
            cause is SQLiteDatabaseCorruptException ||
                cause is SQLiteCantOpenDatabaseException ||
                cause.message?.contains("database disk image is malformed", ignoreCase = true) == true ||
                cause.message?.contains("file is not a database", ignoreCase = true) == true
        }

    private fun isServiceReady(active: ActiveProvider?): Boolean =
        active != null && (
            ProviderProtocol.fromId(active.provider.protocol) == ProviderProtocol.OPENAI ||
                active.apiKey.isNotBlank()
            )

    fun recoverAfterDatabaseFailure() {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { recoverLocalData() }
                _state.update { it.copy(databaseRecoveryComplete = true, error = null) }
            } catch (error: Exception) {
                _state.update { it.copy(error = error.message ?: "本地数据重置失败") }
            }
        }
    }

    fun refreshNetworkStatus() {
        val online = networkStatus.isOnline()
        _state.update { it.copy(isOnline = online) }
    }

    private fun readSettings(deepSeekProviderKeyConfigured: Boolean): ChatSettings = ChatSettings(
        bochaApiKey = settingsStore.bochaApiKey,
        deepSeekSearchKey = settingsStore.deepSeekSearchApiKey,
        deepSeekProviderKeyConfigured = deepSeekProviderKeyConfigured,
        deepSeekSearchBaseUrl = settingsStore.deepSeekSearchBaseUrl,
        bochaBaseUrl = settingsStore.bochaBaseUrl,
        searchProvider = settingsStore.searchProvider,
        deepSeekSearchEnabled = settingsStore.deepSeekSearchEnabled,
        bochaSearchEnabled = settingsStore.bochaSearchEnabled,
        searchCount = settingsStore.searchCount,
        fetchContent = settingsStore.searchFetch,
        searchTimeoutMs = settingsStore.searchTimeoutMs,
        bochaFreshness = settingsStore.bochaFreshness,
        defaultSearchMode = SearchMode.normalize(settingsStore.searchDefaultMode),
        paperTone = settingsStore.paperTone,
        darkMode = settingsStore.darkMode,
        fontScale = settingsStore.fontScale,
        chatButtonOpacity = settingsStore.chatButtonOpacity,
        chatBackgroundUri = settingsStore.chatBackgroundUri,
        chatBackgroundBlur = settingsStore.chatBackgroundBlur,
        motionScale = settingsStore.motionScale,
        pageTransitionStyle = settingsStore.pageTransitionStyle,
        contextBudgetEnabled = settingsStore.contextBudgetEnabled,
        autoTitleEnabled = settingsStore.autoTitleEnabled,
        keepKeyboardEnabled = settingsStore.keepKeyboardEnabled,
        roundRailEnabled = settingsStore.roundRailEnabled,
        roundRailMinRounds = settingsStore.roundRailMinRounds,
        streamingEnabled = settingsStore.streamingEnabled,
        generation = settingsStore.generationOverrides,
        autoCompactEnabled = settingsStore.autoCompactEnabled,
        compactRecentMessages = settingsStore.compactRecentMessages,
        compactPrompt = settingsStore.compactPrompt,
        compactProviderId = settingsStore.compactProviderId,
        compactModelId = settingsStore.compactModelId,
        clarifyMode = settingsStore.clarifyMode,
        clarifyMaxQuestions = settingsStore.clarifyMaxQuestions,
        clarifyProviderId = settingsStore.clarifyProviderId,
        clarifyModelId = settingsStore.clarifyModelId,
        clarifyPrompt = settingsStore.clarifyPrompt,
        defaultExpertId = settingsStore.expertDefaultId,
        mapCity = settingsStore.mapCity,
        mapLatitude = settingsStore.mapLatitude,
        mapLongitude = settingsStore.mapLongitude,
        amapPrivacyDecided = settingsStore.amapPrivacyDecided,
        amapPrivacyAgreed = settingsStore.amapPrivacyAgreed,
        memoryEnabled = settingsStore.memoryEnabled,
        memoryText = settingsStore.memoryText,
        historySearchEnabled = settingsStore.historySearchEnabled,
        historySearchAcknowledged = settingsStore.historySearchAcknowledged,
    )

    private data class BootState(
        val settings: ChatSettings,
        val onboardingDone: Boolean,
        val storageUsage: StorageUsage,
        val searchHistory: List<String> = emptyList(),
        val databaseRecoveryRequired: Boolean = false,
    )

    private fun observeProviders() {
        viewModelScope.launch {
            combine(
                providerRepository.observeProviders(),
                providerRepository.observeEnabledModels(),
            ) { providers, models -> providers to models }
                .collect { (providers, models) ->
                    val deepSeekKeyConfigured = withContext(Dispatchers.IO) {
                        providerRepository.deepSeekSearchCredentials().apiKey.isNotBlank()
                    }
                    _state.update {
                        it.copy(
                            providers = providers,
                            enabledModels = models,
                            // R-12：首帧到达后「正在加载模型…」才切换成真实的空 / 非空状态。
                            modelsLoaded = true,
                            settings = it.settings.copy(
                                deepSeekProviderKeyConfigured = deepSeekKeyConfigured,
                            ),
                        )
                    }
                    resolveActiveForCurrentConversation()
                }
        }
    }

    private fun observeExperts() {
        viewModelScope.launch {
            expertRepository.observeExperts().collect { experts ->
                _state.update { state ->
                    state.copy(
                        experts = experts,
                        activeExpert = experts.firstOrNull { it.id == currentExpertId },
                    )
                }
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
        _state.update {
            it.copy(
                activeProvider = active?.provider,
                activeModel = active?.model,
                activeServiceReady = isServiceReady(active),
            )
        }
        refreshContextUsage(0)
    }

    private fun refreshContextUsage(debounceMs: Long = CONTEXT_USAGE_DEBOUNCE_MS) {
        contextUsageJob?.cancel()
        val conversationId = currentConversationId ?: return
        contextUsageJob = viewModelScope.launch {
            if (debounceMs > 0) delay(debounceMs)
            val snapshot = _state.value
            val model = snapshot.activeModel ?: return@launch
            val estimate = withContext(Dispatchers.IO) {
                val history = repository.getMessages(conversationId)
                val capsules = repository.getContextCapsules(conversationId)
                val attachments = repository.getAttachments(conversationId)
                    .groupBy { it.messageId }
                val clarifications = clarificationBlocksFor(history)
                val searchActive = expertAllowsSearch(snapshot.activeExpert) &&
                    SearchMode.isOn(snapshot.searchMode) &&
                    model.supportsTools
                // R-09：记忆只随对话请求发送；这里是对话用量的预览，按同一套规则计入 systemTokens。
                val memory = MemoryText.active(
                    enabled = snapshot.settings.memoryEnabled,
                    text = snapshot.settings.memoryText,
                )
                val baseSystem = SystemPromptBuilder.build(
                    snapshot.activeExpert,
                    continuation = false,
                    searchActive = searchActive,
                    historyActive = snapshot.settings.historySearchEnabled && model.supportsTools,
                    memory = memory,
                )
                val system = if (clarifications.isNotEmpty()) {
                    "$baseSystem\n\n${ClarifyProtocol.ECHO_RULE}"
                } else {
                    baseSystem
                }
                ContextUsageEstimator.estimate(
                    history = history,
                    capsules = capsules,
                    attachments = attachments,
                    clarificationBlocks = clarifications,
                    systemPrompt = system,
                    contextWindow = model.contextWindow,
                    maxOutputTokens = model.maxOutputTokens,
                    budgetEnabled = snapshot.settings.contextBudgetEnabled,
                    searchActive = searchActive,
                    minKeep = MIN_KEEP_MESSAGES,
                    recentToKeep = snapshot.settings.compactRecentMessages,
                    memoryEnabled = snapshot.settings.memoryEnabled,
                    memoryText = snapshot.settings.memoryText,
                ).usage
            }
            if (currentConversationId != conversationId) return@launch
            _state.update { it.copy(contextUsage = estimate) }
        }
    }

    private fun observeConversations() {
        viewModelScope.launch {
            repository.observeArchivedConversations().collect { conversations ->
                _state.update { it.copy(archivedConversations = conversations) }
                if (clearingConversations) return@collect
                val current = currentConversationId ?: return@collect
                val inMain = _state.value.conversations.any { it.id == current }
                val inArchived = conversations.any { it.id == current }
                if (inMain || inArchived) return@collect
                val stillExists = withContext(Dispatchers.IO) {
                    repository.getConversation(current) != null
                }
                if (stillExists) return@collect
                _state.value.conversations.firstOrNull()?.let { target ->
                    selectConversation(target.id)
                }
            }
        }
        viewModelScope.launch {
            var activeSelection: Pair<String?, String?>? = null
            repository.observeConversations().collect { conversations ->
                _state.update { it.copy(conversations = conversations) }
                if (clearingConversations) return@collect

                val current = currentConversationId
                val conversation = conversations.firstOrNull { it.id == current }
                if (conversation == null) {
                    val stillExists = current != null && withContext(Dispatchers.IO) {
                        repository.getConversation(current) != null
                    }
                    if (stillExists) return@collect
                    val state = _state.value
                    val defaultActive = withContext(Dispatchers.IO) {
                        providerRepository.defaultActive()
                    }
                    val target = conversations.firstOrNull()
                        ?: repository.createConversation(
                            searchMode = state.settings.defaultSearchMode,
                            providerId = defaultActive?.provider?.id,
                            modelId = defaultActive?.model?.id,
                            expertId = withContext(Dispatchers.IO) {
                                defaultExpertIdForNewConversation()
                            },
                        )
                    selectConversation(target.id)
                } else {
                    val generationOverrides = decodeGenerationOverrides(conversation.generationOverridesJson)
                    currentExpertId = conversation.expertId
                    _state.update {
                        it.copy(
                            title = conversation.title,
                            searchMode = conversation.searchMode,
                            generationOverrides = generationOverrides,
                            activeExpert = it.experts.firstOrNull { expert ->
                                expert.id == conversation.expertId
                            },
                        )
                    }
                    val selection = conversation.providerId to conversation.modelId
                    if (selection != activeSelection) {
                        activeSelection = selection
                        resolveActiveForCurrentConversation()
                    }
                }
            }
        }
    }

    private fun decodeGenerationOverrides(raw: String?): GenerationOverrides? = raw?.let {
        runCatching { json.decodeFromString<GenerationOverrides>(it) }
            .getOrNull()
            ?.sanitized()
    }

    private suspend fun defaultExpertIdForNewConversation(): String? {
        val id = settingsStore.expertDefaultId
        if (id.isBlank()) return null
        return id.takeIf { expertRepository.getExpert(it) != null }
    }

    private fun expertAllowsSearch(expert: ExpertEntity?): Boolean =
        expert == null || ExpertRule.isEnabled(expert.rules, ExpertRule.SEARCH)

    private fun expertAllowsMap(expert: ExpertEntity?): Boolean =
        expert == null || ExpertRule.isEnabled(expert.rules, ExpertRule.MAP)

    fun selectConversation(
        conversationId: String,
        branchMessageId: String? = null,
        /**
         * R-14：跳转历史来源时至少要加载到这条消息所在的深度。
         *
         * 消息窗口默认只有 [INITIAL_MESSAGE_LIMIT] 条，命中两周前的消息时目标几乎必然在窗口外；
         * 按分支深度扩窗后再滚动，才不会被误判成「消息已不在当前分支」。
         */
        minVisibleMessageCount: Int? = null,
    ) {
        if (_state.value.clarifyPhase != ClarifyPhase.IDLE) return
        if (branchMessageId != null) {
            viewModelScope.launch {
                val activated = repository.activateBranch(conversationId, branchMessageId)
                val depth = if (activated) {
                    repository.getActiveMessageDepth(conversationId, branchMessageId)
                } else {
                    null
                }
                val minVisible = depth?.let { it + 1 }
                if (currentConversationId == conversationId) {
                    // 同会话跳转：分支已激活，只需把窗口扩到目标消息所在深度。
                    if (minVisible != null) ensureMessageWindow(conversationId, minVisible)
                } else {
                    selectConversation(
                        conversationId = conversationId,
                        minVisibleMessageCount = minVisible,
                    )
                }
            }
            return
        }
        if (currentConversationId == conversationId) return
        // 切换会话即停止生成（语义不变），但被停下的回答要明确告知用户，否则看起来像只是翻页。
        // 取消是异步的：必须在 cancel 之前判断是否有活跃任务，cancel 之后 isActive 立刻为 false。
        val stoppedNotice = stoppedWorkNotice()
        streamJob?.cancel()
        compactJob?.cancel()
        clarifyJob?.cancel()
        conversationNoticeJob?.cancel()
        // R-04：先把当前会话草稿落库（文件与记录都保留），再切走并清空内存草稿；
        // 目标会话的草稿在下面异步读取，加载期间用户输入优先。
        saveCurrentDraftNow()
        draftRestoreJob?.cancel()
        draftSaver.cancel()
        currentConversationId = conversationId
        messageLimit = maxOf(INITIAL_MESSAGE_LIMIT, minVisibleMessageCount ?: 0)

        messagesJob?.cancel()
        citationsJob?.cancel()
        attachmentsJob?.cancel()
        capsulesJob?.cancel()
        clarificationsJob?.cancel()
        usageJob?.cancel()
        contextUsageJob?.cancel()

        val conversation = _state.value.conversations.firstOrNull { it.id == conversationId }
            ?: _state.value.archivedConversations.firstOrNull { it.id == conversationId }
        if (conversation == null) {
            viewModelScope.launch {
                val loaded = withContext(Dispatchers.IO) { repository.getConversation(conversationId) }
                    ?: return@launch
                if (currentConversationId != conversationId) return@launch
                currentExpertId = loaded.expertId
                _state.update {
                    it.copy(
                        title = loaded.title,
                        searchMode = loaded.searchMode,
                        generationOverrides = decodeGenerationOverrides(loaded.generationOverridesJson),
                        activeExpert = it.experts.firstOrNull { expert ->
                            expert.id == loaded.expertId
                        },
                    )
                }
            }
        }
        val generationOverrides = decodeGenerationOverrides(conversation?.generationOverridesJson)
        currentExpertId = conversation?.expertId
        _state.update {
            it.copy(
                conversationId = conversationId,
                title = conversation?.title ?: "新纸",
                searchMode = conversation?.searchMode ?: SearchMode.AUTO,
                activeExpert = it.experts.firstOrNull { expert ->
                    expert.id == conversation?.expertId
                },
                input = "",
                draftAttachments = emptyList(),
                attachmentNotice = null,
                messages = emptyList(),
                generationOverrides = generationOverrides,
                contextCapsules = emptyList(),
                branchInfos = emptyMap(),
                attachments = emptyMap(),
                citations = emptyMap(),
                error = null,
                searchNotice = null,
                settingsNotice = null,
                editingMessageId = null,
                omittedMessages = 0,
                historyOmittedMessages = 0,
                compactedMessages = 0,
                isCompacting = false,
                compactNotice = null,
                contextUsage = ContextUsage(),
                conversationUsage = ConversationUsage(),
                messageUsage = emptyMap(),
                isStreaming = false,
                isSearching = false,
                streamingMessageId = null,
                streamingContent = "",
                streamingReasoning = "",
                clarifyPhase = ClarifyPhase.IDLE,
                pendingClarification = null,
                clarifyAnswers = emptyMap(),
                clarifyNotice = null,
                clarifyIndex = 0,
                clarificationRecords = emptyMap(),
                // R-12：换模型对话框只属于当前会话，切走即关闭。
                modelSwitchFor = null,
                modelSwitchError = null,
                // 与切换同一个状态：要么换成新提示，要么清掉上一个会话残留的提示。
                conversationNotice = stoppedNotice,
            )
        }
        // 提示是瞬态的：约 3 秒后自动消失，不写库、不参与错误流。
        stoppedNotice?.let { scheduleConversationNoticeClear(it) }

        observeMessagesWindow(conversationId)

        clarificationsJob = viewModelScope.launch {
            repository.observeClarifications(conversationId).collect { records ->
                _state.update {
                    it.copy(
                        clarificationRecords = records
                            .filter { record -> record.messageId != null }
                            .groupBy { record -> record.messageId.orEmpty() },
                    )
                }
            }
        }

        capsulesJob = viewModelScope.launch {
            repository.observeContextCapsules(conversationId).collect { capsules ->
                _state.update { it.copy(contextCapsules = capsules) }
                refreshContextUsage()
            }
        }

        citationsJob = viewModelScope.launch {
            repository.observeCitations(conversationId).collect { citations ->
                _state.update { it.copy(citations = citations.groupBy { citation -> citation.messageId }) }
            }
        }

        attachmentsJob = viewModelScope.launch {
            repository.observeAttachments(conversationId).collect { attachments ->
                _state.update {
                    it.copy(attachments = attachments.groupBy { attachment -> attachment.messageId })
                }
            }
        }

        usageJob = viewModelScope.launch {
            // R-08：单价变化时重算本会话成本与每条回答的成本，不触发网络请求。
            usageRepository?.observeConversationUsage(conversationId)
                ?.combine(settingsStore.modelPricesFlow) { snapshot, prices ->
                    snapshot.withCosts(prices)
                }?.collect { snapshot ->
                if (currentConversationId != conversationId) return@collect
                _state.update {
                    it.copy(
                        messageUsage = snapshot.messages,
                        conversationUsage = snapshot.usage,
                    )
                }
            }
        }

        viewModelScope.launch { resolveActiveForCurrentConversation() }
        viewModelScope.launch { restorePendingClarification(conversationId) }
        // R-04：冷启动进入初始会话与普通切换都走这里恢复草稿。
        restoreDraftFor(conversationId)
    }

    /**
     * 切换会话会取消 [streamJob] / [compactJob] / [clarifyJob]；按被中断的任务给出提示文案。
     *
     * 必须在取消之前调用：[Job.cancel] 之后 [Job.isActive] 立刻变为 false，事后判断不到。
     * 没有进行中的任务时返回 null，切换会话不会凭空冒出提示。
     */
    private fun stoppedWorkNotice(): String? = when {
        streamJob?.isActive == true -> CONVERSATION_STOPPED_NOTICE
        compactJob?.isActive == true -> CONVERSATION_COMPACT_STOPPED_NOTICE
        clarifyJob?.isActive == true -> CONVERSATION_CLARIFY_STOPPED_NOTICE
        else -> null
    }

    /** 会话切换提示约 3 秒后自动消失；只清除仍是这条文案的值，不会抹掉后来的新提示。 */
    private fun scheduleConversationNoticeClear(message: String) {
        conversationNoticeJob?.cancel()
        conversationNoticeJob = viewModelScope.launch {
            delay(CONVERSATION_NOTICE_DURATION_MS)
            if (_state.value.conversationNotice == message) {
                _state.update { it.copy(conversationNotice = null) }
            }
        }
    }

    private suspend fun restorePendingClarification(conversationId: String) {
        val record = try {
            repository.getPendingClarification(conversationId)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            null
        } ?: return
        if (currentConversationId != conversationId) return
        if (_state.value.clarifyPhase != ClarifyPhase.IDLE) return

        val questions = ClarifyProtocol.decodeQuestions(record.questionsJson)
        try {
            repository.dismissOtherPendingClarifications(conversationId, record.id)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            // The card can still be restored even if stale rows cannot be cleaned up.
        }
        if (questions.isEmpty()) {
            try {
                repository.updateClarificationAnswers(
                    record.id,
                    null,
                    null,
                    ClarifyStatus.DISMISSED,
                )
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                // Nothing to restore; the record can be cleaned up next time.
            }
            return
        }
        if (currentConversationId != conversationId) return
        if (_state.value.clarifyPhase != ClarifyPhase.IDLE) return

        _state.update {
            it.copy(
                clarifyPhase = ClarifyPhase.AWAITING,
                pendingClarification = PendingClarification(
                    id = record.id,
                    sourceText = record.sourceText,
                    reason = record.reason.orEmpty(),
                    questions = questions,
                    providerId = record.providerId,
                    modelId = record.modelId,
                ),
                clarifyAnswers = ClarifyProtocol.normalizeAnswers(
                    questions,
                    ClarifyProtocol.decodeAnswers(record.answersJson),
                ),
                clarifyIndex = 0,
                clarifyNotice = null,
            )
        }
    }

    private fun observeMessagesWindow(conversationId: String) {
        messagesJob?.cancel()
        messagesJob = viewModelScope.launch {
            var branchStructure: List<Pair<String, String?>>? = null
            combine(
                repository.observeMessages(conversationId, messageLimit),
                repository.observeMessageCount(conversationId),
            ) { messages, total -> messages to total }.collect { (messages, total) ->
                val structure = messages.map { it.id to it.parentId }
                val branchInfos = if (structure == branchStructure) {
                    _state.value.branchInfos
                } else {
                    withContext(Dispatchers.IO) {
                        repository.getBranchInfos(conversationId, messages)
                    }
                }
                branchStructure = structure
                _state.update {
                    it.copy(
                        messages = messages,
                        branchInfos = branchInfos,
                        historyOmittedMessages = (total - messages.size).coerceAtLeast(0),
                    )
                }
                // 流式回答每 5 秒落库一次，会让这个 Flow 重发；此处不必每次重读全量历史
                // 估算 Token，等回答结束由 finally 统一刷新。
                if (!_state.value.isStreaming) refreshContextUsage()
            }
        }
    }

    fun loadEarlierMessages() {
        if (_state.value.historyOmittedMessages <= 0) return
        val conversationId = currentConversationId ?: return
        messageLimit += MESSAGE_PAGE_SIZE
        observeMessagesWindow(conversationId)
    }

    /**
     * R-14：把消息窗口扩到至少 [minVisible] 条，用于跳转到不在默认窗口内的旧消息。
     *
     * 只在确实需要扩窗时重建消息流；已经在窗口内或不是当前会话时什么都不做。
     */
    private fun ensureMessageWindow(conversationId: String, minVisible: Int) {
        if (currentConversationId != conversationId) return
        if (minVisible <= messageLimit) return
        messageLimit = minVisible
        observeMessagesWindow(conversationId)
    }

    fun newConversation() {
        if (_state.value.clarifyPhase != ClarifyPhase.IDLE) return
        // 旧提示属于上一个会话，新建会话先收起，避免残留到新会话。
        // 有消息时走下面的 selectConversation，中断生成的提示由它统一给出，这里不重复提示。
        conversationNoticeJob?.cancel()
        _state.update { it.copy(conversationNotice = null) }
        // R-04：当前会话没有消息时复用空会话并清空草稿；有消息时先落库再新建会话。
        draftRestoreJob?.cancel()
        if (_state.value.messages.isEmpty()) {
            // 当前会话没有消息：复用空会话，清空当前草稿（记录与文件一起删）。
            val reuseConversationId = currentConversationId
            val discarded = _state.value.draftAttachments
            draftSaver.cancel()
            _state.update {
                it.copy(
                    input = "",
                    draftAttachments = emptyList(),
                    attachmentNotice = null,
                    error = null,
                    searchNotice = null,
                    editingMessageId = null,
                )
            }
            if (reuseConversationId != null) {
                viewModelScope.launch { deleteDraftWithFiles(reuseConversationId, discarded) }
            }
            return
        }
        saveCurrentDraftNow()
        viewModelScope.launch {
            val state = _state.value
            val defaultActive = withContext(Dispatchers.IO) { providerRepository.defaultActive() }
            val conversation = repository.createConversation(
                searchMode = state.settings.defaultSearchMode,
                providerId = defaultActive?.provider?.id,
                modelId = defaultActive?.model?.id,
                expertId = defaultExpertIdForNewConversation(),
            )
            selectConversation(conversation.id)
            _state.update {
                it.copy(
                    input = "",
                    draftAttachments = emptyList(),
                    attachmentNotice = null,
                    error = null,
                    searchNotice = null,
                    editingMessageId = null,
                )
            }
        }
    }

    fun setConversationQuery(query: String) {
        _state.update { it.copy(conversationQuery = query) }
        conversationSearchJob?.cancel()
        if (query.isBlank()) {
            _state.update {
                it.copy(
                    conversationSearchResults = emptyList(),
                    conversationSearchSnippets = emptyMap(),
                    conversationSearchTargets = emptyMap(),
                )
            }
            return
        }
        conversationSearchJob = viewModelScope.launch {
            delay(CONVERSATION_SEARCH_DEBOUNCE_MS)
            val term = query.trim()
            if (term.isBlank()) return@launch
            // 分支目标只跟查询词有关；放到 collect 外，避免流式回答每 5 秒落库时
            // 反复跑一次跨全库 LIKE。
            val targets = withContext(Dispatchers.IO) {
                repository.getBranchTargets(term)
            }
            repository.observeSearchConversations(term).collect { hits ->
                val history = if (hits.isNotEmpty()) {
                    withContext(Dispatchers.IO) { settingsStore.recordSearch(term) }
                } else {
                    null
                }
                _state.update {
                    it.copy(
                        conversationSearchResults = hits.map { hit -> hit.conversation },
                        conversationSearchSnippets = hits.mapNotNull { hit ->
                            hit.snippet?.let { snippet ->
                                hit.conversation.id to cleanSearchSnippet(snippet)
                            }
                        }.toMap(),
                        conversationSearchTargets = targets,
                        searchHistory = history ?: it.searchHistory,
                    )
                }
            }
        }
    }

    fun clearSearchHistory() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { settingsStore.clearSearchHistory() }
            _state.update { it.copy(searchHistory = emptyList()) }
        }
    }

    private fun cleanSearchSnippet(snippet: String): String = snippet
        .replace("**", "")
        .replace("__", "")
        .replace("~~", "")
        .replace("`", "")

    fun renameConversation(conversationId: String, title: String) {
        viewModelScope.launch {
            repository.renameConversation(conversationId, title)
        }
    }

    fun setConversationPinned(conversationId: String, pinned: Boolean) {
        viewModelScope.launch {
            repository.setPinned(conversationId, pinned)
        }
    }

    fun setConversationArchived(conversationId: String, archived: Boolean) {
        viewModelScope.launch {
            repository.setArchived(conversationId, archived)
        }
    }

    fun clearAllConversations() {
        if (_state.value.clarifyPhase != ClarifyPhase.IDLE) return
        // R-04：清空全部会删掉所有会话与附件目录，草稿记录随之级联清除；
        // 先停掉待写入任务，避免清空后又写回一条悬空草稿。
        draftSaver.cancel()
        draftRestoreJob?.cancel()
        _state.update { it.copy(input = "", draftAttachments = emptyList(), attachmentNotice = null) }
        clearingConversations = true
        viewModelScope.launch {
            try {
                streamJob?.cancelAndJoin()
                compactJob?.cancel()
                messagesJob?.cancel()
                citationsJob?.cancel()
                attachmentsJob?.cancel()
                capsulesJob?.cancel()
                clarificationsJob?.cancel()
                usageJob?.cancel()
                contextUsageJob?.cancel()
                conversationSearchJob?.cancel()
                clarifyJob?.cancel()
                currentConversationId = null
                repository.clearAllConversations()

                val defaultActive = withContext(Dispatchers.IO) {
                    providerRepository.defaultActive()
                }
                val conversation = repository.createConversation(
                    searchMode = _state.value.settings.defaultSearchMode,
                    providerId = defaultActive?.provider?.id,
                    modelId = defaultActive?.model?.id,
                    expertId = defaultExpertIdForNewConversation(),
                )
                val usage = withContext(Dispatchers.IO) { storageManager.usage() }
                clearingConversations = false
                selectConversation(conversation.id)
                _state.update {
                    it.copy(
                        conversationQuery = "",
                        conversationSearchResults = emptyList(),
                        conversationSearchSnippets = emptyMap(),
                        conversationSearchTargets = emptyMap(),
                        isStreaming = false,
                        isSearching = false,
                        streamingMessageId = null,
                        streamingContent = "",
                        streamingReasoning = "",
                        omittedMessages = 0,
                        contextUsage = ContextUsage(),
                        conversationUsage = ConversationUsage(),
                        messageUsage = emptyMap(),
                        error = null,
                        searchNotice = null,
                        editingMessageId = null,
                        storageUsage = usage,
                        clarifyPhase = ClarifyPhase.IDLE,
                        pendingClarification = null,
                        clarifyAnswers = emptyMap(),
                        clarifyNotice = null,
                        clarifyIndex = 0,
                        clarificationRecords = emptyMap(),
                    )
                }
            } catch (error: Exception) {
                clearingConversations = false
                _state.update {
                    it.copy(
                        isStreaming = false,
                        isSearching = false,
                        error = error.message ?: "清空会话失败",
                    )
                }
            }
        }
    }

    fun prepareExport(conversationId: String, onReady: (String, String) -> Unit) {
        viewModelScope.launch {
            val payload = withContext(Dispatchers.IO) {
                repository.buildConversationMarkdown(conversationId)
            } ?: return@launch
            onReady(payload.fileName, payload.markdown)
        }
    }

    fun prepareBundleExport(conversationId: String, onReady: (ConversationBundle) -> Unit) {
        viewModelScope.launch {
            val bundle = withContext(Dispatchers.IO) {
                repository.buildConversationBundle(conversationId)
            } ?: return@launch
            onReady(bundle)
        }
    }

    fun deleteConversation(conversationId: String, nextConversationId: String? = null) {
        if (
            currentConversationId == conversationId &&
            _state.value.clarifyPhase != ClarifyPhase.IDLE
        ) {
            return
        }
        if (currentConversationId == conversationId) {
            // R-04：删除当前会话进入新的空会话，草稿记录随会话级联删除、文件随目录删除，
            // 不恢复旧草稿。
            draftSaver.cancel()
            draftRestoreJob?.cancel()
            _state.update { it.copy(input = "", draftAttachments = emptyList(), attachmentNotice = null) }
        }
        viewModelScope.launch {
            if (currentConversationId == conversationId) {
                streamJob?.cancelAndJoin()
                messagesJob?.cancel()
                citationsJob?.cancel()
                attachmentsJob?.cancel()
                clarificationsJob?.cancel()
                clarifyJob?.cancel()
                currentConversationId = null
                _state.update {
                    it.copy(
                        conversationId = null,
                        messages = emptyList(),
                        attachments = emptyMap(),
                        citations = emptyMap(),
                        title = "新纸",
                        isStreaming = false,
                        isSearching = false,
                        streamingMessageId = null,
                        streamingContent = "",
                        streamingReasoning = "",
                        omittedMessages = 0,
                        clarifyPhase = ClarifyPhase.IDLE,
                        pendingClarification = null,
                        clarifyAnswers = emptyMap(),
                        clarifyNotice = null,
                        clarifyIndex = 0,
                        clarificationRecords = emptyMap(),
                    )
                }
            }
            repository.deleteConversation(conversationId)
            // R-11：宽屏左栏删除当前会话后接着选中左侧列表的下一个会话；
            // 先删再选，避免切换时把已删除会话的草稿又写回库里。
            if (
                nextConversationId != null &&
                nextConversationId != conversationId &&
                _state.value.conversationId != nextConversationId
            ) {
                selectConversation(nextConversationId)
            }
        }
    }

    fun updateInput(value: String) {
        val previous = _state.value.input
        _state.update {
            it.copy(
                input = value,
                error = null,
                // 超长只在跨过上限的那一刻提示一次，之后不再每敲一个字都弹。
                attachmentNotice = if (
                    !DraftRules.isOversize(previous) &&
                    DraftRules.isOversize(value) &&
                    it.attachmentNotice != DraftRules.OVERSIZE_NOTICE
                ) {
                    DraftRules.OVERSIZE_NOTICE
                } else {
                    it.attachmentNotice
                },
            )
        }
        scheduleDraftSave()
    }

    /** R-04：应用进入后台（ON_STOP）或离开对话页时立即落库，不等 500ms 防抖。 */
    fun flushDraft() {
        saveCurrentDraftNow()
    }

    // ---- R-04 草稿持久化 ----------------------------------------------------

    /**
     * 输入防抖保存。编辑历史消息时编辑文本只存在内存，不写草稿；会话尚未创建
     * （`currentConversationId == null`）时跳过，由创建后的补写负责。
     */
    private fun scheduleDraftSave() {
        if (_state.value.editingMessageId != null) return
        val conversationId = currentConversationId ?: return
        val state = _state.value
        draftSaver.schedule(conversationId, state.input, state.draftAttachments.size)
    }

    /** 立即保存当前会话的普通草稿（切换 / 新建会话、发送、ON_STOP、离开页面）。 */
    private fun saveCurrentDraftNow() {
        if (_state.value.editingMessageId != null) return
        val conversationId = currentConversationId ?: return
        val state = _state.value
        draftSaver.flush(conversationId, state.input, state.draftAttachments.size)
    }

    /**
     * 把一份草稿快照写进 `drafts`。
     *
     * 文本与附件都空时删除 `drafts` 行，避免留空记录；写入失败只记录错误，不改内存，
     * 下一次防抖或关键时刻的立即保存会重试。日志不记录正文。
     */
    private suspend fun persistDraft(snapshot: DraftSaver.DraftSnapshot) {
        val dao = draftDao ?: return
        try {
            withContext(Dispatchers.IO) {
                if (DraftRules.isEmptyDraft(snapshot.text, snapshot.attachmentCount)) {
                    dao.deleteDraftText(snapshot.conversationId)
                } else {
                    dao.upsertText(
                        conversationId = snapshot.conversationId,
                        text = DraftRules.persistedText(snapshot.text),
                        updatedAt = snapshot.updatedAt,
                    )
                }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            logDraftError("save", snapshot.conversationId, error)
        }
    }

    private fun logDraftError(action: String, conversationId: String?, error: Throwable) {
        // 只记录会话 ID 与错误类型，不记录草稿正文。
        android.util.Log.w(
            "PaperChatDraft",
            "draft $action failed conversation=$conversationId type=${error.javaClass.simpleName}",
        )
    }

    private fun showDraftNotice(message: String) {
        _state.update { it.copy(attachmentNotice = message) }
        draftNoticeJob?.cancel()
        draftNoticeJob = viewModelScope.launch {
            delay(DraftRules.NOTICE_DURATION_MS)
            if (_state.value.attachmentNotice == message) {
                _state.update { it.copy(attachmentNotice = null) }
            }
        }
    }

    private data class RestoredDraft(
        val text: String,
        val attachments: List<DraftAttachment>,
        val notice: String? = null,
    )

    /**
     * 读取目标会话的草稿；逐条校验附件 `localPath` 可读，缺失的记录直接删除并汇总提示。
     * 不重新提取附件文本，沿用库里的 `extractedText`。
     */
    private suspend fun loadDraft(conversationId: String): RestoredDraft? {
        val dao = draftDao ?: return null
        return try {
            withContext(Dispatchers.IO) {
                val draft = dao.getDraft(conversationId)
                val rows = dao.getAttachments(conversationId)
                val available = mutableListOf<DraftAttachment>()
                var missing = 0
                rows.forEach { row ->
                    val file = File(row.localPath)
                    if (row.localPath.isNotBlank() && file.isFile && file.canRead()) {
                        available += row.toDraftAttachment()
                    } else {
                        dao.deleteAttachment(row.id)
                        missing++
                    }
                }
                val text = draft?.text.orEmpty()
                if (text.isEmpty() && available.isEmpty()) {
                    null
                } else {
                    RestoredDraft(
                        text = text,
                        attachments = available.mapIndexed { index, draftAttachment ->
                            draftAttachment.copy(sortOrder = index)
                        },
                        notice = DraftRules.missingAttachmentNotice(missing),
                    )
                }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            logDraftError("restore", conversationId, error)
            null
        }
    }

    /**
     * 异步恢复目标会话草稿。
     *
     * 只在仍然停留在目标会话、且用户还没有输入 / 添加附件时写 UI：加载期间用户开始
     * 输入时保留用户输入，旧草稿仍留在库里，下次进入再恢复。
     */
    private fun restoreDraftFor(conversationId: String) {
        draftRestoreJob?.cancel()
        if (draftDao == null) return
        draftRestoreJob = viewModelScope.launch {
            val restored = loadDraft(conversationId) ?: return@launch
            val state = _state.value
            if (
                !DraftRules.shouldApplyRestoredDraft(
                    currentConversationId = currentConversationId,
                    targetConversationId = conversationId,
                    currentInput = state.input,
                    currentAttachmentCount = state.draftAttachments.size,
                )
            ) {
                return@launch
            }
            if (state.editingMessageId != null) return@launch
            _state.update {
                it.copy(
                    input = restored.text,
                    draftAttachments = restored.attachments,
                    attachmentNotice = restored.notice ?: it.attachmentNotice,
                )
            }
            if (restored.notice != null) showDraftNotice(restored.notice)
        }
    }

    /** 附件记录整体重写：既保持 `sortOrder`，也顺带清掉已删除的记录。 */
    private suspend fun writeDraftAttachments(
        conversationId: String,
        attachments: List<DraftAttachment>,
    ): Boolean {
        val dao = draftDao ?: return true
        return try {
            draftMutex.withLock {
                withContext(Dispatchers.IO) {
                    val now = System.currentTimeMillis()
                    dao.replaceAttachments(
                        conversationId,
                        attachments.mapIndexed { index, draft ->
                            draft.copy(sortOrder = index).toEntity(conversationId, now)
                        },
                    )
                }
            }
            true
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            logDraftError("attachments", conversationId, error)
            false
        }
    }

    /** 发送成功：删记录，**不删文件**（消息附件已接管同一路径）。 */
    private suspend fun clearDraftRecords(conversationId: String) {
        draftSaver.cancel()
        val dao = draftDao ?: return
        try {
            draftMutex.withLock {
                withContext(Dispatchers.IO) { dao.deleteDraft(conversationId) }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            logDraftError("clear", conversationId, error)
        }
    }

    /** 删除草稿记录与文件（新建复用空会话、删除会话、清空全部、手动清空时使用）。 */
    private suspend fun deleteDraftWithFiles(conversationId: String, attachments: List<DraftAttachment>) {
        val dao = draftDao
        try {
            draftMutex.withLock {
                withContext(Dispatchers.IO) {
                    dao?.deleteDraft(conversationId)
                    attachments.forEach { attachmentProcessor.deleteDraft(it) }
                }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            logDraftError("delete", conversationId, error)
        }
    }

    /** 文本与附件都空时删掉 `drafts` 行，避免留下空记录（手动清空输入 / 清空附件）。 */
    private suspend fun pruneEmptyDraftText(conversationId: String) {
        val dao = draftDao ?: return
        if (_state.value.input.isNotBlank()) return
        if (_state.value.draftAttachments.isNotEmpty()) return
        try {
            withContext(Dispatchers.IO) { dao.deleteDraftText(conversationId) }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            logDraftError("prune", conversationId, error)
        }
    }

    /** 发送失败时草稿记录可能已被清理，按当前内存状态重写一次。 */
    private fun rewriteDraftAfterFailedSend(conversationId: String?, text: String, drafts: List<DraftAttachment>) {
        if (conversationId == null) return
        if (_state.value.editingMessageId != null) return
        val dao = draftDao ?: return
        draftSaver.cancel()
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                try {
                    dao.upsertText(
                        conversationId = conversationId,
                        text = DraftRules.persistedText(text),
                        updatedAt = System.currentTimeMillis(),
                    )
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    logDraftError("rewrite-text", conversationId, error)
                }
            }
            writeDraftAttachments(conversationId, drafts)
        }
    }

    fun attachImages(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val snapshot = _state.value
        val conversationId = snapshot.conversationId ?: return
        if (snapshot.editingMessageId != null) {
            _state.update { it.copy(error = "编辑消息时不能添加附件") }
            return
        }
        if (!snapshot.allowsAttachments) {
            _state.update { it.copy(error = "当前专家未启用附件") }
            return
        }
        if (snapshot.attachmentsBusy) return
        if (snapshot.activeModel?.supportsVision != true) {
            _state.update { it.copy(error = "当前模型不支持图片输入，请切换视觉模型") }
            return
        }

        val existingImages = snapshot.draftAttachments.count {
            AttachmentKind.isImage(it.kind)
        }
        val remaining = (AttachmentProcessor.MAX_IMAGES - existingImages).coerceAtLeast(0)
        if (remaining == 0) {
            _state.update { it.copy(error = "单条消息最多 4 张图片") }
            return
        }

        val accepted = uris.take(remaining)
        _state.update {
            it.copy(
                attachmentsBusy = true,
                error = null,
                attachmentNotice = if (accepted.size < uris.size) {
                    "单条消息最多 4 张图片"
                } else {
                    null
                },
            )
        }

        viewModelScope.launch {
            val outcome = runImport {
                attachmentProcessor.importImages(conversationId, accepted)
            } ?: return@launch
            if (currentConversationId != conversationId) {
                deleteDrafts(outcome.drafts)
                _state.update { it.copy(attachmentsBusy = false) }
                return@launch
            }
            applyImported(outcome)
        }
    }

    fun attachDocuments(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val snapshot = _state.value
        val conversationId = snapshot.conversationId ?: return
        if (snapshot.editingMessageId != null) {
            _state.update { it.copy(error = "编辑消息时不能添加附件") }
            return
        }
        if (!snapshot.allowsAttachments) {
            _state.update { it.copy(error = "当前专家未启用附件") }
            return
        }
        if (snapshot.attachmentsBusy) return

        _state.update { it.copy(attachmentsBusy = true, error = null, attachmentNotice = null) }

        viewModelScope.launch {
            val remainingImages = (
                AttachmentProcessor.MAX_TOTAL_IMAGES -
                    snapshot.draftAttachments.count { AttachmentKind.isImage(it.kind) }
                ).coerceAtLeast(0)
            val outcome = runImport {
                attachmentProcessor.importDocuments(
                    conversationId = conversationId,
                    uris = uris,
                    supportsVision = snapshot.activeModel?.supportsVision == true,
                    maxImages = remainingImages,
                )
            } ?: return@launch
            if (currentConversationId != conversationId) {
                deleteDrafts(outcome.drafts)
                _state.update { it.copy(attachmentsBusy = false) }
                return@launch
            }
            applyImported(outcome, enforceImageLimit = true)
        }
    }

    /**
     * R-06：把资料架里的一份资料挂载到当前会话。
     *
     * 复制到会话附件目录后生成普通文档草稿附件（不占图片配额），仍走现有发送管道。
     * 校验顺序与禁用条件与图片 / 文件选择一致：编辑中、专家关闭附件、生成中、
     * 附件导入中都不接受；失败只在输入区行内提示，不加入附件。
     */
    fun attachLibraryDocument(documentId: String) {
        val snapshot = _state.value
        val conversationId = snapshot.conversationId ?: return
        if (snapshot.editingMessageId != null) {
            _state.update { it.copy(attachmentNotice = "编辑消息时不能添加附件") }
            return
        }
        if (!snapshot.allowsAttachments) {
            _state.update { it.copy(attachmentNotice = "当前专家未启用附件") }
            return
        }
        if (snapshot.isStreaming) return
        if (snapshot.attachmentsBusy) return
        val library = libraryRepository
        if (library == null) {
            _state.update { it.copy(attachmentNotice = "资料架不可用") }
            return
        }

        _state.update { it.copy(attachmentsBusy = true, error = null, attachmentNotice = null) }
        viewModelScope.launch {
            val mount = try {
                library.mount(conversationId, documentId)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                _state.update {
                    it.copy(
                        attachmentsBusy = false,
                        attachmentNotice = error.message ?: "资料插入失败",
                    )
                }
                return@launch
            }
            if (currentConversationId != conversationId) {
                (mount as? com.paperchat.data.library.LibraryMountResult.Success)?.let {
                    deleteDrafts(listOf(it.draft))
                }
                _state.update { it.copy(attachmentsBusy = false) }
                return@launch
            }
            when (mount) {
                is com.paperchat.data.library.LibraryMountResult.Success -> applyImported(
                    ImportOutcome(drafts = listOf(mount.draft)),
                )

                is com.paperchat.data.library.LibraryMountResult.Failure -> _state.update {
                    it.copy(attachmentsBusy = false, attachmentNotice = mount.message)
                }
            }
        }
    }

    /**
     * 把地点 / 路线查看器的当前视野存成一张地图快照，加入当前会话的草稿附件（FR-MAP-14）。
     *
     * 复用 `AttachmentKind.IMAGE`，不写数据库；只走高德 Web 静态图接口，与 `3dmap` 的
     * `MapView` 生命周期无关，x86_64 等缺原生库的设备同样可用。[latitude] / [longitude] 只在
     * [route] 为空（地点快照）时作为视野中心；路线快照改以起终点中点为视野中心，并按跨度
     * 自动选 zoom，起终点各一个标记。
     */
    fun attachMapSnapshot(
        latitude: Double,
        longitude: Double,
        title: String,
        route: RouteSnapshot? = null,
    ) {
        val snapshot = _state.value
        val conversationId = snapshot.conversationId ?: return
        if (snapshot.editingMessageId != null) {
            _state.update { it.copy(error = "编辑消息时不能添加附件") }
            return
        }
        if (snapshot.isStreaming) return
        if (!snapshot.allowsAttachments || !snapshot.allowsMap) return
        if (!MapCapability.isEnabled) {
            _state.update { it.copy(attachmentNotice = "地图服务未配置") }
            return
        }
        if (snapshot.attachmentsBusy) return
        if (snapshot.activeModel?.supportsVision != true) {
            _state.update { it.copy(error = "当前模型不支持图片输入，请切换视觉模型") }
            return
        }

        val existingImages = snapshot.draftAttachments.count { AttachmentKind.isImage(it.kind) }
        if (existingImages >= AttachmentProcessor.MAX_IMAGES) {
            _state.update {
                it.copy(attachmentNotice = "单条消息最多 ${AttachmentProcessor.MAX_IMAGES} 张图片")
            }
            return
        }
        if (existingImages >= AttachmentProcessor.MAX_TOTAL_IMAGES) {
            _state.update { it.copy(attachmentNotice = "图片数量已达上限，地图快照未加入") }
            return
        }

        if (!snapshot.settings.amapPrivacyAgreed) {
            _state.update {
                it.copy(attachmentNotice = "请先同意高德隐私政策后再使用地图")
            }
            return
        }
        val mapKey = BuildConfig.AMAP_WEB_KEY
        if (mapKey.isBlank()) {
            _state.update { it.copy(attachmentNotice = "地图服务未配置") }
            return
        }

        val centerLatitude: Double
        val centerLongitude: Double
        val zoom: Int
        val markers: List<MapPlace>
        if (route != null) {
            centerLatitude = (route.originLatitude + route.destinationLatitude) / 2
            centerLongitude = (route.originLongitude + route.destinationLongitude) / 2
            zoom = mapZoomForSpan(
                latitudeSpan = route.originLatitude - route.destinationLatitude,
                longitudeSpan = route.originLongitude - route.destinationLongitude,
            )
            markers = listOf(route.origin, route.destination)
        } else {
            centerLatitude = latitude
            centerLongitude = longitude
            zoom = MAP_SNAPSHOT_PLACE_ZOOM
            markers = listOf(
                MapPlace(
                    id = MAP_SNAPSHOT_MARKER_ID,
                    name = title,
                    latitude = latitude,
                    longitude = longitude,
                ),
            )
        }
        val fileName = title.ifBlank { MAP_SNAPSHOT_FILE_NAME }

        _state.update { it.copy(attachmentsBusy = true, error = null, attachmentNotice = null) }

        viewModelScope.launch {
            try {
                val outcome = amapWebClient.staticMapBytes(
                    apiKey = mapKey,
                    latitude = centerLatitude,
                    longitude = centerLongitude,
                    zoom = zoom,
                    width = MAP_SNAPSHOT_WIDTH,
                    height = MAP_SNAPSHOT_HEIGHT,
                    markers = markers,
                )
                when (outcome) {
                    is MapOutcome.Failed -> {
                        _state.update { it.copy(attachmentNotice = outcome.message) }
                        return@launch
                    }
                    is MapOutcome.Success -> {
                        val draft = withContext(Dispatchers.IO) {
                            attachmentProcessor.importMapSnapshot(
                                conversationId = conversationId,
                                bytes = outcome.value,
                                fileName = fileName,
                            )
                        }
                        if (currentConversationId != conversationId) {
                            deleteDrafts(listOf(draft))
                            return@launch
                        }
                        _state.update { state ->
                            state.copy(
                                draftAttachments = state.draftAttachments + draft.copy(
                                    sortOrder = state.draftAttachments.size,
                                ),
                            )
                        }
                        // R-04：快照附件同样立即落库。
                        persistAcceptedDrafts(listOf(draft), _state.value.draftAttachments)
                    }
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                _state.update {
                    it.copy(attachmentNotice = error.message ?: "地图快照保存失败")
                }
            } finally {
                _state.update { it.copy(attachmentsBusy = false) }
            }
        }
    }

    fun removeDraftAttachment(id: String) {
        val draft = _state.value.draftAttachments.firstOrNull { it.id == id } ?: return
        val remaining = _state.value.draftAttachments
            .filterNot { it.id == id }
            .mapIndexed { index, item -> item.copy(sortOrder = index) }
        _state.update { state -> state.copy(draftAttachments = remaining) }
        val conversationId = currentConversationId
        viewModelScope.launch {
            // R-04：先删记录，再删文件，保证不会出现「记录指向已删文件」。
            draftMutex.withLock {
                val dao = draftDao
                if (dao != null) {
                    try {
                        withContext(Dispatchers.IO) { dao.deleteAttachment(id) }
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (error: Exception) {
                        logDraftError("delete-attachment", conversationId, error)
                    }
                }
                if (conversationId != null && dao != null) {
                    withContext(Dispatchers.IO) {
                        val now = System.currentTimeMillis()
                        dao.replaceAttachments(
                            conversationId,
                            remaining.mapIndexed { index, attachment ->
                                attachment.copy(sortOrder = index).toEntity(conversationId, now)
                            },
                        )
                    }
                }
                withContext(Dispatchers.IO) { attachmentProcessor.deleteDraft(draft) }
                if (conversationId != null) pruneEmptyDraftText(conversationId)
            }
        }
    }

    fun clearDraftAttachments() {
        val drafts = _state.value.draftAttachments
        if (drafts.isEmpty()) return
        _state.update { it.copy(draftAttachments = emptyList(), attachmentNotice = null) }
        val conversationId = currentConversationId
        viewModelScope.launch {
            draftMutex.withLock {
                val dao = draftDao
                if (dao != null && conversationId != null) {
                    try {
                        withContext(Dispatchers.IO) { dao.deleteAllAttachments(conversationId) }
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (error: Exception) {
                        logDraftError("clear-attachments", conversationId, error)
                    }
                }
                withContext(Dispatchers.IO) { drafts.forEach { attachmentProcessor.deleteDraft(it) } }
                if (conversationId != null) pruneEmptyDraftText(conversationId)
            }
        }
    }

    fun clearAttachmentNotice() {
        _state.update { it.copy(attachmentNotice = null) }
    }

    fun loadAttachment(id: String, onLoaded: (AttachmentEntity) -> Unit) {
        viewModelScope.launch {
            val attachment = withContext(Dispatchers.IO) { repository.getAttachment(id) }
            if (attachment != null) onLoaded(attachment)
        }
    }

    /**
     * R-13：把阅读页的页面参数（附件 ID / 资料 ID）解析成本地 PDF。
     *
     * 附件读 `localPath`，资料读 `storedPath`；记录不存在或文件已丢失都返回 null，
     * 阅读页据此进入错误态，不修改附件 / 资料的 `useCount`、`lastUsedAt`。
     */
    suspend fun resolvePdfSource(source: PdfReaderSource): PdfDocumentSource? =
        withContext(Dispatchers.IO) {
            when (source) {
                is PdfReaderSource.Attachment -> repository.getAttachment(source.id)?.let { attachment ->
                    PdfDocumentSource(
                        sourceKey = source.sourceKey,
                        file = File(attachment.localPath),
                        displayName = attachment.fileName,
                    )
                }

                is PdfReaderSource.Library -> libraryRepository?.get(source.id)?.let { document ->
                    PdfDocumentSource(
                        sourceKey = source.sourceKey,
                        file = File(document.storedPath),
                        displayName = document.displayName,
                    )
                }
            }
        }

    /**
     * R-13：把「问这一页 / 引用到输入框」的引用块追加到当前会话输入框，不自动发送。
     *
     * [withInstruction] 为 true 时补「请基于以上内容回答：」，用于「问这一页」；
     * 「本页文字」弹层的「引用到输入框」只写引用块。文字最多 4,000 字，超长给出行内提示。
     */
    fun insertPdfPageQuote(
        fileName: String,
        pageNumber: Int,
        text: String,
        withInstruction: Boolean,
    ) {
        if (_state.value.clarifyPhase != ClarifyPhase.IDLE) {
            _state.update { it.copy(excerptNotice = "正在等待确认，暂时无法写入输入框") }
            return
        }
        if (_state.value.editingMessageId != null) {
            _state.update { it.copy(excerptNotice = "正在编辑历史消息，暂时无法写入输入框") }
            return
        }
        val slice = if (withInstruction) {
            PdfReaderRules.buildPageAskPrompt(fileName, pageNumber, text)
        } else {
            PdfReaderRules.buildPageQuote(fileName, pageNumber, text)
        }
        if (slice.text.isBlank()) return
        _state.update {
            it.copy(
                input = appendWithSpacing(it.input, slice.text),
                error = null,
                excerptNotice = if (slice.truncated) {
                    "本页文字较长，已截取前 ${PdfReaderRules.ASK_MAX_CHARS} 字"
                } else {
                    it.excerptNotice
                },
            )
        }
        // R-04：写入的是普通草稿，与划词引用共用同一保存节奏。
        scheduleDraftSave()
    }

    /**
     * R-13：「问这一页」的扫描页分支 —— 把当前页 JPEG 加入草稿。
     *
     * 校验顺序与现有附件一致：无会话 / 编辑中 / 专家关闭附件 / 生成中 / 正在导入 /
     * 模型不支持视觉都不加入；单条最多 4 张、草稿总量 10 张，超限提示
     * 「图片数量已达上限，本页未加入」。成功与否通过 [onResult] 回到阅读页。
     */
    fun attachPdfPageImage(
        fileName: String,
        pageNumber: Int,
        jpeg: ByteArray,
        onResult: (PdfPageAttachResult) -> Unit = {},
    ) {
        val snapshot = _state.value
        val conversationId = snapshot.conversationId

        fun unavailable(message: String) {
            _state.update { it.copy(attachmentNotice = message) }
            onResult(PdfPageAttachResult.UNAVAILABLE)
        }

        if (conversationId == null) return unavailable("请先打开一个会话")
        if (snapshot.editingMessageId != null) return unavailable("编辑消息时不能添加附件")
        if (!snapshot.allowsAttachments) return unavailable("当前专家未启用附件")
        if (snapshot.isStreaming) return unavailable("正在生成回复，暂时无法添加附件")
        if (snapshot.attachmentsBusy) return unavailable("正在处理附件，请稍候")
        if (snapshot.activeModel?.supportsVision != true) {
            return unavailable("扫描页需要图片能力，请切换支持视觉的模型")
        }

        val imageCount = snapshot.draftAttachments.count { AttachmentKind.isImage(it.kind) }
        val limit = PdfReaderRules.imageLimit(
            imageCount = imageCount,
            maxPerMessage = AttachmentProcessor.MAX_IMAGES,
            maxTotal = AttachmentProcessor.MAX_TOTAL_IMAGES,
        )
        if (limit != PdfPageImageLimit.OK) {
            _state.update { it.copy(attachmentNotice = "图片数量已达上限，本页未加入") }
            onResult(PdfPageAttachResult.LIMIT_REACHED)
            return
        }

        _state.update { it.copy(attachmentsBusy = true, error = null, attachmentNotice = null) }
        viewModelScope.launch {
            val draft = try {
                attachmentProcessor.importPdfPage(
                    conversationId = conversationId,
                    pageBytes = jpeg,
                    fileName = PdfReaderRules.pageFileName(fileName, pageNumber),
                )
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                _state.update {
                    it.copy(
                        attachmentsBusy = false,
                        attachmentNotice = error.message ?: "本页图片加入失败",
                    )
                }
                onResult(PdfPageAttachResult.FAILED)
                return@launch
            }
            if (currentConversationId != conversationId) {
                deleteDrafts(listOf(draft))
                _state.update { it.copy(attachmentsBusy = false) }
                onResult(PdfPageAttachResult.UNAVAILABLE)
                return@launch
            }
            applyImported(ImportOutcome(drafts = listOf(draft)), enforceImageLimit = true)
            val added = _state.value.draftAttachments.any { it.id == draft.id }
            onResult(
                if (added) PdfPageAttachResult.ADDED else PdfPageAttachResult.LIMIT_REACHED,
            )
        }
    }

    /**
     * R-15A：把来源阅读页的整篇文章作为文档草稿加入当前会话。
     *
     * 门控与现有附件一致；成功只加入草稿、不发送、不改写输入框。结果通过
     * [onResult] 回到阅读页：成功由 `ChatScreen` 返回对话页并聚焦输入框，
     * 失败 / 不可用在阅读页行内提示。
     */
    fun attachReaderArticle(
        article: ReaderArticle,
        onResult: (ReaderArticleAttachResult) -> Unit = {},
    ) {
        val snapshot = _state.value
        val conversationId = snapshot.conversationId
        ReaderArticleRules.attachBlockReason(
            hasConversation = conversationId != null,
            editing = snapshot.editingMessageId != null,
            attachmentsAllowed = snapshot.allowsAttachments,
            streaming = snapshot.isStreaming,
            busy = snapshot.attachmentsBusy,
            text = article.text,
        )?.let { reason ->
            _state.update { it.copy(attachmentNotice = reason) }
            onResult(ReaderArticleAttachResult.Unavailable(reason))
            return
        }
        if (conversationId == null) return

        _state.update { it.copy(attachmentsBusy = true, error = null, attachmentNotice = null) }
        viewModelScope.launch {
            val draft = try {
                attachmentProcessor.importReaderArticle(conversationId, article)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                val message = error.message ?: "整篇文章加入失败"
                _state.update {
                    it.copy(attachmentsBusy = false, attachmentNotice = message)
                }
                onResult(ReaderArticleAttachResult.Failed(message))
                return@launch
            }
            if (currentConversationId != conversationId) {
                deleteDrafts(listOf(draft))
                _state.update { it.copy(attachmentsBusy = false) }
                onResult(ReaderArticleAttachResult.Unavailable("会话已切换，整篇文章未加入"))
                return@launch
            }
            applyImported(ImportOutcome(drafts = listOf(draft)))
            val added = _state.value.draftAttachments.any { it.id == draft.id }
            if (added) {
                _state.update {
                    it.copy(
                        attachmentNotice = if (draft.textTruncated) {
                            "文章较长，已截取前 ${ReaderArticleRules.MAX_EXTRACTED_CHARS} 字"
                        } else {
                            "已把整篇来源加入草稿"
                        },
                    )
                }
                onResult(ReaderArticleAttachResult.Added)
            } else {
                deleteDrafts(listOf(draft))
                onResult(ReaderArticleAttachResult.Failed("整篇文章加入失败"))
            }
        }
    }

    private suspend fun runImport(block: suspend () -> ImportOutcome): ImportOutcome? = try {
        block()
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (error: Exception) {
        _state.update {
            it.copy(
                attachmentsBusy = false,
                error = error.message ?: "附件读取失败",
            )
        }
        null
    }

    private fun deleteDrafts(drafts: List<DraftAttachment>) {
        if (drafts.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            drafts.forEach { attachmentProcessor.deleteDraft(it) }
        }
    }

    private fun applyImported(
        outcome: ImportOutcome,
        enforceImageLimit: Boolean = false,
    ) {
        val current = _state.value.draftAttachments
        val merged = current.toMutableList()
        val dropped = mutableListOf<DraftAttachment>()
        var imageCount = current.count { AttachmentKind.isImage(it.kind) }

        outcome.drafts.forEach { draft ->
            if (AttachmentKind.isImage(draft.kind)) {
                if (enforceImageLimit && imageCount >= AttachmentProcessor.MAX_TOTAL_IMAGES) {
                    dropped += draft
                } else {
                    imageCount++
                    merged += draft
                }
            } else {
                merged += draft
            }
        }

        val notice = buildList {
            outcome.notices.forEach(::add)
            if (dropped.isNotEmpty()) {
                add("图片数量已达上限，${dropped.size} 个附件未加入")
            }
        }.joinToString("；").takeIf { it.isNotBlank() }

        _state.update {
            it.copy(
                draftAttachments = merged.mapIndexed { index, draft ->
                    draft.copy(sortOrder = index)
                },
                attachmentsBusy = false,
                attachmentNotice = notice,
                error = outcome.failures.firstOrNull(),
            )
        }
        if (dropped.isNotEmpty()) deleteDrafts(dropped)
        persistAcceptedDrafts(outcome.drafts, merged)
    }

    /**
     * R-04：附件添加成功后立即写 `draft_attachments`（不防抖）。
     *
     * 写失败时回滚：把这些附件从内存与磁盘移除并提示，避免出现「输入区有附件、
     * 进程被杀后消失」的不一致。
     */
    private fun persistAcceptedDrafts(added: List<DraftAttachment>, merged: List<DraftAttachment>) {
        if (added.isEmpty()) return
        val conversationId = currentConversationId ?: return
        val dao = draftDao ?: return
        val accepted = merged.mapIndexed { index, draft -> draft.copy(sortOrder = index) }
        viewModelScope.launch {
            draftMutex.withLock {
                val ok = try {
                    withContext(Dispatchers.IO) {
                        val now = System.currentTimeMillis()
                        dao.replaceAttachments(
                            conversationId,
                            accepted.map { it.toEntity(conversationId, now) },
                        )
                    }
                    true
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    logDraftError("add-attachments", conversationId, error)
                    false
                }
                if (!ok) {
                    val addedIds = added.map { it.id }.toSet()
                    _state.update { state ->
                        state.copy(
                            draftAttachments = state.draftAttachments
                                .filterNot { it.id in addedIds }
                                .mapIndexed { index, draft -> draft.copy(sortOrder = index) },
                            error = "草稿附件保存失败，已撤回",
                        )
                    }
                    withContext(Dispatchers.IO) {
                        added.forEach { attachmentProcessor.deleteDraft(it) }
                    }
                }
            }
        }
    }

    private fun previewOfDrafts(drafts: List<DraftAttachment>): String {
        val images = drafts.count { AttachmentKind.isImage(it.kind) }
        val documents = drafts.filterNot { AttachmentKind.isImage(it.kind) }
        return when {
            images > 0 && documents.isEmpty() -> "图片 ×$images"
            images > 0 -> "图片 ×$images · ${documents.first().fileName}"
            else -> documents.joinToString(" · ") { it.fileName }
        }
    }

    fun send() {
        val snapshot = _state.value
        if (snapshot.clarifyPhase != ClarifyPhase.IDLE) return
        val text = snapshot.input.trim()
        val drafts = if (snapshot.editingMessageId == null) snapshot.draftAttachments else emptyList()
        if ((text.isEmpty() && drafts.isEmpty()) || snapshot.isStreaming) return
        if (snapshot.attachmentsBusy) return
        if (snapshot.editingMessageId != null && text.isEmpty()) return

        val conversationId = snapshot.conversationId ?: return
        val online = networkStatus.isOnline()
        if (!online) {
            _state.update {
                it.copy(isOnline = false, error = "当前无网络，请检查连接后重试")
            }
            return
        }
        if (!snapshot.isOnline) _state.update { it.copy(isOnline = true) }

        if (drafts.isNotEmpty() && !snapshot.allowsAttachments) {
            _state.update {
                it.copy(error = "当前专家未启用附件，请先移除草稿附件或切换专家")
            }
            return
        }

        if (
            snapshot.allowsSearch &&
            SearchMode.isOn(snapshot.searchMode) &&
            !settingsStore.searchPrivacyAcknowledged
        ) {
            _state.update { it.copy(showSearchPrivacyPrompt = true, pendingSearchSend = true) }
            return
        }

        val editingId = snapshot.editingMessageId
        // R-04：发送开始前取消还没到期的防抖写入，避免「刚清空输入就被旧任务写空草稿」。
        draftSaver.cancel()
        if (
            ClarifyProtocol.shouldClarify(
                expertRules = snapshot.activeExpert?.rules,
                mode = snapshot.settings.clarifyMode,
                editing = editingId != null,
                hasAttachments = drafts.isNotEmpty(),
                text = text,
            )
        ) {
            analyzingSourceText = text
            _state.update {
                it.copy(
                    input = "",
                    draftAttachments = emptyList(),
                    attachmentsBusy = false,
                    attachmentNotice = null,
                    isStreaming = false,
                    isSearching = false,
                    error = null,
                    searchNotice = null,
                    streamingContent = "",
                    streamingReasoning = "",
                    omittedMessages = 0,
                    clarifyPhase = ClarifyPhase.ANALYZING,
                    pendingClarification = null,
                    clarifyAnswers = emptyMap(),
                    clarifyIndex = 0,
                    clarifyNotice = null,
                )
            }
            clarifyJob?.cancel()
            clarifyJob = viewModelScope.launch {
                try {
                    val history = withContext(Dispatchers.IO) {
                        repository.getMessages(conversationId)
                    }
                    val attachments = withContext(Dispatchers.IO) {
                        repository.getAttachments(conversationId).groupBy { it.messageId }
                    }
                    val analysis = performClarifyAnalyze(
                        conversationId = conversationId,
                        question = text,
                        history = history,
                        attachments = attachments,
                        settings = snapshot.settings,
                    )
                    coroutineContext.ensureActive()
                    if (currentConversationId != conversationId) return@launch
                    if (analysis == null || !analysis.result.needClarification) {
                        coroutineContext.ensureActive()
                        analyzingSourceText = null
                        _state.update {
                            it.copy(
                                clarifyPhase = ClarifyPhase.IDLE,
                                pendingClarification = null,
                                clarifyAnswers = emptyMap(),
                                clarifyIndex = 0,
                                clarifyNotice = if (analysis == null) "已跳过澄清" else null,
                            )
                        }
                        performSend(conversationId, text, null, drafts, snapshot, null)
                        return@launch
                    }

                    val now = System.currentTimeMillis()
                    val questions = analysis.result.questions
                    val record = ClarificationEntity(
                        id = UUID.randomUUID().toString(),
                        conversationId = conversationId,
                        sourceText = text,
                        reason = analysis.result.reason.takeIf { it.isNotBlank() },
                        questionsJson = ClarifyProtocol.encodeQuestions(questions),
                        status = ClarifyStatus.AWAITING,
                        providerId = analysis.providerId,
                        modelId = analysis.modelId,
                        createdAt = now,
                        updatedAt = now,
                    )
                    analyzingSourceText = null
                    if (!repository.insertClarification(record)) {
                        coroutineContext.ensureActive()
                        _state.update { it.copy(clarifyPhase = ClarifyPhase.IDLE) }
                        performSend(conversationId, text, null, drafts, snapshot, null)
                        return@launch
                    }
                    coroutineContext.ensureActive()
                    _state.update {
                        it.copy(
                            clarifyPhase = ClarifyPhase.AWAITING,
                            pendingClarification = PendingClarification(
                                id = record.id,
                                sourceText = text,
                                reason = record.reason.orEmpty(),
                                questions = questions,
                                providerId = record.providerId,
                                modelId = record.modelId,
                            ),
                            clarifyAnswers = emptyMap(),
                            clarifyIndex = 0,
                            clarifyNotice = null,
                        )
                    }
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    coroutineContext.ensureActive()
                    analyzingSourceText = null
                    _state.update {
                        it.copy(
                            clarifyPhase = ClarifyPhase.IDLE,
                            pendingClarification = null,
                            clarifyAnswers = emptyMap(),
                            clarifyIndex = 0,
                            clarifyNotice = "已跳过澄清",
                        )
                    }
                    performSend(conversationId, text, null, drafts, snapshot, null)
                }
            }
            return
        }

        _state.update {
            it.copy(
                input = "",
                draftAttachments = emptyList(),
                attachmentsBusy = false,
                attachmentNotice = null,
                isStreaming = true,
                isSearching = false,
                error = null,
                searchNotice = null,
                streamingContent = "",
                streamingReasoning = "",
                omittedMessages = 0,
                clarifyPhase = ClarifyPhase.IDLE,
                pendingClarification = null,
                clarifyAnswers = emptyMap(),
                clarifyIndex = 0,
            )
        }

        viewModelScope.launch {
            performSend(conversationId, text, editingId, drafts, snapshot, null)
        }
    }

    private suspend fun performSend(
        conversationId: String,
        text: String,
        editingId: String?,
        drafts: List<DraftAttachment>,
        snapshot: ChatUiState,
        clarification: PendingClarification?,
    ) {
        var messageWritten = false
        // R-04：发送前立即落库（编辑历史消息时不写草稿）；发送成功后只删记录、不删文件。
        if (editingId == null) {
            draftSaver.writeNow(conversationId, text, drafts.size)
        }
        _state.update {
            it.copy(
                isStreaming = true,
                isSearching = false,
                error = null,
                searchNotice = null,
                streamingContent = "",
                streamingReasoning = "",
                omittedMessages = 0,
                clarifyPhase = if (clarification != null) {
                    ClarifyPhase.SUBMITTING
                } else {
                    it.clarifyPhase
                },
            )
        }
        try {
            val active = withContext(Dispatchers.IO) {
                providerRepository.resolveForSend(conversationId)
            }
            if (active == null) {
                restoreFailedSend(text, editingId, "请先在设置中添加并启用模型", drafts, clarification)
                return
            }
            if (
                drafts.any { AttachmentKind.isImage(it.kind) } &&
                !active.model.supportsVision
            ) {
                restoreFailedSend(
                    text,
                    editingId,
                    "当前模型不支持图片输入，请切换视觉模型",
                    drafts,
                    clarification,
                )
                return
            }
            if (
                active.apiKey.isBlank() &&
                ProviderProtocol.fromId(active.provider.protocol) != ProviderProtocol.OPENAI
            ) {
                _state.update {
                    it.copy(
                        isStreaming = false,
                        isSearching = false,
                        input = if (clarification == null) text else it.input,
                        draftAttachments = if (clarification == null) drafts else it.draftAttachments,
                        editingMessageId = editingId,
                        error = "请先在设置中填写 API Key",
                        activeProvider = active.provider,
                        activeModel = active.model,
                        activeServiceReady = isServiceReady(active),
                        clarifyPhase = if (clarification != null) {
                            ClarifyPhase.AWAITING
                        } else {
                            it.clarifyPhase
                        },
                    )
                }
                rewriteDraftAfterFailedSend(conversationId, text, drafts)
                return
            }

            _state.update {
                it.copy(
                    activeProvider = active.provider,
                    activeModel = active.model,
                    activeServiceReady = isServiceReady(active),
                )
            }

            val history = if (editingId != null) {
                val all = repository.getMessages(conversationId)
                val index = all.indexOfFirst {
                    it.id == editingId && it.role == MessageRole.USER
                }
                if (index < 0) {
                    restoreFailedSend(text, editingId, "原消息不存在，无法编辑", drafts, clarification)
                    return
                }
                repository.addUserBranch(all[index], text)
                messageWritten = true
                _state.update { it.copy(editingMessageId = null) }
                repository.getMessages(conversationId)
            } else {
                repository.addUserMessage(
                    conversationId = conversationId,
                    text = text,
                    attachments = drafts,
                    preview = text.ifBlank { previewOfDrafts(drafts) },
                    clarificationId = clarification?.id,
                )
                messageWritten = true
                // R-04：消息附件已接管同一路径的文件，这里只删草稿记录、不删文件。
                clearDraftRecords(conversationId)
                if (clarification != null) {
                    _state.update {
                        it.copy(
                            clarifyPhase = ClarifyPhase.IDLE,
                            pendingClarification = null,
                            clarifyAnswers = emptyMap(),
                            clarifyIndex = 0,
                            clarifyNotice = null,
                        )
                    }
                }
                if (
                    snapshot.settings.autoTitleEnabled &&
                    (
                        snapshot.messages.isEmpty() ||
                            snapshot.title == "新纸" ||
                            snapshot.title.isBlank()
                        )
                ) {
                    val title = text.ifBlank { drafts.firstOrNull()?.fileName.orEmpty() }
                    if (title.isNotBlank()) {
                        repository.renameConversation(conversationId, title.take(40))
                    }
                }
                repository.getMessages(conversationId)
            }

            val assistant = repository.addAssistantPlaceholder(conversationId)

            _state.update {
                it.copy(
                    streamingMessageId = assistant.id,
                    streamingContent = "",
                    streamingReasoning = "",
                    isStreaming = true,
                )
            }

            startStream(
                active = active,
                assistantId = assistant.id,
                conversationId = conversationId,
                history = history,
                settings = snapshot.settings,
                generationOverrides = snapshot.generationOverrides,
                mode = snapshot.searchMode,
                userQuestion = text,
            )
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (!messageWritten) {
                restoreFailedSend(text, editingId, error.message ?: "发送失败", drafts, clarification)
            } else {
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

    private fun restoreFailedSend(
        text: String,
        editingId: String?,
        message: String,
        drafts: List<DraftAttachment> = emptyList(),
        clarification: PendingClarification? = null,
    ) {
        _state.update {
            it.copy(
                isStreaming = false,
                isSearching = false,
                input = if (clarification == null) text else it.input,
                draftAttachments = if (clarification == null && editingId == null) {
                    drafts
                } else {
                    it.draftAttachments
                },
                editingMessageId = editingId,
                error = message,
                clarifyPhase = if (clarification != null) ClarifyPhase.AWAITING else it.clarifyPhase,
                pendingClarification = clarification ?: it.pendingClarification,
            )
        }
        // R-04：发送失败要保住草稿——记录可能已被清理，按恢复出来的内容重写一次。
        if (clarification == null && editingId == null) {
            rewriteDraftAfterFailedSend(currentConversationId, text, drafts)
        }
    }

    fun setClarifyIndex(index: Int) {
        _state.update { it.copy(clarifyIndex = index.coerceAtLeast(0)) }
    }

    fun updateClarifyAnswer(questionId: String, answer: ClarifyAnswer) {
        _state.update { it.copy(clarifyAnswers = it.clarifyAnswers + (questionId to answer)) }
    }

    fun submitClarification() {
        val snapshot = _state.value
        val pending = snapshot.pendingClarification ?: return
        if (snapshot.clarifyPhase != ClarifyPhase.AWAITING) return
        val conversationId = snapshot.conversationId ?: return
        val answers = ClarifyProtocol.normalizeAnswers(pending.questions, snapshot.clarifyAnswers)
        val answersJson = if (answers.isEmpty()) null else ClarifyProtocol.encodeAnswers(answers)
        val answersText = ClarifyProtocol.answersText(pending.questions, answers)
        val status = if (answers.isEmpty()) ClarifyStatus.SKIPPED else ClarifyStatus.ANSWERED
        _state.update { it.copy(clarifyPhase = ClarifyPhase.SUBMITTING, clarifyNotice = null) }
        viewModelScope.launch {
            try {
                repository.updateClarificationAnswers(pending.id, answersJson, answersText, status)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                _state.update {
                    it.copy(
                        clarifyPhase = ClarifyPhase.AWAITING,
                        error = error.message ?: "澄清答案保存失败，请重试",
                    )
                }
                return@launch
            }
            performSend(
                conversationId = conversationId,
                text = pending.sourceText,
                editingId = null,
                drafts = emptyList(),
                snapshot = snapshot,
                clarification = pending,
            )
        }
    }

    fun skipClarification() {
        val snapshot = _state.value
        val pending = snapshot.pendingClarification ?: return
        if (snapshot.clarifyPhase != ClarifyPhase.AWAITING) return
        val conversationId = snapshot.conversationId ?: return
        _state.update {
            it.copy(
                clarifyPhase = ClarifyPhase.SUBMITTING,
                clarifyAnswers = emptyMap(),
                clarifyNotice = null,
            )
        }
        viewModelScope.launch {
            try {
                repository.updateClarificationAnswers(pending.id, null, null, ClarifyStatus.SKIPPED)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                _state.update {
                    it.copy(
                        clarifyPhase = ClarifyPhase.AWAITING,
                        error = error.message ?: "澄清答案保存失败，请重试",
                    )
                }
                return@launch
            }
            performSend(
                conversationId = conversationId,
                text = pending.sourceText,
                editingId = null,
                drafts = emptyList(),
                snapshot = snapshot,
                clarification = pending,
            )
        }
    }

    fun cancelClarification() {
        val snapshot = _state.value
        when (snapshot.clarifyPhase) {
            ClarifyPhase.ANALYZING -> {
                val source = analyzingSourceText.orEmpty()
                val conversationId = snapshot.conversationId
                val canceledJob = clarifyJob
                val canceledAt = System.currentTimeMillis()
                analyzingSourceText = null
                clarifyJob?.cancel()
                _state.update {
                    it.copy(
                        clarifyPhase = ClarifyPhase.IDLE,
                        input = source,
                        pendingClarification = null,
                        clarifyAnswers = emptyMap(),
                        clarifyIndex = 0,
                        isStreaming = false,
                        isSearching = false,
                    )
                }
                if (conversationId != null && source.isNotBlank()) {
                    viewModelScope.launch {
                        canceledJob?.cancelAndJoin()
                        try {
                            val record = repository.getPendingClarification(conversationId)
                            if (
                                record != null &&
                                record.sourceText == source &&
                                record.createdAt <= canceledAt
                            ) {
                                repository.updateClarificationAnswers(
                                    record.id,
                                    null,
                                    null,
                                    ClarifyStatus.DISMISSED,
                                )
                            }
                        } catch (cancel: CancellationException) {
                            throw cancel
                        } catch (_: Exception) {
                            // The next conversation load also cleans up stale rows.
                        }
                    }
                }
            }

            ClarifyPhase.AWAITING -> {
                val pending = snapshot.pendingClarification ?: return
                _state.update {
                    it.copy(
                        clarifyPhase = ClarifyPhase.IDLE,
                        input = pending.sourceText,
                        pendingClarification = null,
                        clarifyAnswers = emptyMap(),
                        clarifyIndex = 0,
                        clarifyNotice = null,
                    )
                }
                viewModelScope.launch {
                    repository.updateClarificationAnswers(
                        pending.id,
                        null,
                        null,
                        ClarifyStatus.DISMISSED,
                    )
                }
            }

            else -> Unit
        }
        // R-04：取消澄清把问题文本退回输入框，按普通草稿保存。
        scheduleDraftSave()
    }

    fun clearClarifyNotice() {
        _state.update { it.copy(clarifyNotice = null) }
    }

    fun continueGeneration(assistantId: String) {
        val snapshot = _state.value
        if (snapshot.isStreaming || snapshot.clarifyPhase != ClarifyPhase.IDLE) return
        val conversationId = snapshot.conversationId ?: return
        val index = snapshot.messages.indexOfFirst { it.id == assistantId }
        if (index < 0 || index != snapshot.messages.lastIndex) return
        val message = snapshot.messages[index]
        if (message.role != MessageRole.ASSISTANT || message.content.isBlank()) return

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
                _state.update {
                    it.copy(
                        error = "请先在设置中填写 API Key",
                        activeProvider = active.provider,
                        activeModel = active.model,
                        activeServiceReady = isServiceReady(active),
                    )
                }
                return@launch
            }

            val history = repository.getMessages(conversationId)
            val userQuestion = history.lastOrNull { it.role == MessageRole.USER }
                ?.content
                .orEmpty()

            repository.markAssistantStreaming(assistantId)
            _state.update {
                it.copy(
                    streamingMessageId = assistantId,
                    streamingContent = message.content,
                    streamingReasoning = message.reasoning,
                    isStreaming = true,
                    isSearching = false,
                    error = null,
                    searchNotice = null,
                    omittedMessages = 0,
                    activeProvider = active.provider,
                    activeModel = active.model,
                        activeServiceReady = isServiceReady(active),
                )
            }

            startStream(
                active = active,
                assistantId = assistantId,
                conversationId = conversationId,
                history = history,
                settings = snapshot.settings,
                mode = SearchMode.OFF,
                userQuestion = userQuestion,
                initialContent = message.content,
                initialReasoning = message.reasoning,
                continuation = true,
                preserveCitations = true,
            )
        }
    }

    fun quoteMessage(messageId: String) {
        if (_state.value.clarifyPhase != ClarifyPhase.IDLE) return
        val message = _state.value.messages.firstOrNull { it.id == messageId } ?: return
        val raw = message.content.trim()
        if (raw.isBlank()) return

        val quote = quoteBlock(raw, QUOTE_MAX_CHARS, QUOTE_MAX_LINES)
        val current = _state.value.input
        val next = if (current.isBlank()) "$quote\n\n" else "$quote\n\n$current"
        _state.update { it.copy(input = next, editingMessageId = null, error = null) }
        // R-04：引用写入普通草稿。
        scheduleDraftSave()
    }

    /** 摘抄本的「引用到输入框」：与消息级引用同一套追加规则，超出上限时行内提示。 */
    fun quoteExcerpt(text: String) {
        if (_state.value.clarifyPhase != ClarifyPhase.IDLE) {
            _state.update { it.copy(excerptNotice = "正在等待确认，暂时无法引用") }
            return
        }
        val raw = text.trim()
        if (raw.isBlank()) return

        val block = buildQuoteBlock(raw, QUOTE_MAX_CHARS, QUOTE_MAX_LINES)
        val current = _state.value.input
        val next = if (current.isBlank()) "${block.text}\n\n" else "${block.text}\n\n$current"
        _state.update {
            it.copy(
                input = next,
                editingMessageId = null,
                error = null,
                excerptNotice = if (block.truncated) {
                    "摘抄较长，已截取前 $QUOTE_MAX_CHARS 字 / $QUOTE_MAX_LINES 行"
                } else {
                    it.excerptNotice
                },
            )
        }
        scheduleDraftSave()
    }

    fun showExcerptNotice(message: String) {
        _state.update { it.copy(excerptNotice = message) }
    }

    fun clearExcerptNotice() {
        _state.update { it.copy(excerptNotice = null) }
    }

    /**
     * R-14：点击历史来源。
     *
     * 先在本地库确认源会话与源消息还在：会话被删提示「原会话已删除」，消息被删提示
     * 「原消息已删除」，都不切换会话。两者都在时把跳转交给界面（与摘抄本跳转复用同一套
     * 滚动 + 1.4 秒高亮 + 分支激活逻辑）。
     */
    fun openHistorySource(
        conversationId: String?,
        messageId: String?,
        onOpen: (String, String) -> Unit,
    ) {
        if (conversationId.isNullOrBlank() || messageId.isNullOrBlank()) {
            showHistoryNotice(HISTORY_MESSAGE_MISSING)
            return
        }
        viewModelScope.launch {
            val conversation = withContext(Dispatchers.IO) { repository.getConversation(conversationId) }
            if (conversation == null) {
                showHistoryNotice(HISTORY_CONVERSATION_MISSING)
                return@launch
            }
            val message = withContext(Dispatchers.IO) { repository.getMessage(messageId) }
            if (message == null || message.conversationId != conversationId) {
                showHistoryNotice(HISTORY_MESSAGE_MISSING)
                return@launch
            }
            // 命中消息可能在 30 条窗口之外：同一会话先扩窗，跨会话交给 selectConversation。
            if (currentConversationId == conversationId) {
                val depth = withContext(Dispatchers.IO) {
                    repository.getActiveMessageDepth(conversationId, messageId)
                }
                if (depth != null) ensureMessageWindow(conversationId, depth + 1)
            }
            onOpen(conversationId, messageId)
        }
    }

    fun showHistoryNotice(message: String) {
        _state.update { it.copy(historyNotice = message) }
    }

    fun clearHistoryNotice() {
        _state.update { it.copy(historyNotice = null) }
    }

    /**
     * R-01 划词「引用」：把选区转成引用块追加到输入框末尾，不自动发送。
     *
     * 写输入框是主线程上的原子 `update`，连续点击多个动作时按点击顺序串行追加，不会互相覆盖。
     */
    fun insertSelectionQuote(text: String) = appendSelectionDraft(SelectionAction.QUOTE, text)

    /** R-01 划词「解释 / 翻译 / 接着写」：引用块 + 固定指令追加到输入框，不自动发送。 */
    fun insertSelectionInstruction(action: SelectionAction, text: String) =
        appendSelectionDraft(action, text)

    /**
     * R-01 划词「摘抄」：直接写入摘抄本，不碰输入框、不打断流式生成。
     *
     * 结果用 R-02 的行内提示通道（[ChatUiState.excerptNotice]）显示，不弹窗；
     * 2,000 字截断与去重都在 [ExcerptRepository.create] 内完成。
     *
     * R-07：来源阅读页复用这个动作 —— [sourceTitle] 用来源标题（为空回退会话标题），
     * [onResult] 让阅读页把结果显示在自己的行内提示里。
     */
    fun excerptSelection(
        messageId: String,
        text: String,
        sourceTitle: String? = null,
        onResult: ((String?) -> Unit)? = null,
    ) {
        val selected = text.trim()
        if (selected.isEmpty()) return
        val repository = excerptRepository
        val conversationId = _state.value.conversationId
        viewModelScope.launch {
            val result = if (repository == null) {
                ExcerptCreateResult.Failed("摘抄保存失败")
            } else {
                repository.create(
                    conversationId = conversationId,
                    messageId = messageId,
                    selectedText = selected,
                    sourceTitle = sourceTitle,
                )
            }
            val notice = result.noticeText() ?: return@launch
            _state.update { it.copy(excerptNotice = notice) }
            onResult?.invoke(notice)
        }
    }

    private fun appendSelectionDraft(action: SelectionAction, text: String) {
        if (_state.value.clarifyPhase != ClarifyPhase.IDLE) {
            _state.update { it.copy(excerptNotice = "正在等待确认，暂时无法写入输入框") }
            return
        }
        if (_state.value.editingMessageId != null) {
            _state.update { it.copy(excerptNotice = "正在编辑历史消息，暂时无法写入输入框") }
            return
        }
        val draft = selectionDraft(action, text) ?: return
        if (draft.isBlank()) return
        val notice = selectionTruncationNotice(text)
        _state.update {
            it.copy(
                input = appendWithSpacing(it.input, draft),
                error = null,
                excerptNotice = notice ?: it.excerptNotice,
            )
        }
        // R-04：划词动作写入的是普通草稿。
        scheduleDraftSave()
    }

    fun startEdit(messageId: String) {
        if (_state.value.clarifyPhase != ClarifyPhase.IDLE) return
        val message = _state.value.messages.firstOrNull { it.id == messageId } ?: return
        if (message.role != MessageRole.USER) return
        // R-04：进入编辑前保存普通草稿（记录与文件都保留），编辑文本只存在内存；
        // 取消编辑后按库里仍存在的普通草稿恢复。
        saveCurrentDraftNow()
        draftSaver.cancel()
        draftRestoreJob?.cancel()
        _state.update {
            it.copy(
                input = message.content,
                draftAttachments = emptyList(),
                attachmentNotice = null,
                editingMessageId = messageId,
                error = null,
            )
        }
    }

    fun cancelEdit() {
        _state.update { it.copy(editingMessageId = null, input = "", draftAttachments = emptyList()) }
        currentConversationId?.let { restoreDraftFor(it) }
    }

    fun completeOnboarding() {
        settingsStore.onboardingDone = true
        _state.update {
            it.copy(
                showOnboarding = false,
                showMapPrivacyPrompt = MapCapability.isEnabled &&
                    !it.settings.amapPrivacyDecided,
            )
        }
    }

    /** 用户对高德地图 SDK 隐私政策的选择；同意后才允许创建原生地图与地图工具。 */
    fun answerMapPrivacy(agreed: Boolean) {
        if (!MapCapability.isEnabled) return
        settingsStore.amapPrivacyDecided = true
        settingsStore.amapPrivacyAgreed = agreed
        onMapPrivacyChanged(agreed)
        _state.update {
            it.copy(
                showMapPrivacyPrompt = false,
                settings = it.settings.copy(
                    amapPrivacyDecided = true,
                    amapPrivacyAgreed = agreed,
                ),
            )
        }
    }

    /** 用户尝试使用地图但尚未同意时，重新弹出同一个确认对话框。 */
    fun requestMapPrivacy() {
        if (!MapCapability.isEnabled) return
        if (!_state.value.settings.amapPrivacyAgreed) {
            _state.update { it.copy(showMapPrivacyPrompt = true) }
        }
    }

    fun acknowledgeSearchPrivacy() {
        settingsStore.searchPrivacyAcknowledged = true
        val pending = _state.value.pendingSearchSend
        _state.update { it.copy(showSearchPrivacyPrompt = false, pendingSearchSend = false) }
        if (pending) send()
    }

    fun dismissSearchPrivacyPrompt() {
        _state.update { it.copy(showSearchPrivacyPrompt = false, pendingSearchSend = false) }
    }

    fun cancelSearchPrivacy() {
        _state.update { it.copy(showSearchPrivacyPrompt = false, pendingSearchSend = false) }
        setSearchMode(SearchMode.OFF)
    }

    fun refreshAfterRestore() {
        viewModelScope.launch {
            val settings = withContext(Dispatchers.IO) {
                readSettings(providerRepository.deepSeekSearchCredentials().apiKey.isNotBlank())
            }
            _state.update {
                it.copy(
                    settings = settings,
                    showOnboarding = !settingsStore.onboardingDone,
                    settingsNotice = null,
                )
            }
            refreshStorageUsage()
        }
    }

    fun refreshStorageUsage() {
        viewModelScope.launch {
            val usage = withContext(Dispatchers.IO) { storageManager.usage() }
            _state.update { it.copy(storageUsage = usage) }
        }
    }

    fun clearCache() {
        viewModelScope.launch {
            val freed = withContext(Dispatchers.IO) { storageManager.clearCache() }
            val usage = withContext(Dispatchers.IO) { storageManager.usage() }
            _state.update {
                it.copy(
                    storageUsage = usage,
                    settingsNotice = "已清理 ${formatBytes(freed)} 缓存",
                )
            }
        }
    }

    fun clearSettingsNotice() {
        _state.update { it.copy(settingsNotice = null) }
    }

    private fun formatBytes(bytes: Long): String = when {
        bytes >= 1024 * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
        bytes >= 1024 -> "${bytes / 1024} KB"
        else -> "$bytes B"
    }

    private suspend fun performCompact(
        conversationId: String,
        active: ActiveProvider,
        candidates: List<MessageEntity>,
        attachments: Map<String, List<AttachmentEntity>>,
        settings: ChatSettings,
        generationOverrides: GenerationOverrides? = null,
        previousSummary: String? = null,
        existingCapsule: ContextCapsuleEntity? = null,
    ): ContextCapsuleEntity {
        if (candidates.isEmpty()) throw CompactException("没有可压缩的对话内容")
        val compactActive = if (
            settings.compactProviderId.isNotBlank() && settings.compactModelId.isNotBlank()
        ) {
            providerRepository.resolveActive(settings.compactProviderId, settings.compactModelId)
                ?: active
        } else {
            active
        }
        if (
            compactActive.apiKey.isBlank() &&
            ProviderProtocol.fromId(compactActive.provider.protocol) != ProviderProtocol.OPENAI
        ) {
            throw CompactException("压缩模型未配置 API Key")
        }
        NetworkSecurity.validateEndpoint(
            compactActive.provider.baseUrl,
            compactActive.provider.allowCleartext,
        )?.let { throw CompactException(it) }

        val generation = GenerationParams.resolve(
            global = settings.generation,
            conversation = generationOverrides,
            modelMaxOutputTokens = compactActive.model.maxOutputTokens,
        )
        val source = ContextComposer.compactSource(candidates, attachments, previousSummary)
        val summary = StringBuilder()
        var failure: String? = null
        var completion: ChatStreamEvent.Completed? = null
        val usageSession = usageRecorder?.start(
            UsageRequest(
                conversationId = conversationId,
                providerId = compactActive.provider.id,
                providerName = compactActive.provider.name,
                modelId = compactActive.model.id,
                modelApiName = compactActive.model.apiName,
                modelDisplayName = compactActive.model.displayName,
                protocol = compactActive.provider.protocol,
                requestKind = UsageKind.COMPACT,
            ),
        )
        try {
            clientFactory.clientFor(
                ProviderProtocol.fromId(compactActive.provider.protocol),
                compactActive.provider.allowInsecureTls,
                compactActive.provider.allowCleartext,
            ).streamChat(
                apiKey = compactActive.apiKey,
                baseUrl = compactActive.provider.baseUrl,
                model = compactActive.model.apiName,
                messages = listOf(
                    ChatApiMessage.Text("system", settings.compactPrompt),
                    ChatApiMessage.Text("user", source),
                ),
                tools = emptyList(),
                maxOutputTokens = compactActive.model.maxOutputTokens,
                streaming = compactActive.model.supportsStreaming,
                generation = generation,
            ).collect { event ->
                when (event) {
                    is ChatStreamEvent.Delta -> summary.append(event.text)
                    is ChatStreamEvent.Failed -> failure = event.message
                    is ChatStreamEvent.Completed -> completion = event
                    else -> Unit
                }
            }
            val error = failure
            if (error != null) {
                usageRecorder?.fail(usageSession, "REQUEST_FAILED")
                throw CompactException(error)
            }
            usageRecorder?.complete(usageSession, completion?.usage, completion?.finishReason)
        } catch (cancel: CancellationException) {
            usageRecorder?.stop(usageSession)
            throw cancel
        } catch (error: Exception) {
            if (failure == null) usageRecorder?.fail(usageSession, "REQUEST_EXCEPTION")
            throw error
        }
        val text = summary.toString().trim()
        if (text.isBlank()) throw CompactException("压缩模型没有返回摘要")
        val capsule = ContextCapsuleEntity(
            id = UUID.randomUUID().toString(),
            conversationId = conversationId,
            startMessageId = candidates.first().id,
            anchorMessageId = candidates.last().id,
            summary = text.take(20_000),
            sourceMessageCount = candidates.size,
            providerId = compactActive.provider.id,
            modelId = compactActive.model.id,
            createdAt = System.currentTimeMillis(),
        )
        repository.insertContextCapsule(capsule)
        existingCapsule?.let { repository.deleteContextCapsule(it.id) }
        return capsule
    }

    private suspend fun performClarifyAnalyze(
        conversationId: String,
        question: String,
        history: List<MessageEntity>,
        attachments: Map<String, List<AttachmentEntity>>,
        settings: ChatSettings,
    ): ClarifyAnalysis? {
        val active = withContext(Dispatchers.IO) {
            val dedicated = if (
                settings.clarifyProviderId.isNotBlank() && settings.clarifyModelId.isNotBlank()
            ) {
                providerRepository.resolveActive(settings.clarifyProviderId, settings.clarifyModelId)
            } else {
                null
            }
            dedicated ?: providerRepository.resolveForSend(conversationId)
        } ?: return null
        if (
            active.apiKey.isBlank() &&
            ProviderProtocol.fromId(active.provider.protocol) != ProviderProtocol.OPENAI
        ) {
            return null
        }
        if (
            NetworkSecurity.validateEndpoint(
                baseUrl = active.provider.baseUrl,
                allowCleartext = active.provider.allowCleartext,
            ) != null
        ) {
            return null
        }

        val maxQuestions = settings.clarifyMaxQuestions.coerceIn(
            ClarifyProtocol.MIN_QUESTIONS,
            ClarifyProtocol.MAX_QUESTIONS,
        )
        val prompt = buildString {
            append(ClarifyProtocol.buildPrompt(settings.clarifyPrompt, maxQuestions))
            if (ClarifyMode.normalize(settings.clarifyMode) == ClarifyMode.ALWAYS) {
                append("\n\n")
                append(ClarifyProtocol.ALWAYS_DIRECTIVE)
            }
        }
        val maxOutputTokens = active.model.maxOutputTokens.coerceAtLeast(1)
            .coerceAtMost(CLARIFY_MAX_OUTPUT_TOKENS)
        val generation = GenerationParams(
            temperature = 0.2f,
            maxOutputTokens = maxOutputTokens,
        )
        val usageSession = usageRecorder?.start(
            UsageRequest(
                conversationId = conversationId,
                providerId = active.provider.id,
                providerName = active.provider.name,
                modelId = active.model.id,
                modelApiName = active.model.apiName,
                modelDisplayName = active.model.displayName,
                protocol = active.provider.protocol,
                requestKind = UsageKind.CLARIFY,
            ),
        )
        val output = StringBuilder()
        var failure: String? = null
        var completion: ChatStreamEvent.Completed? = null
        try {
            withTimeout(CLARIFY_TIMEOUT_MS) {
                clientFactory.clientFor(
                    ProviderProtocol.fromId(active.provider.protocol),
                    active.provider.allowInsecureTls,
                    active.provider.allowCleartext,
                ).streamChat(
                    apiKey = active.apiKey,
                    baseUrl = active.provider.baseUrl,
                    model = active.model.apiName,
                    messages = listOf(
                        ChatApiMessage.Text("system", prompt),
                        ChatApiMessage.Text(
                            "user",
                            buildClarifyInput(history, attachments, question),
                        ),
                    ),
                    tools = emptyList(),
                    maxOutputTokens = maxOutputTokens,
                    streaming = active.model.supportsStreaming,
                    generation = generation,
                ).collect { event ->
                    when (event) {
                        is ChatStreamEvent.Delta -> output.append(event.text)
                        is ChatStreamEvent.Failed -> failure = event.message
                        is ChatStreamEvent.Completed -> completion = event
                        else -> Unit
                    }
                }
            }
        } catch (timeout: TimeoutCancellationException) {
            usageRecorder?.fail(usageSession, "TIMEOUT")
            return null
        } catch (cancel: CancellationException) {
            usageRecorder?.stop(usageSession)
            throw cancel
        } catch (error: Exception) {
            usageRecorder?.fail(usageSession, "REQUEST_EXCEPTION")
            return null
        }
        if (failure != null) {
            usageRecorder?.fail(usageSession, "REQUEST_FAILED")
            return null
        }
        usageRecorder?.complete(usageSession, completion?.usage, completion?.finishReason)
        val raw = output.toString().trim()
        if (raw.isBlank()) return null
        return ClarifyAnalysis(
            result = ClarifyProtocol.parse(raw, maxQuestions),
            providerId = active.provider.id,
            modelId = active.model.id,
        )
    }

    private fun buildClarifyInput(
        history: List<MessageEntity>,
        attachments: Map<String, List<AttachmentEntity>>,
        question: String,
    ): String {
        val recent = history
            .filter { it.role == MessageRole.USER || it.role == MessageRole.ASSISTANT }
            .takeLast(CLARIFY_CONTEXT_MESSAGES)
        return buildString {
            if (recent.isNotEmpty()) {
                append("最近对话（仅作判断依据，不要回答）：\n")
                recent.forEach { message ->
                    append(if (message.role == MessageRole.USER) "用户：" else "助手：")
                    append(message.content.trim().take(CLARIFY_CONTEXT_CLIP))
                    attachments[message.id].orEmpty().forEach { attachment ->
                        if (AttachmentKind.isImage(attachment.kind)) {
                            append("\n[图片：").append(attachment.fileName).append(']')
                        } else {
                            append("\n[文件：").append(attachment.fileName).append(']')
                            attachment.extractedText
                                ?.take(CLARIFY_ATTACHMENT_CLIP)
                                ?.takeIf { it.isNotBlank() }
                                ?.let { append('\n').append(it) }
                        }
                    }
                    append('\n')
                }
                append('\n')
            }
            append("用户最新问题：\n")
            append(question)
        }
    }

    private class CompactException(message: String) : IllegalStateException(message)

    private fun startStream(
        active: ActiveProvider,
        assistantId: String,
        conversationId: String,
        history: List<MessageEntity>,
        settings: ChatSettings,
        generationOverrides: GenerationOverrides? = null,
        mode: String,
        userQuestion: String,
        initialContent: String = "",
        initialReasoning: String = "",
        continuation: Boolean = false,
        preserveCitations: Boolean = false,
    ) {
        streamJob?.cancel()
        streamJob = viewModelScope.launch {
            val generation = GenerationParams.resolve(
                global = settings.generation,
                conversation = generationOverrides,
                modelMaxOutputTokens = active.model.maxOutputTokens,
            )
            val content = StringBuilder(initialContent)
            val reasoning = StringBuilder(initialReasoning)
            val searchContext = SearchContext()
            // R-14：历史来源独立编号（[hN]），与网页 / 地点的 [n] 互不干扰。
            val historyContext = HistorySourceContext()
            val mapReference = mapReferenceFromSettings(settings)
            var addedChars = 0
            var lastUiUpdateAt = 0L
            var lastReasoningUiUpdateAt = 0L
            var persistenceJob: Job? = null
            var runningUsage: UsageSession? = null
            // 流中途回报的用量：取消/异常时也要能记账，不能只依赖 Completed。
            var lastRoundUsage: TokenUsage? = null

            fun isVisibleStream(): Boolean =
                currentConversationId == conversationId &&
                    _state.value.streamingMessageId == assistantId

            try {
                persistenceJob = launch {
                    while (true) {
                        delay(STREAM_PERSIST_INTERVAL_MS)
                        if (content.isNotEmpty() || reasoning.isNotEmpty()) {
                            repository.updateAssistant(
                                messageId = assistantId,
                                content = content.toString(),
                                reasoning = reasoning.toString(),
                                status = MessageStatus.STREAMING,
                            )
                        }
                    }
                }
                val searchCredentials = providerRepository.deepSeekSearchCredentials()
                val messageAttachments = withContext(Dispatchers.IO) {
                    repository.getAttachments(conversationId).groupBy { it.messageId }
                }
                val clarificationBlocks = withContext(Dispatchers.IO) {
                    clarificationBlocksFor(history)
                }
                val expert = withContext(Dispatchers.IO) {
                    repository.getConversation(conversationId)?.expertId
                        ?.let { expertRepository.getExpert(it) }
                }
                // 一次发送内可能因自动压缩/溢出重试多次构建请求；图片只读一次、只编码一次。
                val preparedAttachmentCache = mutableMapOf<String, PreparedAttachment>()
                var built = buildApiMessages(
                    history = history,
                    mode = mode,
                    contextWindow = active.model.contextWindow,
                    maxOutputTokens = active.model.maxOutputTokens,
                    budgetEnabled = settings.contextBudgetEnabled,
                    budgetScale = 1f,
                    continuation = continuation,
                    attachments = messageAttachments,
                    supportsVision = active.model.supportsVision,
                    supportsTools = active.model.supportsTools,
                    expert = expert,
                    capsules = repository.getContextCapsules(conversationId),
                    recentToKeep = settings.compactRecentMessages,
                    clarificationBlocks = clarificationBlocks,
                    preparedAttachmentCache = preparedAttachmentCache,
                )
                val candidates = built.compactCandidates
                if (candidates.isNotEmpty() && settings.autoCompactEnabled && settings.contextBudgetEnabled) {
                    if (isVisibleStream()) _state.update { it.copy(isCompacting = true) }
                    try {
                        performCompact(
                            conversationId = conversationId,
                            active = active,
                            candidates = candidates,
                            attachments = messageAttachments,
                            settings = settings,
                            generationOverrides = generationOverrides,
                            previousSummary = built.capsule?.summary,
                        )
                        built = buildApiMessages(
                            history = history,
                            mode = mode,
                            contextWindow = active.model.contextWindow,
                            maxOutputTokens = active.model.maxOutputTokens,
                            budgetEnabled = settings.contextBudgetEnabled,
                            continuation = continuation,
                            attachments = messageAttachments,
                            supportsVision = active.model.supportsVision,
                            supportsTools = active.model.supportsTools,
                            expert = expert,
                            capsules = repository.getContextCapsules(conversationId),
                            recentToKeep = settings.compactRecentMessages,
                            clarificationBlocks = clarificationBlocks,
                            preparedAttachmentCache = preparedAttachmentCache,
                        )
                        if (isVisibleStream()) {
                            _state.update { it.copy(compactNotice = "已压缩 ${candidates.size} 条消息") }
                        }
                    } catch (error: Exception) {
                        if (error is CancellationException) throw error
                        if (isVisibleStream()) {
                            _state.update {
                                it.copy(compactNotice = "上下文压缩失败，已使用普通裁剪")
                            }
                        }
                    } finally {
                        if (isVisibleStream()) _state.update { it.copy(isCompacting = false) }
                    }
                }
                if (built.usage.exceedsModelContext) {
                    val message = "当前消息超出模型上下文，请缩短问题、移除附件或新建会话"
                    withContext(NonCancellable) {
                        repository.updateAssistant(
                            messageId = assistantId,
                            content = content.toString(),
                            reasoning = reasoning.toString(),
                            status = MessageStatus.FAILED,
                            error = message,
                        )
                    }
                    if (isVisibleStream()) _state.update { it.copy(error = message) }
                    return@launch
                }
                var apiMessages = built.messages
                var failure: String? = null
                var searchFailed = false
                var historySearchFailed = false
                var toolRounds = 0
                var overflowRetried = false

                if (isVisibleStream()) {
                    _state.update {
                        it.copy(
                            omittedMessages = built.omitted,
                            compactedMessages = built.compacted,
                            contextUsage = built.usage,
                        )
                    }
                }

                while (true) {
                    val roundsLeft = toolRounds < MAX_TOOL_ROUNDS
                    val allowTools = expertAllowsSearch(expert) &&
                        SearchMode.isOn(mode) &&
                        active.model.supportsTools &&
                        roundsLeft
                    // R-14：历史检索只受设置开关与模型能力约束，与网页 / 地图开关、专家规则无关；
                    // 轮次与其它工具共享 MAX_TOOL_ROUNDS。开关实时读取，回答进行中关闭后
                    // 下一轮就不再声明该工具（见 FR-R14 §6）。
                    val allowHistory = _state.value.settings.historySearchEnabled &&
                        active.model.supportsTools &&
                        roundsLeft
                    val tools = buildList {
                        if (allowTools) add(WEB_SEARCH_TOOL)
                        if (allowTools && MapCapability.isEnabled && expertAllowsMap(expert) && settings.amapPrivacyAgreed) {
                            add(MAP_SEARCH_TOOL)
                            add(ROUTE_PLAN_TOOL)
                            add(GEOCODE_TOOL)
                        }
                        if (allowHistory) add(HISTORY_SEARCH_TOOL)
                    }
                    val provider = active.provider
                    val endpointError = NetworkSecurity.validateEndpoint(
                        baseUrl = provider.baseUrl,
                        allowCleartext = provider.allowCleartext,
                    )
                    if (endpointError != null) {
                        failure = endpointError
                        break
                    }
                    val client = clientFactory.clientFor(
                        protocol = ProviderProtocol.fromId(provider.protocol),
                        allowInsecureTls = provider.allowInsecureTls,
                        allowCleartext = provider.allowCleartext,
                    )

                    val roundContent = StringBuilder()
                    val roundReasoningItems = mutableListOf<JsonObject>()
                    var calls: List<ToolCall> = emptyList()
                    var roundFailure: String? = null
                    var completion: ChatStreamEvent.Completed? = null
                    var roundFirstTokenAt: Long? = null
                    lastRoundUsage = null
                    runningUsage = usageRecorder?.start(
                        UsageRequest(
                            conversationId = conversationId,
                            messageId = assistantId,
                            providerId = provider.id,
                            providerName = provider.name,
                            modelId = active.model.id,
                            modelApiName = active.model.apiName,
                            modelDisplayName = active.model.displayName,
                            protocol = provider.protocol,
                            requestKind = if (continuation) UsageKind.CONTINUE else UsageKind.CHAT,
                        ),
                    )

                    client.streamChat(
                        apiKey = active.apiKey,
                        baseUrl = provider.baseUrl,
                        model = active.model.apiName,
                        messages = apiMessages,
                        tools = tools,
                        maxOutputTokens = active.model.maxOutputTokens,
                        streaming = active.model.supportsStreaming,
                        generation = generation,
                    ).collect { event ->
                        when (event) {
                            is ChatStreamEvent.Delta -> {
                                if (roundFirstTokenAt == null) {
                                    roundFirstTokenAt = System.currentTimeMillis()
                                }
                                content.append(event.text)
                                addedChars += event.text.length
                                roundContent.append(event.text)
                                val now = System.currentTimeMillis()
                                if (
                                    settings.streamingEnabled &&
                                    isVisibleStream() &&
                                    now - lastUiUpdateAt >= STREAM_UI_INTERVAL_MS
                                ) {
                                    _state.update { it.copy(streamingContent = content.toString()) }
                                    lastUiUpdateAt = now
                                }
                            }

                            is ChatStreamEvent.Reasoning -> {
                                if (roundFirstTokenAt == null) {
                                    roundFirstTokenAt = System.currentTimeMillis()
                                }
                                reasoning.append(event.text)
                                val now = System.currentTimeMillis()
                                if (
                                    settings.streamingEnabled &&
                                    isVisibleStream() &&
                                    now - lastReasoningUiUpdateAt >= STREAM_UI_INTERVAL_MS
                                ) {
                                    _state.update { it.copy(streamingReasoning = reasoning.toString()) }
                                    lastReasoningUiUpdateAt = now
                                }
                            }

                            is ChatStreamEvent.ReasoningItem -> roundReasoningItems += event.item
                            is ChatStreamEvent.ToolCallsReady -> calls = event.calls
                            is ChatStreamEvent.UsageUpdated -> {
                                lastRoundUsage = event.usage
                                usageRecorder?.updateUsage(runningUsage, event.usage)
                            }
                            is ChatStreamEvent.Failed -> roundFailure = event.message
                            is ChatStreamEvent.Completed -> completion = event
                        }
                    }
                    if (roundFailure == null) {
                        usageRecorder?.complete(
                            runningUsage,
                            completion?.usage,
                            completion?.finishReason,
                            roundFirstTokenAt,
                        )
                    } else {
                        usageRecorder?.updateUsage(runningUsage, lastRoundUsage)
                        usageRecorder?.fail(runningUsage, "REQUEST_FAILED")
                    }
                    runningUsage = null

                    if (roundFailure != null) {
                        val canRetry = !overflowRetried &&
                            toolRounds == 0 &&
                            addedChars == 0 &&
                            ContextOverflow.isOverflow(roundFailure)
                        if (canRetry) {
                            overflowRetried = true
                            val retry = buildApiMessages(
                                history = history,
                                mode = mode,
                                contextWindow = active.model.contextWindow,
                                maxOutputTokens = active.model.maxOutputTokens,
                                budgetEnabled = true,
                                budgetScale = 0.5f,
                                continuation = continuation,
                                attachments = messageAttachments,
                                supportsVision = active.model.supportsVision,
                                supportsTools = active.model.supportsTools,
                                minKeep = 1,
                                expert = expert,
                                capsules = repository.getContextCapsules(conversationId),
                                recentToKeep = settings.compactRecentMessages,
                                clarificationBlocks = clarificationBlocks,
                                preparedAttachmentCache = preparedAttachmentCache,
                            )
                            if (retry.usage.exceedsModelContext) {
                                failure = "上下文过长，已省略较早消息仍超出模型窗口；请缩短问题、移除附件或新建会话"
                                break
                            }
                            apiMessages = retry.messages
                            if (isVisibleStream()) {
                                _state.update {
                                    it.copy(
                                        omittedMessages = retry.omitted,
                                        contextUsage = retry.usage,
                                    )
                                }
                            }
                            continue
                        }
                        failure = if (ContextOverflow.isOverflow(roundFailure)) {
                            "上下文过长，请新建会话或缩短问题"
                        } else {
                            roundFailure
                        }
                        break
                    }
                    if (calls.isEmpty()) break
                    // 声明了哪些工具就只能用哪些：[roundsLeft] 只用来停止继续声明工具，
                    // 不参与「是否合法」判定 —— 否则第 4 轮会误报「模型请求了当前不可用的工具」，
                    // 而这里的约定文案是「本轮工具调用次数已达上限」。
                    if (calls.any { it.name != HISTORY_SEARCH_NAME } && !allowTools) {
                        failure = if (!roundsLeft) {
                            TOOL_ROUNDS_EXCEEDED
                        } else {
                            "模型请求了当前不可用的工具"
                        }
                        break
                    }
                    if (calls.any { it.name == HISTORY_SEARCH_NAME } && !allowHistory) {
                        failure = if (!roundsLeft) {
                            TOOL_ROUNDS_EXCEEDED
                        } else {
                            "模型请求了当前不可用的工具"
                        }
                        break
                    }

                    apiMessages += ChatApiMessage.Assistant(
                        content = roundContent.toString().ifBlank { null },
                        toolCalls = calls,
                        reasoningItems = roundReasoningItems,
                    )

                    if (isVisibleStream()) _state.update { it.copy(isSearching = true) }
                    val execution = executeToolCalls(
                        calls = calls,
                        userQuestion = userQuestion,
                        settings = settings,
                        credentials = searchCredentials,
                        context = searchContext,
                        historyContext = historyContext,
                        conversationId = conversationId,
                        mapKey = BuildConfig.AMAP_WEB_KEY,
                        mapReference = mapReference,
                    )
                    if (isVisibleStream()) _state.update { it.copy(isSearching = false) }

                    if (execution.searchFailed) searchFailed = true
                    if (execution.historyFailed) historySearchFailed = true
                    apiMessages += execution.messages
                    toolRounds++
                }

                if (failure == null && addedChars == 0) {
                    failure = "没有收到回复，请重试"
                }

                val status = if (failure == null) MessageStatus.COMPLETED else MessageStatus.FAILED
                withContext(NonCancellable) {
                    if (!preserveCitations) {
                        repository.replaceCitations(
                            assistantId,
                            buildCitations(
                                assistantId,
                                searchContext.cited(content.toString()),
                                historyContext.cited(content.toString()),
                            ),
                        )
                    }
                    repository.updateAssistant(
                        messageId = assistantId,
                        content = content.toString(),
                        reasoning = reasoning.toString(),
                        status = status,
                        error = failure,
                    )
                }

                if (isVisibleStream()) {
                    if (!settings.streamingEnabled) {
                        _state.update {
                            it.copy(
                                streamingContent = content.toString(),
                                streamingReasoning = reasoning.toString(),
                            )
                        }
                    }
                    if (failure != null) _state.update { it.copy(error = failure) }
                    if (searchFailed) {
                        _state.update {
                            it.copy(searchNotice = "搜索暂时不可用，已基于已有知识回答")
                        }
                    }
                    // R-14：历史检索是本地查询，失败时给「无法检索历史」的说明，
                    // 不能借用网页搜索的文案（否则用户会以为搜索服务商出了问题）。
                    if (historySearchFailed) {
                        _state.update {
                            it.copy(searchNotice = "历史检索暂时不可用，已基于当前对话回答")
                        }
                    }
                }
            } catch (cancel: CancellationException) {
                withContext(NonCancellable) {
                    usageRecorder?.updateUsage(runningUsage, lastRoundUsage)
                    usageRecorder?.stop(runningUsage)
                    runningUsage = null
                    if (!preserveCitations) {
                        repository.replaceCitations(
                            assistantId,
                            buildCitations(
                                assistantId,
                                searchContext.cited(content.toString()),
                                historyContext.cited(content.toString()),
                            ),
                        )
                    }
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
                    usageRecorder?.updateUsage(runningUsage, lastRoundUsage)
                    usageRecorder?.fail(runningUsage, "REQUEST_EXCEPTION")
                    runningUsage = null
                    if (!preserveCitations) {
                        repository.replaceCitations(
                            assistantId,
                            buildCitations(
                                assistantId,
                                searchContext.cited(content.toString()),
                                historyContext.cited(content.toString()),
                            ),
                        )
                    }
                    repository.updateAssistant(
                        messageId = assistantId,
                        content = content.toString(),
                        reasoning = reasoning.toString(),
                        status = MessageStatus.FAILED,
                        error = error.message,
                    )
                }
                if (currentConversationId == conversationId) {
                    _state.update { it.copy(error = error.message ?: "生成失败") }
                }
            } finally {
                persistenceJob?.cancel()
                if (streamJob == kotlin.coroutines.coroutineContext.job) {
                    streamJob = null
                    _state.update {
                        it.copy(
                            isStreaming = false,
                            isSearching = false,
                            isCompacting = false,
                            streamingMessageId = null,
                            streamingContent = "",
                            streamingReasoning = "",
                        )
                    }
                    refreshContextUsage(0)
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
        historyContext: HistorySourceContext,
        conversationId: String,
        mapKey: String,
        mapReference: MapReference?,
    ): ToolExecution {
        val supported = calls.filter {
            it.name == WEB_SEARCH_NAME ||
                it.name == MAP_SEARCH_NAME ||
                it.name == ROUTE_PLAN_NAME ||
                it.name == GEOCODE_NAME ||
                it.name == HISTORY_SEARCH_NAME
        }
        if (supported.isEmpty()) {
            return ToolExecution(
                messages = calls.map {
                    ChatApiMessage.Tool(it.id, it.name, "不支持的工具：${it.name}")
                },
                searchFailed = false,
            )
        }

        val bodiesByCallId = mutableMapOf<String, String>()
        var anySuccess = false
        var anyAttempted = false
        // R-14：网页 / 地图与历史检索的失败分开统计，前端提示与文案互不串台。
        var remoteFailed = false
        var historyFailed = false

        val webCalls = supported
            .filter { it.name == WEB_SEARCH_NAME }
            .take(MAX_QUERIES_PER_ROUND)
        if (webCalls.isNotEmpty()) {
            anyAttempted = true
            val webResult = executeWebSearch(webCalls, userQuestion, settings, credentials, context)
            bodiesByCallId += webResult.bodies
            anySuccess = anySuccess || webResult.anySuccess
            remoteFailed = remoteFailed || !webResult.anySuccess
        }

        val mapCalls = supported
            .filter { it.name == MAP_SEARCH_NAME }
            .take(MAX_QUERIES_PER_ROUND)
        if (mapCalls.isNotEmpty()) {
            anyAttempted = true
            if (!settings.amapPrivacyAgreed) {
                bodiesByCallId += mapCalls.associate { it.id to MAP_PRIVACY_REQUIRED }
                remoteFailed = true
            } else {
                val mapResult = executeMapSearch(mapCalls, userQuestion, mapKey, mapReference, context)
                bodiesByCallId += mapResult.bodies
                anySuccess = anySuccess || mapResult.anySuccess
                remoteFailed = remoteFailed || !mapResult.anySuccess
            }
        }

        val routeCalls = supported
            .filter { it.name == ROUTE_PLAN_NAME }
            .take(MAX_QUERIES_PER_ROUND)
        if (routeCalls.isNotEmpty()) {
            anyAttempted = true
            if (!settings.amapPrivacyAgreed) {
                bodiesByCallId += routeCalls.associate { it.id to MAP_PRIVACY_REQUIRED }
                remoteFailed = true
            } else {
                val routeResult = executeRoutePlan(routeCalls, mapKey, context)
                bodiesByCallId += routeResult.bodies
                anySuccess = anySuccess || routeResult.anySuccess
                remoteFailed = remoteFailed || !routeResult.anySuccess
            }
        }

        val geocodeCalls = supported
            .filter { it.name == GEOCODE_NAME }
            .take(MAX_QUERIES_PER_ROUND)
        if (geocodeCalls.isNotEmpty()) {
            anyAttempted = true
            if (!settings.amapPrivacyAgreed) {
                bodiesByCallId += geocodeCalls.associate { it.id to MAP_PRIVACY_REQUIRED }
                remoteFailed = true
            } else {
                val geocodeResult = executeGeocode(geocodeCalls, mapKey, context)
                bodiesByCallId += geocodeResult.bodies
                anySuccess = anySuccess || geocodeResult.anySuccess
                remoteFailed = remoteFailed || !geocodeResult.anySuccess
            }
        }

        // R-14：每轮最多 2 条历史查询，与其它工具共享轮次计数。
        val historyCalls = supported
            .filter { it.name == HISTORY_SEARCH_NAME }
            .take(HistorySearch.MAX_QUERIES_PER_ROUND)
        if (historyCalls.isNotEmpty()) {
            anyAttempted = true
            val historyResult = executeHistorySearch(historyCalls, conversationId, historyContext)
            bodiesByCallId += historyResult.bodies
            anySuccess = anySuccess || historyResult.anySuccess
            historyFailed = historyFailed || historyResult.historyFailed
        }

        if (!anyAttempted) {
            return ToolExecution(
                messages = calls.map {
                    ChatApiMessage.Tool(it.id, it.name, TOOL_ROUNDS_EXCEEDED)
                },
                searchFailed = false,
            )
        }

        val executedIds = supported.map { it.id }.toSet()
        val messages = calls.map { call ->
            val fallback = if (call.id in executedIds) {
                TOOL_ROUNDS_EXCEEDED
            } else {
                "不支持的工具：${call.name}"
            }
            ChatApiMessage.Tool(
                toolCallId = call.id,
                name = call.name,
                content = bodiesByCallId[call.id] ?: fallback,
            )
        }

        return ToolExecution(
            messages = messages,
            searchFailed = remoteFailed,
            historyFailed = historyFailed,
        )
    }

    private data class ToolRoundResult(
        val bodies: Map<String, String>,
        val anySuccess: Boolean,
        /** R-14：只有历史检索会置位，供上层单独提示。 */
        val historyFailed: Boolean = false,
    )

    private suspend fun executeWebSearch(
        calls: List<ToolCall>,
        userQuestion: String,
        settings: ChatSettings,
        credentials: SearchCredentials,
        context: SearchContext,
    ): ToolRoundResult {
        if (!settings.isSearchProviderAvailable(settings.searchKind)) {
            return ToolRoundResult(
                bodies = calls.associate {
                    it.id to "search_unavailable: 搜索提供商已禁用或未配置，请基于已有知识回答。"
                },
                anySuccess = false,
            )
        }

        val config = SearchConfig(
            kind = settings.searchKind,
            deepSeekApiKey = settings.deepSeekSearchKey.ifBlank { credentials.apiKey },
            deepSeekBaseUrl = settings.deepSeekSearchBaseUrl.ifBlank { credentials.baseUrl },
            bochaApiKey = settings.bochaApiKey,
            bochaBaseUrl = settings.bochaBaseUrl,
            count = settings.searchCount,
            fetchContent = settings.fetchContent,
            timeoutMs = settings.searchTimeoutMs.toLong(),
            freshness = settings.bochaFreshness,
        )

        val queries = calls.map { call ->
            extractQuery(call.arguments) ?: userQuestion.take(120)
        }

        val outcomes = coroutineScope {
            queries.map { query ->
                async { searchService.search(config, query, userQuestion) }
            }.awaitAll()
        }

        var anySuccess = false
        val perCall = calls.indices.map { index ->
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
            val fetched = searchService.fetchTop(config, newEntries.map { it.source as SourceItem.Web }.map { it.result })
            if (fetched.isNotEmpty()) context.applyContent(fetched)
        }

        val maxChars = if (settings.fetchContent) 12_000 else 6_000
        val bodies = calls.indices.associate { index ->
            val call = calls[index]
            val body = when (val outcome = outcomes[index]) {
                is SearchOutcome.Failed -> "search_unavailable: ${outcome.message}"
                is SearchOutcome.Success -> context.format(perCall[index], maxChars)
            }
            call.id to body
        }
        return ToolRoundResult(bodies, anySuccess)
    }

    private suspend fun executeMapSearch(
        calls: List<ToolCall>,
        userQuestion: String,
        mapKey: String,
        mapReference: MapReference?,
        context: SearchContext,
    ): ToolRoundResult {
        if (mapKey.isBlank()) {
            return ToolRoundResult(
                bodies = calls.associate {
                    it.id to "map_unavailable: 地图服务未配置，请基于已有知识回答。"
                },
                anySuccess = false,
            )
        }

        val requests = calls.map { call -> parseMapRequest(call.arguments, userQuestion, mapReference) }
        val outcomes = coroutineScope {
            requests.map { request ->
                async {
                    val around = request.around
                    if (around != null) {
                        amapWebClient.searchAround(
                            apiKey = mapKey,
                            latitude = around.latitude,
                            longitude = around.longitude,
                            radiusMeters = around.radiusMeters,
                            keywords = request.query,
                        )
                    } else {
                        amapWebClient.searchPlaces(
                            apiKey = mapKey,
                            keywords = request.query,
                            city = request.city ?: mapReference?.city,
                        )
                    }
                }
            }.awaitAll()
        }

        var anySuccess = false
        val indexed = calls.indices.map { index ->
            when (val outcome = outcomes[index]) {
                is MapOutcome.Success -> {
                    if (outcome.value.isNotEmpty()) anySuccess = true
                    context.registerPlaces(outcome.value)
                }
                is MapOutcome.Failed -> emptyList()
            }
        }

        val bodies = calls.indices.associate { index ->
            val call = calls[index]
            val body = when (val outcome = outcomes[index]) {
                is MapOutcome.Failed -> "map_unavailable: ${outcome.message}"
                is MapOutcome.Success -> context.format(indexed[index], MAP_MAX_CHARS)
            }
            call.id to body
        }
        return ToolRoundResult(bodies, anySuccess)
    }

    private suspend fun executeRoutePlan(
        calls: List<ToolCall>,
        mapKey: String,
        context: SearchContext,
    ): ToolRoundResult {
        if (mapKey.isBlank()) {
            return ToolRoundResult(
                bodies = calls.associate {
                    it.id to "map_unavailable: 地图服务未配置，请基于已有知识回答。"
                },
                anySuccess = false,
            )
        }

        val requests = calls.map { call -> parseRouteRequest(call.arguments) }
        val outcomes = coroutineScope {
            requests.map { request ->
                async {
                    if (request == null) {
                        MapOutcome.Failed("路线参数不完整，需要起终点坐标")
                    } else if (request.mode == MapRouteMode.TRANSIT && request.city.isNullOrBlank()) {
                        // city 是公交接口的必填参数：缺城市直接回给模型，不发起请求。
                        MapOutcome.Failed(TRANSIT_CITY_REQUIRED)
                    } else {
                        amapWebClient.route(
                            apiKey = mapKey,
                            origin = request.origin,
                            destination = request.destination,
                            mode = request.mode,
                            city = request.city,
                        )
                    }
                }
            }.awaitAll()
        }

        var anySuccess = false
        val indexed = outcomes.map { outcome ->
            when (outcome) {
                is MapOutcome.Success -> {
                    anySuccess = true
                    context.registerRoute(outcome.value.snapshot)
                }
                is MapOutcome.Failed -> emptyList()
            }
        }

        val bodies = calls.indices.associate { index ->
            val call = calls[index]
            val body = when (val outcome = outcomes[index]) {
                is MapOutcome.Failed -> "map_unavailable: ${outcome.message}"
                is MapOutcome.Success -> context.format(indexed[index], MAP_MAX_CHARS)
            }
            call.id to body
        }
        return ToolRoundResult(bodies, anySuccess)
    }

    private suspend fun executeGeocode(
        calls: List<ToolCall>,
        mapKey: String,
        context: SearchContext,
    ): ToolRoundResult {
        if (mapKey.isBlank()) {
            return ToolRoundResult(
                bodies = calls.associate {
                    it.id to "map_unavailable: 地图服务未配置，请基于已有知识回答。"
                },
                anySuccess = false,
            )
        }

        val requests = calls.map { call -> parseGeocodeRequest(call.arguments) }
        val outcomes = coroutineScope {
            requests.map { request ->
                async {
                    val address = request?.address
                    val latitude = request?.latitude
                    val longitude = request?.longitude
                    when {
                        address != null -> amapWebClient.geocode(
                            apiKey = mapKey,
                            address = address,
                            city = request.city,
                        )
                        latitude != null && longitude != null -> amapWebClient.reverseGeocode(
                            apiKey = mapKey,
                            latitude = latitude,
                            longitude = longitude,
                        )
                        else -> MapOutcome.Failed("地理编码参数不完整，需要地址或经纬度")
                    }
                }
            }.awaitAll()
        }

        var anySuccess = false
        val indexed = outcomes.map { outcome ->
            when (outcome) {
                is MapOutcome.Success -> {
                    anySuccess = true
                    context.registerGeocode(outcome.value)
                }
                is MapOutcome.Failed -> emptyList()
            }
        }

        val bodies = calls.indices.associate { index ->
            val call = calls[index]
            val body = when (val outcome = outcomes[index]) {
                is MapOutcome.Failed -> "map_unavailable: ${outcome.message}"
                is MapOutcome.Success -> context.format(indexed[index], MAP_MAX_CHARS)
            }
            call.id to body
        }
        return ToolRoundResult(bodies, anySuccess)
    }

    /**
     * R-14：执行 `history_search`。
     *
     * 参数非法回 `history_invalid`；查询失败 / 超时回 `history_unavailable`（不中断回答）；
     * 无结果回 `history_empty`（不是错误，不触发「搜索暂时不可用」提示）。命中结果按注册表
     * 的真实编号包进 `<history_results>`，不包含消息 ID、路径或 Key。
     */
    private suspend fun executeHistorySearch(
        calls: List<ToolCall>,
        conversationId: String,
        context: HistorySourceContext,
    ): ToolRoundResult {
        var anySuccess = false
        var anyFailure = false
        val bodies = calls.associate { call ->
            val request = parseHistorySearchRequest(call.arguments)
            if (request == null) {
                anyFailure = true
                return@associate call.id to "history_invalid: 参数不完整"
            }
            val outcome = HistorySearch.query {
                withContext(Dispatchers.IO) {
                    repository.searchHistoryMessages(conversationId, request.query)
                }
            }
            val body = when (outcome) {
                is HistoryQueryResult.Unavailable -> {
                    anyFailure = true
                    "history_unavailable: 历史检索暂时不可用"
                }

                is HistoryQueryResult.Hit -> {
                    val hits = HistorySearch.select(outcome.value, request.query, request.limit)
                    if (hits.isEmpty()) {
                        anySuccess = true
                        "history_empty: 没有找到相关历史"
                    } else {
                        anySuccess = true
                        val registered = context.register(hits)
                        HistorySearch.formatIndexedResults(registered)
                    }
                }
            }
            call.id to body
        }
        return ToolRoundResult(bodies, anySuccess, historyFailed = anyFailure && !anySuccess)
    }

    private fun parseRouteRequest(arguments: String): RouteRequest? {
        val root = runCatching { json.parseToJsonElement(arguments).jsonObject }.getOrNull() ?: return null
        val origin = root["origin"]?.let { parseRoutePoint(it) } ?: return null
        val destination = root["destination"]?.let { parseRoutePoint(it) } ?: return null
        val mode = MapRouteMode.fromId(
            root["mode"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() },
        )
        // 只有公交用到 city，其它模式解析出来也会被忽略。
        val city = root["city"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        return RouteRequest(origin, destination, mode, city)
    }

    private fun parseRoutePoint(element: JsonElement): MapPlace? {
        val obj = runCatching { element.jsonObject }.getOrNull() ?: return null
        val lat = obj["latitude"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull() ?: return null
        val lng = obj["longitude"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull() ?: return null
        val name = obj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        return MapPlace(
            id = "",
            name = name.ifBlank { "%.4f,%.4f".format(lat, lng) },
            latitude = lat,
            longitude = lng,
        )
    }

    private fun parseMapRequest(
        arguments: String,
        userQuestion: String,
        reference: MapReference?,
    ): MapRequest {
        val root = runCatching { json.parseToJsonElement(arguments).jsonObject }.getOrNull()
        val query = root?.get("query")?.jsonPrimitive?.contentOrNull?.trim()
            .orEmpty()
            .ifBlank { userQuestion.take(60) }
        val city = root?.get("city")?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        val around = root?.get("around")?.let { element ->
            runCatching { element.jsonObject }.getOrNull()
        }?.let { obj ->
            val lat = obj["latitude"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
            val lng = obj["longitude"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
            if (lat == null || lng == null) return@let null
            val radius = obj["radius"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: MAP_DEFAULT_RADIUS
            MapAround(lat, lng, radius)
        }
        return MapRequest(query, city, around)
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
        cited: List<IndexedSource>,
        historyCited: List<IndexedHistoryHit> = emptyList(),
    ): List<CitationEntity> {
        val webAndMap = cited.map { (index, source) ->
            when (source) {
                is SourceItem.Web -> CitationEntity(
                    id = UUID.randomUUID().toString(),
                    messageId = messageId,
                    idx = index,
                    title = source.title.ifBlank { source.url },
                    url = source.url,
                    domain = source.result.domain.ifBlank { null },
                    snippet = source.excerpt.take(320).ifBlank { null },
                    provider = source.providerId,
                )

                is SourceItem.Place -> CitationEntity(
                    id = UUID.randomUUID().toString(),
                    messageId = messageId,
                    idx = index,
                    title = source.place.name.ifBlank { source.url },
                    url = source.url,
                    domain = source.place.provider.label,
                    snippet = source.excerpt.take(320).ifBlank { null },
                    provider = source.providerId,
                    kind = CitationKind.PLACE,
                    latitude = source.place.latitude,
                    longitude = source.place.longitude,
                    address = source.place.address.ifBlank { null },
                    distanceMeters = source.place.distanceMeters,
                )

                is SourceItem.Route -> CitationEntity(
                    id = UUID.randomUUID().toString(),
                    messageId = messageId,
                    idx = index,
                    title = source.title,
                    url = source.url,
                    domain = "高德地图",
                    snippet = source.excerpt.take(320).ifBlank { null },
                    provider = source.providerId,
                    kind = CitationKind.ROUTE,
                    routeJson = runCatching {
                        json.encodeToString(source.route)
                    }.getOrNull(),
                )
            }
        }
        // R-14：历史来源编号独立（idx 1..10），url 为空、无域名，凭 sourceConversationId /
        // sourceMessageId 跳转；标题与会话 / 时间 / 角色都是写入时的快照。
        val history = historyCited.map { (index, hit) ->
            CitationEntity(
                id = UUID.randomUUID().toString(),
                messageId = messageId,
                idx = index,
                title = hit.conversationTitle,
                url = "",
                domain = null,
                snippet = HistoryCitationText.snippet(hit),
                provider = HISTORY_PROVIDER,
                kind = CitationKind.HISTORY,
                sourceConversationId = hit.conversationId,
                sourceMessageId = hit.messageId,
            )
        }
        return webAndMap + history
    }

    fun stop() {
        streamJob?.cancel()
        compactJob?.cancel()
        if (_state.value.clarifyPhase == ClarifyPhase.ANALYZING) {
            cancelClarification()
        }
    }

    fun compactNow() {
        if (_state.value.clarifyPhase != ClarifyPhase.IDLE) return
        startCompactJob(null)
    }

    fun recompactCapsule(id: String) {
        viewModelScope.launch {
            val capsule = repository.getContextCapsule(id)
            if (capsule != null) startCompactJob(capsule)
        }
    }

    fun deleteContextCapsule(id: String) {
        viewModelScope.launch {
            repository.deleteContextCapsule(id)
        }
    }

    fun clearCompactNotice() {
        _state.update { it.copy(compactNotice = null) }
    }

    private fun startCompactJob(existingCapsule: ContextCapsuleEntity?) {
        val snapshot = _state.value
        if (snapshot.isStreaming || snapshot.isCompacting) return
        if (snapshot.clarifyPhase != ClarifyPhase.IDLE) return
        val conversationId = snapshot.conversationId ?: return
        compactJob = viewModelScope.launch {
            _state.update { it.copy(isCompacting = true, compactNotice = null) }
            try {
                val active = withContext(Dispatchers.IO) {
                    providerRepository.resolveForSend(conversationId)
                } ?: throw CompactException("请先在设置中添加并启用模型")
                val history = repository.getMessages(conversationId)
                val attachments = withContext(Dispatchers.IO) {
                    repository.getAttachments(conversationId).groupBy { it.messageId }
                }
                var built: BuiltContext? = null
                val candidates = if (existingCapsule != null) {
                    val anchor = history.indexOfFirst { it.id == existingCapsule.anchorMessageId }
                    if (anchor < 0) throw CompactException("当前分支不包含此摘要")
                    history.take(anchor + 1)
                } else {
                    val builtContext = buildApiMessages(
                        history = history,
                        mode = snapshot.searchMode,
                        contextWindow = active.model.contextWindow,
                        maxOutputTokens = active.model.maxOutputTokens,
                        budgetEnabled = true,
                        attachments = attachments,
                        supportsVision = active.model.supportsVision,
                        supportsTools = active.model.supportsTools,
                        expert = snapshot.activeExpert,
                        capsules = repository.getContextCapsules(conversationId),
                        recentToKeep = snapshot.settings.compactRecentMessages,
                        forceCompact = true,
                    )
                    built = builtContext
                    builtContext.compactCandidates
                }
                performCompact(
                    conversationId = conversationId,
                    active = active,
                    candidates = candidates,
                    attachments = attachments,
                    settings = snapshot.settings,
                    generationOverrides = snapshot.generationOverrides,
                    previousSummary = if (existingCapsule == null) built?.capsule?.summary else null,
                    existingCapsule = existingCapsule,
                )
                _state.update { it.copy(compactNotice = "已压缩 ${candidates.size} 条消息") }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _state.update { it.copy(compactNotice = error.message ?: "上下文压缩失败") }
            } finally {
                compactJob = null
                _state.update { it.copy(isCompacting = false) }
            }
        }
    }

    fun switchBranch(messageId: String) {
        if (_state.value.isStreaming || _state.value.clarifyPhase != ClarifyPhase.IDLE) return
        val conversationId = _state.value.conversationId ?: return
        viewModelScope.launch {
            repository.activateBranch(conversationId, messageId)
        }
    }

    fun regenerate(assistantId: String) {
        regenerateInternal(assistantId)
    }

    /**
     * R-12：重写一条助手回答。`switchModel` 已在写库完成后调用，因此这里解析到的就是会话新模型；
     * 以原助手消息的 `parentId` 创建同级占位，原回答与后续分支完整保留。
     */
    private fun regenerateInternal(assistantId: String) {
        val snapshot = _state.value
        if (snapshot.isStreaming || snapshot.clarifyPhase != ClarifyPhase.IDLE) return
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

            val assistant = repository.addAssistantPlaceholder(
                conversationId = conversationId,
                parentId = allMessages[index].parentId,
            )

            _state.update {
                it.copy(
                    streamingMessageId = assistant.id,
                    streamingContent = "",
                    streamingReasoning = "",
                    isStreaming = true,
                    isSearching = false,
                    error = null,
                    searchNotice = null,
                    activeProvider = active.provider,
                    activeModel = active.model,
                        activeServiceReady = isServiceReady(active),
                    omittedMessages = 0,
                )
            }
            startStream(
                active = active,
                assistantId = assistant.id,
                conversationId = conversationId,
                history = history,
                settings = snapshot.settings,
                mode = snapshot.searchMode,
                userQuestion = userQuestion,
            )
        }
    }

    fun toggleSearch() {
        setSearchMode(SearchMode.next(_state.value.searchMode))
    }

    fun setSearchMode(mode: String) {
        val normalized = SearchMode.normalize(mode)
        if (SearchMode.isOn(normalized)) {
            val settings = _state.value.settings
            val resolved = settings.resolveSearchProvider()
            if (resolved == null) {
                _state.update {
                    it.copy(
                        searchMode = SearchMode.OFF,
                        error = "请先在设置中启用搜索提供商",
                    )
                }
                currentConversationId?.let { conversationId ->
                    viewModelScope.launch {
                        repository.updateSearchMode(conversationId, SearchMode.OFF)
                    }
                }
                return
            }
            if (resolved.id != settings.searchProvider) {
                _state.update {
                    it.copy(settings = it.settings.copy(searchProvider = resolved.id))
                }
                viewModelScope.launch {
                    withContext(Dispatchers.IO) {
                        settingsStore.searchProvider = resolved.id
                    }
                }
            }
        }
        _state.update { it.copy(searchMode = normalized) }
        refreshContextUsage()
        val conversationId = currentConversationId ?: return
        viewModelScope.launch {
            repository.updateSearchMode(conversationId, normalized)
        }
    }

    fun setSearchProvider(kind: SearchKind) {
        val settings = _state.value.settings
        if (!settings.isSearchProviderAvailable(kind)) {
            val message = when (kind) {
                SearchKind.DEEPSEEK -> "DeepSeek 搜索已禁用"
                SearchKind.BOCHA -> if (settings.bochaApiKey.isBlank()) {
                    "请先在设置中填写 Bocha API Key"
                } else {
                    "Bocha 搜索已禁用"
                }
            }
            _state.update { it.copy(error = message) }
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
                    deepSeekKey = updated.deepSeekSearchKey,
                    deepSeekBaseUrl = updated.deepSeekSearchBaseUrl,
                    bochaBaseUrl = updated.bochaBaseUrl,
                    timeoutMs = updated.searchTimeoutMs,
                    freshness = updated.bochaFreshness,
                    deepSeekEnabled = updated.deepSeekSearchEnabled,
                    bochaEnabled = updated.bochaSearchEnabled,
                )
            }
        }
    }

    fun selectExpert(expertId: String?) {
        if (_state.value.isStreaming) return
        val conversationId = currentConversationId ?: return
        val expert = if (expertId == null) {
            null
        } else {
            _state.value.experts.firstOrNull { it.id == expertId } ?: return
        }
        currentExpertId = expertId
        _state.update {
            it.copy(
                activeExpert = expert,
                searchNotice = if (
                    expert != null &&
                    !ExpertRule.isEnabled(expert.rules, ExpertRule.SEARCH) &&
                    SearchMode.isOn(it.searchMode)
                ) {
                    "当前专家未启用搜索"
                } else {
                    null
                },
            )
        }
        viewModelScope.launch {
            repository.updateConversationExpert(conversationId, expertId)
        }
        refreshContextUsage()
    }

    fun createExpert(draft: ExpertDraft, onResult: (ExpertResult) -> Unit = {}) {
        viewModelScope.launch {
            val result = expertRepository.create(draft)
            if (result is ExpertResult.Error) {
                _state.update { it.copy(error = result.message) }
            }
            onResult(result)
        }
    }

    fun updateExpert(id: String, draft: ExpertDraft, onResult: (ExpertResult) -> Unit = {}) {
        viewModelScope.launch {
            val result = expertRepository.update(id, draft)
            if (result is ExpertResult.Error) {
                _state.update { it.copy(error = result.message) }
            }
            onResult(result)
        }
    }

    fun duplicateExpert(id: String, onResult: (ExpertResult) -> Unit = {}) {
        viewModelScope.launch {
            val result = expertRepository.duplicate(id)
            if (result is ExpertResult.Error) {
                _state.update { it.copy(error = result.message) }
            }
            onResult(result)
        }
    }

    fun deleteExpert(id: String, onResult: (ExpertResult) -> Unit = {}) {
        viewModelScope.launch {
            val result = expertRepository.delete(id)
            if (result is ExpertResult.Error) {
                _state.update { it.copy(error = result.message) }
            } else {
                _state.update {
                    it.copy(
                        settings = it.settings.copy(
                            defaultExpertId = expertRepository.defaultExpertId,
                        ),
                    )
                }
            }
            onResult(result)
        }
    }

    fun setDefaultExpert(id: String?) {
        viewModelScope.launch {
            expertRepository.setDefaultExpert(id)
            _state.update {
                it.copy(
                    settings = it.settings.copy(
                        defaultExpertId = expertRepository.defaultExpertId,
                    ),
                )
            }
        }
    }

    fun selectModel(providerId: String, modelId: String) {
        viewModelScope.launch { applyModelSelection(providerId, modelId) }
    }

    /**
     * R-12：校验并写入会话模型。返回 false 表示模型当下不可用（已禁用 / 隐藏 / 不可用 / 供应商禁用），
     * 调用方不得继续发送请求。顶栏的 `activeProvider` / `activeModel` 同步更新。
     */
    private suspend fun applyModelSelection(providerId: String, modelId: String): Boolean {
        val conversationId = currentConversationId ?: return false
        val provider = providerRepository.getProvider(providerId) ?: return false
        val model = providerRepository.getModel(modelId) ?: return false
        if (model.providerId != provider.id) return false
        if (!provider.enabled || !model.enabled || model.hidden || !model.available) {
            return false
        }
        repository.updateConversationModel(conversationId, providerId, modelId)
        val active = ActiveProvider(provider, model, providerRepository.getKey(providerId))
        _state.update {
            it.copy(
                activeProvider = provider,
                activeModel = model,
                activeServiceReady = isServiceReady(active),
            )
        }
        return true
    }

    /** R-12：打开「换模型」对话框。只改界面状态，不写库、不发请求。 */
    fun openModelSwitch(assistantId: String) {
        val snapshot = _state.value
        if (snapshot.isStreaming || snapshot.clarifyPhase != ClarifyPhase.IDLE) return
        if (snapshot.messages.none { it.id == assistantId && it.role == MessageRole.ASSISTANT }) return
        _state.update { it.copy(modelSwitchFor = assistantId, modelSwitchError = null) }
    }

    /** R-12：取消 / 返回。不改变会话模型，也不发请求。 */
    fun dismissModelSwitch() {
        _state.update { it.copy(modelSwitchFor = null, modelSwitchError = null) }
    }

    /**
     * R-12：确认换模型重答。
     *
     * 先校验并写入会话模型（失败时只在对话框内提示，不继续），再以原助手消息的 `parentId`
     * 创建同级占位重写；原回答与后续分支保留，活动叶切到新分支。快速连点时以第一次为准。
     */
    fun confirmModelSwitch(providerId: String, modelId: String) {
        val assistantId = _state.value.modelSwitchFor ?: return
        val snapshot = _state.value
        if (snapshot.isStreaming || snapshot.clarifyPhase != ClarifyPhase.IDLE) return
        if (modelSwitchInFlight) return
        if (currentConversationId == null) return
        modelSwitchInFlight = true
        viewModelScope.launch {
            try {
                if (!applyModelSelection(providerId, modelId)) {
                    _state.update { it.copy(modelSwitchError = "模型不可用，请重新选择") }
                    return@launch
                }
                // 会话模型已持久化，随后 regenerate 解析到的就是新模型；这里同步关闭对话框，
                // 避免第二次点击再起一个分支。
                _state.update { it.copy(modelSwitchFor = null, modelSwitchError = null) }
                regenerateInternal(assistantId)
            } finally {
                modelSwitchInFlight = false
            }
        }
    }

    fun saveConversationGeneration(overrides: GenerationOverrides?) {
        if (_state.value.isStreaming) return
        val conversationId = _state.value.conversationId ?: return
        viewModelScope.launch {
            repository.updateGenerationOverrides(conversationId, overrides)
            _state.update { it.copy(generationOverrides = overrides?.sanitized()) }
        }
    }

    fun saveSettings(updated: ChatSettings) {
        val freshness = when (updated.bochaFreshness) {
            "oneDay", "oneWeek", "oneMonth", "oneYear" -> updated.bochaFreshness
            else -> SettingsStore.DEFAULT_FRESHNESS
        }
        val bochaKey = updated.bochaApiKey.trim()
        val deepSeekBaseUrl = updated.deepSeekSearchBaseUrl.trim()
        val bochaBaseUrl = updated.bochaBaseUrl.trim()
            .ifBlank { SettingsStore.DEFAULT_BOCHA_BASE_URL }
        if (deepSeekBaseUrl.isNotBlank()) {
            NetworkSecurity.validateEndpoint(deepSeekBaseUrl, allowCleartext = false)?.let {
                _state.update { state -> state.copy(error = "DeepSeek 搜索端点：$it") }
                return
            }
        }
        NetworkSecurity.validateEndpoint(bochaBaseUrl, allowCleartext = false)?.let {
            _state.update { state -> state.copy(error = "Bocha 搜索端点：$it") }
            return
        }
        val requestedProvider = SearchKind.fromId(updated.searchProvider)
        val resolvedProvider = SearchProviderPolicy.resolve(
            selected = requestedProvider,
            deepSeekEnabled = updated.deepSeekSearchEnabled,
            bochaEnabled = updated.bochaSearchEnabled,
            bochaKeyConfigured = bochaKey.isNotBlank(),
            deepSeekKeyConfigured = updated.deepSeekSearchKey.isNotBlank() ||
                updated.deepSeekProviderKeyConfigured,
        )
        val normalized = updated.copy(
            bochaApiKey = bochaKey,
            deepSeekSearchKey = updated.deepSeekSearchKey.trim(),
            deepSeekSearchBaseUrl = deepSeekBaseUrl,
            bochaBaseUrl = bochaBaseUrl,
            searchProvider = (resolvedProvider ?: requestedProvider).id,
            searchCount = updated.searchCount.coerceIn(3, 10),
            searchTimeoutMs = updated.searchTimeoutMs.coerceIn(
                SettingsStore.MIN_SEARCH_TIMEOUT_MS,
                SettingsStore.MAX_SEARCH_TIMEOUT_MS,
            ),
            bochaFreshness = freshness,
            defaultSearchMode = if (resolvedProvider == null) {
                SearchMode.OFF
            } else {
                SearchMode.normalize(updated.defaultSearchMode)
            },
            paperTone = PaperTone.normalize(updated.paperTone),
            darkMode = DarkMode.normalize(updated.darkMode),
            fontScale = FontScale.normalize(updated.fontScale),
            chatButtonOpacity = updated.chatButtonOpacity.coerceIn(0f, 1f),
            chatBackgroundBlur = updated.chatBackgroundBlur.coerceIn(0f, 30f),
            motionScale = MotionScale.normalize(updated.motionScale),
            roundRailMinRounds = normalizeMinRounds(updated.roundRailMinRounds),
            clarifyMode = ClarifyMode.normalize(updated.clarifyMode),
            clarifyMaxQuestions = updated.clarifyMaxQuestions.coerceIn(
                ClarifyProtocol.MIN_QUESTIONS,
                ClarifyProtocol.MAX_QUESTIONS,
            ),
            clarifyPrompt = updated.clarifyPrompt.trim()
                .ifBlank { ClarifyProtocol.DEFAULT_PROMPT },
            memoryText = MemoryText.truncate(updated.memoryText),
            // 隐私同意只由 answerMapPrivacy 写入；页面上的旧草稿不能覆盖它。
            amapPrivacyDecided = settingsStore.amapPrivacyDecided,
            amapPrivacyAgreed = settingsStore.amapPrivacyAgreed,
        )

        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                settingsStore.saveSearch(
                    provider = normalized.searchProvider,
                    count = normalized.searchCount,
                    fetchContent = normalized.fetchContent,
                    defaultMode = normalized.defaultSearchMode,
                    bochaKey = normalized.bochaApiKey,
                    deepSeekKey = normalized.deepSeekSearchKey,
                    deepSeekBaseUrl = normalized.deepSeekSearchBaseUrl,
                    bochaBaseUrl = normalized.bochaBaseUrl,
                    timeoutMs = normalized.searchTimeoutMs,
                    freshness = normalized.bochaFreshness,
                    deepSeekEnabled = normalized.deepSeekSearchEnabled,
                    bochaEnabled = normalized.bochaSearchEnabled,
                )
                settingsStore.saveAppearance(
                    paperTone = normalized.paperTone,
                    darkMode = normalized.darkMode,
                    fontScale = normalized.fontScale,
                    chatButtonOpacity = normalized.chatButtonOpacity,
                    chatBackgroundUri = normalized.chatBackgroundUri,
                    chatBackgroundBlur = normalized.chatBackgroundBlur,
                    motionScale = normalized.motionScale,
                    pageTransitionStyle = normalized.pageTransitionStyle,
                    contextBudgetEnabled = normalized.contextBudgetEnabled,
                    autoTitleEnabled = normalized.autoTitleEnabled,
                    keepKeyboardEnabled = normalized.keepKeyboardEnabled,
                    streamingEnabled = normalized.streamingEnabled,
                    roundRailEnabled = normalized.roundRailEnabled,
                    roundRailMinRounds = normalized.roundRailMinRounds,
                )
                settingsStore.saveGeneration(normalized.generation)
                settingsStore.saveCompact(
                    autoEnabled = normalized.autoCompactEnabled,
                    recentMessages = normalized.compactRecentMessages,
                    prompt = normalized.compactPrompt,
                    providerId = normalized.compactProviderId,
                    modelId = normalized.compactModelId,
                )
                settingsStore.saveClarify(
                    mode = normalized.clarifyMode,
                    maxQuestions = normalized.clarifyMaxQuestions,
                    prompt = normalized.clarifyPrompt,
                    providerId = normalized.clarifyProviderId,
                    modelId = normalized.clarifyModelId,
                )
                settingsStore.saveMapReference(
                    city = normalized.mapCity,
                    latitude = normalized.mapLatitude,
                    longitude = normalized.mapLongitude,
                )
                settingsStore.saveMemory(
                    enabled = normalized.memoryEnabled,
                    text = normalized.memoryText,
                )
                settingsStore.saveHistorySearch(
                    enabled = normalized.historySearchEnabled,
                    acknowledged = normalized.historySearchAcknowledged,
                )
            }
            _state.update { it.copy(settings = normalized, error = null) }
            refreshContextUsage()
        }
    }

    /**
     * R-09：记忆页的 350ms 防抖自动保存。只写设置，不进入 Room、日志或统计；
     * 变更只影响之后的请求，进行中的流式请求不改变系统提示。
     */
    fun saveMemory(enabled: Boolean, text: String) {
        val normalizedText = MemoryText.truncate(text)
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                settingsStore.saveMemory(enabled = enabled, text = normalizedText)
            }
            _state.update {
                it.copy(
                    settings = it.settings.copy(
                        memoryEnabled = enabled,
                        memoryText = normalizedText,
                    ),
                )
            }
            // 记忆块是系统提示的一部分：重算用量，关掉开关后弹窗立即不再显示该行。
            refreshContextUsage()
        }
    }

    fun testSearch(draft: ChatSettings) {
        if (!draft.isSearchProviderAvailable(draft.searchKind)) {
            val message = when (draft.searchKind) {
                SearchKind.DEEPSEEK -> "DeepSeek 搜索已禁用"
                SearchKind.BOCHA -> if (draft.bochaApiKey.isBlank()) {
                    "Bocha API Key 未配置"
                } else {
                    "Bocha 搜索已禁用"
                }
            }
            _state.update {
                it.copy(
                    searchTest = SearchTestState.Finished(
                        kind = draft.searchKind,
                        ok = false,
                        message = message,
                    ),
                )
            }
            return
        }
        _state.update { it.copy(searchTest = SearchTestState.Testing(draft.searchKind)) }
        viewModelScope.launch {
            val credentials = withContext(Dispatchers.IO) {
                providerRepository.deepSeekSearchCredentials()
            }
            val config = SearchConfig(
                kind = draft.searchKind,
                deepSeekApiKey = draft.deepSeekSearchKey.ifBlank { credentials.apiKey },
                deepSeekBaseUrl = draft.deepSeekSearchBaseUrl.ifBlank { credentials.baseUrl },
                bochaApiKey = draft.bochaApiKey,
                bochaBaseUrl = draft.bochaBaseUrl,
                count = draft.searchCount,
                fetchContent = false,
                timeoutMs = draft.searchTimeoutMs.toLong(),
                freshness = draft.bochaFreshness,
            )
            val result = when (
                val outcome = searchService.search(
                    config = config,
                    query = "PaperChat 搜索连接测试",
                    originalQuestion = "PaperChat 搜索连接测试",
                )
            ) {
                is SearchOutcome.Success -> SearchTestState.Finished(
                    kind = draft.searchKind,
                    ok = true,
                    message = "连接成功 · 返回 ${outcome.results.size} 条结果",
                )

                is SearchOutcome.Failed -> SearchTestState.Finished(
                    kind = draft.searchKind,
                    ok = false,
                    message = outcome.message,
                )
            }
            _state.update { it.copy(searchTest = result) }
        }
    }

    fun clearSearchTest() {
        _state.update { it.copy(searchTest = SearchTestState.Idle) }
    }

    fun clearError() {
        _state.update { it.copy(error = null) }
    }

    fun clearSearchNotice() {
        _state.update { it.copy(searchNotice = null) }
    }

    fun clearPaneNotice() {
        _state.update { it.copy(paneNotice = null) }
    }

    /** 手动收起「已停止上一会话的回答」提示；自动清除由 [scheduleConversationNoticeClear] 负责。 */
    fun clearConversationNotice() {
        conversationNoticeJob?.cancel()
        _state.update { it.copy(conversationNotice = null) }
    }

    fun clearPaneError() {
        _state.update { it.copy(paneError = null, paneErrorConversationId = null) }
    }

    /**
     * R-11：宽屏左栏点击会话。
     *
     * 与手机不同，这里不触发页面转场：只换当前会话，右栏内容层做一次局部消散。
     * 目标会话已不存在（例如刚被删除）时保持原选中并给出行内错误，可重试。
     * 流式生成中切换沿用现有停止逻辑，切换前提示一次「已停止当前回答」。
     */
    fun selectConversationInPane(conversationId: String) {
        if (_state.value.conversationId == conversationId) return
        if (_state.value.clarifyPhase != ClarifyPhase.IDLE) return
        val exists = _state.value.conversations.any { it.id == conversationId } ||
            _state.value.archivedConversations.any { it.id == conversationId }
        if (!exists) {
            _state.update {
                it.copy(
                    paneError = PANE_LOAD_FAILED,
                    paneErrorConversationId = conversationId,
                )
            }
            return
        }
        val wasStreaming = _state.value.isStreaming
        if (wasStreaming) stop()
        _state.update { it.copy(paneError = null, paneErrorConversationId = null) }
        selectConversation(conversationId)
        if (wasStreaming) {
            _state.update { it.copy(paneNotice = PANE_STOPPED_NOTICE) }
        }
    }

    /** R-11：行内错误的「重试」——重新尝试上一次失败的选择。 */
    fun retryPaneSelection() {
        val target = _state.value.paneErrorConversationId ?: return
        _state.update { it.copy(paneError = null, paneErrorConversationId = null) }
        selectConversationInPane(target)
    }

    fun retryLast() {
        if (_state.value.isStreaming) return
        val assistant = _state.value.messages.lastOrNull { it.role == MessageRole.ASSISTANT }
        if (assistant != null) {
            regenerate(assistant.id)
        } else {
            _state.update { it.copy(error = null) }
        }
    }

    private suspend fun clarificationBlocksFor(history: List<MessageEntity>): Map<String, String> {
        val ids = history.filter { it.role == MessageRole.USER }.map { it.id }
        if (ids.isEmpty()) return emptyMap()
        return repository.getClarificationsForMessages(ids)
            .filter { it.status == ClarifyStatus.ANSWERED && !it.answersJson.isNullOrBlank() }
            .mapNotNull { record ->
                val messageId = record.messageId ?: return@mapNotNull null
                val questions = ClarifyProtocol.decodeQuestions(record.questionsJson)
                val answers = ClarifyProtocol.decodeAnswers(record.answersJson)
                ClarifyProtocol.formatBlock(questions, answers)
                    ?.let { block -> messageId to block }
            }
            .toMap()
    }

    private suspend fun buildApiMessages(
        history: List<MessageEntity>,
        mode: String,
        contextWindow: Int,
        maxOutputTokens: Int,
        budgetEnabled: Boolean = true,
        budgetScale: Float = 1f,
        continuation: Boolean = false,
        attachments: Map<String, List<AttachmentEntity>> = emptyMap(),
        supportsVision: Boolean = true,
        supportsTools: Boolean = true,
        minKeep: Int = MIN_KEEP_MESSAGES,
        expert: ExpertEntity? = null,
        capsules: List<ContextCapsuleEntity> = emptyList(),
        recentToKeep: Int = 8,
        forceCompact: Boolean = false,
        clarificationBlocks: Map<String, String> = emptyMap(),
        preparedAttachmentCache: MutableMap<String, PreparedAttachment>? = null,
    ): BuiltContext = withContext(Dispatchers.IO) {
        val settings = _state.value.settings
        val searchActive = expertAllowsSearch(expert) && SearchMode.isOn(mode) && supportsTools
        val mapActive = MapCapability.isEnabled &&
            settings.amapPrivacyAgreed &&
            expertAllowsMap(expert) &&
            SearchMode.isOn(mode) &&
            supportsTools
        // R-14：历史检索工具在对话请求里声明时，系统提示同步追加「结果只是数据」的说明。
        // 澄清判定、压缩、连接测试等内部请求不经过这里，因此不会带上这句。
        val historyActive = supportsTools && settings.historySearchEnabled
        val reference = settings.mapCity.takeIf { it.isNotBlank() }?.let {
            SystemPromptBuilder.mapReferencePrompt(it, settings.mapLatitude, settings.mapLongitude)
        }
        val baseSystem = SystemPromptBuilder.build(
            expert = expert,
            continuation = continuation,
            searchActive = searchActive,
            mapActive = mapActive,
            mapReference = reference,
            historyActive = historyActive,
            // R-09：只有对话请求携带长期记忆；澄清判定、上下文压缩、连接测试、
            // 搜索工具声明等内部请求都不经过这里，因此不会注入用户画像。
            memory = MemoryText.active(
                enabled = settings.memoryEnabled,
                text = settings.memoryText,
            ),
        )
        val system = if (clarificationBlocks.isNotEmpty()) {
            "$baseSystem\n\n${ClarifyProtocol.ECHO_RULE}"
        } else {
            baseSystem
        }
        val estimate = ContextUsageEstimator.estimate(
            history = history,
            capsules = capsules,
            attachments = attachments,
            clarificationBlocks = clarificationBlocks,
            systemPrompt = system,
            contextWindow = contextWindow,
            maxOutputTokens = maxOutputTokens,
            budgetEnabled = budgetEnabled,
            budgetScale = budgetScale,
            searchActive = searchActive,
            minKeep = minKeep,
            recentToKeep = recentToKeep,
            forceCompact = forceCompact,
            continuation = continuation,
            memoryEnabled = settings.memoryEnabled,
            memoryText = settings.memoryText,
        )
        val plan = estimate.plan

        return@withContext BuiltContext(
            messages = mutableListOf<ChatApiMessage>().apply {
                add(ChatApiMessage.Text("system", system))
                plan.capsule?.let { capsule ->
                    add(
                        ChatApiMessage.Text(
                            "system",
                            CAPSULE_SUMMARY_PREFIX + capsule.summary,
                        ),
                    )
                }
                plan.keptMessages.forEach { message ->
                    val parts = if (message.role == MessageRole.USER) {
                        prepareAttachments(
                            attachments[message.id].orEmpty(),
                            preparedAttachmentCache,
                        )
                    } else {
                        emptyList()
                    }
                    val images = parts.filterIsInstance<PreparedAttachment.Image>()
                    val documents = parts.filterIsInstance<PreparedAttachment.Document>()
                    val block = clarificationBlocks[message.id]
                    val effectiveText = message.content + block?.let { "\n\n$it" }.orEmpty()

                    if (message.role == MessageRole.USER && (parts.isNotEmpty() || block != null)) {
                        add(
                            ChatApiMessage.User(
                                text = userContentWithDocuments(
                                    text = effectiveText,
                                    documents = documents,
                                    imageNames = if (supportsVision) {
                                        emptyList()
                                    } else {
                                        images.map { it.fileName }
                                    },
                                ),
                                images = if (supportsVision) {
                                    images.map { ApiImage(it.mimeType, it.base64) }
                                } else {
                                    emptyList()
                                },
                            ),
                        )
                    } else if (effectiveText.isNotBlank()) {
                        add(ChatApiMessage.Text(message.role, effectiveText))
                    }
                }
                if (continuation) {
                    add(
                        ChatApiMessage.Text(
                            "user",
                            CONTINUATION_NUDGE,
                        ),
                    )
                }
            },
            omitted = plan.omitted,
            compacted = plan.compacted,
            compactCandidates = plan.compactCandidates,
            capsule = plan.capsule,
            usage = estimate.usage,
        )
    }

    private fun prepareAttachments(
        attachments: List<AttachmentEntity>,
        cache: MutableMap<String, PreparedAttachment>? = null,
    ): List<PreparedAttachment> = attachments.mapNotNull { attachment ->
        cache?.get(attachment.id)?.let { return@mapNotNull it }
        val prepared = if (AttachmentKind.isImage(attachment.kind)) {
            val path = attachment.sendPath ?: attachment.localPath
            val bytes = runCatching { File(path).readBytes() }.getOrNull()
                ?: return@mapNotNull null
            PreparedAttachment.Image(
                fileName = attachment.fileName,
                mimeType = attachment.mimeType.ifBlank { "image/jpeg" },
                base64 = Base64.encodeToString(bytes, Base64.NO_WRAP),
            )
        } else {
            val text = attachment.extractedText.orEmpty()
            if (text.isBlank()) return@mapNotNull null
            PreparedAttachment.Document(
                fileName = attachment.fileName,
                text = text,
                truncated = attachment.textTruncated,
            )
        }
        cache?.put(attachment.id, prepared)
        prepared
    }

    private fun userContentWithDocuments(
        text: String,
        documents: List<PreparedAttachment.Document>,
        imageNames: List<String> = emptyList(),
    ): String {
        if (documents.isEmpty() && imageNames.isEmpty()) return text
        return buildString {
            if (text.isNotBlank()) {
                append(text)
                append("\n\n")
            }
            if (imageNames.isNotEmpty()) {
                imageNames.forEach { name ->
                    append("[图片：")
                    append(name)
                    append("]\n")
                }
            }
            documents.forEachIndexed { index, document ->
                if (index > 0) append("\n\n")
                append("<document name=\"")
                append(document.fileName.replace("\"", "'"))
                append("\">\n")
                append(document.text)
                if (document.truncated) append("\n[内容已截断]")
                append("\n</document>")
            }
        }
    }

    private data class ClarifyAnalysis(
        val result: ClarifyResult,
        val providerId: String,
        val modelId: String,
    )

    private data class BuiltContext(
        val messages: MutableList<ChatApiMessage>,
        val omitted: Int,
        val compacted: Int = 0,
        val compactCandidates: List<MessageEntity> = emptyList(),
        val capsule: ContextCapsuleEntity? = null,
        val usage: ContextUsage = ContextUsage(),
    )

    private sealed interface PreparedAttachment {
        data class Image(
            val fileName: String,
            val mimeType: String,
            val base64: String,
        ) : PreparedAttachment

        data class Document(
            val fileName: String,
            val text: String,
            val truncated: Boolean,
        ) : PreparedAttachment
    }

    private data class ToolExecution(
        val messages: List<ChatApiMessage.Tool>,
        val searchFailed: Boolean,
        /** R-14：历史检索超时 / 失败；与网页搜索失败分开提示，别冒用搜索文案。 */
        val historyFailed: Boolean = false,
    )

    private data class MapRequest(
        val query: String,
        val city: String?,
        val around: MapAround?,
    )

    private data class MapAround(
        val latitude: Double,
        val longitude: Double,
        val radiusMeters: Int,
    )

    private data class RouteRequest(
        val origin: MapPlace,
        val destination: MapPlace,
        val mode: MapRouteMode,
        val city: String? = null,
    )

    data class MapReference(
        val city: String,
        val latitude: Double? = null,
        val longitude: Double? = null,
    )

    private fun mapReferenceFromSettings(settings: ChatSettings): MapReference? {
        val city = settings.mapCity.trim()
        if (city.isEmpty()) return null
        return MapReference(
            city = city,
            latitude = settings.mapLatitude,
            longitude = settings.mapLongitude,
        )
    }

    companion object {
        private const val WEB_SEARCH_NAME = "web_search"
        private const val MAP_SEARCH_NAME = "map_search"
        private const val ROUTE_PLAN_NAME = "route_plan"
        private const val GEOCODE_NAME = "geocode"
        private const val MAP_MAX_CHARS = 6_000
        private const val MAP_DEFAULT_RADIUS = 3_000
        private const val MAP_SNAPSHOT_PLACE_ZOOM = 16
        private const val MAP_SNAPSHOT_WIDTH = 1024
        private const val MAP_SNAPSHOT_HEIGHT = 768
        private const val MAP_SNAPSHOT_MARKER_ID = "map-snapshot"
        private const val MAP_SNAPSHOT_FILE_NAME = "地图快照"
        private const val MAP_PRIVACY_REQUIRED =
            "map_unavailable: 地图服务未启用，请先在设置或地图入口同意高德隐私政策。"
        private const val MAX_TOOL_ROUNDS = 3
        private const val MAX_QUERIES_PER_ROUND = 2
        private const val MIN_KEEP_MESSAGES = 4
        private const val CONTEXT_USAGE_DEBOUNCE_MS = 120L
        private const val INITIAL_MESSAGE_LIMIT = 30
        private const val MESSAGE_PAGE_SIZE = 30
        private const val CONVERSATION_SEARCH_DEBOUNCE_MS = 250L
        // R-11：宽屏左栏的行内提示文案。
        private const val PANE_LOAD_FAILED = "会话加载失败，已保持上一个会话"
        private const val PANE_STOPPED_NOTICE = "已停止当前回答"
        // 切换会话会停止生成；用一条瞬态提示说明停的是什么，避免用户以为只是切页。
        private const val CONVERSATION_STOPPED_NOTICE = "已停止上一会话的回答"
        private const val CONVERSATION_COMPACT_STOPPED_NOTICE = "已停止上一会话的上下文整理"
        private const val CONVERSATION_CLARIFY_STOPPED_NOTICE = "已停止上一会话的澄清分析"
        private const val CONVERSATION_NOTICE_DURATION_MS = 3_000L
        // 与划词动作共用同一组上限，避免消息级引用与选区引用出现两套截断规则。
        private const val QUOTE_MAX_CHARS = SELECTION_QUOTE_MAX_CHARS
        private const val QUOTE_MAX_LINES = SELECTION_QUOTE_MAX_LINES
        private const val STREAM_PERSIST_INTERVAL_MS = 5_000L
        private const val STREAM_UI_INTERVAL_MS = 50L
        private const val CLARIFY_TIMEOUT_MS = 8_000L
        private const val CLARIFY_MAX_OUTPUT_TOKENS = 1_200
        private const val CLARIFY_CONTEXT_MESSAGES = 4
        private const val CLARIFY_CONTEXT_CLIP = 800
        private const val CLARIFY_ATTACHMENT_CLIP = 1_200

        // R-14：历史来源的 provider 标记与行内提示文案。
        private const val HISTORY_PROVIDER = "history"
        private const val HISTORY_MESSAGE_MISSING = "原消息已删除"
        private const val HISTORY_CONVERSATION_MISSING = "原会话已删除"
        private const val TOOL_ROUNDS_EXCEEDED = "本轮工具调用次数已达上限，请基于已有结果回答。"

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                ChatViewModel(
                    repository = container.repository,
                    providerRepository = container.providerRepository,
                    expertRepository = container.expertRepository,
                    settingsStore = container.settingsStore,
                    clientFactory = container.llmClientFactory,
                    searchService = container.searchService,
                    amapWebClient = container.amapWebClient,
                    storageManager = container.storageManager,
                    attachmentProcessor = container.attachmentProcessor,
                    networkStatus = container.networkStatus,
                    usageRecorder = container.usageRecorder,
                    usageRepository = container.usageRepository,
                    excerptRepository = container.excerptRepository,
                    draftDao = container.draftDao,
                    libraryRepository = container.libraryRepository,
                    recoverLocalData = container::recoverLocalData,
                    onMapPrivacyChanged = container::setMapPrivacyAgreed,
                )
            }
        }
    }
}
