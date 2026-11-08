package com.paperchat.feature.providers

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.paperchat.ui.component.PaperSwitch
import com.paperchat.ui.theme.PaperTheme

private enum class PendingNetworkOption {
    Cleartext,
    InsecureTls,
}

@Composable
fun NetworkSecuritySection(
    allowCleartext: Boolean,
    allowInsecureTls: Boolean,
    onAllowCleartextChange: (Boolean) -> Unit,
    onAllowInsecureTlsChange: (Boolean) -> Unit,
) {
    val colors = PaperTheme.colors
    var pending by remember { mutableStateOf<PendingNetworkOption?>(null) }

    Column(Modifier.fillMaxWidth()) {
        ToggleRow(
            title = "允许 HTTP 明文连接",
            description = "用于 Ollama、LM Studio 等局域网服务；请求内容可能被同一网络中的其他人读取。",
            checked = allowCleartext,
            onCheckedChange = { next ->
                if (next) pending = PendingNetworkOption.Cleartext
                else onAllowCleartextChange(false)
            },
        )

        Spacer(Modifier.height(12.dp))

        ToggleRow(
            title = "跳过 HTTPS 证书校验",
            description = "接受自签名或过期证书，可能遭遇中间人攻击；仅用于你信任的本地网关。",
            checked = allowInsecureTls,
            onCheckedChange = { next ->
                if (next) pending = PendingNetworkOption.InsecureTls
                else onAllowInsecureTlsChange(false)
            },
        )
    }

    pending?.let { option ->
        AlertDialog(
            onDismissRequest = { pending = null },
            containerColor = colors.paperElevated,
            titleContentColor = colors.ink,
            textContentColor = colors.inkSecondary,
            title = {
                Text(
                    when (option) {
                        PendingNetworkOption.Cleartext -> "允许 HTTP 明文连接？"
                        PendingNetworkOption.InsecureTls -> "跳过 HTTPS 证书校验？"
                    },
                )
            },
            text = {
                Text(
                    when (option) {
                        PendingNetworkOption.Cleartext ->
                            "该供应商之后的请求会以明文发送。请仅在你信任的本地网络使用，不要在公共 Wi-Fi 下连接。"

                        PendingNetworkOption.InsecureTls ->
                            "将接受自签名或过期证书，连接可能被中间人监听。请仅用于你信任的本地服务。"
                    },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        when (option) {
                            PendingNetworkOption.Cleartext -> onAllowCleartextChange(true)
                            PendingNetworkOption.InsecureTls -> onAllowInsecureTlsChange(true)
                        }
                        pending = null
                    },
                ) {
                    Text("开启", color = colors.accentWarm)
                }
            },
            dismissButton = {
                TextButton(onClick = { pending = null }) {
                    Text("取消", color = colors.inkTertiary)
                }
            },
        )
    }
}

@Composable
private fun ToggleRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = PaperTheme.colors

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.ink,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkTertiary,
            )
        }
        PaperSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            contentDescription = title,
        )
    }
}
