package com.paperchat.feature.chat

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.paperchat.data.ConversationBundle
import com.paperchat.data.ConversationBundleWriter
import com.paperchat.data.ConversationEntity
import com.paperchat.ui.component.PaperTextField
import com.paperchat.ui.theme.PaperTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 会话列表的呈现风格：手机全页（卡片行）与宽屏左栏（通栏行 + 选中竖线）。 */
enum class ConversationListStyle {
    Page,
    Pane,
}

private fun ConversationListStyle.horizontalPadding() = when (this) {
    ConversationListStyle.Page -> 22.dp
    ConversationListStyle.Pane -> 14.dp
}

/**
 * 会话列表内容（搜索框 + 最近搜索 + 列表 + 归档折叠区 + 会话管理对话框）。
 *
 * R-11 从 `ConversationsPage` 抽出来，手机全页与宽屏左栏共用；搜索、排序、置顶、时间、
 * 预览、归档与重命名 / 置顶 / 归档 / 导出 / 删除全部沿用原有逻辑，不做改写。
 * 调用方负责外层顶栏（手机是「会话」，宽屏左栏是「纸页」）与底部固定入口。
 */
@Composable
fun ConversationListContent(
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
    style: ConversationListStyle = ConversationListStyle.Page,
    showExcerptsEntry: Boolean = true,
    showClearAll: Boolean = true,
) {
    val colors = PaperTheme.colors
    val context = LocalContext.current
    val showArchivedSection = query.isBlank() && archivedConversations.isNotEmpty()
    var renaming by remember { mutableStateOf<ConversationEntity?>(null) }
    var deleting by remember { mutableStateOf<ConversationEntity?>(null) }
    var confirmClearAll by remember { mutableStateOf(false) }
    // FR-R11-05：归档折叠状态用 rememberSaveable，旋转后保留。
    var showArchived by rememberSaveable { mutableStateOf(false) }
    var pendingExport by remember { mutableStateOf<Pair<String, String>?>(null) }
    var pendingBundle by remember { mutableStateOf<ConversationBundle?>(null) }
    val scope = rememberCoroutineScope()
    val horizontalPadding = style.horizontalPadding()

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/markdown"),
    ) { uri ->
        val payload = pendingExport
        pendingExport = null
        if (uri != null && payload != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { output ->
                            output.bufferedWriter(Charsets.UTF_8).use { it.write(payload.second) }
                        } ?: error("无法打开文件")
                    }.isSuccess
                }
                Toast.makeText(
                    context,
                    if (ok) "已导出 Markdown" else "导出失败",
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    val bundleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri ->
        val payload = pendingBundle
        pendingBundle = null
        if (uri != null && payload != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { output ->
                            ConversationBundleWriter.write(output, payload)
                        } ?: error("无法打开文件")
                    }.isSuccess
                }
                Toast.makeText(
                    context,
                    if (ok) "已导出会话包" else "导出失败",
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    Column(modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = horizontalPadding)) {
            PaperTextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = "搜索会话或消息…",
            )
            if (query.isBlank() && searchHistory.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "最近",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.inkTertiary,
                    )
                    searchHistory.forEach { term ->
                        PaperTextButton(
                            text = term,
                            onClick = { onQueryChange(term) },
                            color = colors.inkSecondary,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                    PaperTextButton(
                        text = "清除",
                        onClick = onClearSearchHistory,
                        color = colors.inkTertiary,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        if (conversations.isEmpty() && !showArchivedSection) {
            Column(Modifier.padding(horizontal = horizontalPadding)) {
                Text(
                    text = if (query.isBlank()) "还没有纸页" else "没有匹配的会话",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.inkTertiary,
                    modifier = Modifier.padding(vertical = 28.dp),
                )
                if (showExcerptsEntry) {
                    ExcerptsEntry(count = excerptCount, onClick = onOpenExcerpts)
                    Spacer(Modifier.height(16.dp))
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                state = listState,
                contentPadding = PaddingValues(
                    start = horizontalPadding,
                    end = horizontalPadding,
                    top = 4.dp,
                    bottom = 16.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (conversations.isEmpty()) {
                    item(key = "empty-state") {
                        Text(
                            text = if (query.isBlank()) "还没有纸页" else "没有匹配的会话",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.inkTertiary,
                            modifier = Modifier.padding(vertical = 28.dp),
                        )
                    }
                }
                items(
                    items = conversations,
                    key = { it.id },
                ) { conversation ->
                    ConversationRow(
                        conversation = conversation,
                        snippet = snippets[conversation.id],
                        selected = conversation.id == currentId,
                        style = style,
                        onSelect = { onSelect(conversation.id) },
                        onRename = { renaming = conversation },
                        onTogglePinned = {
                            onSetPinned(conversation.id, !conversation.pinned)
                        },
                        onToggleArchived = { onSetArchived(conversation.id, true) },
                        onExport = {
                            onPrepareExport(conversation.id) { fileName, content ->
                                pendingExport = fileName to content
                                exportLauncher.launch(fileName)
                            }
                        },
                        onExportBundle = {
                            onPrepareBundleExport(conversation.id) { bundle ->
                                pendingBundle = bundle
                                bundleLauncher.launch(bundle.fileName)
                            }
                        },
                        onDelete = { deleting = conversation },
                    )
                }

                if (showArchivedSection) {
                    item(key = "archived-toggle") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 14.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            PaperTextButton(
                                text = if (showArchived) {
                                    "收起已归档（${archivedConversations.size}）"
                                } else {
                                    "已归档（${archivedConversations.size}）"
                                },
                                onClick = { showArchived = !showArchived },
                                color = colors.inkTertiary,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                    if (showArchived) {
                        items(
                            items = archivedConversations,
                            key = { "archived-${it.id}" },
                        ) { conversation ->
                            ConversationRow(
                                conversation = conversation,
                                snippet = null,
                                selected = conversation.id == currentId,
                                style = style,
                                onSelect = { onSelect(conversation.id) },
                                onRename = { renaming = conversation },
                                onTogglePinned = {
                                    onSetPinned(conversation.id, !conversation.pinned)
                                },
                                onToggleArchived = {
                                    onSetArchived(conversation.id, false)
                                },
                                onExport = {
                                    onPrepareExport(conversation.id) { fileName, content ->
                                        pendingExport = fileName to content
                                        exportLauncher.launch(fileName)
                                    }
                                },
                                onExportBundle = {
                                    onPrepareBundleExport(conversation.id) { bundle ->
                                        pendingBundle = bundle
                                        bundleLauncher.launch(bundle.fileName)
                                    }
                                },
                                onDelete = { deleting = conversation },
                            )
                        }
                    }
                }

                if (query.isBlank()) {
                    if (showExcerptsEntry) {
                        item(key = "excerpts") {
                            ExcerptsEntry(
                                count = excerptCount,
                                onClick = onOpenExcerpts,
                                modifier = Modifier.padding(top = 14.dp),
                            )
                        }
                    }
                    if (showClearAll) {
                        item(key = "clear-all") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 14.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                PaperTextButton(
                                    text = "清空全部会话",
                                    onClick = { confirmClearAll = true },
                                    color = colors.danger.copy(alpha = 0.8f),
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    renaming?.let { conversation ->
        var title by remember(conversation.id) {
            mutableStateOf(conversation.title.ifBlank { "新纸" })
        }
        AlertDialog(
            onDismissRequest = { renaming = null },
            containerColor = colors.paperElevated,
            titleContentColor = colors.ink,
            textContentColor = colors.inkSecondary,
            title = { Text("重命名会话") },
            text = {
                Column {
                    PaperTextField(
                        value = title,
                        onValueChange = { title = it },
                        placeholder = "会话标题",
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "标题会立即更新；留空则恢复为「新纸」。",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkTertiary,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRename(conversation.id, title)
                        renaming = null
                    },
                ) {
                    Text("保存", color = colors.accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { renaming = null }) {
                    Text("取消", color = colors.inkTertiary)
                }
            },
        )
    }

    deleting?.let { conversation ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            containerColor = colors.paperElevated,
            titleContentColor = colors.ink,
            textContentColor = colors.inkSecondary,
            title = { Text("删除这页纸？") },
            text = {
                Text(
                    "「${conversation.title.ifBlank { "新纸" }}」及其消息、来源会一起删除。",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDelete(conversation.id)
                        deleting = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.danger),
                ) {
                    Text("删除")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) {
                    Text("保留", color = colors.inkTertiary)
                }
            },
        )
    }

    if (confirmClearAll) {
        AlertDialog(
            onDismissRequest = { confirmClearAll = false },
            containerColor = colors.paperElevated,
            titleContentColor = colors.ink,
            textContentColor = colors.inkSecondary,
            title = { Text("清空全部会话？") },
            text = { Text("所有纸页、消息和来源都会被删除，无法恢复。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onClearAll()
                        confirmClearAll = false
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.danger),
                ) {
                    Text("清空")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearAll = false }) {
                    Text("取消", color = colors.inkTertiary)
                }
            },
        )
    }
}

@Composable
internal fun ExcerptsEntry(
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    NavigationRow(
        title = "摘抄本 · $count",
        subtitle = "摘抄不参与对话检索",
        onClick = onClick,
        modifier = modifier,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ConversationRow(
    conversation: ConversationEntity,
    snippet: String?,
    selected: Boolean,
    style: ConversationListStyle,
    onSelect: () -> Unit,
    onRename: () -> Unit,
    onTogglePinned: () -> Unit,
    onToggleArchived: () -> Unit,
    onExport: () -> Unit,
    onExportBundle: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = PaperTheme.colors
    var menuOpen by remember { mutableStateOf(false) }
    val background = when {
        selected -> colors.washSelected
        conversation.pinned -> colors.washSubtle
        else -> Color.Transparent
    }
    // FR-R11-02：左栏选中态是 washSubtle 通栏 + 左侧 2dp accent 竖线，不用圆角卡片。
    val paneSelected = style == ConversationListStyle.Pane && selected

    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = if (style == ConversationListStyle.Pane) 56.dp else 62.dp)
                .then(
                    if (style == ConversationListStyle.Pane) {
                        Modifier
                            .background(
                                if (paneSelected) colors.washSubtle else Color.Transparent,
                            )
                            .then(
                                if (paneSelected) {
                                    Modifier.drawBehind {
                                        drawRect(
                                            color = colors.accent,
                                            size = Size(2.dp.toPx(), size.height),
                                        )
                                    }
                                } else {
                                    Modifier
                                },
                            )
                    } else {
                        Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(background)
                    },
                )
                .semantics {
                    if (style == ConversationListStyle.Pane) this.selected = selected
                }
                .combinedClickable(
                    role = Role.Button,
                    onClick = onSelect,
                    onLongClick = { menuOpen = true },
                )
                .padding(
                    start = if (style == ConversationListStyle.Pane) 10.dp else 12.dp,
                    end = 2.dp,
                    top = 7.dp,
                    bottom = 7.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(5.dp)
                    .background(
                        if (conversation.pinned) colors.accent else Color.Transparent,
                        CircleShape,
                    ),
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = conversation.title.ifBlank { "新纸" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (conversation.pinned) {
                        Spacer(Modifier.width(5.dp))
                        Icon(
                            imageVector = Icons.Rounded.PushPin,
                            contentDescription = "已置顶",
                            tint = colors.accent,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                    if (conversation.archived) {
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "已归档",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.inkTertiary,
                        )
                    }
                }
                val preview = conversation.preview?.takeIf { it.isNotBlank() }
                Text(
                    text = snippet ?: preview ?: "还没有消息",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (snippet != null) colors.inkSecondary else colors.inkTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
                Text(
                    text = formatTime(conversation.updatedAt),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkTertiary,
                )
            }
            Box {
                PaperIcon(
                    icon = Icons.Rounded.MoreVert,
                    contentDescription = "更多操作",
                    onClick = { menuOpen = true },
                    tint = colors.inkTertiary,
                )
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    containerColor = colors.paperElevated,
                    shape = RoundedCornerShape(16.dp),
                ) {
                    DropdownMenuItem(
                        text = { Text("重命名", style = MaterialTheme.typography.bodyMedium) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.DriveFileRenameOutline,
                                contentDescription = null,
                                tint = colors.inkSecondary,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        onClick = {
                            menuOpen = false
                            onRename()
                        },
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = if (conversation.pinned) "取消置顶" else "置顶",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.PushPin,
                                contentDescription = null,
                                tint = colors.inkSecondary,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        onClick = {
                            menuOpen = false
                            onTogglePinned()
                        },
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = if (conversation.archived) "取消归档" else "归档",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = if (conversation.archived) {
                                    Icons.Rounded.Unarchive
                                } else {
                                    Icons.Rounded.Archive
                                },
                                contentDescription = null,
                                tint = colors.inkSecondary,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        onClick = {
                            menuOpen = false
                            onToggleArchived()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("导出 Markdown", style = MaterialTheme.typography.bodyMedium) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.FileDownload,
                                contentDescription = null,
                                tint = colors.inkSecondary,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        onClick = {
                            menuOpen = false
                            onExport()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("导出会话包（含附件）", style = MaterialTheme.typography.bodyMedium) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.FolderZip,
                                contentDescription = null,
                                tint = colors.inkSecondary,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        onClick = {
                            menuOpen = false
                            onExportBundle()
                        },
                    )
                    HorizontalDivider(color = colors.rule.copy(alpha = 0.7f))
                    DropdownMenuItem(
                        text = { Text("删除", style = MaterialTheme.typography.bodyMedium, color = colors.danger) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                tint = colors.danger,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        onClick = {
                            menuOpen = false
                            onDelete()
                        },
                    )
                }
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
