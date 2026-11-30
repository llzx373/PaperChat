package com.paperchat.feature.chat

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.paperchat.ui.theme.PaperTheme

/**
 * 高德地图 SDK 的首次同意 / 重新授权对话框。
 *
 * 未同意时不创建任何原生地图；用户可以从地图入口重新打开这个对话框。
 */
@Composable
fun MapPrivacyDialog(
    onAgree: () -> Unit,
    onDecline: () -> Unit,
) {
    val colors = PaperTheme.colors
    AlertDialog(
        // 必须明确选一个：不能点外部把“尚未决定”当成默认同意。
        onDismissRequest = {},
        containerColor = colors.paperElevated,
        titleContentColor = colors.ink,
        textContentColor = colors.inkSecondary,
        title = { Text("启用高德地图服务？", style = MaterialTheme.typography.titleMedium) },
        text = {
            Text(
                "地图、地点卡与周边搜索由高德提供。同意后，高德 SDK 可能收集设备信息与网络状态；" +
                    "应用不会申请定位权限，也不会主动上报真实位置。你可以在之后打开地图时重新选择。",
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            PaperTextButton(
                text = "同意并启用",
                onClick = onAgree,
                color = colors.accent,
            )
        },
        dismissButton = {
            PaperTextButton(
                text = "暂不使用",
                onClick = onDecline,
                color = colors.inkTertiary,
            )
        },
    )
}
