package com.paperchat.data.settings

import android.content.Context
import com.paperchat.data.SearchMode
import com.paperchat.data.clarify.ClarifyMode
import com.paperchat.data.clarify.ClarifyProtocol
import com.paperchat.network.search.SearchKind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class LegacyProviderConfig(
    val id: String,
    val apiKey: String,
    val model: String,
    val baseUrl: String,
)

class SettingsStore(
    context: Context,
    private val secrets: SecretStore = SecretStore(context),
) {
    private val prefs = context.getSharedPreferences("paperchat_settings", Context.MODE_PRIVATE)
    private val generationJson = Json { ignoreUnknownKeys = true }

    var bochaApiKey: String
        get() = secrets.get(KEY_BOCHA_API_KEY) ?: ""
        set(value) {
            if (value.isBlank()) secrets.remove(KEY_BOCHA_API_KEY) else secrets.put(KEY_BOCHA_API_KEY, value)
        }

    var deepSeekSearchApiKey: String
        get() = secrets.get(KEY_DEEPSEEK_SEARCH_API_KEY) ?: ""
        set(value) {
            if (value.isBlank()) {
                secrets.remove(KEY_DEEPSEEK_SEARCH_API_KEY)
            } else {
                secrets.put(KEY_DEEPSEEK_SEARCH_API_KEY, value)
            }
        }

    var deepSeekSearchBaseUrl: String
        get() = prefs.getString(KEY_DEEPSEEK_SEARCH_BASE_URL, "") ?: ""
        set(value) = prefs.edit().putString(KEY_DEEPSEEK_SEARCH_BASE_URL, value.trim()).apply()

    var bochaBaseUrl: String
        get() = prefs.getString(KEY_BOCHA_BASE_URL, DEFAULT_BOCHA_BASE_URL) ?: DEFAULT_BOCHA_BASE_URL
        set(value) = prefs.edit()
            .putString(KEY_BOCHA_BASE_URL, value.trim().ifBlank { DEFAULT_BOCHA_BASE_URL })
            .apply()

    var searchTimeoutMs: Int
        get() = prefs.getInt(KEY_SEARCH_TIMEOUT_MS, DEFAULT_SEARCH_TIMEOUT_MS)
            .coerceIn(MIN_SEARCH_TIMEOUT_MS, MAX_SEARCH_TIMEOUT_MS)
        set(value) = prefs.edit()
            .putInt(KEY_SEARCH_TIMEOUT_MS, value.coerceIn(MIN_SEARCH_TIMEOUT_MS, MAX_SEARCH_TIMEOUT_MS))
            .apply()

    var bochaFreshness: String
        get() = prefs.getString(KEY_BOCHA_FRESHNESS, DEFAULT_FRESHNESS) ?: DEFAULT_FRESHNESS
        set(value) = prefs.edit().putString(KEY_BOCHA_FRESHNESS, value).apply()

    var searchProvider: String
        get() = prefs.getString(KEY_SEARCH_PROVIDER, SearchKind.DEEPSEEK.id) ?: SearchKind.DEEPSEEK.id
        set(value) = prefs.edit().putString(KEY_SEARCH_PROVIDER, value).apply()

    var deepSeekSearchEnabled: Boolean
        get() = prefs.getBoolean(KEY_DEEPSEEK_SEARCH_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_DEEPSEEK_SEARCH_ENABLED, value).apply()

    var bochaSearchEnabled: Boolean
        get() = prefs.getBoolean(KEY_BOCHA_SEARCH_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_BOCHA_SEARCH_ENABLED, value).apply()

    var searchCount: Int
        get() = prefs.getInt(KEY_SEARCH_COUNT, DEFAULT_SEARCH_COUNT).coerceIn(3, 10)
        set(value) = prefs.edit().putInt(KEY_SEARCH_COUNT, value.coerceIn(3, 10)).apply()

    var searchFetch: Boolean
        get() = prefs.getBoolean(KEY_SEARCH_FETCH, true)
        set(value) = prefs.edit().putBoolean(KEY_SEARCH_FETCH, value).apply()

    var searchDefaultMode: String
        get() = prefs.getString(KEY_SEARCH_MODE, SearchMode.AUTO) ?: SearchMode.AUTO
        set(value) = prefs.edit().putString(KEY_SEARCH_MODE, value).apply()

    var presetsSeeded: Boolean
        get() = prefs.getBoolean(KEY_PRESETS_SEEDED, false)
        set(value) = prefs.edit().putBoolean(KEY_PRESETS_SEEDED, value).apply()

    var paperTone: String
        get() = PaperTone.normalize(
            prefs.getString(KEY_PAPER_TONE, PaperTone.MORNING) ?: PaperTone.MORNING,
        )
        set(value) = prefs.edit().putString(KEY_PAPER_TONE, PaperTone.normalize(value)).apply()

    var darkMode: String
        get() = DarkMode.normalize(
            prefs.getString(KEY_DARK_MODE, DarkMode.SYSTEM) ?: DarkMode.SYSTEM,
        )
        set(value) = prefs.edit().putString(KEY_DARK_MODE, DarkMode.normalize(value)).apply()

    var fontScale: Float
        get() = FontScale.normalize(prefs.getFloat(KEY_FONT_SCALE, FontScale.STANDARD))
        set(value) = prefs.edit().putFloat(KEY_FONT_SCALE, FontScale.normalize(value)).apply()

    var chatButtonOpacity: Float
        get() = prefs.getFloat(KEY_CHAT_BUTTON_OPACITY, 1f).coerceIn(0f, 1f)
        set(value) = prefs.edit().putFloat(KEY_CHAT_BUTTON_OPACITY, value.coerceIn(0f, 1f)).apply()

    var chatBackgroundUri: String
        get() = prefs.getString(KEY_CHAT_BACKGROUND_URI, "") ?: ""
        set(value) = prefs.edit().putString(KEY_CHAT_BACKGROUND_URI, value).apply()

    var chatBackgroundBlur: Float
        get() = prefs.getFloat(KEY_CHAT_BACKGROUND_BLUR, 0f).coerceIn(0f, 30f)
        set(value) = prefs.edit().putFloat(KEY_CHAT_BACKGROUND_BLUR, value.coerceIn(0f, 30f)).apply()

    var motionScale: Float
        get() = MotionScale.normalize(prefs.getFloat(KEY_MOTION_SCALE, MotionScale.REDUCED))
        set(value) = prefs.edit().putFloat(KEY_MOTION_SCALE, MotionScale.normalize(value)).apply()

    /** 是否已经就高德地图 SDK 的隐私政策做过选择（同意或暂不使用）。 */
    var amapPrivacyDecided: Boolean
        get() = prefs.getBoolean(KEY_AMAP_PRIVACY_DECIDED, false)
        set(value) = prefs.edit().putBoolean(KEY_AMAP_PRIVACY_DECIDED, value).apply()

    /** 是否同意高德地图 SDK 的隐私政策；只有 true 时才允许创建原生地图。 */
    var amapPrivacyAgreed: Boolean
        get() = prefs.getBoolean(KEY_AMAP_PRIVACY_AGREED, false)
        set(value) = prefs.edit().putBoolean(KEY_AMAP_PRIVACY_AGREED, value).apply()

    var pageTransitionStyle: PageTransitionStyle
        get() = PageTransitionStyle.fromId(prefs.getString(KEY_PAGE_TRANSITION_STYLE, null))
        set(value) = prefs.edit().putString(KEY_PAGE_TRANSITION_STYLE, value.id).apply()

    var contextBudgetEnabled: Boolean
        get() = prefs.getBoolean(KEY_CONTEXT_BUDGET, true)
        set(value) = prefs.edit().putBoolean(KEY_CONTEXT_BUDGET, value).apply()

    var autoCompactEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_COMPACT, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_COMPACT, value).apply()

    var compactRecentMessages: Int
        get() = prefs.getInt(KEY_COMPACT_RECENT, 8).coerceIn(0, 20)
        set(value) = prefs.edit().putInt(KEY_COMPACT_RECENT, value.coerceIn(0, 20)).apply()

    var compactPrompt: String
        get() = prefs.getString(KEY_COMPACT_PROMPT, DEFAULT_COMPACT_PROMPT) ?: DEFAULT_COMPACT_PROMPT
        set(value) = prefs.edit().putString(KEY_COMPACT_PROMPT, value.trim().ifBlank { DEFAULT_COMPACT_PROMPT }).apply()

    var compactProviderId: String
        get() = prefs.getString(KEY_COMPACT_PROVIDER, "") ?: ""
        set(value) = prefs.edit().putString(KEY_COMPACT_PROVIDER, value).apply()

    var compactModelId: String
        get() = prefs.getString(KEY_COMPACT_MODEL, "") ?: ""
        set(value) = prefs.edit().putString(KEY_COMPACT_MODEL, value).apply()

    var clarifyMode: String
        get() = ClarifyMode.normalize(prefs.getString(KEY_CLARIFY_MODE, ClarifyMode.SMART))
        set(value) = prefs.edit().putString(KEY_CLARIFY_MODE, ClarifyMode.normalize(value)).apply()

    var clarifyMaxQuestions: Int
        get() = prefs.getInt(KEY_CLARIFY_MAX_QUESTIONS, DEFAULT_CLARIFY_MAX_QUESTIONS)
            .coerceIn(ClarifyProtocol.MIN_QUESTIONS, ClarifyProtocol.MAX_QUESTIONS)
        set(value) = prefs.edit()
            .putInt(
                KEY_CLARIFY_MAX_QUESTIONS,
                value.coerceIn(ClarifyProtocol.MIN_QUESTIONS, ClarifyProtocol.MAX_QUESTIONS),
            )
            .apply()

    var clarifyProviderId: String
        get() = prefs.getString(KEY_CLARIFY_PROVIDER, "") ?: ""
        set(value) = prefs.edit().putString(KEY_CLARIFY_PROVIDER, value).apply()

    var clarifyModelId: String
        get() = prefs.getString(KEY_CLARIFY_MODEL, "") ?: ""
        set(value) = prefs.edit().putString(KEY_CLARIFY_MODEL, value).apply()

    var clarifyPrompt: String
        get() = prefs.getString(KEY_CLARIFY_PROMPT, ClarifyProtocol.DEFAULT_PROMPT)
            ?: ClarifyProtocol.DEFAULT_PROMPT
        set(value) = prefs.edit()
            .putString(
                KEY_CLARIFY_PROMPT,
                value.trim().ifBlank { ClarifyProtocol.DEFAULT_PROMPT },
            )
            .apply()

    /** R-09：长期记忆开关。只存本机与备份，不进入 Room、日志与统计。 */
    var memoryEnabled: Boolean
        get() = prefs.getBoolean(KEY_MEMORY_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_MEMORY_ENABLED, value).apply()

    /** R-09：用户手写的长期记忆，最多 [MemoryText.MAX_CHARS] 字；写入时硬截断。 */
    var memoryText: String
        get() = prefs.getString(KEY_MEMORY_TEXT, "") ?: ""
        set(value) = prefs.edit().putString(KEY_MEMORY_TEXT, MemoryText.truncate(value)).apply()

    fun saveMemory(enabled: Boolean, text: String) {
        prefs.edit()
            .putBoolean(KEY_MEMORY_ENABLED, enabled)
            .putString(KEY_MEMORY_TEXT, MemoryText.truncate(text))
            .apply()
    }

    var generationOverrides: GenerationOverrides
        get() = runCatching {
            generationJson.decodeFromString<GenerationOverrides>(
                prefs.getString(KEY_GENERATION_OVERRIDES, null) ?: return@runCatching GenerationOverrides()
            )
        }.getOrElse { GenerationOverrides() }.sanitized()
        set(value) = prefs.edit()
            .putString(KEY_GENERATION_OVERRIDES, generationJson.encodeToString(value.sanitized()))
            .apply()

    /**
     * R-08：模型单价表。纯本地派生数据，只存本机与备份。
     *
     * 读取时按条归一化（空白键丢弃、负数归 0、非法币种回退 CNY）；写入走 [saveModelPrices]，
     * 变更通过 [modelPricesFlow] 推给统计页 / 上下文弹窗 / 单条回答，保证「改价后全部历史重算」。
     */
    private val modelPricesState = MutableStateFlow(
        ModelPrices.decode(prefs.getString(KEY_MODEL_PRICES, null)),
    )

    val modelPricesFlow: StateFlow<List<ModelPrice>> = modelPricesState.asStateFlow()

    val modelPrices: List<ModelPrice>
        get() = modelPricesState.value

    fun saveModelPrices(prices: List<ModelPrice>) {
        val normalized = ModelPrices.normalize(prices)
        prefs.edit().putString(KEY_MODEL_PRICES, ModelPrices.encode(normalized)).apply()
        modelPricesState.value = normalized
    }

    /** 新增或覆盖单个模型的单价；0 是合法价格，不会当作「未设置」。 */
    fun saveModelPrice(price: ModelPrice) {
        val normalized = price.normalized() ?: return
        saveModelPrices(
            modelPrices.filterNot { it.matches(normalized.providerName, normalized.modelApiName) } +
                normalized.copy(updatedAt = System.currentTimeMillis()),
        )
    }

    fun clearModelPrice(providerName: String, modelApiName: String) {
        saveModelPrices(modelPrices.filterNot { it.matches(providerName, modelApiName) })
    }

    var autoTitleEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_TITLE, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_TITLE, value).apply()

    var keepKeyboardEnabled: Boolean
        get() = prefs.getBoolean(KEY_KEEP_KEYBOARD, true)
        set(value) = prefs.edit().putBoolean(KEY_KEEP_KEYBOARD, value).apply()

    /** R-16：会话右缘的回合导航（刻度 + 横条面板）是否显示；默认开启。 */
    var roundRailEnabled: Boolean
        get() = prefs.getBoolean(KEY_ROUND_RAIL, true)
        set(value) = prefs.edit().putBoolean(KEY_ROUND_RAIL, value).apply()

    /**
     * R-16：出现刻度所需的最少轮数，默认 1（两轮及以上就出现）。
     *
     * 写入与读取都夹在 1–20；旧版本安装没有这个键，直接回退到默认。
     */
    var roundRailMinRounds: Int
        get() = normalizeMinRounds(
            prefs.getInt(KEY_ROUND_RAIL_MIN_ROUNDS, ROUND_RAIL_MIN_ROUNDS_DEFAULT),
        )
        set(value) = prefs.edit()
            .putInt(KEY_ROUND_RAIL_MIN_ROUNDS, normalizeMinRounds(value))
            .apply()

    var streamingEnabled: Boolean
        get() = prefs.getBoolean(KEY_STREAMING, true)
        set(value) = prefs.edit().putBoolean(KEY_STREAMING, value).apply()

    var onboardingDone: Boolean
        get() = prefs.getBoolean(KEY_ONBOARDING_DONE, false)
        set(value) = prefs.edit().putBoolean(KEY_ONBOARDING_DONE, value).apply()

    var searchPrivacyAcknowledged: Boolean
        get() = prefs.getBoolean(KEY_SEARCH_PRIVACY_ACK, false)
        set(value) = prefs.edit().putBoolean(KEY_SEARCH_PRIVACY_ACK, value).apply()

    /**
     * R-14：历史会话检索开关。默认关闭；只影响之后的请求，已有历史来源仍可回看。
     */
    var historySearchEnabled: Boolean
        get() = prefs.getBoolean(KEY_HISTORY_SEARCH_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_HISTORY_SEARCH_ENABLED, value).apply()

    /** R-14：首次开启的隐私确认标记。随备份导出 / 恢复，换机后不再重复弹窗。 */
    var historySearchAcknowledged: Boolean
        get() = prefs.getBoolean(KEY_HISTORY_SEARCH_ACK, false)
        set(value) = prefs.edit().putBoolean(KEY_HISTORY_SEARCH_ACK, value).apply()

    fun saveHistorySearch(enabled: Boolean, acknowledged: Boolean) {
        prefs.edit()
            .putBoolean(KEY_HISTORY_SEARCH_ENABLED, enabled)
            .putBoolean(KEY_HISTORY_SEARCH_ACK, acknowledged)
            .apply()
    }

    var expertDefaultId: String
        get() = prefs.getString(KEY_EXPERT_DEFAULT_ID, "") ?: ""
        set(value) {
            if (value.isBlank()) {
                prefs.edit().remove(KEY_EXPERT_DEFAULT_ID).apply()
            } else {
                prefs.edit().putString(KEY_EXPERT_DEFAULT_ID, value).apply()
            }
        }

    var mapCity: String
        get() = prefs.getString(KEY_MAP_CITY, "") ?: ""
        set(value) = prefs.edit().putString(KEY_MAP_CITY, value.trim()).apply()

    var mapLatitude: Double?
        get() = prefs.getFloat(KEY_MAP_LAT, Float.NaN).takeUnless { it.isNaN() }?.toDouble()
        set(value) {
            if (value == null) {
                prefs.edit().remove(KEY_MAP_LAT).apply()
            } else {
                prefs.edit().putFloat(KEY_MAP_LAT, value.toFloat()).apply()
            }
        }

    var mapLongitude: Double?
        get() = prefs.getFloat(KEY_MAP_LNG, Float.NaN).takeUnless { it.isNaN() }?.toDouble()
        set(value) {
            if (value == null) {
                prefs.edit().remove(KEY_MAP_LNG).apply()
            } else {
                prefs.edit().putFloat(KEY_MAP_LNG, value.toFloat()).apply()
            }
        }

    fun saveMapReference(city: String, latitude: Double?, longitude: Double?) {
        mapCity = city
        mapLatitude = latitude
        mapLongitude = longitude
    }

    val searchHistory: List<String>
        get() = runCatching {
            prefs.getString(KEY_SEARCH_HISTORY, null)
                ?.let { generationJson.decodeFromString<List<String>>(it) }
        }.getOrNull().orEmpty()

    fun recordSearch(query: String): List<String> {
        val term = query.trim().take(MAX_SEARCH_TERM_LENGTH)
        if (term.isBlank()) return searchHistory
        val current = searchHistory
        if (current.firstOrNull() == term) return current
        val updated = (listOf(term) + current.filterNot { it.equals(term, ignoreCase = true) })
            .take(MAX_SEARCH_HISTORY)
        prefs.edit()
            .putString(KEY_SEARCH_HISTORY, generationJson.encodeToString(updated))
            .apply()
        return updated
    }

    fun clearSearchHistory() {
        prefs.edit().remove(KEY_SEARCH_HISTORY).apply()
    }

    /**
     * R-07：来源阅读页「将联网读取该页面」的行内提示只出现一次。
     *
     * 只是一条本地开关，不进 `.paperchat`、不进统计，与搜索隐私提示同一类偏好。
     */
    var readerNetworkNoticeShown: Boolean
        get() = prefs.getBoolean(KEY_READER_NOTICE_SHOWN, false)
        set(value) = prefs.edit().putBoolean(KEY_READER_NOTICE_SHOWN, value).apply()

    fun saveAppearance(
        paperTone: String,
        darkMode: String,
        fontScale: Float,
        chatButtonOpacity: Float,
        chatBackgroundUri: String,
        chatBackgroundBlur: Float,
        motionScale: Float,
        pageTransitionStyle: PageTransitionStyle,
        contextBudgetEnabled: Boolean,
        autoTitleEnabled: Boolean,
        keepKeyboardEnabled: Boolean,
        streamingEnabled: Boolean,
        roundRailEnabled: Boolean,
        roundRailMinRounds: Int,
    ) {
        prefs.edit()
            .putString(KEY_PAPER_TONE, PaperTone.normalize(paperTone))
            .putString(KEY_DARK_MODE, DarkMode.normalize(darkMode))
            .putFloat(KEY_FONT_SCALE, FontScale.normalize(fontScale))
            .putFloat(KEY_CHAT_BUTTON_OPACITY, chatButtonOpacity.coerceIn(0f, 1f))
            .putString(KEY_CHAT_BACKGROUND_URI, chatBackgroundUri)
            .putFloat(KEY_CHAT_BACKGROUND_BLUR, chatBackgroundBlur.coerceIn(0f, 30f))
            .putFloat(KEY_MOTION_SCALE, MotionScale.normalize(motionScale))
            .putString(KEY_PAGE_TRANSITION_STYLE, pageTransitionStyle.id)
            .putBoolean(KEY_CONTEXT_BUDGET, contextBudgetEnabled)
            .putBoolean(KEY_AUTO_TITLE, autoTitleEnabled)
            .putBoolean(KEY_KEEP_KEYBOARD, keepKeyboardEnabled)
            .putBoolean(KEY_STREAMING, streamingEnabled)
            .putBoolean(KEY_ROUND_RAIL, roundRailEnabled)
            .putInt(KEY_ROUND_RAIL_MIN_ROUNDS, normalizeMinRounds(roundRailMinRounds))
            .apply()
    }

    fun saveCompact(
        autoEnabled: Boolean,
        recentMessages: Int,
        prompt: String,
        providerId: String,
        modelId: String,
    ) {
        autoCompactEnabled = autoEnabled
        compactRecentMessages = recentMessages
        compactPrompt = prompt
        compactProviderId = providerId
        compactModelId = modelId
    }

    fun saveGeneration(overrides: GenerationOverrides) {
        generationOverrides = overrides
    }

    fun saveClarify(
        mode: String,
        maxQuestions: Int,
        prompt: String,
        providerId: String,
        modelId: String,
    ) {
        clarifyMode = mode
        clarifyMaxQuestions = maxQuestions
        clarifyPrompt = prompt
        clarifyProviderId = providerId
        clarifyModelId = modelId
    }

    fun saveSearch(
        provider: String,
        count: Int,
        fetchContent: Boolean,
        defaultMode: String,
        bochaKey: String,
        deepSeekKey: String? = null,
        deepSeekBaseUrl: String? = null,
        bochaBaseUrl: String? = null,
        timeoutMs: Int? = null,
        freshness: String? = null,
        deepSeekEnabled: Boolean? = null,
        bochaEnabled: Boolean? = null,
    ) {
        this.searchProvider = SearchKind.fromId(provider).id
        this.searchCount = count
        this.searchFetch = fetchContent
        this.searchDefaultMode = SearchMode.normalize(defaultMode)
        this.bochaApiKey = bochaKey.trim()
        if (deepSeekKey != null) this.deepSeekSearchApiKey = deepSeekKey.trim()
        if (deepSeekBaseUrl != null) this.deepSeekSearchBaseUrl = deepSeekBaseUrl
        if (bochaBaseUrl != null) this.bochaBaseUrl = bochaBaseUrl
        if (timeoutMs != null) this.searchTimeoutMs = timeoutMs
        if (freshness != null) this.bochaFreshness = freshness
        if (deepSeekEnabled != null) this.deepSeekSearchEnabled = deepSeekEnabled
        if (bochaEnabled != null) this.bochaSearchEnabled = bochaEnabled
    }

    fun ensureBochaDebugKey(bochaKey: String) {
        if (bochaKey.isNotBlank() && bochaApiKey.isBlank()) {
            secrets.put(KEY_BOCHA_API_KEY, bochaKey)
        }
    }

    fun loadLegacyProviders(): List<LegacyProviderConfig> = listOf(
        legacy("deepseek", "deepseek-flash", "https://api.deepseek.com"),
        legacy("openai", "gpt-4o-mini", "https://api.openai.com/v1"),
        legacy("anthropic", "claude-sonnet-4-5", "https://api.anthropic.com"),
    )

    fun legacyDeepSeekKey(): String =
        secrets.get("provider_key_deepseek")
            ?: secrets.get(KEY_LEGACY_API_KEY)
            ?: ""

    private fun legacy(id: String, defaultModel: String, defaultBaseUrl: String): LegacyProviderConfig {
        val apiKey = (
            secrets.get("provider_key_$id")
                ?: if (id == "deepseek") secrets.get(KEY_LEGACY_API_KEY) else null
            ).orEmpty()
        val model = (
            prefs.getString("provider_model_$id", null)
                ?: if (id == "deepseek") prefs.getString(KEY_LEGACY_MODEL, defaultModel) else defaultModel
            ) ?: defaultModel
        val baseUrl = (
            prefs.getString("provider_base_$id", null)
                ?: if (id == "deepseek") prefs.getString(KEY_LEGACY_BASE_URL, defaultBaseUrl) else defaultBaseUrl
            ) ?: defaultBaseUrl
        return LegacyProviderConfig(id = id, apiKey = apiKey, model = model, baseUrl = baseUrl)
    }

    fun exportBackup() = com.paperchat.data.backup.BackupSettings(
        deepSeekSearchBaseUrl = deepSeekSearchBaseUrl,
        bochaBaseUrl = bochaBaseUrl,
        searchTimeoutMs = searchTimeoutMs,
        bochaFreshness = bochaFreshness,
        searchProvider = searchProvider,
        deepSeekSearchEnabled = deepSeekSearchEnabled,
        bochaSearchEnabled = bochaSearchEnabled,
        searchCount = searchCount,
        searchFetch = searchFetch,
        searchDefaultMode = searchDefaultMode,
        paperTone = paperTone,
        darkMode = darkMode,
        fontScale = fontScale,
        chatButtonOpacity = chatButtonOpacity,
        chatBackground = chatBackgroundUri.isNotBlank(),
        chatBackgroundBlur = chatBackgroundBlur,
        motionScale = motionScale,
        pageTransitionStyle = pageTransitionStyle.id,
        contextBudgetEnabled = contextBudgetEnabled,
        autoTitleEnabled = autoTitleEnabled,
        keepKeyboardEnabled = keepKeyboardEnabled,
        roundRailEnabled = roundRailEnabled,
        roundRailMinRounds = roundRailMinRounds,
        streamingEnabled = streamingEnabled,
        autoCompactEnabled = autoCompactEnabled,
        compactRecentMessages = compactRecentMessages,
        compactPrompt = compactPrompt,
        compactProviderId = compactProviderId,
        compactModelId = compactModelId,
        clarifyMode = clarifyMode,
        clarifyMaxQuestions = clarifyMaxQuestions,
        clarifyPrompt = clarifyPrompt,
        clarifyProviderId = clarifyProviderId,
        clarifyModelId = clarifyModelId,
        memoryEnabled = memoryEnabled,
        memoryText = memoryText,
        historySearchEnabled = historySearchEnabled,
        historySearchAcknowledged = historySearchAcknowledged,
        generation = generationOverrides,
        onboardingDone = onboardingDone,
        expertDefaultId = expertDefaultId,
        mapCity = mapCity,
        mapLatitude = mapLatitude,
        mapLongitude = mapLongitude,
        modelPricesJson = ModelPrices.encode(modelPrices),
    )

    fun restoreBackup(
        settings: com.paperchat.data.backup.BackupSettings,
        replace: Boolean,
        restoredChatBackgroundUri: String? = null,
    ) {
        deepSeekSearchBaseUrl = settings.deepSeekSearchBaseUrl
        bochaBaseUrl = settings.bochaBaseUrl
        searchTimeoutMs = settings.searchTimeoutMs
        bochaFreshness = settings.bochaFreshness
        searchProvider = settings.searchProvider
        deepSeekSearchEnabled = settings.deepSeekSearchEnabled
        bochaSearchEnabled = settings.bochaSearchEnabled
        searchCount = settings.searchCount
        searchFetch = settings.searchFetch
        searchDefaultMode = settings.searchDefaultMode
        paperTone = settings.paperTone
        darkMode = settings.darkMode
        fontScale = settings.fontScale
        chatButtonOpacity = settings.chatButtonOpacity
        // MERGE 与其它设置一致采用「本地优先」：本地已有背景时不动背景与模糊度，
        // 只有本地为空且备份确实带背景时才导入。
        val localBackgroundUri = chatBackgroundUri
        val adoptsRestoredBackground = replace ||
            (localBackgroundUri.isBlank() && !restoredChatBackgroundUri.isNullOrBlank())
        chatBackgroundUri = when {
            replace -> restoredChatBackgroundUri.orEmpty()
            localBackgroundUri.isNotBlank() -> localBackgroundUri
            else -> restoredChatBackgroundUri.orEmpty()
        }
        chatBackgroundBlur = if (adoptsRestoredBackground) {
            settings.chatBackgroundBlur
        } else {
            chatBackgroundBlur
        }
        motionScale = settings.motionScale
        pageTransitionStyle = PageTransitionStyle.fromId(settings.pageTransitionStyle)
        contextBudgetEnabled = settings.contextBudgetEnabled
        autoTitleEnabled = settings.autoTitleEnabled
        keepKeyboardEnabled = settings.keepKeyboardEnabled
        roundRailEnabled = settings.roundRailEnabled
        // MERGE 与其它数值设置一致取备份值；旧备份缺省 1，不会把本地调高的门槛意外清零。
        roundRailMinRounds = settings.roundRailMinRounds
        streamingEnabled = settings.streamingEnabled
        autoCompactEnabled = settings.autoCompactEnabled
        compactRecentMessages = settings.compactRecentMessages
        compactPrompt = settings.compactPrompt
        compactProviderId = settings.compactProviderId
        compactModelId = settings.compactModelId
        clarifyMode = settings.clarifyMode
        clarifyMaxQuestions = settings.clarifyMaxQuestions
        clarifyPrompt = settings.clarifyPrompt
        clarifyProviderId = settings.clarifyProviderId
        clarifyModelId = settings.clarifyModelId
        // R-09：REPLACE 用备份值；MERGE 本地优先——只有本地没有文本时才导入备份文本，
        // 开关取「本地或备份」的 OR，避免恢复把已经开启的记忆关掉。
        val restoredMemory = MemoryRestore.apply(
            local = MemoryRestore.Value(memoryEnabled, memoryText),
            backup = MemoryRestore.Value(settings.memoryEnabled, settings.memoryText),
            replace = replace,
        )
        memoryEnabled = restoredMemory.enabled
        memoryText = restoredMemory.text
        // R-14：REPLACE 用备份值；MERGE 只开关不下调——本地或备份任一侧开启就保持开启，
        // 确认标记取 OR，避免恢复把已确认的用户再弹一次。
        historySearchEnabled = if (replace) {
            settings.historySearchEnabled
        } else {
            historySearchEnabled || settings.historySearchEnabled
        }
        historySearchAcknowledged = if (replace) {
            settings.historySearchAcknowledged
        } else {
            historySearchAcknowledged || settings.historySearchAcknowledged
        }
        generationOverrides = settings.generation
        onboardingDone = if (replace) settings.onboardingDone else onboardingDone || settings.onboardingDone
        expertDefaultId = settings.expertDefaultId
        mapCity = settings.mapCity
        mapLatitude = settings.mapLatitude
        mapLongitude = settings.mapLongitude
        // R-08：REPLACE 用备份值替换本地；MERGE 本地优先，只补充本地没有的键。
        saveModelPrices(ModelPrices.restore(modelPrices, settings.modelPricesJson, replace))
        presetsSeeded = true
    }

    companion object {
        const val DEFAULT_SEARCH_COUNT = 5
        const val DEFAULT_BOCHA_BASE_URL = "https://api.bocha.cn"
        const val DEFAULT_SEARCH_TIMEOUT_MS = 8_000
        const val MIN_SEARCH_TIMEOUT_MS = 3_000
        const val MAX_SEARCH_TIMEOUT_MS = 30_000
        const val DEFAULT_FRESHNESS = "noLimit"
        const val DEFAULT_COMPACT_PROMPT = "请总结这段对话，保留用户目标、关键事实、决定、待办事项、重要附件与来源信息。只输出简洁摘要，不要回答问题或添加新事实。"
        const val DEFAULT_CLARIFY_MAX_QUESTIONS = ClarifyProtocol.DEFAULT_QUESTIONS
        const val DEFAULT_CLARIFY_PROMPT = ClarifyProtocol.DEFAULT_PROMPT
        const val MAX_SEARCH_HISTORY = 10
        const val MAX_SEARCH_TERM_LENGTH = 60

        private const val KEY_LEGACY_MODEL = "model"
        private const val KEY_LEGACY_BASE_URL = "base_url"
        private const val KEY_LEGACY_API_KEY = "deepseek_api_key"
        private const val KEY_BOCHA_API_KEY = "bocha_api_key"
        private const val KEY_DEEPSEEK_SEARCH_API_KEY = "deepseek_search_api_key"
        private const val KEY_DEEPSEEK_SEARCH_BASE_URL = "deepseek_search_base_url"
        private const val KEY_BOCHA_BASE_URL = "bocha_base_url"
        private const val KEY_SEARCH_TIMEOUT_MS = "search_timeout_ms"
        private const val KEY_BOCHA_FRESHNESS = "bocha_freshness"
        private const val KEY_SEARCH_PROVIDER = "search_provider"
        private const val KEY_DEEPSEEK_SEARCH_ENABLED = "deepseek_search_enabled"
        private const val KEY_BOCHA_SEARCH_ENABLED = "bocha_search_enabled"
        private const val KEY_SEARCH_COUNT = "search_count"
        private const val KEY_SEARCH_FETCH = "search_fetch"
        private const val KEY_SEARCH_MODE = "search_default_mode"
        private const val KEY_PRESETS_SEEDED = "presets_seeded_v4"
        private const val KEY_PAPER_TONE = "paper_tone"
        private const val KEY_DARK_MODE = "dark_mode"
        private const val KEY_FONT_SCALE = "font_scale"
        private const val KEY_CHAT_BUTTON_OPACITY = "chat_button_opacity"
        private const val KEY_CHAT_BACKGROUND_URI = "chat_background_uri"
        private const val KEY_CHAT_BACKGROUND_BLUR = "chat_background_blur"
        private const val KEY_MOTION_SCALE = "motion_scale"
        private const val KEY_PAGE_TRANSITION_STYLE = "page_transition_style"
        private const val KEY_CONTEXT_BUDGET = "context_budget_enabled"
        private const val KEY_AUTO_COMPACT = "auto_compact_enabled"
        private const val KEY_COMPACT_RECENT = "compact_recent_messages"
        private const val KEY_COMPACT_PROMPT = "compact_prompt"
        private const val KEY_COMPACT_PROVIDER = "compact_provider_id"
        private const val KEY_COMPACT_MODEL = "compact_model_id"
        private const val KEY_CLARIFY_MODE = "clarify_mode"
        private const val KEY_CLARIFY_MAX_QUESTIONS = "clarify_max_questions"
        private const val KEY_CLARIFY_PROVIDER = "clarify_provider_id"
        private const val KEY_CLARIFY_MODEL = "clarify_model_id"
        private const val KEY_CLARIFY_PROMPT = "clarify_prompt"
        private const val KEY_MEMORY_ENABLED = "memory_enabled"
        private const val KEY_MEMORY_TEXT = "memory_text"
        private const val KEY_GENERATION_OVERRIDES = "generation_overrides"
        private const val KEY_AUTO_TITLE = "auto_title_enabled"
        private const val KEY_KEEP_KEYBOARD = "keep_keyboard_enabled"
        private const val KEY_ROUND_RAIL = "round_rail_enabled"
        private const val KEY_ROUND_RAIL_MIN_ROUNDS = "round_rail_min_rounds"
        private const val KEY_STREAMING = "streaming_enabled"
        private const val KEY_ONBOARDING_DONE = "onboarding_done"
        private const val KEY_SEARCH_PRIVACY_ACK = "search_privacy_acknowledged"
        private const val KEY_HISTORY_SEARCH_ENABLED = "history_search_enabled"
        private const val KEY_HISTORY_SEARCH_ACK = "history_search_acknowledged"
        private const val KEY_READER_NOTICE_SHOWN = "reader_network_notice_shown"
        private const val KEY_EXPERT_DEFAULT_ID = "expert_default_id"
        private const val KEY_MAP_CITY = "map_city"
        private const val KEY_MAP_LAT = "map_latitude"
        private const val KEY_MAP_LNG = "map_longitude"
        private const val KEY_AMAP_PRIVACY_DECIDED = "amap_privacy_decided"
        private const val KEY_AMAP_PRIVACY_AGREED = "amap_privacy_agreed"
        private const val KEY_SEARCH_HISTORY = "conversation_search_history"
        private const val KEY_MODEL_PRICES = ModelPrices.STORAGE_KEY
    }
}
