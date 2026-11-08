package com.paperchat.feature.providers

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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import com.paperchat.feature.chat.PaperIcon
import com.paperchat.feature.chat.PaperTextButton
import com.paperchat.feature.chat.PaperTopBar
import com.paperchat.network.ProviderProtocol
import com.paperchat.ui.component.PaperChoiceChip
import com.paperchat.ui.component.PaperFieldLabel
import com.paperchat.ui.component.PaperSectionTitle
import com.paperchat.ui.component.PaperTextField
import com.paperchat.ui.theme.PaperTheme

@Composable
fun AddProviderPage(
    saving: Boolean,
    error: String?,
    onBack: () -> Unit,
    onCreate: (
        name: String,
        protocol: ProviderProtocol,
        baseUrl: String,
        apiKey: String,
        allowCleartext: Boolean,
        allowInsecureTls: Boolean,
    ) -> Unit,
) {
    val colors = PaperTheme.colors

    var name by remember { mutableStateOf("") }
    var protocol by remember { mutableStateOf(ProviderProtocol.OPENAI) }
    var baseUrl by remember { mutableStateOf(ProviderProtocol.OPENAI.endpointHint) }
    var apiKey by remember { mutableStateOf("") }
    var revealKey by remember { mutableStateOf(false) }
    var preset by remember { mutableStateOf("custom") }
    var allowCleartext by remember { mutableStateOf(false) }
    var allowInsecureTls by remember { mutableStateOf(false) }

    fun applyProtocol(next: ProviderProtocol) {
        if (baseUrl.isBlank() || baseUrl == protocol.endpointHint) {
            baseUrl = next.endpointHint
        }
        protocol = next
    }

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
            end = {
                PaperTextButton(
                    text = if (saving) "保存中…" else "保存",
                    onClick = {
                        if (!saving) {
                            onCreate(
                                name,
                                protocol,
                                baseUrl,
                                apiKey,
                                allowCleartext,
                                allowInsecureTls,
                            )
                        }
                    },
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
                .padding(top = 10.dp, bottom = 30.dp),
        ) {
            PaperSectionTitle("新增供应商")

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PaperChoiceChip(
                    label = "SiliconFlow",
                    selected = preset == "siliconflow",
                    onClick = {
                        preset = "siliconflow"
                        name = "SiliconFlow"
                        protocol = ProviderProtocol.OPENAI
                        baseUrl = "https://api.siliconflow.cn/v1"
                    },
                )
                PaperChoiceChip(
                    label = "Ollama",
                    selected = preset == "ollama",
                    onClick = {
                        preset = "ollama"
                        name = "Ollama"
                        protocol = ProviderProtocol.OPENAI
                        baseUrl = "http://10.0.2.2:11434/v1"
                    },
                )
                PaperChoiceChip(
                    label = "LM Studio",
                    selected = preset == "lmstudio",
                    onClick = {
                        preset = "lmstudio"
                        name = "LM Studio"
                        protocol = ProviderProtocol.OPENAI
                        baseUrl = "http://10.0.2.2:1234/v1"
                    },
                )
                PaperChoiceChip(
                    label = "自定义",
                    selected = preset == "custom",
                    onClick = {
                        preset = "custom"
                        if (name == "SiliconFlow" || name == "Ollama" || name == "LM Studio") {
                            name = ""
                        }
                    },
                )
            }
            if (preset == "ollama" || preset == "lmstudio") {
                Text(
                    text = "本地预设的 10.0.2.2 供模拟器访问电脑本机；真机请改成电脑的局域网 IP，" +
                        "并在下方开启「允许 HTTP 明文连接」。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkTertiary,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }

            Spacer(Modifier.height(20.dp))
            PaperFieldLabel("名称")
            Spacer(Modifier.height(7.dp))
            PaperTextField(
                value = name,
                onValueChange = { name = it },
                placeholder = "例如 SiliconFlow",
            )

            Spacer(Modifier.height(22.dp))
            PaperFieldLabel("协议")
            Spacer(Modifier.height(9.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ProviderProtocol.entries.forEach { item ->
                    PaperChoiceChip(
                        label = item.label,
                        selected = protocol == item,
                        onClick = { applyProtocol(item) },
                    )
                }
            }

            Spacer(Modifier.height(22.dp))
            PaperFieldLabel("接入端点")
            Spacer(Modifier.height(7.dp))
            PaperTextField(
                value = baseUrl,
                onValueChange = { baseUrl = it },
                placeholder = protocol.endpointHint,
            )
            Text(
                text = "示例：${protocol.endpointHint} · 模型列表：${protocol.modelListHint}",
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkTertiary,
                modifier = Modifier.padding(top = 4.dp),
            )

            Spacer(Modifier.height(22.dp))
            PaperFieldLabel("API Key")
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

            Spacer(Modifier.height(20.dp))
            NetworkSecuritySection(
                allowCleartext = allowCleartext,
                allowInsecureTls = allowInsecureTls,
                onAllowCleartextChange = { allowCleartext = it },
                onAllowInsecureTlsChange = { allowInsecureTls = it },
            )

            Spacer(Modifier.height(16.dp))
            Text(
                text = "保存后会自动尝试读取该供应商的模型列表，并把匹配到的 2026 模型填好默认能力值。",
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkTertiary,
            )

            if (error != null) {
                Spacer(Modifier.height(14.dp))
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.danger,
                )
            }
        }
    }
}
