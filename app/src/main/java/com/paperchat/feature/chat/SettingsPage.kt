package com.paperchat.feature.chat

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.paperchat.ui.paper.PaperSurface
import com.paperchat.ui.theme.PaperTheme

@Composable
fun SettingsPage(
    initial: ChatSettings,
    onDismiss: () -> Unit,
    onSave: (apiKey: String, model: String, baseUrl: String) -> Unit,
) {
    val colors = PaperTheme.colors
    val statusTop = WindowInsets.statusBars
        .asPaddingValues()
        .calculateTopPadding()

    var apiKey by remember(initial) { mutableStateOf(initial.apiKey) }
    var model by remember(initial) { mutableStateOf(initial.model) }
    var baseUrl by remember(initial) { mutableStateOf(initial.baseUrl) }
    var revealKey by remember { mutableStateOf(false) }

    PaperSurface(
        modifier = Modifier
            .fillMaxSize()
            .padding(6.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        top = statusTop + 8.dp,
                        start = 20.dp,
                        end = 8.dp,
                        bottom = 4.dp,
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "设置",
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.ink,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { onSave(apiKey, model, baseUrl) }) {
                        Text(
                            text = "保存",
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.accent,
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "关闭",
                            tint = colors.inkSecondary,
                            modifier = Modifier.size(21.dp),
                        )
                    }
                }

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
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        textStyle = MaterialTheme.typography.bodyMedium,
                        placeholder = {
                            Text("sk-…", color = colors.inkTertiary)
                        },
                        visualTransformation = if (revealKey) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            IconButton(onClick = { revealKey = !revealKey }) {
                                Icon(
                                    imageVector = if (revealKey) {
                                        Icons.Rounded.VisibilityOff
                                    } else {
                                        Icons.Rounded.Visibility
                                    },
                                    contentDescription = if (revealKey) "隐藏密钥" else "显示密钥",
                                    tint = colors.inkTertiary,
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                        },
                        colors = paperFieldColors(),
                    )

                    Spacer(Modifier.height(18.dp))
                    FieldLabel("模型")
                    Spacer(Modifier.height(7.dp))
                    OutlinedTextField(
                        value = model,
                        onValueChange = { model = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        textStyle = MaterialTheme.typography.bodyMedium,
                        colors = paperFieldColors(),
                    )

                    Spacer(Modifier.height(18.dp))
                    FieldLabel("Base URL")
                    Spacer(Modifier.height(7.dp))
                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = { baseUrl = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        textStyle = MaterialTheme.typography.bodyMedium,
                        colors = paperFieldColors(),
                    )

                    Spacer(Modifier.height(18.dp))
                    Text(
                        text = "Debug 构建会从仓库根目录 .env 读取 DEEPSEEK_API_KEY；Release 构建需要在这里手动填写。",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkTertiary,
                    )
                }
            }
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

@Composable
private fun paperFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = PaperTheme.colors.ink,
    unfocusedTextColor = PaperTheme.colors.ink,
    focusedContainerColor = PaperTheme.colors.paperElevated,
    unfocusedContainerColor = PaperTheme.colors.paperElevated,
    focusedBorderColor = PaperTheme.colors.accent.copy(alpha = 0.65f),
    unfocusedBorderColor = PaperTheme.colors.rule,
    cursorColor = PaperTheme.colors.accent,
    focusedPlaceholderColor = PaperTheme.colors.inkTertiary,
    unfocusedPlaceholderColor = PaperTheme.colors.inkTertiary,
)
