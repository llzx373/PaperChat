package com.paperchat.feature.chat

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.paperchat.data.context.ContextBudget
import com.paperchat.data.context.ContextUsage
import com.paperchat.data.usage.ConversationUsage
import com.paperchat.data.usage.CostCalculator
import com.paperchat.data.usage.UsageKind
import com.paperchat.data.usage.UsageSummary
import com.paperchat.ui.component.TokenFormat
import com.paperchat.ui.motion.LocalMotionScale
import com.paperchat.ui.motion.PaperEase
import com.paperchat.ui.paper.paperGlass
import com.paperchat.ui.theme.PaperTheme

@Composable
fun ContextUsageRing(
    usage: ContextUsage,
    compacting: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val percent = if (usage.limitTokens <= 0) 0 else usage.percent
    val description = if (compacting) {
        "正在整理上下文，上下文预算已用 $percent%，点击查看用量详情"
    } else {
        "上下文预算已用 $percent%，点击查看用量详情"
    }
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics {
                contentDescription = description
                role = Role.Button
            }
            .testTag("context-usage-ring")
            .graphicsLayer { alpha = if (pressed) 0.55f else 1f },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .paperGlass(CircleShape, nested = true),
            contentAlignment = Alignment.Center,
        ) {
            UsageRingVisual(
                usage = usage,
                diameter = 36.dp,
                strokeWidth = 2.5.dp,
                textSize = 9.5.sp,
            )
        }
    }
}

@Composable
fun ContextUsageDialog(
    usage: ContextUsage,
    conversationUsage: ConversationUsage,
    messageCount: Int,
    compactedMessages: Int,
    compacting: Boolean,
    compactEnabled: Boolean,
    notice: String?,
    onCompact: () -> Unit,
    onClearNotice: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = PaperTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.paperElevated,
        titleContentColor = colors.ink,
        textContentColor = colors.inkSecondary,
        title = {
            Text("上下文与用量", style = MaterialTheme.typography.titleMedium)
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .testTag("context-usage-dialog"),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                ContextSection(usage = usage, messageCount = messageCount)
                HorizontalDivider(color = colors.rule.copy(alpha = 0.7f))
                ConversationSection(conversationUsage = conversationUsage)
                HorizontalDivider(color = colors.rule.copy(alpha = 0.7f))
                CompactSection(
                    messageCount = messageCount,
                    compactedMessages = compactedMessages,
                    compacting = compacting,
                    compactEnabled = compactEnabled,
                    notice = notice,
                    onCompact = onCompact,
                    onClearNotice = onClearNotice,
                )
            }
        },
        confirmButton = {
            PaperTextButton(
                text = "关闭",
                onClick = onDismiss,
                color = colors.inkTertiary,
            )
        },
    )
}

@Composable
private fun ContextSection(
    usage: ContextUsage,
    messageCount: Int,
) {
    val colors = PaperTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        UsageRingVisual(
            usage = usage,
            diameter = 56.dp,
            strokeWidth = 3.dp,
            textSize = 11.sp,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = "已用 ${TokenFormat.compact(usage.usedTokens.toLong())} / " +
                    "${TokenFormat.compact(usage.limitTokens.toLong())} Token",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.ink,
            )
            Text(
                text = "${usage.percent}% · 模型窗口 " +
                    TokenFormat.compact(usage.contextWindow.toLong()),
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkSecondary,
            )
            if (usage.overBudget) {
                Text(
                    text = "已超出预算，下一次请求可能被裁剪或失败",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.danger,
                )
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        MetricRow(
            label = "自动裁剪",
            value = if (usage.budgetEnabled) {
                "开启 · 阈值 ${TokenFormat.compact(ContextBudget.budgetFor(usage.contextWindow).toLong())}"
            } else {
                "关闭"
            },
        )
        MetricRow(label = "输出预留", value = TokenFormat.compact(usage.outputReserve.toLong()))
        MetricRow(
            label = "系统 / 历史 / 摘要",
            value = "${TokenFormat.compact(usage.systemTokens.toLong())} / " +
                "${TokenFormat.compact(usage.historyTokens.toLong())} / " +
                TokenFormat.compact(usage.capsuleTokens.toLong()),
        )
        // R-09：长期记忆已包含在「系统」内，这里只做拆分说明，不重复计入已用。
        if (usage.memoryTokens > 0) {
            MetricRow(
                label = "其中长期记忆",
                value = "≈ ${TokenFormat.compact(usage.memoryTokens.toLong())} tokens",
                modifier = Modifier.testTag("context-usage-memory"),
            )
        }
        if (usage.toolReserveTokens > 0) {
            MetricRow(
                label = "工具预留",
                value = TokenFormat.compact(usage.toolReserveTokens.toLong()),
            )
        }
        MetricRow(label = "当前消息", value = "$messageCount 条")
    }
}

@Composable
private fun ConversationSection(conversationUsage: ConversationUsage) {
    val colors = PaperTheme.colors
    val total = conversationUsage.total
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(
            text = "本会话用量",
            style = MaterialTheme.typography.labelLarge,
            color = colors.ink,
        )
        if (total.requestCount == 0) {
            Text(
                text = "当前会话还没有模型请求",
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkTertiary,
            )
            return@Column
        }
        MetricRow(label = "模型请求", value = "${total.requestCount} 次")
        MetricRow(
            label = "输入 / 输出",
            value = "${TokenFormat.compact(total.inputTokens)} / " +
                TokenFormat.compact(total.outputTokens),
        )
        MetricRow(label = "合计", value = "${TokenFormat.compact(total.totalTokens)} Token")
        UsageKindSection(
            label = "对话",
            summary = conversationUsage.summaryFor(UsageKind.CHAT),
        )
        UsageKindSection(
            label = "压缩",
            summary = conversationUsage.summaryFor(UsageKind.COMPACT),
        )
        UsageKindSection(
            label = "澄清",
            summary = conversationUsage.summaryFor(UsageKind.CLARIFY),
        )
        if (total.unreportedCount > 0) {
            Text(
                text = "${total.unreportedCount} 次请求未回报用量",
                style = MaterialTheme.typography.bodySmall,
                color = colors.accentWarm,
            )
        }
        // R-08：本会话估算成本，按当前单价重算，未设置单价时不显示成 0。
        Column(modifier = Modifier.testTag("context-usage-cost")) {
            MetricRow(
                label = "本会话估算成本",
                value = CostCalculator.summaryText(conversationUsage.cost),
            )
            Text(
                text = "本地估算，不作为账单依据",
                style = MaterialTheme.typography.labelSmall,
                color = colors.inkTertiary,
            )
        }
    }
}

@Composable
private fun UsageKindSection(label: String, summary: UsageSummary?) {
    if (summary == null || summary.requestCount == 0) return
    val colors = PaperTheme.colors
    MetricRow(
        label = label,
        value = "${TokenFormat.compact(summary.totalTokens)} Token · ${summary.requestCount} 次",
    )
}

@Composable
private fun CompactSection(
    messageCount: Int,
    compactedMessages: Int,
    compacting: Boolean,
    compactEnabled: Boolean,
    notice: String?,
    onCompact: () -> Unit,
    onClearNotice: () -> Unit,
) {
    val colors = PaperTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(
            text = "上下文压缩",
            style = MaterialTheme.typography.labelLarge,
            color = colors.ink,
        )
        Text(
            text = if (compacting) "正在整理上下文…" else "压缩上下文",
            style = MaterialTheme.typography.labelMedium,
            color = colors.accent.copy(alpha = if (compactEnabled) 1f else 0.4f),
            modifier = Modifier
                .clickable(
                    enabled = compactEnabled,
                    role = Role.Button,
                    onClick = onCompact,
                )
                .padding(vertical = 6.dp)
                .testTag("context-compact-action"),
        )
        if (messageCount < 2) {
            Text(
                text = "消息不足，暂无可压缩的上下文",
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkTertiary,
            )
        }
        if (compactedMessages > 0) {
            Text(
                text = "已压缩 $compactedMessages 条较早消息，原文仍保留",
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkTertiary,
            )
        }
        if (!notice.isNullOrBlank()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = notice,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkTertiary,
                    modifier = Modifier.weight(1f),
                )
                PaperTextButton(
                    text = "知道了",
                    onClick = onClearNotice,
                    color = colors.inkTertiary,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}

@Composable
private fun MetricRow(label: String, value: String, modifier: Modifier = Modifier) {
    val colors = PaperTheme.colors
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = colors.inkSecondary,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.ink,
            textAlign = TextAlign.End,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}

@Composable
private fun UsageRingVisual(
    usage: ContextUsage,
    diameter: Dp,
    strokeWidth: Dp,
    textSize: TextUnit,
) {
    val colors = PaperTheme.colors
    val motionScale = LocalMotionScale.current.coerceIn(0f, 1f)
    val target = usage.fraction
    val animated by animateFloatAsState(
        targetValue = target,
        animationSpec = tween((420 * motionScale).toInt(), easing = PaperEase),
        label = "contextUsageRing",
    )
    val progress = if (motionScale <= 0f) target else animated
    val color = when {
        usage.overBudget || target > 0.85f -> colors.danger
        target >= 0.6f -> colors.gold
        else -> colors.accent
    }
    val percent = if (usage.limitTokens <= 0) 0 else usage.percent

    Box(modifier = Modifier.size(diameter), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = strokeWidth.toPx()
            val inset = stroke / 2f
            val arcSize = Size(size.width - stroke, size.height - stroke)
            val topLeft = Offset(inset, inset)
            drawArc(
                color = colors.rule.copy(alpha = 0.6f),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke),
            )
            if (progress > 0f) {
                drawArc(
                    color = color,
                    startAngle = -90f,
                    sweepAngle = 360f * progress.coerceIn(0f, 1f),
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
        }
        Text(
            text = "$percent%",
            style = MaterialTheme.typography.labelMedium.copy(fontSize = textSize),
            color = colors.ink,
            maxLines = 1,
        )
    }
}
