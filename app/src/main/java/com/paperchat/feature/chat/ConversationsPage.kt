package com.paperchat.feature.chat

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.paperchat.data.ConversationEntity
import com.paperchat.ui.motion.PaperEase
import com.paperchat.ui.theme.PaperTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ConversationsPage(
    conversations: List<ConversationEntity>,
    currentId: String?,
    onSelect: (String) -> Unit,
    onNew: () -> Unit,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var confirmingId by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize()) {
        PaperTopBar(
            start = {
                PaperIcon(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回",
                    onClick = onDismiss,
                )
            },
            end = {
                PaperIcon(
                    icon = Icons.Rounded.Add,
                    contentDescription = "新对话",
                    onClick = onNew,
                )
            },
        )

        if (conversations.isEmpty()) {
            Text(
                text = "还没有纸页",
                style = MaterialTheme.typography.bodyMedium,
                color = PaperTheme.colors.inkTertiary,
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 28.dp),
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(
                    start = 22.dp,
                    end = 22.dp,
                    top = 8.dp,
                    bottom = 16.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(
                    items = conversations,
                    key = { it.id },
                ) { conversation ->
                    ConversationRow(
                        conversation = conversation,
                        selected = conversation.id == currentId,
                        confirming = confirmingId == conversation.id,
                        onSelect = { onSelect(conversation.id) },
                        onAskDelete = { confirmingId = conversation.id },
                        onCancelDelete = { confirmingId = null },
                        onConfirmDelete = {
                            onDelete(conversation.id)
                            confirmingId = null
                        },
                    )
                }
            }
        }

        Spacer(Modifier.navigationBarsPadding())
    }
}

@Composable
private fun ConversationRow(
    conversation: ConversationEntity,
    selected: Boolean,
    confirming: Boolean,
    onSelect: () -> Unit,
    onAskDelete: () -> Unit,
    onCancelDelete: () -> Unit,
    onConfirmDelete: () -> Unit,
) {
    val colors = PaperTheme.colors

    Crossfade(
        targetState = confirming,
        animationSpec = tween(180, easing = PaperEase),
        label = "deleteConfirm",
    ) { isConfirming ->
        if (isConfirming) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.wash.copy(alpha = 0.85f))
                    .padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "删除这页纸？",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.inkSecondary,
                    modifier = Modifier.weight(1f),
                )
                PaperTextButton(
                    text = "删除",
                    onClick = onConfirmDelete,
                    color = colors.danger,
                    style = MaterialTheme.typography.labelMedium,
                )
                PaperTextButton(
                    text = "保留",
                    onClick = onCancelDelete,
                    color = colors.inkTertiary,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (selected) {
                            colors.wash.copy(alpha = 0.85f)
                        } else {
                            Color.Transparent
                        },
                    )
                    .clickable(onClick = onSelect)
                    .padding(start = 12.dp, end = 0.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(5.dp)
                        .background(
                            if (selected) colors.accent else Color.Transparent,
                            CircleShape,
                        ),
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = conversation.title.ifBlank { "新纸" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = formatTime(conversation.updatedAt),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkTertiary,
                    )
                }
                PaperIcon(
                    icon = Icons.Rounded.DeleteOutline,
                    contentDescription = "删除",
                    onClick = onAskDelete,
                    tint = colors.inkTertiary,
                )
            }
        }
    }
}

private fun formatTime(timestamp: Long): String {
    val diff = System.currentTimeMillis() - timestamp
    return when {
        diff < 60_000L -> "刚刚"
        diff < 3_600_000L -> "${diff / 60_000L} 分钟前"
        diff < 86_400_000L -> "${diff / 3_600_000L} 小时前"
        else -> SimpleDateFormat("MM-dd", Locale.getDefault()).format(Date(timestamp))
    }
}
