package com.paperchat.feature.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.paperchat.data.context.TokenEstimator
import com.paperchat.data.prompt.SystemPromptBuilder
import com.paperchat.data.settings.MemoryText
import com.paperchat.ui.component.TokenFormat
import com.paperchat.ui.theme.PaperTheme
import kotlinx.coroutines.delay

/** 与设置页一致的自动保存防抖。 */
private const val MEMORY_SAVE_DEBOUNCE_MS = 350L
private val MIN_EDITOR_HEIGHT = 200.dp

/**
 * R-09：长期记忆页。
 *
 * 内容完全由用户手写：开关、编辑、字数与 Token、清空（二次确认）、自动保存。
 * 记忆只存本机 [com.paperchat.data.settings.SettingsStore] 与 `.paperchat` 备份；
 * 每次对话请求都会把它作为 `<user_profile>` 块发给当前供应商。
 */
@Composable
fun MemoryPage(
    initial: ChatSettings,
    onBack: () -> Unit,
    onSave: (enabled: Boolean, text: String) -> Unit,
) {
    val colors = PaperTheme.colors
    var enabled by remember { mutableStateOf(initial.memoryEnabled) }
    var text by remember { mutableStateOf(MemoryText.truncate(initial.memoryText)) }
    // 进入页面时视为已保存；第一次修改后顶栏显示「自动保存」，落库后变「已保存」。
    var saved by remember { mutableStateOf(true) }
    var firstComposition by remember { mutableStateOf(true) }
    var truncated by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var tokenEstimate by remember {
        mutableIntStateOf(estimateTokens(MemoryText.truncate(initial.memoryText)))
    }

    val latestEnabled = rememberUpdatedState(enabled)
    val latestText = rememberUpdatedState(text)

    // 字数 / Token：Token 估算只在防抖后算一次，不同步每次按键。
    LaunchedEffect(text) {
        delay(MEMORY_SAVE_DEBOUNCE_MS)
        tokenEstimate = estimateTokens(text)
    }

    LaunchedEffect(enabled, text) {
        if (firstComposition) {
            firstComposition = false
            return@LaunchedEffect
        }
        saved = false
        val snapshotText = text
        val snapshotEnabled = enabled
        delay(MEMORY_SAVE_DEBOUNCE_MS)
        onSave(snapshotEnabled, snapshotText)
        saved = true
    }

    // 页面退出立即保存一次，不等防抖。
    DisposableEffect(Unit) {
        onDispose { onSave(latestEnabled.value, latestText.value) }
    }

    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val maxEditorHeight = screenHeight * 0.6f
    val charCount = MemoryText.charCount(text)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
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
                    text = "长期记忆",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                )
            },
            end = {
                Text(
                    text = if (saved) "已保存" else "自动保存",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.inkTertiary,
                    modifier = Modifier.padding(end = 16.dp).testTag("memory-save-state"),
                )
            },
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(top = 10.dp, bottom = 30.dp),
        ) {
            SwitchRow(
                title = "在回答中参考我的偏好",
                subtitle = "开启后，这段内容会随每次对话请求发送给当前模型供应商",
                checked = enabled,
                onCheckedChange = { enabled = it },
            )

            Spacer(Modifier.height(18.dp))

            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = MIN_EDITOR_HEIGHT, max = maxEditorHeight),
                ) {
                    BasicTextField(
                        value = text,
                        onValueChange = { raw ->
                            val clamped = MemoryText.truncate(raw)
                            truncated = clamped != raw
                            text = clamped
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp)
                            .testTag("memory-editor"),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.ink),
                        cursorBrush = SolidColor(colors.accent),
                        minLines = 6,
                        maxLines = Int.MAX_VALUE,
                        decorationBox = { innerTextField ->
                            Box(Modifier.fillMaxWidth()) {
                                if (text.isEmpty()) {
                                    Text(
                                        text = "例如：称呼、语言、职业、回答偏好",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.inkTertiary,
                                    )
                                }
                                innerTextField()
                            }
                        },
                    )
                }
                HorizontalDivider(color = colors.rule.copy(alpha = 0.7f))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    PaperTextButton(
                        text = "清空",
                        onClick = { confirmClear = true },
                        color = colors.inkTertiary,
                        style = MaterialTheme.typography.labelMedium,
                        enabled = text.isNotEmpty(),
                    )
                    Text(
                        text = "$charCount / 4,000 字 · 约 ${TokenFormat.compact(tokenEstimate.toLong())} tokens",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.inkTertiary,
                        textAlign = TextAlign.End,
                        modifier = Modifier.testTag("memory-counter"),
                    )
                }
            }

            if (truncated) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "最多 4,000 字",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.accentWarm,
                    modifier = Modifier.testTag("memory-truncated"),
                )
            }

            Spacer(Modifier.height(14.dp))
            Text(
                text = "这段内容会随每次对话请求发送给当前模型供应商，只保存在本机与备份中。",
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkTertiary,
            )
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = colors.paperElevated,
            titleContentColor = colors.ink,
            textContentColor = colors.inkSecondary,
            title = { Text("清空长期记忆？", style = MaterialTheme.typography.titleMedium) },
            text = {
                Text(
                    text = "此操作不可撤销。",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                PaperTextButton(
                    text = "清空",
                    onClick = {
                        confirmClear = false
                        text = ""
                        truncated = false
                    },
                    color = colors.danger,
                )
            },
            dismissButton = {
                PaperTextButton(
                    text = "取消",
                    onClick = { confirmClear = false },
                    color = colors.inkTertiary,
                )
            },
        )
    }
}

/** 记忆块的 Token 估算；空文本不产生块，直接 0。 */
private fun estimateTokens(text: String): Int =
    SystemPromptBuilder.memoryBlock(text)?.let { TokenEstimator.estimate(it) } ?: 0
