package com.paperchat.feature.chat

import com.paperchat.data.CitationEntity
import com.paperchat.data.ContextCapsuleEntity
import com.paperchat.data.ConversationEntity
import com.paperchat.data.EnabledModel
import com.paperchat.data.ExpertEntity
import com.paperchat.data.ExpertRule
import com.paperchat.data.MessageBranchInfo
import com.paperchat.data.MessageEntity
import com.paperchat.data.ModelEntity
import com.paperchat.data.ProviderEntity
import com.paperchat.data.SearchMode
import com.paperchat.data.StorageUsage
import com.paperchat.data.AttachmentEntity
import com.paperchat.data.ClarificationEntity
import com.paperchat.data.attachments.DraftAttachment
import com.paperchat.data.clarify.ClarifyAnswer
import com.paperchat.data.clarify.ClarifyMode
import com.paperchat.data.clarify.ClarifyProtocol
import com.paperchat.data.clarify.ClarifyQuestion
import com.paperchat.data.context.ContextUsage
import com.paperchat.data.settings.DarkMode
import com.paperchat.data.settings.FontScale
import com.paperchat.data.settings.GenerationOverrides
import com.paperchat.data.settings.MotionScale
import com.paperchat.data.settings.PageTransitionStyle
import com.paperchat.data.settings.PaperTone
import com.paperchat.data.settings.ROUND_RAIL_MIN_ROUNDS_DEFAULT
import com.paperchat.data.settings.SettingsStore
import com.paperchat.data.usage.ConversationUsage
import com.paperchat.data.usage.MessageUsage
import com.paperchat.network.search.SearchKind
import com.paperchat.network.search.SearchProviderPolicy

data class ChatSettings(
    val bochaApiKey: String = "",
    val deepSeekSearchKey: String = "",
    val deepSeekProviderKeyConfigured: Boolean = false,
    val deepSeekSearchBaseUrl: String = "",
    val bochaBaseUrl: String = SettingsStore.DEFAULT_BOCHA_BASE_URL,
    val searchProvider: String = SearchKind.DEEPSEEK.id,
    val deepSeekSearchEnabled: Boolean = true,
    val bochaSearchEnabled: Boolean = true,
    val searchCount: Int = 5,
    val fetchContent: Boolean = true,
    val searchTimeoutMs: Int = SettingsStore.DEFAULT_SEARCH_TIMEOUT_MS,
    val bochaFreshness: String = SettingsStore.DEFAULT_FRESHNESS,
    val defaultSearchMode: String = SearchMode.AUTO,
    val paperTone: String = PaperTone.MORNING,
    val darkMode: String = DarkMode.SYSTEM,
    val fontScale: Float = FontScale.STANDARD,
    val chatButtonOpacity: Float = 1f,
    val chatBackgroundUri: String = "",
    val chatBackgroundBlur: Float = 0f,
    val motionScale: Float = MotionScale.REDUCED,
    val pageTransitionStyle: PageTransitionStyle = PageTransitionStyle.FADE,
    val contextBudgetEnabled: Boolean = true,
    val autoTitleEnabled: Boolean = true,
    val keepKeyboardEnabled: Boolean = true,
    /** R-16：会话右缘的回合导航（刻度 + 横条面板）是否显示；默认开启。 */
    val roundRailEnabled: Boolean = true,
    /** R-16：出现刻度所需的最少轮数；默认 1，即两轮及以上就出现。 */
    val roundRailMinRounds: Int = ROUND_RAIL_MIN_ROUNDS_DEFAULT,
    val streamingEnabled: Boolean = true,
    val generation: GenerationOverrides = GenerationOverrides(),
    val autoCompactEnabled: Boolean = true,
    val compactRecentMessages: Int = 8,
    val compactPrompt: String = SettingsStore.DEFAULT_COMPACT_PROMPT,
    val compactProviderId: String = "",
    val compactModelId: String = "",
    val clarifyMode: String = ClarifyMode.SMART,
    val clarifyMaxQuestions: Int = ClarifyProtocol.DEFAULT_QUESTIONS,
    val clarifyProviderId: String = "",
    val clarifyModelId: String = "",
    val clarifyPrompt: String = ClarifyProtocol.DEFAULT_PROMPT,
    val defaultExpertId: String = "",
    val mapCity: String = "",
    val mapLatitude: Double? = null,
    val mapLongitude: Double? = null,
    /** 是否已经就高德地图 SDK 的隐私政策做过选择。 */
    val amapPrivacyDecided: Boolean = false,
    /** 是否同意高德地图 SDK 的隐私政策；false 时不创建原生地图、不声明地图工具。 */
    val amapPrivacyAgreed: Boolean = false,
    /** R-09：长期记忆是否注入对话请求；关闭后编辑内容保留。 */
    val memoryEnabled: Boolean = false,
    /** R-09：用户手写的长期记忆，最多 4,000 字。 */
    val memoryText: String = "",
    /** R-14：是否允许模型调用 `history_search` 检索过往会话；默认关闭。 */
    val historySearchEnabled: Boolean = false,
    /** R-14：隐私确认标记。随备份导出 / 恢复，避免换机重复弹窗。 */
    val historySearchAcknowledged: Boolean = false,
) {
    val searchKind: SearchKind
        get() = SearchKind.fromId(searchProvider)

    fun isSearchProviderAvailable(kind: SearchKind): Boolean =
        SearchProviderPolicy.isAvailable(
            kind = kind,
            deepSeekEnabled = deepSeekSearchEnabled,
            bochaEnabled = bochaSearchEnabled,
            bochaKeyConfigured = bochaApiKey.isNotBlank(),
            deepSeekKeyConfigured = deepSeekSearchKey.isNotBlank() || deepSeekProviderKeyConfigured,
        )

    fun resolveSearchProvider(): SearchKind? =
        SearchProviderPolicy.resolve(
            selected = searchKind,
            deepSeekEnabled = deepSeekSearchEnabled,
            bochaEnabled = bochaSearchEnabled,
            bochaKeyConfigured = bochaApiKey.isNotBlank(),
            deepSeekKeyConfigured = deepSeekSearchKey.isNotBlank() || deepSeekProviderKeyConfigured,
        )
}

sealed interface SearchTestState {
    data object Idle : SearchTestState
    data class Testing(val kind: SearchKind) : SearchTestState
    data class Finished(
        val kind: SearchKind,
        val ok: Boolean,
        val message: String,
    ) : SearchTestState
}

data class ChatAppearanceState(
    val ready: Boolean = false,
    val settings: ChatSettings = ChatSettings(),
)

enum class ClarifyPhase {
    IDLE,
    ANALYZING,
    AWAITING,
    SUBMITTING,
}

data class PendingClarification(
    val id: String,
    val sourceText: String,
    val reason: String,
    val questions: List<ClarifyQuestion>,
    val providerId: String? = null,
    val modelId: String? = null,
)

data class ChatUiState(
    val ready: Boolean = false,
    val showOnboarding: Boolean = false,
    val showMapPrivacyPrompt: Boolean = false,
    val databaseRecoveryRequired: Boolean = false,
    val databaseRecoveryComplete: Boolean = false,
    val showSearchPrivacyPrompt: Boolean = false,
    val pendingSearchSend: Boolean = false,
    val storageUsage: StorageUsage = StorageUsage(),
    val editingMessageId: String? = null,
    val settingsNotice: String? = null,
    val conversationId: String? = null,
    val title: String = "PaperChat",
    val conversations: List<ConversationEntity> = emptyList(),
    val archivedConversations: List<ConversationEntity> = emptyList(),
    val conversationQuery: String = "",
    val searchHistory: List<String> = emptyList(),
    val conversationSearchResults: List<ConversationEntity> = emptyList(),
    val conversationSearchSnippets: Map<String, String> = emptyMap(),
    val conversationSearchTargets: Map<String, String> = emptyMap(),
    val messages: List<MessageEntity> = emptyList(),
    val generationOverrides: GenerationOverrides? = null,
    val contextCapsules: List<ContextCapsuleEntity> = emptyList(),
    val branchInfos: Map<String, MessageBranchInfo> = emptyMap(),
    val attachments: Map<String, List<AttachmentEntity>> = emptyMap(),
    val draftAttachments: List<DraftAttachment> = emptyList(),
    val attachmentsBusy: Boolean = false,
    val attachmentNotice: String? = null,
    val citations: Map<String, List<CitationEntity>> = emptyMap(),
    val providers: List<ProviderEntity> = emptyList(),
    val enabledModels: List<EnabledModel> = emptyList(),
    val activeProvider: ProviderEntity? = null,
    val activeModel: ModelEntity? = null,
    val experts: List<ExpertEntity> = emptyList(),
    val activeExpert: ExpertEntity? = null,
    val activeServiceReady: Boolean = false,
    val isOnline: Boolean = true,
    val input: String = "",
    val isStreaming: Boolean = false,
    val isSearching: Boolean = false,
    val streamingMessageId: String? = null,
    val streamingContent: String = "",
    val streamingReasoning: String = "",
    val omittedMessages: Int = 0,
    val historyOmittedMessages: Int = 0,
    val compactedMessages: Int = 0,
    val isCompacting: Boolean = false,
    val compactNotice: String? = null,
    val contextUsage: ContextUsage = ContextUsage(),
    val conversationUsage: ConversationUsage = ConversationUsage(),
    val messageUsage: Map<String, MessageUsage> = emptyMap(),
    val searchMode: String = SearchMode.AUTO,
    val settings: ChatSettings = ChatSettings(),
    val searchTest: SearchTestState = SearchTestState.Idle,
    val clarifyPhase: ClarifyPhase = ClarifyPhase.IDLE,
    val pendingClarification: PendingClarification? = null,
    val clarifyAnswers: Map<String, ClarifyAnswer> = emptyMap(),
    val clarifyNotice: String? = null,
    val clarifyIndex: Int = 0,
    val clarificationRecords: Map<String, List<ClarificationEntity>> = emptyMap(),
    val error: String? = null,
    val searchNotice: String? = null,
    val excerptNotice: String? = null,
    /** R-14：历史来源点击后的行内提示（原会话 / 原消息已删除）。 */
    val historyNotice: String? = null,
    /** R-12：模型列表是否已至少刷新过一次；未刷新时对话框显示「正在加载模型…」。 */
    val modelsLoaded: Boolean = false,
    /** R-12：换模型对话框作用的助手消息 id；null 表示对话框关闭。 */
    val modelSwitchFor: String? = null,
    /** R-12：对话框内的行内失败提示（例如执行前校验发现模型已不可用）。 */
    val modelSwitchError: String? = null,
    // R-11：宽屏左栏切换会话时的行内提示与加载失败态（不写 Room，仅界面状态）。
    val paneNotice: String? = null,
    val paneError: String? = null,
    val paneErrorConversationId: String? = null,
    /**
     * 切换 / 新建会话时中断了上一会话进行中任务（生成、上下文整理、澄清分析）的瞬态提示。
     *
     * 单独一个字段，不复用 [error] 或 [searchNotice]：提示只说明「上一会话的回答被停掉了」，
     * 既不该让后续错误覆盖它，也不该让它冒充错误。约 3 秒后由 ViewModel 自动清除。
     */
    val conversationNotice: String? = null,
) {
    val allowsSearch: Boolean
        get() = activeExpert?.let {
            ExpertRule.isEnabled(it.rules, ExpertRule.SEARCH)
        } ?: true

    val allowsAttachments: Boolean
        get() = activeExpert?.let {
            ExpertRule.isEnabled(it.rules, ExpertRule.ATTACHMENTS)
        } ?: true

    val allowsClarify: Boolean
        get() = activeExpert?.let {
            ExpertRule.isEnabled(it.rules, ExpertRule.CLARIFY)
        } ?: true

    val allowsMap: Boolean
        get() = activeExpert?.let {
            ExpertRule.isEnabled(it.rules, ExpertRule.MAP)
        } ?: true
}
