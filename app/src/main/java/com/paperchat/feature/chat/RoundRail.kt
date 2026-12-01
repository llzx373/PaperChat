package com.paperchat.feature.chat

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.paperchat.data.settings.ROUND_RAIL_MIN_ROUNDS_DEFAULT
import com.paperchat.data.settings.normalizeMinRounds
import com.paperchat.ui.motion.PaperEase
import com.paperchat.ui.motion.inkDissolve
import com.paperchat.ui.theme.PaperTheme

/**
 * R-16 回合导航的版式与动效常量。
 *
 * 与 `ChatPaneTokens` 同一约定：数字集中放在这里，调用点不硬编码。
 */
internal object RoundRailTokens {
    /** 收起态刻度带的可点击宽度（含触控余量）。 */
    val StripWidth = 26.dp

    /** 刻度本身的宽度：普通 18dp，当前轮 24dp。 */
    val TickWidth = 18.dp
    val TickWidthCurrent = 24.dp

    /** 刻度高度：普通 3dp，当前轮 4dp。低于 2dp 在多数屏幕上淡到看不见。 */
    val TickHeight = 3.dp
    val TickHeightCurrent = 4.dp

    /**
     * 刻度在高分屏上的最小绘制高度（px）。
     *
     * dp 换算到 3x 屏只得到 9px，细线抗锯齿后仍会糊成一片；这里给一个像素下限，
     * 保证刻度在任何密度下都能被眼睛分辨。
     */
    const val TickMinHeightPx = 3f

    /** 普通刻度透明度：35% 时与纸色的对比度只有 1.64:1，等于看不见。 */
    const val TickAlpha = 0.8f

    /** 流式轮描边透明度：比普通刻度更重，仍弱于当前轮。 */
    const val TickStreamingAlpha = 0.95f

    /** 刻度之间的最大 / 最小间距；轮数太多时压缩到最小值，再压缩每 N 轮合并成一根。 */
    val TickGapMax = 8.dp
    val TickGapMin = 3.dp

    /** 刻度带距屏幕右缘的距离，让开边缘并贴近纸的留白。 */
    val StripEndPadding = 6.dp

    /** 刻度带下边距：给「回到最新」让位。 */
    val StripBottomReserve = 96.dp

    /** 面板宽度区间；高度始终铺满可用区域。 */
    val PanelMaxWidth = 320.dp
    val PanelMinWidth = 240.dp

    /** 面板不铺满整个宽度：手机上最多占栏宽的 78%。 */
    const val PanelWidthFraction = 0.78f

    /** 面板头部高度。 */
    val PanelHeaderHeight = 44.dp

    /** 面板行最小触控高度。 */
    val RowMinHeight = 48.dp

    /** 面板进出时长，与查找栏一致。 */
    const val InDurationMillis = 200
    const val OutDurationMillis = 160

    /** 刻度带淡入时长。 */
    const val StripFadeMillis = 260

    /** 回合导航专用的 inkDissolve 种子，不与现有 0.19 / 0.23 / 0.31 / 0.37 / 0.41 / 0.81 冲突。 */
    const val DissolveSeed = 0.57f
}

/**
 * R-16：会话右缘的回合导航。
 *
 * 收起态是纸右缘的一列淡墨刻度，点开是横条面板，用于快速跳到任意一轮。
 * 只在消息窗口内工作，不扩窗、不写库；位置完全由 [rounds] 与 [currentIndex] 决定。
 *
 * @param rounds 当前已加载窗口内的回合；为空时整块不出现。
 * @param currentIndex 当前视口所在回合；`-1` 表示没有（空会话）。
 * @param panelOpen 面板是否展开。
 * @param minRounds 出现刻度所需的最少轮数（用户可在设置里调整，默认 1）。
 * @param historyOmitted 更早还有多少条消息没加载；> 0 时面板顶部给出「加载更早」。
 * @param onSelect 选中某一轮；参数是用户消息 id。
 * @param onLoadEarlier 加载更早消息。
 * @param onOpenPanel 展开面板。
 * @param onClosePanel 收起面板。
 */
@Composable
internal fun RoundRail(
    rounds: List<ChatRound>,
    currentIndex: Int,
    panelOpen: Boolean,
    historyOmitted: Int,
    onSelect: (ChatRound) -> Unit,
    onLoadEarlier: () -> Unit,
    onOpenPanel: () -> Unit,
    onClosePanel: () -> Unit,
    modifier: Modifier = Modifier,
    minRounds: Int = ROUND_RAIL_MIN_ROUNDS_DEFAULT,
) {
    val stripVisible = rounds.size >= normalizeMinRounds(minRounds)
    // 两个进度都保留 State：动画每帧变化，如果在这里 by 解构，整个 RoundRail（含面板列表）
    // 每帧都会重组；改成往下传 lambda，读取只发生在 graphicsLayer 的延迟块里。
    val stripAlpha = animateFloatAsState(
        targetValue = if (stripVisible) 1f else 0f,
        animationSpec = tween(RoundRailTokens.StripFadeMillis, easing = PaperEase),
        label = "roundRailStrip",
    )
    val panelProgress = animateFloatAsState(
        targetValue = if (panelOpen && stripVisible) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (panelOpen) RoundRailTokens.InDurationMillis else RoundRailTokens.OutDurationMillis,
            easing = PaperEase,
        ),
        label = "roundRailPanel",
    )
    // 显隐判断也走 derivedStateOf：只在跨过阈值时触发一次重组，动画中间帧不重组。
    // 直接读 stripAlpha.value / panelProgress.value 会让整个 RoundRail（含面板列表）每帧重组。
    val anyVisible = remember(stripAlpha, panelProgress) {
        derivedStateOf { stripAlpha.value > 0.001f || panelProgress.value > 0.001f }
    }
    val showPanel = remember(panelProgress) {
        derivedStateOf { panelProgress.value > 0.001f }
    }
    val showStrip = remember(stripAlpha, panelProgress) {
        derivedStateOf { stripAlpha.value > 0.001f && panelProgress.value < 0.999f }
    }
    // 既没有刻度也没有面板时完全不占位、不参与命中测试。
    if (!stripVisible || !anyVisible.value) return

    BoxWithConstraints(modifier.fillMaxSize()) {
        // 面板只覆盖正文所在的一列：宽度按可用宽度夹紧，双栏时天然只盖右栏。
        val panelWidth = (maxWidth * RoundRailTokens.PanelWidthFraction)
            .coerceAtMost(RoundRailTokens.PanelMaxWidth)
            .coerceAtLeast(RoundRailTokens.PanelMinWidth.coerceAtMost(maxWidth))

        if (showPanel.value) {
            RoundPanel(
                rounds = rounds,
                currentIndex = currentIndex,
                width = panelWidth,
                historyOmitted = historyOmitted,
                progress = { panelProgress.value },
                onSelect = onSelect,
                onLoadEarlier = onLoadEarlier,
                onClose = onClosePanel,
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }

        if (showStrip.value) {
            RoundStrip(
                rounds = rounds,
                currentIndex = currentIndex,
                alpha = { stripAlpha.value * (1f - panelProgress.value) },
                onOpenPanel = onOpenPanel,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = RoundRailTokens.StripEndPadding),
            )
        }
    }
}

/**
 * 收起态的刻度带：所有刻度在一个 Canvas 里画完，200 轮也只有一次绘制。
 *
 * 当前轮用更宽 + `accent`，未落定的流式轮用描边而非实心，三重区分不依赖颜色单独表意。
 */
@Composable
private fun RoundStrip(
    rounds: List<ChatRound>,
    currentIndex: Int,
    alpha: () -> Float,
    onOpenPanel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PaperTheme.colors
    val spoken = if (currentIndex in rounds.indices) {
        "回合导航，共 ${rounds.size} 轮，当前第 ${currentIndex + 1} 轮"
    } else {
        "回合导航，共 ${rounds.size} 轮"
    }
    Canvas(
        modifier = modifier
            .width(RoundRailTokens.StripWidth)
            .fillMaxHeight()
            .padding(top = 12.dp, bottom = RoundRailTokens.StripBottomReserve)
            .testTag("round-rail-strip")
            // clickable 自己会加一个带 onClick 的语义节点；这里显式合并，避免 TalkBack
            // 把它拆成「按钮」和「描述」两个节点。
            .semantics(mergeDescendants = true) {
                contentDescription = spoken
                role = Role.Button
            }
            .clickable(role = Role.Button, onClick = onOpenPanel),
    ) {
        if (rounds.isEmpty()) return@Canvas
        // 在绘制阶段读一次：淡入 / 淡出只让这次绘制失效，不会重组刻度带。
        val stripAlpha = alpha()
        val tickHeight = maxOf(RoundRailTokens.TickHeight.toPx(), RoundRailTokens.TickMinHeightPx)
        val tickHeightCurrent =
            maxOf(RoundRailTokens.TickHeightCurrent.toPx(), tickHeight)
        val layout = tickLayout(
            roundCount = rounds.size,
            availableHeightPx = size.height,
            // 用较高的那根算间距，当前轮换成粗刻度时也不会挤出边界。
            tickHeightPx = tickHeightCurrent,
            gapMinPx = RoundRailTokens.TickGapMin.toPx(),
            gapMaxPx = RoundRailTokens.TickGapMax.toPx(),
        )
        val drawnCount = layout.drawnCount
        // 与 tickLayout 的口径一致：按较高的那根（当前轮 3dp）预留槽位，
        // 否则最后一根换成粗刻度时会比算出来的总高多出 1dp。
        val slotHeight = tickHeightCurrent
        val totalHeight = (drawnCount - 1) * (slotHeight + layout.gapPx) + slotHeight
        val startY = ((size.height - totalHeight) / 2f).coerceAtLeast(0f)
        val right = size.width
        // 合并刻度时当前轮单独占一个槽位，避免它和该槽位的普通刻度重叠。
        val currentSlot = if (layout.stride > 1 && currentIndex in rounds.indices) {
            currentIndex / layout.stride
        } else {
            -1
        }

        rounds.forEachIndexed { index, round ->
            val current = index == currentIndex
            val slot = index / layout.stride
            // 刻度被合并时，只有每个步长的第一根画出来；当前轮始终单独画，不能被合并掉。
            if (!current) {
                if (slot == currentSlot) return@forEachIndexed
                if (index % layout.stride != 0) return@forEachIndexed
            }
            val height = if (current) tickHeightCurrent else tickHeight
            val width = if (current) RoundRailTokens.TickWidthCurrent.toPx() else RoundRailTokens.TickWidth.toPx()
            // 每根在自己的槽位里垂直居中，粗细不同也对齐同一条中线。
            val y = startY + slot * (slotHeight + layout.gapPx) + (slotHeight - height) / 2f
            val color = when {
                current -> colors.accent.copy(alpha = stripAlpha)
                round.isStreaming -> colors.inkTertiary.copy(
                    alpha = RoundRailTokens.TickStreamingAlpha * stripAlpha,
                )
                else -> colors.inkTertiary.copy(alpha = RoundRailTokens.TickAlpha * stripAlpha)
            }
            val topLeft = Offset(right - width, y)
            val tickSize = Size(width, height)
            if (round.isStreaming && !current) {
                drawRoundRect(
                    color = color,
                    topLeft = topLeft,
                    size = tickSize,
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(height / 2f),
                    style = Stroke(width = 1.dp.toPx()),
                )
            } else {
                drawRoundRect(
                    color = color,
                    topLeft = topLeft,
                    size = tickSize,
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(height / 2f),
                )
            }
        }
    }
}

/**
 * 展开态的横条面板：贴右缘、直角、`paperElevated` 底，左侧一条 1dp 淡墨分隔。
 *
 * 不是卡片，没有边框和阴影；行与行之间用 1dp `rule` 隔开，这就是「多个横条」的形态。
 */
@Composable
private fun RoundPanel(
    rounds: List<ChatRound>,
    currentIndex: Int,
    width: Dp,
    historyOmitted: Int,
    progress: () -> Float,
    onSelect: (ChatRound) -> Unit,
    onLoadEarlier: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PaperTheme.colors
    val listState = rememberLazyListState()
    // 展开时把当前轮滚进视野；面板是独立列表，不影响正文滚动位置。
    LaunchedEffect(currentIndex, rounds.size) {
        if (currentIndex in rounds.indices) {
            listState.scrollToItem((currentIndex - 2).coerceAtLeast(0))
        }
    }

    Column(
        modifier = modifier
            .width(width)
            .fillMaxHeight()
            // 进度用 lambda 传入：读取发生在 graphicsLayer 内，展开 / 收起动画不会每帧重组整张列表。
            .inkDissolve(progress = progress, seed = RoundRailTokens.DissolveSeed)
            .testTag("round-rail-panel")
            .semantics { contentDescription = "回合列表" }
            // 面板没有遮罩，但必须自己吃掉指针事件：否则点击与滚动会穿透到后面的消息列表，
            // 看起来像「点了面板，正文却动了」。
            // 必须用 Final 阶段：Main 阶段父节点先于子节点拿到事件，会把 LazyColumn 的滚动一起吞掉。
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Final).changes.forEach { it.consume() }
                    }
                }
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(RoundRailTokens.PanelHeaderHeight)
                .background(colors.paperElevated)
                .padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "回合 · ${rounds.size} 轮",
                style = MaterialTheme.typography.labelMedium,
                color = colors.inkSecondary,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
            )
            RailIconButton(
                label = "关闭回合列表",
                onClick = onClose,
                tag = "round-rail-close",
            )
        }
        HorizontalDivider(color = colors.rule.copy(alpha = 0.7f))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(colors.paperElevated),
        ) {
            if (historyOmitted > 0) {
                Text(
                    text = "加载更早的 $historyOmitted 条消息",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.accent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button, onClick = onLoadEarlier)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .testTag("round-rail-load-earlier"),
                )
                HorizontalDivider(color = colors.rule.copy(alpha = 0.35f))
            }
            LazyColumn(state = listState, modifier = Modifier.fillMaxWidth()) {
                itemsIndexed(rounds, key = { _, round -> round.userMessageId }) { index, round ->
                    RoundRow(
                        round = round,
                        selected = index == currentIndex,
                        onClick = { onSelect(round) },
                    )
                    if (index < rounds.lastIndex) {
                        HorizontalDivider(color = colors.rule.copy(alpha = 0.35f))
                    }
                }
            }
        }
    }
}

/** 面板里的一行横条：序号 + 单行省略标题；当前轮用通栏 `washSubtle` + 左侧 3dp `accent` 标记。 */
@Composable
private fun RoundRow(
    round: ChatRound,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = PaperTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = RoundRailTokens.RowMinHeight)
            .background(if (selected) colors.washSubtle else Color.Transparent)
            .semantics {
                this.selected = selected
                // 每行都朗读序号与标题：只读序号的话，TalkBack 用户无法靠问题首行挑轮次，
                // 面板就失去了「按轮跳转」的意义。
                contentDescription = "第 ${round.index + 1} 轮，${round.label}"
            }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 12.dp, end = 14.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(RoundRailTokens.TickHeightCurrent)
                .background(if (selected) colors.accent else Color.Transparent),
        )
        Spacer(Modifier.width(9.dp))
        Text(
            text = (round.index + 1).toString().padStart(2, '0'),
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) colors.accent else colors.inkTertiary,
            modifier = Modifier.width(20.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = round.label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (selected) colors.ink else colors.inkSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun RailIconButton(
    label: String,
    onClick: () -> Unit,
    tag: String,
) {
    val colors = PaperTheme.colors
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = label,
            tint = colors.inkSecondary,
            modifier = Modifier.size(17.dp),
        )
    }
}
