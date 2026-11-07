package com.paperchat.feature.chat

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.paperchat.ui.theme.PaperTheme

@Composable
fun SettingsPage(
    initial: ChatSettings,
    onDismiss: () -> Unit,
    onSave: (apiKey: String, model: String, baseUrl: String) -> Unit,
) {
    val colors = PaperTheme.colors

    var apiKey by remember(initial) { mutableStateOf(initial.apiKey) }
    var model by remember(initial) { mutableStateOf(initial.model) }
    var baseUrl by remember(initial) { mutableStateOf(initial.baseUrl) }
    var revealKey by remember { mutableStateOf(false) }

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
                    onClick = onDismiss,
                )
            },
            end = {
                PaperTextButton(
                    text = "保存",
                    onClick = { onSave(apiKey, model, baseUrl) },
                    color = colors.accent,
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
                .padding(top = 10.dp, bottom = 26.dp),
        ) {
            FieldLabel("DeepSeek API Key")
            Spacer(Modifier.height(7.dp))
            PaperTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                placeholder = "sk-…",
                visualTransformation = if (revealKey) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                trailing = {
                    PaperIcon(
                        icon = if (revealKey) {
                            Icons.Rounded.VisibilityOff
                        } else {
                            Icons.Rounded.Visibility
                        },
                        contentDescription = if (revealKey) "隐藏密钥" else "显示密钥",
                        onClick = { revealKey = !revealKey },
                        tint = colors.inkTertiary,
                    )
                },
            )

            Spacer(Modifier.height(22.dp))
            FieldLabel("模型")
            Spacer(Modifier.height(7.dp))
            PaperTextField(
                value = model,
                onValueChange = { model = it },
            )

            Spacer(Modifier.height(22.dp))
            FieldLabel("Base URL")
            Spacer(Modifier.height(7.dp))
            PaperTextField(
                value = baseUrl,
                onValueChange = { baseUrl = it },
            )

            Spacer(Modifier.height(22.dp))
            Text(
                text = "Debug 构建会从仓库根目录 .env 读取 DEEPSEEK_API_KEY；Release 构建需要在这里手动填写。",
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkTertiary,
            )
        }
    }
}

@Composable
private fun PaperTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String? = null,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = PaperTheme.colors

    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.weight(1f),
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.ink),
                cursorBrush = SolidColor(colors.accent),
                singleLine = true,
                visualTransformation = visualTransformation,
                decorationBox = { innerTextField ->
                    Box(Modifier.padding(vertical = 10.dp)) {
                        if (value.isEmpty() && placeholder != null) {
                            Text(
                                text = placeholder,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.inkTertiary,
                            )
                        }
                        innerTextField()
                    }
                },
            )
            trailing?.invoke()
        }
        HorizontalDivider(color = colors.rule.copy(alpha = 0.7f))
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = PaperTheme.colors.inkSecondary,
    )
}
