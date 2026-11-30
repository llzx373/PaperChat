package com.paperchat.ui.markdown

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.paperchat.data.settings.MotionScale
import com.paperchat.ui.motion.LocalMotionScale
import com.paperchat.ui.motion.PaperEase
import com.paperchat.ui.motion.inkDissolve
import com.paperchat.ui.theme.PaperTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal val TableActionsHeight = 48.dp

private const val TABLE_NOTICE_MILLIS = 1_200L

/**
 * R-05 FR-R05-01：表格上方的 48dp 工具条（满足最小触摸目标）。
 *
 * 工具条是表格横向滚动容器的兄弟节点，不随表格左右滚动；高度固定，出现前已占好位置，
 * 因此表格不会因为工具条出现而跳动。内容用 [inkDissolve] 淡入淡出。
 */
@Composable
internal fun TableActionsBar(
    table: MdBlock.Table,
    visible: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = PaperTheme.colors
    val context = LocalContext.current
    val localDensity = LocalDensity.current
    val motion = LocalMotionScale.current.coerceIn(0f, 1f)
    val scope = rememberCoroutineScope()
    var menuOpen by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    var copying by remember { mutableStateOf(false) }

    val appear by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = if (motion <= MotionScale.REDUCED) {
            snap()
        } else {
            tween((240 * motion).toInt().coerceAtLeast(1), easing = PaperEase)
        },
        label = "tableActionsAppear",
    )

    LaunchedEffect(notice) {
        if (notice != null) {
            delay(TABLE_NOTICE_MILLIS)
            notice = null
        }
    }

    fun copy(markdown: Boolean) {
        if (copying) return
        menuOpen = false
        copying = true
        scope.launch {
            val text = build(table, markdown)
            copying = false
            notice = when {
                text == null -> "表格过大，无法复制"
                copyToClipboard(context, if (markdown) "表格 Markdown" else "表格 CSV", text) ->
                    if (markdown) "已复制表格" else "已复制 CSV"

                else -> "复制失败"
            }
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(TableActionsHeight),
        ) {
            if (visible || appear > 0.001f) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(TableActionsHeight)
                        .testTag("table-actions")
                        .inkDissolve(progress = appear, seed = 0.19f)
                        .padding(start = 2.dp, end = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "表格",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.inkTertiary,
                        modifier = Modifier.weight(1f),
                    )
                    notice?.let { message ->
                        Text(
                            text = message,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.inkTertiary,
                            modifier = Modifier.padding(end = 6.dp),
                        )
                    }
                    Box {
                        IconButton(
                            enabled = !copying,
                            onClick = { menuOpen = true },
                            modifier = Modifier.size(TableActionsHeight),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreHoriz,
                                contentDescription = "表格操作",
                                tint = colors.inkTertiary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false },
                            containerColor = colors.paperElevated,
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "复制为 Markdown",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.ink,
                                    )
                                },
                                onClick = { copy(markdown = true) },
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "复制为 CSV",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.ink,
                                    )
                                },
                                onClick = { copy(markdown = false) },
                            )
                        }
                    }
                }
            }
        }
        // 工具条与表格之间的 1px 淡墨分隔线；不额外加阴影或卡片。
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(with(localDensity) { 1.dp / density })
                .background(colors.rule.copy(alpha = 0.45f)),
        )
    }
}

/** 大表在后台线程构建，完成后回主线程写剪贴板。 */
private suspend fun build(table: MdBlock.Table, markdown: Boolean): String? {
    val target: (MdBlock.Table) -> String? = if (markdown) TableExport::toMarkdown else TableExport::toCsv
    return if (TableExport.shouldBuildOffMainThread(table)) {
        withContext(Dispatchers.Default) { target(table) }
    } else {
        target(table)
    }
}

private fun copyToClipboard(context: Context, label: String, text: String): Boolean = runCatching {
    val clipboard = context.getSystemService(ClipboardManager::class.java)
        ?: error("剪贴板不可用")
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
}.isSuccess
