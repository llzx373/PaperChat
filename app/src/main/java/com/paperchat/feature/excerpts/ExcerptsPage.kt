package com.paperchat.feature.excerpts

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.paperchat.data.ExcerptDates
import com.paperchat.data.ExcerptExport
import com.paperchat.data.ExcerptMarkdown
import com.paperchat.data.ExcerptRules
import com.paperchat.feature.chat.PaperIcon
import com.paperchat.feature.chat.PaperTextButton
import com.paperchat.feature.chat.PaperTopBar
import com.paperchat.ui.component.PaperTextField
import com.paperchat.ui.theme.PaperTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ExcerptsPage(
    state: ExcerptsUiState,
    onBack: () -> Unit,
    onQueryChange: (String) -> Unit,
    onClearQuery: () -> Unit,
    onUpdateNote: (String, String?) -> Unit,
    onDelete: (String) -> Unit,
    onClearAll: () -> Unit,
    onQuote: (String) -> Unit,
    onOpenSource: (ExcerptItem) -> Unit,
    onBuildExport: ((ExcerptExport?) -> Unit) -> Unit,
    onClearNotice: () -> Unit,
) {
    val colors = PaperTheme.colors
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var editingNote by remember { mutableStateOf<ExcerptItem?>(null) }
    var deleting by remember { mutableStateOf<ExcerptItem?>(null) }
    var confirmClearAll by remember { mutableStateOf(false) }
    var pendingExport by remember { mutableStateOf<ExcerptExport?>(null) }
    var exporting by remember { mutableStateOf(false) }
    var exportError by remember { mutableStateOf<String?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/markdown"),
    ) { uri ->
        val payload = pendingExport
        pendingExport = null
        if (uri == null || payload == null) {
            // 取消 SAF 不算失败，也不提示错误。
            exporting = false
        } else {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { output ->
                            output.bufferedWriter(Charsets.UTF_8).use { it.write(payload.markdown) }
                        } ?: error("无法打开文件")
                    }.isSuccess
                }
                exporting = false
                if (!ok) exportError = "导出失败，请重试"
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        PaperTopBar(
            start = {
                PaperIcon(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回",
                    onClick = onBack,
                )
            },
            center = {
                Column {
                    Text(
                        text = "摘抄本",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.ink,
                    )
                    Text(
                        text = "${state.hitCount} 条",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.inkTertiary,
                    )
                }
            },
            end = {
                PaperTextButton(
                    text = if (exporting) "正在导出…" else "导出",
                    onClick = {
                        exporting = true
                        exportError = null
                        onBuildExport { export ->
                            if (export == null) {
                                exporting = false
                                exportError = "导出失败，请重试"
                            } else {
                                pendingExport = export
                                exportLauncher.launch(export.fileName)
                            }
                        }
                    },
                    color = colors.accent,
                    style = MaterialTheme.typography.labelLarge,
                    enabled = !exporting && state.totalCount > 0,
                )
            },
        )

        Column(Modifier.padding(horizontal = 22.dp)) {
            val clearSearch: (@Composable () -> Unit)? = if (state.query.isBlank()) {
                null
            } else {
                {
                    PaperTextButton(
                        text = "清除",
                        onClick = onClearQuery,
                        color = colors.inkTertiary,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
            PaperTextField(
                value = state.query,
                onValueChange = onQueryChange,
                placeholder = "搜索摘抄、批注或会话…",
                trailing = clearSearch,
            )
            Spacer(Modifier.height(8.dp))
            state.notice?.let { notice ->
                InlineNotice(message = notice, onDismiss = onClearNotice)
            }
            exportError?.let { message ->
                InlineNotice(message = message, onDismiss = { exportError = null }, danger = true)
            }
        }

        when {
            state.totalCount == 0 && state.query.isBlank() -> EmptyExcerpts(Modifier.weight(1f))
            state.sections.isEmpty() && !state.loading -> NoSearchResult(
                onClearQuery = onClearQuery,
                modifier = Modifier.weight(1f),
            )
            else -> LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(
                    start = 22.dp,
                    end = 22.dp,
                    top = 4.dp,
                    bottom = 16.dp,
                ),
            ) {
                state.sections.forEach { section ->
                    item(key = "day-${section.items.first().id}") {
                        Text(
                            text = section.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.inkTertiary,
                            modifier = Modifier.padding(top = 14.dp, bottom = 2.dp),
                        )
                    }
                    itemsIndexed(
                        items = section.items,
                        key = { _, item -> item.id },
                    ) { index, item ->
                        ExcerptRow(
                            item = item,
                            query = state.query,
                            onCopy = {
                                clipboard.setText(AnnotatedString(item.text))
                            },
                            onQuote = { onQuote(item.text) },
                            onEditNote = { editingNote = item },
                            onDelete = { deleting = item },
                            onOpenSource = { onOpenSource(item) },
                        )
                        if (index < section.items.lastIndex) {
                            HorizontalDivider(color = colors.rule.copy(alpha = 0.7f))
                        }
                    }
                }

                if (state.query.isBlank() && state.totalCount > 0) {
                    item(key = "clear-all") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 18.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            PaperTextButton(
                                text = "清空摘抄本",
                                onClick = { confirmClearAll = true },
                                color = colors.danger.copy(alpha = 0.8f),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.navigationBarsPadding())
    }

    editingNote?.let { item ->
        EditNoteDialog(
            initial = item.note.orEmpty(),
            onDismiss = { editingNote = null },
            onSave = { note ->
                onUpdateNote(item.id, note)
                editingNote = null
            },
        )
    }

    deleting?.let { item ->
        ConfirmDialog(
            title = "删除这条摘抄？",
            body = "「${excerptPreview(item.text)}」会从摘抄本移除，无法恢复。",
            confirmLabel = "删除",
            onConfirm = {
                onDelete(item.id)
                deleting = null
            },
            onDismiss = { deleting = null },
        )
    }

    if (confirmClearAll) {
        ConfirmDialog(
            title = "清空摘抄本？",
            body = "全部摘抄与批注都会被删除，无法恢复。会话与消息不受影响。",
            confirmLabel = "清空",
            onConfirm = {
                onClearAll()
                confirmClearAll = false
            },
            onDismiss = { confirmClearAll = false },
        )
    }
}

private fun excerptPreview(text: String): String =
    if (text.length > 24) text.take(24) + "…" else text

@Composable
private fun ExcerptRow(
    item: ExcerptItem,
    query: String,
    onCopy: () -> Unit,
    onQuote: () -> Unit,
    onEditNote: () -> Unit,
    onDelete: () -> Unit,
    onOpenSource: () -> Unit,
) {
    val colors = PaperTheme.colors
    var expanded by remember(item.id) { mutableStateOf(false) }
    var overflowed by remember(item.id) { mutableStateOf(false) }
    var menuOpen by remember(item.id) { mutableStateOf(false) }
    var inlineNotice by remember(item.id) { mutableStateOf<String?>(null) }

    LaunchedEffect(inlineNotice) {
        if (inlineNotice != null) {
            delay(2_000)
            inlineNotice = null
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.weight(1f)) {
            HighlightedText(
                text = item.text,
                query = query,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.ink,
                maxLines = if (expanded) Int.MAX_VALUE else COLLAPSED_LINES,
                onLayout = { hasOverflow ->
                    if (!expanded) overflowed = hasOverflow
                },
            )
            if (overflowed || expanded) {
                PaperTextButton(
                    text = if (expanded) "收起" else "展开",
                    onClick = { expanded = !expanded },
                    color = colors.inkTertiary,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            item.note?.let { note ->
                HighlightedText(
                    text = "批注 · $note",
                    query = query,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkSecondary,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        role = Role.Button,
                        onClick = {
                            if (item.sourceValid) {
                                onOpenSource()
                            } else {
                                inlineNotice = "来源会话已删除"
                            }
                        },
                    )
                    .padding(top = 8.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HighlightedText(
                    text = item.sourceTitle,
                    query = query,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkTertiary,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "· " + if (item.sourceValid) {
                        ExcerptDates.clockLabel(item.createdAt)
                    } else {
                        ExcerptMarkdown.DELETED_SOURCE
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkTertiary,
                )
            }
            inlineNotice?.let { notice ->
                Text(
                    text = notice,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkTertiary,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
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
                    text = { Text("复制", style = MaterialTheme.typography.bodyMedium) },
                    leadingIcon = { MenuIcon(Icons.Rounded.ContentCopy, colors.inkSecondary) },
                    onClick = {
                        menuOpen = false
                        onCopy()
                        inlineNotice = "已复制"
                    },
                )
                DropdownMenuItem(
                    text = { Text("引用到输入框", style = MaterialTheme.typography.bodyMedium) },
                    leadingIcon = { MenuIcon(Icons.Rounded.FormatQuote, colors.inkSecondary) },
                    onClick = {
                        menuOpen = false
                        onQuote()
                    },
                )
                DropdownMenuItem(
                    text = { Text("编辑批注", style = MaterialTheme.typography.bodyMedium) },
                    leadingIcon = { MenuIcon(Icons.Rounded.EditNote, colors.inkSecondary) },
                    onClick = {
                        menuOpen = false
                        onEditNote()
                    },
                )
                HorizontalDivider(color = colors.rule.copy(alpha = 0.7f))
                DropdownMenuItem(
                    text = {
                        Text(
                            text = "删除",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.danger,
                        )
                    },
                    leadingIcon = { MenuIcon(Icons.Rounded.DeleteOutline, colors.danger) },
                    onClick = {
                        menuOpen = false
                        onDelete()
                    },
                )
            }
        }
    }
}

@Composable
private fun MenuIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color) {
    Icon(
        imageVector = icon,
        contentDescription = null,
        tint = tint,
        modifier = Modifier.size(16.dp),
    )
}

@Composable
private fun HighlightedText(
    text: String,
    query: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    onLayout: (Boolean) -> Unit = {},
) {
    val highlight = PaperTheme.colors.washSelected
    val annotated = remember(text, query, highlight) {
        buildHighlighted(text = text, query = query, highlight = highlight)
    }
    Text(
        text = annotated,
        style = style,
        color = color,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { onLayout(it.hasVisualOverflow) },
        modifier = modifier,
    )
}

private fun buildHighlighted(text: String, query: String, highlight: Color): AnnotatedString =
    AnnotatedString.Builder(text).apply {
        ExcerptRules.matchRanges(text, query).forEach { range ->
            addStyle(SpanStyle(background = highlight), range.first, range.last + 1)
        }
    }.toAnnotatedString()

@Composable
private fun EmptyExcerpts(modifier: Modifier = Modifier) {
    val colors = PaperTheme.colors
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "还没有摘抄。在回答里选中一段，点「摘抄」。",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.inkTertiary,
        )
    }
}

@Composable
private fun NoSearchResult(onClearQuery: () -> Unit, modifier: Modifier = Modifier) {
    val colors = PaperTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.Start,
    ) {
        Text(
            text = "没有匹配的摘抄",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.inkTertiary,
        )
        PaperTextButton(
            text = "清除搜索",
            onClick = onClearQuery,
            color = colors.accent,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

@Composable
private fun InlineNotice(message: String, onDismiss: () -> Unit, danger: Boolean = false) {
    val colors = PaperTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = if (danger) colors.danger else colors.inkTertiary,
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
private fun EditNoteDialog(
    initial: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    val colors = PaperTheme.colors
    var draft by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.paperElevated,
        titleContentColor = colors.ink,
        textContentColor = colors.inkSecondary,
        title = { Text("编辑批注", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column {
                PaperTextField(
                    value = draft,
                    onValueChange = { draft = it.take(ExcerptRules.MAX_NOTE_LENGTH) },
                    placeholder = "写一句自己的批注…",
                    singleLine = false,
                    minLines = 4,
                    testTag = "excerpt-note-input",
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    Text(
                        text = "${draft.length} / ${ExcerptRules.MAX_NOTE_LENGTH}",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.inkTertiary,
                    )
                }
            }
        },
        confirmButton = {
            PaperTextButton(
                text = "保存",
                onClick = { onSave(draft) },
                color = colors.accent,
            )
        },
        dismissButton = {
            PaperTextButton(
                text = "取消",
                onClick = onDismiss,
                color = colors.inkTertiary,
            )
        },
    )
}

@Composable
private fun ConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = PaperTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.paperElevated,
        titleContentColor = colors.ink,
        textContentColor = colors.inkSecondary,
        title = { Text(title, style = MaterialTheme.typography.titleMedium) },
        text = { Text(body, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = {
            PaperTextButton(
                text = confirmLabel,
                onClick = onConfirm,
                color = colors.danger,
            )
        },
        dismissButton = {
            PaperTextButton(
                text = "取消",
                onClick = onDismiss,
                color = colors.inkTertiary,
            )
        },
    )
}

private const val COLLAPSED_LINES = 6
