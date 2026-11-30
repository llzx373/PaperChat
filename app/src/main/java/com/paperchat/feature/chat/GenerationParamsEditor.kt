package com.paperchat.feature.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.paperchat.data.settings.GenerationCapabilities
import com.paperchat.data.settings.GenerationOverrides
import com.paperchat.ui.component.PaperFieldLabel
import com.paperchat.ui.component.PaperTextField
import com.paperchat.ui.theme.PaperTheme

@Composable
fun GenerationParamsEditor(
    initial: GenerationOverrides,
    protocol: String?,
    modelSupportsReasoning: Boolean,
    onSave: (GenerationOverrides) -> Unit,
    modifier: Modifier = Modifier,
    saveLabel: String = "保存参数",
    /** 独立页面退出时保存格式有效的修改；对话框仍由显式按钮提交。 */
    autoSaveOnDispose: Boolean = false,
) {
    val colors = PaperTheme.colors
    var temperature by remember(initial) { mutableStateOf(initial.temperature?.toString().orEmpty()) }
    var topP by remember(initial) { mutableStateOf(initial.topP?.toString().orEmpty()) }
    var topK by remember(initial) { mutableStateOf(initial.topK?.toString().orEmpty()) }
    var maxOutput by remember(initial) { mutableStateOf(initial.maxOutputTokens?.toString().orEmpty()) }
    var frequencyPenalty by remember(initial) {
        mutableStateOf(initial.frequencyPenalty?.toString().orEmpty())
    }
    var presencePenalty by remember(initial) {
        mutableStateOf(initial.presencePenalty?.toString().orEmpty())
    }
    var reasoningEffort by remember(initial) { mutableStateOf(initial.reasoningEffort.orEmpty()) }
    var thinkingBudget by remember(initial) { mutableStateOf(initial.thinkingBudget?.toString().orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    val latestSave by rememberUpdatedState(onSave)

    fun buildOverrides(): GenerationOverrides? {
        val parsedTemperature = parseGenerationFloat(temperature)
        val parsedTopP = parseGenerationFloat(topP)
        val parsedTopK = parseGenerationInt(topK)
        val parsedMaxOutput = parseGenerationInt(maxOutput)
        val parsedFrequency = parseGenerationFloat(frequencyPenalty)
        val parsedPresence = parseGenerationFloat(presencePenalty)
        val parsedThinking = parseGenerationInt(thinkingBudget)
        val invalid = listOf(
            parsedTemperature,
            parsedTopP,
            parsedTopK,
            parsedMaxOutput,
            parsedFrequency,
            parsedPresence,
            parsedThinking,
        ).any { !it.valid }
        if (invalid) return null
        return GenerationOverrides(
            temperature = parsedTemperature.value?.coerceIn(0f, 2f),
            topP = parsedTopP.value?.coerceIn(0f, 1f),
            topK = parsedTopK.value?.coerceAtLeast(1),
            maxOutputTokens = parsedMaxOutput.value?.coerceAtLeast(1),
            frequencyPenalty = parsedFrequency.value?.coerceIn(-2f, 2f),
            presencePenalty = parsedPresence.value?.coerceIn(-2f, 2f),
            reasoningEffort = reasoningEffort.ifBlank { null },
            thinkingBudget = parsedThinking.value?.coerceAtLeast(1),
        ).sanitized()
    }

    DisposableEffect(autoSaveOnDispose) {
        onDispose {
            if (autoSaveOnDispose) {
                buildOverrides()?.let(latestSave)
            }
        }
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
                text = "留空表示跟随上层或模型默认值；离开页面时会保存格式有效的内容",
            style = MaterialTheme.typography.bodySmall,
            color = colors.inkTertiary,
        )
        GenerationTextField("Temperature（0–2）", temperature, { temperature = it })
        GenerationTextField("Top P（0–1）", topP, { topP = it })
        if (protocol == null || GenerationCapabilities.supportsTopK(protocol)) {
            GenerationTextField("Top K（正整数）", topK, { topK = it })
        }
        GenerationTextField("最大输出 tokens", maxOutput, { maxOutput = it })
        if (protocol == null || GenerationCapabilities.supportsPenalties(protocol)) {
            GenerationTextField("Frequency Penalty（-2–2）", frequencyPenalty, { frequencyPenalty = it })
            GenerationTextField("Presence Penalty（-2–2）", presencePenalty, { presencePenalty = it })
        }
        if (modelSupportsReasoning && protocol != null && GenerationCapabilities.supportsThinkingBudget(protocol)) {
            GenerationTextField("思考预算 tokens", thinkingBudget, { thinkingBudget = it })
        }
        error?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = colors.danger,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PaperTextButton(
                text = "恢复默认",
                onClick = {
                    temperature = ""
                    topP = ""
                    topK = ""
                    maxOutput = ""
                    frequencyPenalty = ""
                    presencePenalty = ""
                    reasoningEffort = ""
                    thinkingBudget = ""
                    error = null
                    onSave(GenerationOverrides())
                },
                color = colors.inkTertiary,
            )
            Spacer(Modifier.weight(1f))
            PaperTextButton(
                text = saveLabel,
                onClick = {
                    val overrides = buildOverrides()
                    if (overrides == null) {
                        error = "请检查数值格式；留空表示未设置"
                        return@PaperTextButton
                    }
                    onSave(overrides)
                },
                color = colors.accent,
            )
        }
    }
}

@Composable
private fun GenerationTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
) {
    Column {
        PaperFieldLabel(label)
        Spacer(Modifier.height(5.dp))
        PaperTextField(
            value = value,
            onValueChange = onValueChange,
            label = label,
        )
    }
}

@Composable
fun ConversationSettingsDialog(
    initialTitle: String,
    initial: GenerationOverrides?,
    protocol: String?,
    modelSupportsReasoning: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, GenerationOverrides) -> Unit,
) {
    val colors = PaperTheme.colors
    var title by remember(initialTitle) { mutableStateOf(initialTitle) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.paperElevated,
        titleContentColor = colors.ink,
        textContentColor = colors.inkSecondary,
        title = { Text("对话设置", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                PaperFieldLabel("对话标题")
                Spacer(Modifier.height(5.dp))
                PaperTextField(
                    value = title,
                    onValueChange = { title = it },
                    placeholder = "新纸",
                )
                Spacer(Modifier.height(20.dp))
                GenerationParamsEditor(
                    initial = initial ?: GenerationOverrides(),
                    protocol = protocol,
                    modelSupportsReasoning = modelSupportsReasoning,
                    onSave = { overrides -> onSave(title, overrides) },
                    saveLabel = "保存",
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

private data class ParsedNumber<T>(val value: T?, val valid: Boolean)

private fun parseGenerationFloat(raw: String): ParsedNumber<Float> {
    if (raw.isBlank()) return ParsedNumber(null, true)
    val value = raw.toFloatOrNull()
    return ParsedNumber(value, value != null && value.isFinite())
}

private fun parseGenerationInt(raw: String): ParsedNumber<Int> {
    if (raw.isBlank()) return ParsedNumber(null, true)
    val value = raw.toIntOrNull()
    return ParsedNumber(value, value != null)
}
