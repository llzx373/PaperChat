package com.paperchat.feature.backup

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.paperchat.data.backup.BackupPreview
import com.paperchat.data.backup.BackupRestoreMode
import com.paperchat.feature.chat.PaperTextButton
import com.paperchat.ui.theme.PaperTheme
import java.text.DateFormat
import java.util.Date

@Composable
fun BackupRestoreDialog(
    preview: BackupPreview?,
    busy: Boolean,
    onRestore: (BackupRestoreMode) -> Unit,
    onDismiss: () -> Unit,
) {
    if (preview == null) return
    val colors = PaperTheme.colors
    var confirmReplace by remember(preview) { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = colors.paperElevated,
        titleContentColor = colors.ink,
        textContentColor = colors.inkSecondary,
        title = { Text("恢复这份备份？", style = MaterialTheme.typography.titleMedium) },
        text = {
            Text(
                text = "导出时间：${DateFormat.getDateTimeInstance().format(Date(preview.exportedAt))}\n" +
                    "来源版本：${preview.appVersion}\n\n" +
                    "${preview.conversationCount} 个会话 · ${preview.messageCount} 条消息 · " +
                    "${preview.attachmentCount} 个附件（${formatBackupBytes(preview.attachmentBytes)}）" +
                    (if (preview.libraryCount > 0) {
                        " · ${preview.libraryCount} 份资料"
                    } else {
                        ""
                    }) + "\n\n" +
                    "合并将复制会话并保留现有数据；替换将清空当前数据。备份不包含 API Key，恢复后需要重新填写。",
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            PaperTextButton(
                text = "合并恢复",
                enabled = !busy,
                onClick = { onRestore(BackupRestoreMode.MERGE) },
                color = colors.accent,
            )
        },
        dismissButton = {
            PaperTextButton(
                text = "替换恢复",
                enabled = !busy,
                onClick = { confirmReplace = true },
                color = colors.danger,
            )
        },
    )
    if (confirmReplace) {
        AlertDialog(
            onDismissRequest = { if (!busy) confirmReplace = false },
            containerColor = colors.paperElevated,
            titleContentColor = colors.ink,
            textContentColor = colors.inkSecondary,
            title = { Text("清空当前数据并替换？", style = MaterialTheme.typography.titleMedium) },
            text = {
                Text(
                    "当前会话、供应商配置和密钥将被替换。此操作无法撤销，建议先备份当前数据。",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                PaperTextButton(
                    text = "清空并恢复",
                    enabled = !busy,
                    onClick = {
                        confirmReplace = false
                        onRestore(BackupRestoreMode.REPLACE)
                    },
                    color = colors.danger,
                )
            },
            dismissButton = {
                PaperTextButton(
                    text = "取消",
                    enabled = !busy,
                    onClick = { confirmReplace = false },
                    color = colors.inkTertiary,
                )
            },
        )
    }
}

private fun formatBackupBytes(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
    bytes >= 1024 -> "${bytes / 1024} KB"
    else -> "$bytes B"
}
