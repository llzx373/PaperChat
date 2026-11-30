package com.paperchat.feature.chat

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.paperchat.data.EnabledModel
import com.paperchat.data.clarify.ClarifyMode
import com.paperchat.data.clarify.ClarifyProtocol
import com.paperchat.data.settings.MotionScale
import com.paperchat.data.settings.PageTransitionStyle
import com.paperchat.ui.component.PaperChoiceChip
import com.paperchat.ui.component.PaperFieldLabel
import com.paperchat.ui.component.PaperSectionTitle
import com.paperchat.ui.component.PaperTextField
import com.paperchat.ui.theme.PaperTheme
import kotlinx.coroutines.delay

/**
 * 设置 → 对话 →「上下文与澄清」二级页。
 *
 * 从设置页拆出的最长一组：上下文裁剪 / 自动压缩（保留条数、专用模型、提示词）
 * 与澄清（模式、每轮上限、判定模型、提示词）各自独立，合在同一张纸上按两个分区排列。
 */
@Composable
fun ContextSettingsPage(
    initial: ChatSettings,
    enabledModels: List<EnabledModel>,
    onBack: () -> Unit,
    onSave: (ChatSettings) -> Unit,
) {
    val colors = PaperTheme.colors
    val simplified = remember(initial) {
        initial.copy(
            motionScale = MotionScale.REDUCED,
            pageTransitionStyle = PageTransitionStyle.PAGE_COVER,
        )
    }
    var draft by remember(simplified) { mutableStateOf(simplified) }
    var dialog by remember { mutableStateOf<ContextDialog?>(null) }
    var saved by remember { mutableStateOf(false) }
    val latestDraft by rememberUpdatedState(draft)
    val latestSave by rememberUpdatedState(onSave)

    LaunchedEffect(draft) {
        delay(350)
        latestSave(draft)
        saved = true
        delay(1200)
        saved = false
    }

    // 用户改完立刻返回时，350ms 防抖协程会被取消；退出前同步保存最后一次修改。
    DisposableEffect(Unit) {
        onDispose { latestSave(latestDraft) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .navigationBarsPadding(),
    ) {
        PaperTopBar(
            start = {
                PaperIcon(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回",
                    onClick = onBack,
                )
            },
            center = {
                Text(
                    text = "上下文与澄清",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                )
            },
            end = {
                Text(
                    text = if (saved) "已保存" else "自动保存",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.inkTertiary,
                    modifier = Modifier.padding(end = 16.dp),
                )
            },
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(top = 10.dp, bottom = 30.dp),
        ) {
            PaperSectionTitle("上下文压缩")

            SwitchRow(
                title = "自动裁剪上下文",
                subtitle = "超出模型窗口时省略较早消息，并在消息流顶部提示省略条数",
                checked = draft.contextBudgetEnabled,
                onCheckedChange = { draft = draft.copy(contextBudgetEnabled = it) },
            )
            Spacer(Modifier.height(20.dp))
            SwitchRow(
                title = "自动压缩上下文",
                subtitle = "超预算时先生成摘要并保留原文；失败时仍使用普通裁剪",
                checked = draft.autoCompactEnabled,
                onCheckedChange = { draft = draft.copy(autoCompactEnabled = it) },
            )
            Spacer(Modifier.height(18.dp))
            PaperFieldLabel("压缩后保留原文")
            Spacer(Modifier.height(7.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StepButton(
                    label = "−",
                    enabled = draft.compactRecentMessages > 0,
                    onClick = {
                        draft = draft.copy(
                            compactRecentMessages =
                            (draft.compactRecentMessages - 1).coerceAtLeast(0),
                        )
                    },
                )
                Text(
                    text = "${draft.compactRecentMessages} 条",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(64.dp),
                )
                StepButton(
                    label = "+",
                    enabled = draft.compactRecentMessages < 20,
                    onClick = {
                        draft = draft.copy(
                            compactRecentMessages =
                            (draft.compactRecentMessages + 1).coerceAtMost(20),
                        )
                    },
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = "0–20 条",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkTertiary,
                )
            }
            Spacer(Modifier.height(18.dp))
            NavigationRow(
                title = "压缩模型",
                subtitle = if (draft.compactModelId.isBlank()) {
                    "跟随当前会话模型"
                } else {
                    enabledModels.firstOrNull { it.model.id == draft.compactModelId }
                        ?.let { "${it.providerName} · ${it.model.displayName}" }
                        ?: "专用模型不可用，恢复时将跟随当前会话"
                },
                onClick = { dialog = ContextDialog.CompactModel },
            )
            Spacer(Modifier.height(18.dp))
            PaperFieldLabel("压缩提示词")
            Spacer(Modifier.height(7.dp))
            PaperTextField(
                value = draft.compactPrompt,
                onValueChange = { draft = draft.copy(compactPrompt = it) },
                singleLine = false,
                minLines = 3,
            )

            Spacer(Modifier.height(38.dp))
            PaperSectionTitle("澄清")

            PaperFieldLabel("澄清模式")
            Spacer(Modifier.height(9.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    "关闭" to ClarifyMode.OFF,
                    "智能判断" to ClarifyMode.SMART,
                    "每轮必问" to ClarifyMode.ALWAYS,
                ).forEach { (label, mode) ->
                    PaperChoiceChip(
                        label = label,
                        selected = ClarifyMode.normalize(draft.clarifyMode) == mode,
                        onClick = { draft = draft.copy(clarifyMode = mode) },
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "仅对开启澄清规则的专家生效；专家关闭后，这里无法覆盖。",
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkTertiary,
            )
            Spacer(Modifier.height(18.dp))
            PaperFieldLabel("每轮问题上限")
            Spacer(Modifier.height(7.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StepButton(
                    label = "−",
                    enabled = draft.clarifyMaxQuestions > ClarifyProtocol.MIN_QUESTIONS,
                    onClick = {
                        draft = draft.copy(
                            clarifyMaxQuestions = (draft.clarifyMaxQuestions - 1)
                                .coerceAtLeast(ClarifyProtocol.MIN_QUESTIONS),
                        )
                    },
                )
                Text(
                    text = "${draft.clarifyMaxQuestions} 题",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(64.dp),
                )
                StepButton(
                    label = "+",
                    enabled = draft.clarifyMaxQuestions < ClarifyProtocol.MAX_QUESTIONS,
                    onClick = {
                        draft = draft.copy(
                            clarifyMaxQuestions = (draft.clarifyMaxQuestions + 1)
                                .coerceAtMost(ClarifyProtocol.MAX_QUESTIONS),
                        )
                    },
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = "${ClarifyProtocol.MIN_QUESTIONS}–${ClarifyProtocol.MAX_QUESTIONS} 题",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkTertiary,
                )
            }
            Spacer(Modifier.height(18.dp))
            NavigationRow(
                title = "判定模型",
                subtitle = if (draft.clarifyModelId.isBlank()) {
                    "跟随当前会话"
                } else {
                    enabledModels.firstOrNull { it.model.id == draft.clarifyModelId }
                        ?.let { "${it.providerName} · ${it.model.displayName}" }
                        ?: "专用模型不可用，判定时将跟随当前会话"
                },
                onClick = { dialog = ContextDialog.ClarifyModel },
            )
            Spacer(Modifier.height(18.dp))
            PaperFieldLabel("澄清提示词")
            Spacer(Modifier.height(7.dp))
            PaperTextField(
                value = draft.clarifyPrompt,
                onValueChange = { draft = draft.copy(clarifyPrompt = it) },
                singleLine = false,
                minLines = 4,
            )
        }
    }

    when (dialog) {
        ContextDialog.CompactModel -> CompactModelDialog(
            title = "选择压缩模型",
            models = enabledModels,
            selectedProviderId = draft.compactProviderId,
            selectedModelId = draft.compactModelId,
            onSelect = { providerId, modelId ->
                draft = draft.copy(
                    compactProviderId = providerId,
                    compactModelId = modelId,
                )
                dialog = null
            },
            onDismiss = { dialog = null },
        )

        ContextDialog.ClarifyModel -> CompactModelDialog(
            title = "选择判定模型",
            models = enabledModels,
            selectedProviderId = draft.clarifyProviderId,
            selectedModelId = draft.clarifyModelId,
            onSelect = { providerId, modelId ->
                draft = draft.copy(
                    clarifyProviderId = providerId,
                    clarifyModelId = modelId,
                )
                dialog = null
            },
            onDismiss = { dialog = null },
        )

        null -> Unit
    }
}

private enum class ContextDialog { CompactModel, ClarifyModel }
