package com.paperchat.data.context

import com.paperchat.data.AttachmentEntity
import com.paperchat.data.ContextCapsuleEntity
import com.paperchat.data.MessageEntity
import com.paperchat.data.MessageRole
import com.paperchat.data.attachments.AttachmentBudget
import com.paperchat.data.prompt.SystemPromptBuilder
import com.paperchat.data.settings.MemoryText
import kotlin.math.roundToInt

const val CAPSULE_SUMMARY_PREFIX =
    "以下是此前对话的压缩摘要，仅作为背景；最近原文会在其后逐字保留：\n"
const val CONTINUATION_NUDGE =
    "请从断开处继续写完，不要重复已经输出的内容，也不要重新开头。"

data class ContextUsage(
    val usedTokens: Int = 0,
    val limitTokens: Int = 0,
    val contextWindow: Int = 0,
    val outputReserve: Int = 0,
    val systemTokens: Int = 0,
    val historyTokens: Int = 0,
    val capsuleTokens: Int = 0,
    val toolReserveTokens: Int = 0,
    /**
     * R-09：长期记忆块的 Token，**已包含在 [systemTokens] 内**，
     * 用于在弹窗里单独说明「其中长期记忆」；不要再计入 usedTokens。
     */
    val memoryTokens: Int = 0,
    val budgetEnabled: Boolean = true,
) {
    val fraction: Float
        get() = if (limitTokens <= 0) {
            0f
        } else {
            (usedTokens.toFloat() / limitTokens).coerceIn(0f, 1f)
        }

    val percent: Int
        get() = (fraction * 100f).roundToInt()

    val overBudget: Boolean
        get() = limitTokens > 0 && usedTokens > limitTokens

    /**
     * 连模型真实窗口都放不下：输入与输出预留之和超过 contextWindow。
     *
     * `minKeep` 会无条件保留最新消息，可能绕过 80% 的自定义预算；此时重试没有意义，
     * 应在发请求前直接失败，避免第二次付费请求。
     */
    val exceedsModelContext: Boolean
        get() = contextWindow > 0 && usedTokens + outputReserve > contextWindow
}

data class ContextEstimate(
    val plan: ContextPlan,
    val usage: ContextUsage,
    val systemPrompt: String,
)

object ContextUsageEstimator {
    fun estimate(
        history: List<MessageEntity>,
        capsules: List<ContextCapsuleEntity>,
        attachments: Map<String, List<AttachmentEntity>>,
        clarificationBlocks: Map<String, String>,
        systemPrompt: String,
        contextWindow: Int,
        maxOutputTokens: Int,
        budgetEnabled: Boolean,
        budgetScale: Float = 1f,
        searchActive: Boolean,
        minKeep: Int,
        recentToKeep: Int,
        forceCompact: Boolean = false,
        continuation: Boolean = false,
        memoryEnabled: Boolean = false,
        memoryText: String = "",
    ): ContextEstimate {
        val turns = history.filter { message ->
            (message.role == MessageRole.USER || message.role == MessageRole.ASSISTANT) &&
                (
                    message.content.isNotBlank() ||
                        !attachments[message.id].isNullOrEmpty() ||
                        clarificationBlocks.containsKey(message.id)
                    )
        }
        val systemTokens = TokenEstimator.estimate(systemPrompt)
        // R-09：记忆块已经拼进 systemPrompt，这里单独量一次用于「其中长期记忆」这一行；
        // 只有开关开启且文本非空时 > 0，且不重复计入 usedTokens。
        val memoryTokens = MemoryText.active(memoryEnabled, memoryText)
            ?.let { SystemPromptBuilder.memoryBlock(it) }
            ?.let { TokenEstimator.estimate(it) }
            ?: 0
        val toolReserve = if (searchActive) ContextBudget.TOOL_PROMPT_RESERVE_TOKENS else 0
        val budget = if (budgetEnabled) {
            ContextBudget.inputBudget(
                contextWindow = contextWindow,
                systemTokens = systemTokens,
                maxOutputTokens = maxOutputTokens,
                toolReserveTokens = toolReserve,
                scale = budgetScale,
            )
        } else {
            UNLIMITED_BUDGET
        }
        val plan = ContextComposer.plan(
            history = turns,
            capsules = capsules,
            budget = budget,
            minKeep = minKeep,
            recentToKeep = recentToKeep,
            forceCompact = forceCompact,
            estimate = { message ->
                messageTokens(
                    message = message,
                    attachments = attachments[message.id].orEmpty(),
                    clarificationBlock = clarificationBlocks[message.id],
                )
            },
        )
        val historyTokens = plan.keptMessages.sumOf { message ->
            messageTokens(
                message = message,
                attachments = attachments[message.id].orEmpty(),
                clarificationBlock = clarificationBlocks[message.id],
            )
        }
        val capsuleTokens = plan.capsule?.let { capsule ->
            TokenEstimator.estimate(CAPSULE_SUMMARY_PREFIX + capsule.summary)
        } ?: 0
        val continuationTokens = if (continuation) {
            TokenEstimator.estimate(CONTINUATION_NUDGE)
        } else {
            0
        }
        val usedTokens = systemTokens + capsuleTokens + historyTokens +
            continuationTokens + toolReserve
        val window = if (contextWindow > 0) contextWindow else ContextBudget.DEFAULT_MAX_TOKENS
        val limitTokens = if (budgetEnabled) {
            ContextBudget.budgetFor(contextWindow)
        } else {
            window
        }
        return ContextEstimate(
            plan = plan,
            usage = ContextUsage(
                usedTokens = usedTokens,
                limitTokens = limitTokens,
                contextWindow = window,
                outputReserve = maxOutputTokens.coerceAtLeast(1),
                systemTokens = systemTokens,
                historyTokens = historyTokens,
                capsuleTokens = capsuleTokens,
                toolReserveTokens = toolReserve,
                memoryTokens = memoryTokens,
                budgetEnabled = budgetEnabled,
            ),
            systemPrompt = systemPrompt,
        )
    }

    fun messageTokens(
        message: MessageEntity,
        attachments: List<AttachmentEntity> = emptyList(),
        clarificationBlock: String? = null,
    ): Int = TokenEstimator.estimate(
        message.content + clarificationBlock?.let { "\n\n$it" }.orEmpty(),
    ) +
        ContextBudget.MESSAGE_OVERHEAD_TOKENS +
        AttachmentBudget.tokens(attachments)

    private const val UNLIMITED_BUDGET = 1_000_000_000
}
