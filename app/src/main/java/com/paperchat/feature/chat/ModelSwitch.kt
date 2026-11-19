package com.paperchat.feature.chat

import com.paperchat.data.AttachmentEntity
import com.paperchat.data.AttachmentKind
import com.paperchat.data.EnabledModel
import com.paperchat.data.MessageRole

/**
 * R-12：显式换模型重答的纯逻辑 —— 入口门控、错误可重试分类、模型不兼容判定与列表计划。
 *
 * 这里只有无副作用的函数与数据类，Compose 与 `ChatViewModel` 只负责调用；
 * 判定规则集中在一处，JVM 单测直接覆盖，避免规则散落在 UI 条件里。
 */
object ModelSwitchRules {

    /** 可用模型少于这个数量时不出现「换模型」入口。 */
    const val MIN_AVAILABLE_MODELS = 2

    const val BLOCK_NEEDS_VISION = "历史包含图片，需要视觉模型"
    const val NOTICE_SEARCH_UNAVAILABLE = "本会话搜索将不可用"
    const val NOTICE_CONTEXT_TIGHT = "上下文窗口较小，可能触发裁剪或失败"
    const val DIALOG_TITLE = "选择重答模型"
    const val DIALOG_FOOTNOTE = "将切换本会话模型，并重写这条回答；原回答保留。"

    /**
     * 入口：助手消息底部动作区。
     *
     * 仅 assistant、当前没有流式生成、澄清空闲、可用模型 ≥ 2 时显示；
     * 模型列表还在加载（数量未知）时先显示入口，由对话框给出「正在加载模型…」。
     */
    fun shouldShowMessageAction(
        role: String,
        streaming: Boolean,
        clarifyPhase: ClarifyPhase,
        modelCount: Int,
        modelsLoading: Boolean = false,
    ): Boolean {
        if (role != MessageRole.ASSISTANT) return false
        if (streaming) return false
        if (clarifyPhase != ClarifyPhase.IDLE) return false
        return modelsLoading || modelCount >= MIN_AVAILABLE_MODELS
    }

    /**
     * 入口：错误条。
     *
     * 只有可重试的错误才提供「换模型」；401 / 402、附件不支持、无模型、本地校验错误都不显示。
     * 模型列表加载中先显示，点击后在对话框里给出加载态。
     */
    fun shouldShowErrorAction(
        message: String?,
        modelCount: Int,
        clarifyBusy: Boolean,
        modelsLoading: Boolean = false,
    ): Boolean {
        if (clarifyBusy) return false
        if (!isRetryableError(message)) return false
        return modelsLoading || modelCount >= MIN_AVAILABLE_MODELS
    }

    /** 错误分类；未知错误按可重试处理，与既有「重试」入口保持一致。 */
    fun classifyError(message: String?): ModelSwitchErrorKind {
        val text = message?.trim().orEmpty()
        if (text.isEmpty()) return ModelSwitchErrorKind.UNKNOWN
        val lower = text.lowercase()

        // 先排除必须去设置解决的错误，它们换模型也解决不了。
        if (AUTH_MARKERS.any { lower.contains(it) }) return ModelSwitchErrorKind.AUTH
        if (BALANCE_MARKERS.any { lower.contains(it) }) return ModelSwitchErrorKind.BALANCE
        if (ATTACHMENT_MARKERS.any { lower.contains(it) }) return ModelSwitchErrorKind.ATTACHMENT
        if (NO_MODEL_MARKERS.any { lower.contains(it) }) return ModelSwitchErrorKind.NO_MODEL

        if (CONTEXT_MARKERS.any { lower.contains(it) }) return ModelSwitchErrorKind.CONTEXT_OVERFLOW
        if (EMPTY_MARKERS.any { lower.contains(it) }) return ModelSwitchErrorKind.EMPTY_CONTENT
        if (RATE_LIMIT_MARKERS.any { lower.contains(it) }) return ModelSwitchErrorKind.RATE_LIMIT
        if (TIMEOUT_MARKERS.any { lower.contains(it) }) return ModelSwitchErrorKind.TIMEOUT
        if (SERVER_MARKERS.any { lower.contains(it) }) return ModelSwitchErrorKind.SERVER
        if (NETWORK_MARKERS.any { lower.contains(it) }) return ModelSwitchErrorKind.NETWORK
        if (MODEL_MARKERS.any { lower.contains(it) }) return ModelSwitchErrorKind.MODEL_UNAVAILABLE
        if (LOCAL_MARKERS.any { lower.contains(it) }) return ModelSwitchErrorKind.LOCAL

        val code = httpCode(text) ?: return ModelSwitchErrorKind.UNKNOWN
        return when {
            code == 401 || code == 403 -> ModelSwitchErrorKind.AUTH
            code == 402 -> ModelSwitchErrorKind.BALANCE
            code == 429 -> ModelSwitchErrorKind.RATE_LIMIT
            code == 408 -> ModelSwitchErrorKind.TIMEOUT
            code in 500..599 -> ModelSwitchErrorKind.SERVER
            else -> ModelSwitchErrorKind.UNKNOWN
        }
    }

    fun isRetryableError(message: String?): Boolean = classifyError(message).retryable

    /**
     * 对话框选项：按传入顺序（供应商默认 → 模型默认 → 排序）逐行给出可用性判定。
     *
     * - 历史含图片且模型不支持视觉：置灰并给出原因。
     * - 搜索开启但模型不支持工具：仍可选，只提示「本会话搜索将不可用」。
     * - 上下文窗口小于当前估算：淡色提示，仍可选。
     */
    fun planOptions(
        models: List<EnabledModel>,
        currentModelId: String?,
        historyHasImages: Boolean,
        searchActive: Boolean,
        estimatedHistoryTokens: Int,
    ): List<ModelSwitchOption> = models.map { enabled ->
        val model = enabled.model
        val blockReason = if (historyHasImages && !model.supportsVision) {
            BLOCK_NEEDS_VISION
        } else {
            null
        }
        val notice = when {
            searchActive && !model.supportsTools -> NOTICE_SEARCH_UNAVAILABLE
            else -> null
        }
        val contextTight = estimatedHistoryTokens > 0 &&
            model.contextWindow > 0 &&
            model.contextWindow < estimatedHistoryTokens
        ModelSwitchOption(
            enabledModel = enabled,
            selected = currentModelId != null && model.id == currentModelId,
            enabled = blockReason == null,
            blockReason = blockReason,
            notice = notice,
            contextTight = contextTight,
        )
    }

    /** 历史（活动分支）里是否含图片附件：只有图片才要求视觉模型。 */
    fun historyHasImages(
        messageIds: Collection<String>,
        attachments: Map<String, List<AttachmentEntity>>,
    ): Boolean = messageIds.any { id ->
        attachments[id].orEmpty().any { AttachmentKind.isImage(it.kind) }
    }

    /** 当前请求的 Token 估算：优先用完整估算，退化为历史 Token。 */
    fun estimatedTokens(usedTokens: Int, historyTokens: Int): Int =
        if (usedTokens > 0) usedTokens else historyTokens

    private fun httpCode(text: String): Int? =
        HTTP_CODE.find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()

    private val HTTP_CODE = Regex("""HTTP[\s:]*(\d{3})""", RegexOption.IGNORE_CASE)

    private val AUTH_MARKERS = listOf(
        "api key",
        "apikey",
        "密钥",
        "未授权",
        "没有权限",
        "unauthorized",
        "invalid_api_key",
        "401",
        "403",
    )

    private val BALANCE_MARKERS = listOf(
        "余额",
        "402",
        "insufficient_quota",
        "insufficient balance",
        "billing",
        "欠费",
    )

    private val ATTACHMENT_MARKERS = listOf(
        "附件",
        "图片输入",
        "不支持图片",
        "最多 4 张",
        "attachment",
        "unsupported image",
    )

    private val NO_MODEL_MARKERS = listOf(
        "没有可用模型",
        "暂无可用模型",
        "添加并启用模型",
        "no available model",
    )

    private val CONTEXT_MARKERS = listOf(
        "上下文过长",
        "上下文超",
        "超出上下文",
        "context_length",
        "context length",
        "maximum context",
        "token 超出",
    )

    private val EMPTY_MARKERS = listOf(
        "没有收到回复",
        "内容为空",
        "empty response",
    )

    private val RATE_LIMIT_MARKERS = listOf(
        "过于频繁",
        "429",
        "限流",
        "rate limit",
        "too many requests",
    )

    private val TIMEOUT_MARKERS = listOf(
        "超时",
        "timeout",
        "timed out",
    )

    private val SERVER_MARKERS = listOf(
        "服务暂时不可用",
        "服务器错误",
        "server error",
        "bad gateway",
        "service unavailable",
        "502",
        "503",
        "504",
    )

    private val NETWORK_MARKERS = listOf(
        "网络",
        "连接",
        "主机",
        "无法解析",
        "不可达",
        "断网",
        "socket",
        "tls",
        "证书",
        "network",
        "connection",
    )

    private val MODEL_MARKERS = listOf(
        "模型不存在",
        "模型不可用",
        "不支持该模型",
        "模型请求了当前不可用的工具",
        "model not found",
        "does not exist",
        "model_not_found",
    )

    private val LOCAL_MARKERS = listOf(
        "编辑消息时",
        "专家未启用",
        "请先在设置中",
        "端点",
        "本地校验",
    )
}

/** R-12：错误分类。[retryable] 决定错误条是否显示「换模型」。 */
enum class ModelSwitchErrorKind(val retryable: Boolean) {
    NETWORK(true),
    TIMEOUT(true),
    RATE_LIMIT(true),
    SERVER(true),
    MODEL_UNAVAILABLE(true),
    CONTEXT_OVERFLOW(true),
    EMPTY_CONTENT(true),

    /** 未知错误：沿用既有「重试」入口的宽松口径，仍可换模型重答。 */
    UNKNOWN(true),

    AUTH(false),
    BALANCE(false),
    ATTACHMENT(false),
    NO_MODEL(false),
    LOCAL(false),
}

/** R-12：对话框里的一行。[enabled] = false 时置灰并用 [blockReason] 说明原因。 */
data class ModelSwitchOption(
    val enabledModel: EnabledModel,
    val selected: Boolean,
    val enabled: Boolean,
    val blockReason: String? = null,
    val notice: String? = null,
    val contextTight: Boolean = false,
) {
    val modelId: String
        get() = enabledModel.model.id

    val providerId: String
        get() = enabledModel.model.providerId

    val displayName: String
        get() = enabledModel.model.displayName

    val providerName: String
        get() = enabledModel.providerName

    /** 能力标签：视觉 / 工具 / 推理，按能力开关顺序拼装。 */
    val capabilities: List<String>
        get() = buildList {
            if (enabledModel.model.supportsVision) add("视觉")
            if (enabledModel.model.supportsTools) add("工具")
            if (enabledModel.model.supportsReasoning) add("推理")
        }

    /** TalkBack：一行读完模型名、供应商、能力、不可用原因与选中态。 */
    val spokenLabel: String
        get() = buildString {
            append(displayName)
            append("，供应商 ")
            append(providerName)
            if (capabilities.isNotEmpty()) {
                append("，能力 ")
                append(capabilities.joinToString(" "))
            }
            if (!enabled) {
                append("，不可选择：")
                append(blockReason.orEmpty())
            } else {
                notice?.let {
                    append("，")
                    append(it)
                }
                if (contextTight) {
                    append("，")
                    append(ModelSwitchRules.NOTICE_CONTEXT_TIGHT)
                }
            }
            if (selected) append("，已选中")
        }
}
