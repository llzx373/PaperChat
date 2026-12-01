package com.paperchat.feature.library

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.paperchat.data.library.LibraryDocumentEntity
import com.paperchat.data.library.LibraryRules
import com.paperchat.data.pdf.PdfReaderRules
import com.paperchat.feature.chat.DocumentAttachmentDialog
import com.paperchat.feature.chat.PaperIcon
import com.paperchat.feature.chat.PaperTextButton
import com.paperchat.feature.chat.PaperTopBar
import com.paperchat.ui.component.PaperTextField
import com.paperchat.ui.theme.PaperTheme
import java.io.File
import java.text.DateFormat
import java.util.Date

/**
 * 资料架页面（R-06，FR-R06-04）。
 *
 * 由 `ChatScreen` 放进 `PaperAdaptivePage` 的 760dp 阅读列；本组件不自带纸张背景。
 * 两种入口共用：`fromChat = false`（设置 → 数据 → 资料架）只管理资料；
 * `fromChat = true`（输入区附件菜单）在行尾多给出「插入」按钮与菜单里的「插入到当前会话」。
 *
 * 整行点击与入口无关：始终预览正文，绝不直接挂载。挂载是不可逆性更高的动作，
 * 只能由行尾的显式入口触发；`mountEnabled = false` 时这些入口禁用。
 */
@Composable
fun LibraryPage(
    state: LibraryUiState,
    onBack: () -> Unit,
    onQueryChange: (String) -> Unit,
    onClearQuery: () -> Unit,
    onImport: (List<android.net.Uri>) -> Unit,
    onCancelImport: () -> Unit,
    onDismissReport: () -> Unit,
    onClearNotice: () -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (String) -> Unit,
    onMount: (String) -> Unit,
    /** R-13：PDF 资料的「阅读」入口；页面参数只用资料 ID。 */
    onReadPdf: (String) -> Unit = {},
    /** 预览按 id 加载完整正文，列表状态本身不持有 extractedText。 */
    onPreview: (String) -> Unit = {},
    onDismissPreview: () -> Unit = {},
    /** true = 从对话进入：行尾提供「插入」显式入口；不影响整行点击（行点击始终预览）。 */
    fromChat: Boolean = false,
    /** false 时挂载入口禁用（专家未启用附件、编辑消息、生成中或附件处理中）。 */
    mountEnabled: Boolean = true,
) {
    val colors = PaperTheme.colors
    var renaming by remember { mutableStateOf<LibraryDocumentEntity?>(null) }
    var deleting by remember { mutableStateOf<LibraryDocumentEntity?>(null) }
    var confirmCancel by remember { mutableStateOf(false) }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        // 超过 10 个由 LibraryRepository 截断并在结果里列一条「其余 N 个文件」，不静默丢弃。
        if (uris.isNotEmpty()) onImport(uris)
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
                        text = "资料架",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.ink,
                    )
                    Text(
                        text = librarySummary(state.totalCount, state.totalBytes),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.inkTertiary,
                    )
                }
            },
            end = {
                PaperTextButton(
                    text = "导入",
                    onClick = { importLauncher.launch(LibraryPickerMimeTypes.values) },
                    color = colors.accent,
                    style = MaterialTheme.typography.labelLarge,
                    enabled = !state.importing,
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
                placeholder = "搜索资料名称…",
                trailing = clearSearch,
            )
            Spacer(Modifier.height(6.dp))

            if (state.importing) {
                ImportProgress(
                    done = state.importDone,
                    total = state.importTotal,
                    onCancel = { confirmCancel = true },
                )
            }
            state.report?.let { report ->
                ImportReport(report = report, onDismiss = onDismissReport)
            }
            state.notice?.let { notice ->
                InlineRow(text = notice, danger = true, onDismiss = onClearNotice)
            }
        }

        when {
            state.totalCount == 0 && !state.searching -> EmptyLibrary(Modifier.weight(1f))
            state.visible.isEmpty() -> NoSearchResult(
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
                    top = 2.dp,
                    bottom = 16.dp,
                ),
            ) {
                items(items = state.visible, key = { it.id }) { document ->
                    LibraryRow(
                        document = document,
                        showMount = fromChat,
                        mountEnabled = mountEnabled,
                        onPreview = { onPreview(document.id) },
                        onMount = { onMount(document.id) },
                        onReadPdf = { onReadPdf(document.id) },
                        onRename = { renaming = document },
                        onDelete = { deleting = document },
                    )
                    HorizontalDivider(color = colors.rule.copy(alpha = 0.7f))
                }
            }
        }

        Spacer(Modifier.navigationBarsPadding())
    }

    state.preview?.let { document ->
        DocumentAttachmentDialog(
            title = document.displayName,
            text = document.extractedText,
            truncated = document.textTruncated,
            subtitle = LibraryRules.sourceHost(document.sourceUrl),
            onDismiss = onDismissPreview,
        )
    }

    renaming?.let { document ->
        RenameDialog(
            initial = document.displayName,
            onDismiss = { renaming = null },
            onSave = { name ->
                onRename(document.id, name)
                renaming = null
            },
        )
    }

    deleting?.let { document ->
        ConfirmDialog(
            title = "删除资料？",
            body = "「${document.displayName}」会从资料架移除，已发送消息里的附件不受影响。",
            confirmLabel = "删除",
            onConfirm = {
                onDelete(document.id)
                deleting = null
            },
            onDismiss = { deleting = null },
        )
    }

    if (confirmCancel) {
        ConfirmDialog(
            title = "取消导入？",
            body = "本次已导入的资料会被移除，资料架恢复原状。",
            confirmLabel = "取消导入",
            onConfirm = {
                onCancelImport()
                confirmCancel = false
            },
            onDismiss = { confirmCancel = false },
        )
    }
}

private fun librarySummary(count: Int, bytes: Long): String =
    "$count 份 · ${formatSize(bytes)}"

private fun formatSize(bytes: Long): String = when {
    bytes >= 1024L * 1024 * 1024 -> String.format(java.util.Locale.US, "%.1f GB", bytes / 1024.0 / 1024 / 1024)
    bytes >= 1024L * 1024 -> String.format(java.util.Locale.US, "%.1f MB", bytes / 1024.0 / 1024)
    bytes >= 1024 -> String.format(java.util.Locale.US, "%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}

private fun formatDate(millis: Long): String =
    DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(millis))

@Composable
private fun ImportProgress(
    done: Int,
    total: Int,
    onCancel: () -> Unit,
) {
    val colors = PaperTheme.colors
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (total > 0) "正在导入 $done / $total" else "正在导入…",
                style = MaterialTheme.typography.bodySmall,
                color = colors.accent,
                modifier = Modifier.weight(1f),
            )
            PaperTextButton(
                text = "取消",
                onClick = onCancel,
                color = colors.inkTertiary,
                style = MaterialTheme.typography.labelMedium,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(colors.rule.copy(alpha = 0.5f)),
        ) {
            val fraction = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
            Box(
                Modifier
                    .fillMaxWidth(fraction)
                    .fillMaxHeight()
                    .background(colors.accent),
            )
        }
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun ImportReport(
    report: LibraryImportReport,
    onDismiss: () -> Unit,
) {
    val colors = PaperTheme.colors
    var expanded by remember(report) { mutableStateOf(report.failures.isNotEmpty()) }
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = report.summary(),
                style = MaterialTheme.typography.bodySmall,
                color = if (report.failures.isEmpty()) colors.inkTertiary else colors.danger,
                modifier = Modifier.weight(1f),
            )
            if (report.failures.isNotEmpty()) {
                PaperTextButton(
                    text = if (expanded) "收起" else "详情",
                    onClick = { expanded = !expanded },
                    color = colors.inkTertiary,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            PaperTextButton(
                text = "知道了",
                onClick = onDismiss,
                color = colors.inkTertiary,
                style = MaterialTheme.typography.labelMedium,
            )
        }
        if (expanded && report.failures.isNotEmpty()) {
            report.failures.forEach { failure ->
                Text(
                    text = "${failure.fileName}：${failure.reason}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.danger,
                    modifier = Modifier.padding(start = 2.dp, bottom = 2.dp),
                )
            }
        }
        if (report.duplicates.isNotEmpty() && expanded) {
            report.duplicates.forEach { name ->
                Text(
                    text = "$name：已存在，未重复导入",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkTertiary,
                    modifier = Modifier.padding(start = 2.dp, bottom = 2.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}

/**
 * 资料架列表的一行。
 *
 * 整行点击只做预览，与入口无关——主操作不该随入口静默改变；挂载只走行尾的
 * 「插入」按钮（仅 `showMount` 时出现）或菜单里的「插入到当前会话」。
 */
@Composable
private fun LibraryRow(
    document: LibraryDocumentEntity,
    showMount: Boolean,
    mountEnabled: Boolean,
    onPreview: () -> Unit,
    onMount: () -> Unit,
    onReadPdf: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = PaperTheme.colors
    val missing = !File(document.storedPath).isFile
    // R-13：只有 PDF 且本地文件可读才显示「阅读」；扫描件在导入阶段已被拒绝，不会出现在这里。
    val canRead = PdfReaderRules.canReadPdf(document.mimeType, document.storedPath)
    var menuOpen by remember(document.id) { mutableStateOf(false) }
    val subtitle = buildString {
        LibraryRules.sourceHost(document.sourceUrl)?.let { host ->
            append(host).append(" · ")
        }
        append(formatSize(document.sizeBytes))
        append(" · ").append(formatDate(document.createdAt))
        append(" · 使用 ").append(document.useCount).append(" 次")
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                role = Role.Button,
                enabled = !missing,
                onClick = onPreview,
            )
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        FormatBadge(format = document.format)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = document.displayName,
                style = MaterialTheme.typography.bodyMedium,
                color = if (missing) colors.inkTertiary else colors.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkTertiary,
            )
            if (missing) {
                Text(
                    text = "文件丢失",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.danger,
                )
            }
        }
        if (canRead) {
            PaperTextButton(
                text = "阅读",
                onClick = onReadPdf,
                color = colors.accent,
                style = MaterialTheme.typography.labelMedium,
            )
        }
        if (showMount) {
            // 从对话进入时给挂载一个比菜单更显眼的落点；它不改变整行点击。
            PaperTextButton(
                text = "插入",
                onClick = onMount,
                enabled = mountEnabled && !missing,
                color = colors.accent,
                style = MaterialTheme.typography.labelMedium,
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
                    text = { Text("预览", style = MaterialTheme.typography.bodyMedium) },
                    leadingIcon = { MenuIcon(Icons.Rounded.Visibility, colors.inkSecondary) },
                    enabled = !missing,
                    onClick = {
                        menuOpen = false
                        onPreview()
                    },
                )
                if (canRead) {
                    DropdownMenuItem(
                        text = { Text("阅读", style = MaterialTheme.typography.bodyMedium) },
                        leadingIcon = { MenuIcon(Icons.Rounded.Description, colors.inkSecondary) },
                        onClick = {
                            menuOpen = false
                            onReadPdf()
                        },
                    )
                }
                DropdownMenuItem(
                    text = { Text("重命名", style = MaterialTheme.typography.bodyMedium) },
                    leadingIcon = { MenuIcon(Icons.Rounded.Edit, colors.inkSecondary) },
                    onClick = {
                        menuOpen = false
                        onRename()
                    },
                )
                if (showMount) {
                    DropdownMenuItem(
                        text = { Text("插入到当前会话", style = MaterialTheme.typography.bodyMedium) },
                        leadingIcon = { MenuIcon(Icons.AutoMirrored.Rounded.DriveFileMove, colors.inkSecondary) },
                        enabled = !missing && mountEnabled,
                        onClick = {
                            menuOpen = false
                            onMount()
                        },
                    )
                }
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
private fun FormatBadge(format: String) {
    val colors = PaperTheme.colors
    val label = LibraryRules.badge(format)
    Box(
        modifier = Modifier
            .border(1.dp, colors.rule, RoundedCornerShape(3.dp))
            .padding(horizontal = 5.dp, vertical = 2.dp)
            .semantics { contentDescription = "$label 文档" },
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.inkSecondary,
        )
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
private fun EmptyLibrary(modifier: Modifier = Modifier) {
    val colors = PaperTheme.colors
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Rounded.Description,
                contentDescription = null,
                tint = colors.inkTertiary,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "资料架还是空的。导入文档，之后可在任意会话里重复使用。",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.inkTertiary,
            )
        }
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
            text = "没有匹配的资料",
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
private fun InlineRow(text: String, danger: Boolean = false, onDismiss: () -> Unit) {
    val colors = PaperTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = if (danger) colors.danger else colors.inkTertiary,
            modifier = Modifier.weight(1f),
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
private fun RenameDialog(
    initial: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    val colors = PaperTheme.colors
    var draft by remember { mutableStateOf(initial) }
    val valid = LibraryRules.isValidDisplayName(draft)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.paperElevated,
        titleContentColor = colors.ink,
        textContentColor = colors.inkSecondary,
        title = { Text("重命名资料", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column {
                PaperTextField(
                    value = draft,
                    onValueChange = { draft = it.take(LibraryRules.MAX_DISPLAY_NAME_CHARS) },
                    placeholder = "资料显示名",
                    singleLine = false,
                    minLines = 2,
                    testTag = "library-rename-input",
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    Text(
                        text = "${draft.trim().length} / ${LibraryRules.MAX_DISPLAY_NAME_CHARS}",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.inkTertiary,
                    )
                }
            }
        },
        confirmButton = {
            PaperTextButton(
                text = "保存",
                enabled = valid,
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
