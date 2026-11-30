package com.paperchat.feature.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.paperchat.data.ContextCapsuleEntity
import com.paperchat.ui.theme.PaperTheme

@Composable
fun ContextCapsuleView(
    capsule: ContextCapsuleEntity,
    recompacting: Boolean,
    enabled: Boolean,
    onRecompact: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = PaperTheme.colors
    var expanded by remember(capsule.id) { mutableStateOf(false) }
    var confirmDelete by remember(capsule.id) { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.washSubtle, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(
            text = "上下文摘要 · ${capsule.sourceMessageCount} 条消息",
            style = MaterialTheme.typography.labelMedium,
            color = colors.inkTertiary,
        )
        Text(
            text = if (expanded) capsule.summary else capsule.summary.take(160),
            style = MaterialTheme.typography.bodySmall,
            color = colors.inkSecondary,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(
                text = if (expanded) "收起" else "展开",
                style = MaterialTheme.typography.labelMedium,
                color = colors.accent,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .padding(vertical = 5.dp),
            )
            Text(
                text = if (recompacting) "正在重压缩…" else "重新压缩",
                style = MaterialTheme.typography.labelMedium,
                color = colors.accent,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clickable(
                        enabled = enabled,
                        role = Role.Button,
                        onClick = onRecompact,
                    )
                    .padding(vertical = 5.dp),
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "删除摘要",
                style = MaterialTheme.typography.labelMedium,
                color = colors.danger,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clickable(
                        enabled = enabled,
                        role = Role.Button,
                        onClick = { confirmDelete = true },
                    )
                    .padding(vertical = 5.dp),
            )
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = colors.paperElevated,
            titleContentColor = colors.ink,
            textContentColor = colors.inkSecondary,
            title = { Text("删除这段摘要？", style = MaterialTheme.typography.titleMedium) },
            text = {
                Text(
                    "只删除压缩摘要，原始消息会保留。后续请求可能重新使用普通上下文裁剪。",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                PaperTextButton(
                    text = "删除",
                    onClick = {
                        confirmDelete = false
                        onDelete()
                    },
                    color = colors.danger,
                )
            },
            dismissButton = {
                PaperTextButton(
                    text = "取消",
                    onClick = { confirmDelete = false },
                    color = colors.inkTertiary,
                )
            },
        )
    }
}
