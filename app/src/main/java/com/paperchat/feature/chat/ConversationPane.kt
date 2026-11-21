package com.paperchat.feature.chat

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.LibraryBooks
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.paperchat.data.ConversationBundle
import com.paperchat.data.ConversationEntity
import com.paperchat.ui.theme.PaperTheme

/**
 * R-11 宽屏左栏：标题「纸页」+ 新建 + 资料架 + 设置，下面是与手机页共用的会话列表，底部固定摘抄本入口。
 *
 * 左栏不是抽屉：没有遮罩与滑入滑出动画，宽度变化时直接重排。
 * 列表内容（搜索、排序、置顶、归档、会话管理）全部复用 [ConversationListContent]，不改搜索逻辑。
 */
@Composable
fun ConversationPane(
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
    onNew: () -> Unit,
    onOpenSettings: () -> Unit,
    onSelect: (String) -> Unit,
    onDelete: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onSetPinned: (String, Boolean) -> Unit,
    onSetArchived: (String, Boolean) -> Unit,
    onPrepareExport: (String, (String, String) -> Unit) -> Unit,
    onPrepareBundleExport: (String, (ConversationBundle) -> Unit) -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
) {
    val colors = PaperTheme.colors

    Column(
        modifier = modifier
            .fillMaxSize()
            .semantics { contentDescription = "会话列表" },
    ) {
        PaperTopBar(
            start = {
                Text(
                    text = "纸页",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                    modifier = Modifier
                        .padding(start = 10.dp)
                        .semantics { heading() },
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
                PaperIcon(
                    icon = Icons.Rounded.Settings,
                    contentDescription = "设置",
                    onClick = onOpenSettings,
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
            listState = listState,
            style = ConversationListStyle.Pane,
            showExcerptsEntry = false,
        )

        // FR-R11-02：底部固定入口，不随列表滚动。
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            ExcerptsEntry(count = excerptCount, onClick = onOpenExcerpts)
        }
        Spacer(Modifier.navigationBarsPadding())
    }
}
