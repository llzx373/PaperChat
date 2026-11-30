package com.paperchat.feature.chat

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FindInPage
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.paperchat.ui.motion.PaperEase
import com.paperchat.ui.motion.inkDissolve
import com.paperchat.ui.theme.PaperTheme

/** 字体 ≥ 190% 时查找栏改成两行，避免输入框被计数与按钮挤没（FR-R03-02 / §8）。 */
private const val FIND_BAR_STACKED_FONT_SCALE = 1.9f

/**
 * 对话页顶栏 `end` 区（R-03 之后整体抽出来，便于仪器测试覆盖入口显隐）。
 *
 * 查找栏打开时只保留关闭按钮；否则按「查找 → 地图 → 新对话 → 设置」排列，
 * 查找图标仅在当前会话消息数 ≥ [FIND_ENTRY_MIN_MESSAGES] 时出现。
 */
@Composable
internal fun ChatTopBarEnd(
    findOpen: Boolean,
    messageCount: Int,
    insecure: Boolean,
    mapPlaceCount: Int,
    opacity: Float,
    enabled: Boolean,
    onOpenFind: () -> Unit,
    onCloseFind: () -> Unit,
    onOpenMap: () -> Unit,
    onNewChat: () -> Unit,
    onOpenSettings: () -> Unit,
    /** 窄屏只保留一个溢出菜单，避免 4 个 48dp 图标把标题挤到 0 宽。 */
    compact: Boolean = false,
) {
    if (findOpen) {
        PaperIcon(
            icon = Icons.Rounded.Close,
            contentDescription = "关闭查找",
            onClick = onCloseFind,
            glass = true,
            opacity = opacity,
        )
        return
    }
    if (compact) {
        var menuOpen by remember { mutableStateOf(false) }
        Box {
            PaperIcon(
                icon = Icons.Rounded.MoreVert,
                contentDescription = "更多操作",
                onClick = { menuOpen = true },
                glass = true,
                opacity = opacity,
                enabled = enabled,
            )
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                containerColor = PaperTheme.colors.paperElevated,
            ) {
                if (messageCount >= FIND_ENTRY_MIN_MESSAGES) {
                    DropdownMenuItem(
                        text = { Text("在会话中查找") },
                        onClick = {
                            menuOpen = false
                            onOpenFind()
                        },
                        enabled = enabled,
                    )
                }
                if (mapPlaceCount > 0) {
                    DropdownMenuItem(
                        text = { Text("会话地图") },
                        onClick = {
                            menuOpen = false
                            onOpenMap()
                        },
                        enabled = enabled,
                    )
                }
                DropdownMenuItem(
                    text = { Text("新对话") },
                    onClick = {
                        menuOpen = false
                        onNewChat()
                    },
                    enabled = enabled,
                )
                DropdownMenuItem(
                    text = { Text("设置") },
                    onClick = {
                        menuOpen = false
                        onOpenSettings()
                    },
                    enabled = enabled,
                )
            }
        }
        return
    }
    if (insecure) {
        Text(
            text = "非安全连接",
            style = MaterialTheme.typography.labelSmall,
            color = PaperTheme.colors.inkTertiary,
            modifier = Modifier.padding(end = 4.dp),
        )
    }
    if (messageCount >= FIND_ENTRY_MIN_MESSAGES) {
        PaperIcon(
            icon = Icons.Rounded.FindInPage,
            contentDescription = "在会话中查找",
            onClick = onOpenFind,
            glass = true,
            opacity = opacity,
            enabled = enabled,
        )
    }
    if (mapPlaceCount > 0) {
        PaperIcon(
            icon = Icons.Rounded.Map,
            contentDescription = "会话地图",
            onClick = onOpenMap,
            glass = true,
            opacity = opacity,
            enabled = enabled,
        )
    }
    PaperIcon(
        icon = Icons.Rounded.Add,
        contentDescription = "新对话",
        onClick = onNewChat,
        glass = true,
        opacity = opacity,
        enabled = enabled,
    )
    PaperIcon(
        icon = Icons.Rounded.Settings,
        contentDescription = "设置",
        onClick = onOpenSettings,
        glass = true,
        opacity = opacity,
        enabled = enabled,
    )
}

/**
 * 会话内查找栏（FR-R03-02）。
 *
 * 固定在顶栏下方，进出用 [inkDissolve]，不使用页面转场。可见性由 [visible] 驱动；
 * 关闭后等淡出动画跑完再把内容从组合里摘掉，因此这里始终参与组合、`visible=false`
 * 且进度归零时直接返回、不占布局。
 *
 * @param matchedCount 命中的消息条数（消息级去重后的结果数）
 * @param currentIndex 当前命中序号，0 基；显示时 +1
 * @param historyOmitted 更早的消息还没加载：无结果时不显示「无匹配」，改提示向上加载
 * @param notice 一次性提示（例如「当前结果已更新」）
 */
@Composable
internal fun ConversationFindBar(
    visible: Boolean,
    query: String,
    matchedCount: Int,
    currentIndex: Int,
    searching: Boolean,
    historyOmitted: Boolean,
    notice: String?,
    onQueryChange: (String) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val progress by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = if (visible) 200 else 160, easing = PaperEase),
        label = "conversationFindBar",
    )
    if (!visible && progress <= 0.001f) return

    val colors = PaperTheme.colors
    val stacked = LocalDensity.current.fontScale >= FIND_BAR_STACKED_FONT_SCALE
    val hasQuery = normalizeFindQuery(query).isNotEmpty()
    val showHistoryHint = hasQuery && !searching && matchedCount == 0 && historyOmitted

    val statusText = when {
        !hasQuery -> ""
        searching -> "正在查找…"
        matchedCount == 0 -> if (historyOmitted) "" else "无匹配"
        else -> "第 ${currentIndex + 1} / 共 $matchedCount 条"
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .inkDissolve(progress = progress, seed = 0.23f)
            .background(colors.paperElevated)
            .testTag("conversation-find-bar"),
    ) {
        if (stacked) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FindQueryField(
                    query = query,
                    onQueryChange = onQueryChange,
                    onNext = onNext,
                    focusRequester = focusRequester,
                    modifier = Modifier.weight(1f),
                )
                FindBarIcon(
                    icon = Icons.Rounded.Close,
                    label = "关闭查找",
                    onClick = onClose,
                    tag = "conversation-find-close",
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FindStatusText(text = statusText, modifier = Modifier.weight(1f))
                FindBarIcon(
                    icon = Icons.Rounded.KeyboardArrowUp,
                    label = "上一个匹配",
                    onClick = onPrevious,
                    enabled = matchedCount > 0,
                    tag = "conversation-find-previous",
                )
                FindBarIcon(
                    icon = Icons.Rounded.KeyboardArrowDown,
                    label = "下一个匹配",
                    onClick = onNext,
                    enabled = matchedCount > 0,
                    tag = "conversation-find-next",
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FindQueryField(
                    query = query,
                    onQueryChange = onQueryChange,
                    onNext = onNext,
                    focusRequester = focusRequester,
                    modifier = Modifier.weight(1f),
                )
                FindStatusText(text = statusText)
                FindBarIcon(
                    icon = Icons.Rounded.KeyboardArrowUp,
                    label = "上一个匹配",
                    onClick = onPrevious,
                    enabled = matchedCount > 0,
                    tag = "conversation-find-previous",
                )
                FindBarIcon(
                    icon = Icons.Rounded.KeyboardArrowDown,
                    label = "下一个匹配",
                    onClick = onNext,
                    enabled = matchedCount > 0,
                    tag = "conversation-find-next",
                )
                FindBarIcon(
                    icon = Icons.Rounded.Close,
                    label = "关闭查找",
                    onClick = onClose,
                    tag = "conversation-find-close",
                )
            }
        }

        if (showHistoryHint) {
            Text(
                text = "更早的消息尚未加载，向上滑动加载后再试",
                style = MaterialTheme.typography.labelMedium,
                color = colors.inkTertiary,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = 8.dp)
                    .testTag("conversation-find-history-hint"),
            )
        }
        notice?.let { text ->
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = colors.inkTertiary,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
            )
        }

        HorizontalDivider(color = colors.rule.copy(alpha = 0.7f))
    }
}

@Composable
private fun FindQueryField(
    query: String,
    onQueryChange: (String) -> Unit,
    onNext: () -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val colors = PaperTheme.colors
    BasicTextField(
        value = query,
        onValueChange = { onQueryChange(clampFindQuery(it)) },
        modifier = modifier
            .heightIn(min = 44.dp)
            .focusRequester(focusRequester)
            .testTag("conversation-find-field"),
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.ink),
        cursorBrush = SolidColor(colors.accent),
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onNext() }),
        decorationBox = { innerTextField ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = "在会话中查找",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.inkTertiary,
                    )
                }
                innerTextField()
            }
        },
    )
}

@Composable
private fun FindStatusText(
    text: String,
    modifier: Modifier = Modifier,
) {
    if (text.isEmpty()) {
        Spacer(modifier = modifier)
        return
    }
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = PaperTheme.colors.inkSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .padding(horizontal = 8.dp)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .testTag("conversation-find-count"),
    )
}

@Composable
private fun FindBarIcon(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    tag: String,
    enabled: Boolean = true,
) {
    val colors = PaperTheme.colors
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .testTag(tag)
            .semantics { contentDescription = label },
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) colors.inkSecondary else colors.inkTertiary.copy(alpha = 0.4f),
            modifier = Modifier.size(20.dp),
        )
    }
}
