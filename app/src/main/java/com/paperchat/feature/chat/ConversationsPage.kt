package com.paperchat.feature.chat

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.LibraryBooks
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.paperchat.data.ConversationBundle
import com.paperchat.data.ConversationEntity
import com.paperchat.ui.theme.PaperTheme

/**
 * 手机布局下的全页会话列表：顶栏（返回 / 「会话」/ 新建 + 资料架）+ 共用列表内容。
 *
 * R-11 把列表内容抽到 [ConversationListContent]，本页只保留顶栏与页面骨架，
 * 布局与交互保持原样（22dp 内边距、圆角卡片行、列表末尾的摘抄本入口）。
 */
@Composable
fun ConversationsPage(
    conversations: List<ConversationEntity>,
    archivedConversations: List<ConversationEntity>,
    snippets: Map<String, String> = emptyMap(),
    currentId: String?,
    query: String,
    searchHistory: List<String>,
    excerptCount: Int,
    onQueryChange: (String) -> Unit,
    onClearSearchHistory: () -> Unit,
    onOpenExcerpts: () -> Unit,
    onOpenLibrary: () -> Unit,
    onSelect: (String) -> Unit,
    onNew: () -> Unit,
    onDelete: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onSetPinned: (String, Boolean) -> Unit,
    onSetArchived: (String, Boolean) -> Unit,
    onPrepareExport: (String, (String, String) -> Unit) -> Unit,
    onPrepareBundleExport: (String, (ConversationBundle) -> Unit) -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = PaperTheme.colors

    Column(Modifier.fillMaxSize()) {
        PaperTopBar(
            start = {
                PaperIcon(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回",
                    onClick = onDismiss,
                )
            },
            center = {
                Text(
                    text = "会话",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                )
            },
            end = {
                PaperIcon(
                    icon = Icons.Rounded.Add,
                    contentDescription = "新对话",
                    onClick = onNew,
                )
                PaperIcon(
                    icon = Icons.Rounded.FormatQuote,
                    contentDescription = "摘抄本",
                    onClick = onOpenExcerpts,
                )
                PaperIcon(
                    icon = Icons.Rounded.LibraryBooks,
                    contentDescription = "资料架",
                    onClick = onOpenLibrary,
                )
            },
        )

        ConversationListContent(
            conversations = conversations,
            archivedConversations = archivedConversations,
            snippets = snippets,
            currentId = currentId,
            query = query,
            searchHistory = searchHistory,
            excerptCount = excerptCount,
            onQueryChange = onQueryChange,
            onClearSearchHistory = onClearSearchHistory,
            onOpenExcerpts = onOpenExcerpts,
            onSelect = onSelect,
            onDelete = onDelete,
            onRename = onRename,
            onSetPinned = onSetPinned,
            onSetArchived = onSetArchived,
            onPrepareExport = onPrepareExport,
            onPrepareBundleExport = onPrepareBundleExport,
            onClearAll = onClearAll,
            modifier = Modifier.weight(1f),
        )

        Spacer(Modifier.navigationBarsPadding())
    }
}
