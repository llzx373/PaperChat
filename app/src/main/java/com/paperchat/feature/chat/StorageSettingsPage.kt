package com.paperchat.feature.chat

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.paperchat.data.StorageUsage
import com.paperchat.data.backup.BackupRestoreMode
import com.paperchat.feature.backup.BackupOperation
import com.paperchat.feature.backup.BackupRestoreDialog
import com.paperchat.feature.backup.BackupUiState
import com.paperchat.ui.component.PaperSectionTitle
import com.paperchat.ui.theme.PaperTheme
import java.util.Locale

/**
 * 设置 → 数据 →「存储与备份」二级页。
 *
 * 从设置页拆出的整组：备份 / 恢复两个系统文件选择器、存储占用、清理缓存、删除全部会话。
 * 这里集中了三个危险动作与若干异步状态提示，单独成页后设置页不再背这些回调。
 */
@Composable
fun StorageSettingsPage(
    storageUsage: StorageUsage,
    settingsNotice: String?,
    backupState: BackupUiState,
    onBack: () -> Unit,
    onRefreshStorage: () -> Unit,
    onClearCache: () -> Unit,
    onDeleteAllConversations: () -> Unit,
    onClearNotice: () -> Unit,
    onBackup: (android.net.Uri) -> Unit,
    onInspectBackup: (android.net.Uri) -> Unit,
    onRestoreBackup: (BackupRestoreMode) -> Unit,
    onDismissBackupPreview: () -> Unit,
    onClearBackupNotice: () -> Unit,
) {
    val colors = PaperTheme.colors
    var confirmDeleteAll by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri -> uri?.let(onBackup) }
    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let(onInspectBackup) }

    LaunchedEffect(Unit) { onRefreshStorage() }

    Column(
        modifier = Modifier
            .fillMaxSize()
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
                    text = "存储与备份",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                )
            },
            end = {},
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(top = 10.dp, bottom = 30.dp),
        ) {
            PaperSectionTitle("备份")

            ActionRow(
                title = "备份数据",
                subtitle = "会话、设置与附件打包为 .paperchat；不包含 API Key",
                onClick = {
                    val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmm", Locale.US)
                        .format(java.util.Date())
                    exportLauncher.launch("PaperChat-$stamp.paperchat")
                },
            )
            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = colors.rule.copy(alpha = 0.7f))
            Spacer(Modifier.height(14.dp))
            ActionRow(
                title = "恢复数据",
                subtitle = "先校验并预览备份，再选择合并或替换恢复",
                onClick = { restoreLauncher.launch(arrayOf("*/*")) },
            )
            backupState.operation?.let { operation ->
                Spacer(Modifier.height(12.dp))
                Text(
                    text = when (operation) {
                        BackupOperation.EXPORT -> "正在备份数据…"
                        BackupOperation.INSPECT -> "正在校验备份…"
                        BackupOperation.RESTORE -> "正在恢复数据…"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.accent,
                )
            }
            backupState.notice?.let { notice ->
                Spacer(Modifier.height(12.dp))
                NoticeRow(text = notice, onDismiss = onClearBackupNotice)
            }

            Spacer(Modifier.height(38.dp))
            PaperSectionTitle("本机存储")

            LabeledRow(
                title = "存储占用",
                subtitle = "会话数据 ${formatBytes(storageUsage.databaseBytes)} · " +
                    "附件与缓存 ${formatBytes(storageUsage.attachmentBytes)} · " +
                    "资料架 ${formatBytes(storageUsage.libraryBytes)}",
            )
            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = colors.rule.copy(alpha = 0.7f))
            Spacer(Modifier.height(14.dp))
            ActionRow(
                title = "清理缓存",
                subtitle = "删除临时图片与缓存文件，不影响会话、附件与资料架",
                onClick = onClearCache,
            )
            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = colors.rule.copy(alpha = 0.7f))
            Spacer(Modifier.height(14.dp))
            ActionRow(
                title = "删除全部会话",
                subtitle = "清空本地会话记录，操作不可撤销",
                danger = true,
                onClick = { confirmDeleteAll = true },
            )

            settingsNotice?.let { notice ->
                Spacer(Modifier.height(14.dp))
                NoticeRow(text = notice, onDismiss = onClearNotice)
            }
        }
    }

    if (confirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { confirmDeleteAll = false },
            containerColor = colors.paperElevated,
            titleContentColor = colors.ink,
            textContentColor = colors.inkSecondary,
            title = { Text("删除全部会话？", style = MaterialTheme.typography.titleMedium) },
            text = {
                Text(
                    text = "所有会话与消息都会从本机删除，且无法恢复。",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                PaperTextButton(
                    text = "删除",
                    onClick = {
                        confirmDeleteAll = false
                        onDeleteAllConversations()
                    },
                    color = colors.danger,
                )
            },
            dismissButton = {
                PaperTextButton(
                    text = "取消",
                    onClick = { confirmDeleteAll = false },
                    color = colors.inkTertiary,
                )
            },
        )
    }

    BackupRestoreDialog(
        preview = backupState.preview,
        busy = backupState.operation != null,
        onRestore = onRestoreBackup,
        onDismiss = onDismissBackupPreview,
    )
}

@Composable
private fun NoticeRow(text: String, onDismiss: () -> Unit) {
    val colors = PaperTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = colors.inkTertiary,
            modifier = Modifier
                .weight(1f)
                .semantics { liveRegion = LiveRegionMode.Polite },
        )
        PaperTextButton(
            text = "知道了",
            onClick = onDismiss,
            color = colors.inkTertiary,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

@Composable
private fun LabeledRow(title: String, subtitle: String) {
    val colors = PaperTheme.colors
    Column(Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.ink,
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = colors.inkTertiary,
            modifier = Modifier.padding(top = 3.dp),
        )
    }
}

@Composable
private fun ActionRow(
    title: String,
    subtitle: String,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = PaperTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = if (danger) colors.danger else colors.ink,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkTertiary,
                modifier = Modifier.padding(top = 3.dp),
            )
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = if (danger) colors.danger.copy(alpha = 0.7f) else colors.inkTertiary,
            modifier = Modifier.size(16.dp),
        )
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> String.format(Locale.CHINA, "%.1f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024 -> "${bytes / 1024} KB"
    else -> "$bytes B"
}
