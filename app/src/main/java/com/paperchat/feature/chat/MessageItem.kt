package com.paperchat.feature.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.paperchat.data.MessageEntity
import com.paperchat.data.MessageRole
import com.paperchat.data.MessageStatus
import com.paperchat.ui.component.InkCursor
import com.paperchat.ui.component.ThinkingDots
import com.paperchat.ui.markdown.MarkdownView
import com.paperchat.ui.theme.PaperTheme
import kotlinx.coroutines.delay

@Composable
fun MessageItem(
    message: MessageEntity,
    streamingContent: String?,
    isStreaming: Boolean,
    onRegenerate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val content = streamingContent ?: message.content
    if (message.role == MessageRole.ASSISTANT) {
        AssistantMessage(
            message = message,
            content = content,
            isStreaming = isStreaming,
            onRegenerate = onRegenerate,
            modifier = modifier,
        )
    } else {
        UserMessage(message = message, modifier = modifier)
    }
}

@Composable
private fun UserMessage(message: MessageEntity, modifier: Modifier = Modifier) {
    val colors = PaperTheme.colors
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 330.dp)
                .clip(
                    RoundedCornerShape(
                        topStart = 20.dp,
                        topEnd = 20.dp,
                        bottomStart = 20.dp,
                        bottomEnd = 7.dp,
                    ),
                )
                .background(colors.wash.copy(alpha = 0.9f))
                .padding(horizontal = 15.dp, vertical = 11.dp),
        ) {
            Text(
                text = message.content,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.ink,
            )
        }
    }
}

@Composable
private fun AssistantMessage(
    message: MessageEntity,
    content: String,
    isStreaming: Boolean,
    onRegenerate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PaperTheme.colors

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            Modifier
                .padding(top = 9.dp)
                .size(4.dp)
                .background(colors.inkTertiary, CircleShape),
        )
        Spacer(Modifier.width(10.dp))

        Column(Modifier.weight(1f)) {
            when {
                content.isBlank() && isStreaming -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ThinkingDots(Modifier.size(42.dp, 16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "正在思考…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.inkTertiary,
                        )
                    }
                }

                content.isNotBlank() -> {
                    MarkdownView(content = content)
                }

                else -> {
                    Text(
                        text = "没有收到内容",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.inkTertiary,
                    )
                }
            }

            if (isStreaming) {
                InkCursor(
                    Modifier
                        .padding(top = 7.dp)
                        .size(8.dp),
                )
            }

            if (!isStreaming) {
                if (message.status == MessageStatus.STOPPED) {
                    Text(
                        text = "已停止",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.inkTertiary,
                        modifier = Modifier.padding(top = 7.dp),
                    )
                }

                if (message.status == MessageStatus.FAILED && !message.error.isNullOrBlank()) {
                    Text(
                        text = message.error.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.danger,
                        modifier = Modifier.padding(top = 7.dp),
                    )
                }

                if (content.isNotBlank()) {
                    AssistantFooter(
                        content = content,
                        onRegenerate = onRegenerate,
                    )
                }

                if (message.status == MessageStatus.FAILED || message.status == MessageStatus.STOPPED) {
                    Text(
                        text = "重试",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.accent,
                        modifier = Modifier
                            .padding(top = 7.dp)
                            .clickable(onClick = onRegenerate),
                    )
                }
            }
        }
    }
}

@Composable
private fun AssistantFooter(
    content: String,
    onRegenerate: () -> Unit,
) {
    val colors = PaperTheme.colors
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1200)
            copied = false
        }
    }

    Row(
        modifier = Modifier.padding(top = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FooterAction(
            label = if (copied) "已复制" else "复制",
            icon = Icons.Rounded.ContentCopy,
            onClick = {
                clipboard.setText(AnnotatedString(content))
                copied = true
            },
        )
        FooterAction(
            label = "重写",
            icon = Icons.Rounded.Refresh,
            onClick = onRegenerate,
        )
    }
}

@Composable
private fun FooterAction(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
) {
    val colors = PaperTheme.colors
    Row(
        modifier = Modifier.clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.inkTertiary,
            modifier = Modifier.size(13.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.5.sp),
            color = colors.inkTertiary,
        )
    }
}
