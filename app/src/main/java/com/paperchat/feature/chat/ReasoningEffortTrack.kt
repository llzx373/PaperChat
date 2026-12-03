package com.paperchat.feature.chat

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.progressSemantics
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.paperchat.data.settings.REASONING_EFFORT_LEVELS
import com.paperchat.ui.motion.LocalMotionScale
import com.paperchat.ui.motion.PaperEase
import com.paperchat.ui.motion.rememberPaperHaptics
import com.paperchat.ui.theme.PaperColors
import com.paperchat.ui.theme.PaperTheme
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** 一个思考档位：[value] 是发给接口的原始值，[label] 是中文短标签。 */
internal data class ReasoningLevel(val value: String, val label: String)

private val REASONING_LABELS = mapOf(
    "minimal" to "最低",
    "low" to "低",
    "medium" to "中",
    "high" to "高",
    "xhigh" to "极高",
    "max" to "最高",
)

/** 轨道上的档位序列，顺序直接绑定取值域；缺标签会在类初始化时立刻抛错。 */
internal val reasoningLevels: List<ReasoningLevel> =
    REASONING_EFFORT_LEVELS.map { ReasoningLevel(it, REASONING_LABELS.getValue(it)) }

/** 思考强度轨道的版式与动效常量，调用点不硬编码。 */
internal object ReasoningTrackTokens {
    /** 首尾节点距轨道两端的留白，让两端节点不贴边。 */
    val EdgeInset = 14.dp

    /** 轨道画布高度，也是拖动热区的纵向范围。 */
    val CanvasHeight = 44.dp

    /** 轨道细线与节点。 */
    val RailHeight = 2.dp
    const val RailAlpha = 0.6f
    val NodeRadius = 3.5.dp
    val ActiveNodeRadius = 5.5.dp
    val MaxNodeRadius = 6.5.dp
    const val IdleNodeAlpha = 0.7f

    /** 当前节点外挖空环的间隙，让节点从细线上「浮起」。 */
    val KnobGap = 2.5.dp

    /** 默认态（未覆盖）的整体透明度。 */
    const val GhostAlpha = 0.28f
    const val GhostActiveAlpha = 0.62f
    const val GhostLabelAlpha = 0.45f
    const val DisabledAlpha = 0.45f

    /** 最高档的金晕。 */
    val HaloRadius = 22.dp
    const val HaloAlpha = 0.30f

    /** 吸附时长与进入最高档的一次性爆发时长。 */
    const val SettleMillis = 220
    const val BurstMillis = 520

    /** 最高档常驻印迹（顶栏金环 / 输入框金线）的淡入淡出时长。 */
    const val GlowMillis = 240

    /** 常驻印迹的峰值透明度。 */
    const val GlowAlpha = 0.55f

    /** 常驻金线峰值透明度：比金环更重一些，1dp 才看得见。 */
    const val GoldLineAlpha = 0.85f

    /** 常驻金线宽度。 */
    val GoldLineHeight = 2.dp

    /** 溢出到轨道两侧的爆发墨点数量、确定性相位种子与最远散开距离。 */
    const val MoteCount = 6
    const val MoteSeed = 0.73f
    val MoteSpread = 18.dp
}

/** 第 [index] 个节点在轨道上的归一化位置。 */
internal fun reasoningFractionOf(index: Int, count: Int): Float {
    if (count <= 1) return 0f
    return index.coerceIn(0, count - 1).toFloat() / (count - 1).toFloat()
}

/** 归一化位置最近落到的节点下标。 */
internal fun reasoningNearestIndex(fraction: Float, count: Int): Int {
    if (count <= 1) return 0
    return (fraction * (count - 1)).roundToInt().coerceIn(0, count - 1)
}

/** 第 [index] 个节点的像素横坐标。 */
internal fun reasoningNodeX(index: Int, count: Int, widthPx: Float, edgeInsetPx: Float): Float {
    val span = (widthPx - edgeInsetPx * 2f).coerceAtLeast(0f)
    return edgeInsetPx + reasoningFractionOf(index, count) * span
}

/** 像素横坐标反解成归一化位置，越界夹紧到 0..1。 */
internal fun reasoningFractionAt(xPx: Float, widthPx: Float, edgeInsetPx: Float): Float {
    val span = (widthPx - edgeInsetPx * 2f).coerceAtLeast(1f)
    return ((xPx - edgeInsetPx) / span).coerceIn(0f, 1f)
}

/** 档位的中文标签；未知值回落到「默认」。 */
internal fun reasoningLevelLabel(value: String?): String =
    reasoningLevels.firstOrNull { it.value == value }?.label ?: "默认"

/** 说明文字：有覆盖时强调作用域，未覆盖时说明继承来源。 */
internal fun reasoningHint(overrideValue: String?, inheritedValue: String?): String = when {
    overrideValue != null -> "仅对当前对话生效"
    inheritedValue != null -> "跟随全局：${reasoningLevelLabel(inheritedValue)}"
    else -> "跟随全局设置"
}

/**
 * 一级菜单内的思考强度轨道。
 *
 * 6 个档位排成一条可拖动的节点轨道：拖动时只在本地预览，松手才回调 [onSelect]；
 * 点按轨道或标签直接选中。`null` 表示跟随全局，此时轨道整体降为幽灵态。
 *
 * @param overrideValue 当前对话的覆盖值；`null` 表示未覆盖。
 * @param inheritedValue 全局设置的档位，幽灵态下用来标示会继承到哪一档。
 * @param enabled 流式生成期间由调用方置 false，轨道降透明度并停止响应手势。
 * @param onSelect 选中某一档；传 `null` 表示恢复跟随全局。
 */
@Composable
internal fun ReasoningEffortSection(
    overrideValue: String?,
    inheritedValue: String?,
    enabled: Boolean = true,
    onSelect: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PaperTheme.colors
    val motion = LocalMotionScale.current.coerceIn(0f, 1f)
    val haptics = rememberPaperHaptics()
    val scope = rememberCoroutineScope()
    val count = reasoningLevels.size
    val maxIndex = count - 1

    val effectiveIndex = reasoningLevels.indexOfFirst { it.value == (overrideValue ?: inheritedValue) }
    val known = effectiveIndex >= 0
    val resolvedIndex = if (known) effectiveIndex else 0

    val previewIndex = remember { mutableIntStateOf(resolvedIndex) }
    // 拖动中的连续位置；null 表示没在拖动，视觉位置交给 settle 动画。
    val dragFraction = remember { mutableStateOf<Float?>(null) }
    // 只用于切换幽灵态，避免逐帧重组。
    val dragging = remember { mutableStateOf(false) }
    val thumb = remember { Animatable(reasoningFractionOf(resolvedIndex, count)) }
    val burst = remember { Animatable(1f) }

    val ghost = overrideValue == null && !dragging.value
    val activeIndex = if (known) previewIndex.intValue else -1

    LaunchedEffect(effectiveIndex, overrideValue, enabled) {
        if (dragging.value) return@LaunchedEffect
        previewIndex.intValue = resolvedIndex
        val target = reasoningFractionOf(resolvedIndex, count)
        if (motion <= 0f) thumb.snapTo(target) else thumb.animateTo(target, tween(ReasoningTrackTokens.SettleMillis, easing = PaperEase))
    }

    // 只有真正「进入」最高档才爆发一次；菜单重新打开时已停在最高不重复播放。
    val previousIndex = remember { mutableIntStateOf(activeIndex) }
    LaunchedEffect(activeIndex) {
        val enteringMax = activeIndex == maxIndex && previousIndex.intValue != maxIndex
        previousIndex.intValue = activeIndex
        if (!enteringMax || motion <= 0f) return@LaunchedEffect
        haptics.confirm()
        burst.snapTo(0f)
        burst.animateTo(1f, tween(ReasoningTrackTokens.BurstMillis, easing = PaperEase))
    }

    val moveTo: (Float) -> Unit = { fraction ->
        dragFraction.value = fraction
        val index = reasoningNearestIndex(fraction, count)
        if (index != previewIndex.intValue) {
            previewIndex.intValue = index
            haptics.tick()
        }
    }

    val settle: (Int) -> Unit = { index ->
        val from = dragFraction.value ?: thumb.value
        val target = reasoningFractionOf(index, count)
        previewIndex.intValue = index
        dragFraction.value = null
        dragging.value = false
        onSelect(reasoningLevels[index].value)
        scope.launch {
            thumb.snapTo(from)
            if (motion <= 0f) thumb.snapTo(target) else thumb.animateTo(target, tween(ReasoningTrackTokens.SettleMillis, easing = PaperEase))
        }
    }

    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "思考强度",
                style = MaterialTheme.typography.bodyMedium,
                color = if (enabled) colors.ink else colors.inkTertiary,
                modifier = Modifier.weight(1f),
            )
            DefaultChip(
                selected = overrideValue == null,
                enabled = enabled,
                onClick = { onSelect(null) },
            )
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(ReasoningTrackTokens.CanvasHeight)
                .semantics {
                    contentDescription = "思考强度，当前${reasoningLevelLabel(overrideValue ?: inheritedValue)}"
                    stateDescription = if (ghost) "跟随全局设置" else reasoningLevelLabel(overrideValue)
                    setProgress { target ->
                        if (!enabled) {
                            false
                        } else {
                            settle(target.roundToInt().coerceIn(0, maxIndex))
                            true
                        }
                    }
                }
                .progressSemantics(
                    value = activeIndex.coerceAtLeast(0).toFloat(),
                    valueRange = 0f..maxIndex.toFloat(),
                    steps = (count - 2).coerceAtLeast(0),
                )
                .pointerInput(enabled, count) {
                    if (!enabled) return@pointerInput
                    val edgePx = ReasoningTrackTokens.EdgeInset.toPx()
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var started = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                if (started) {
                                    settle(previewIndex.intValue)
                                } else {
                                    settle(
                                        reasoningNearestIndex(
                                            reasoningFractionAt(down.position.x, size.width.toFloat(), edgePx),
                                            count,
                                        ),
                                    )
                                }
                                break
                            }
                            if (!started &&
                                abs(change.position.x - down.position.x) > viewConfiguration.touchSlop
                            ) {
                                started = true
                                dragging.value = true
                            }
                            if (started && change.positionChanged()) {
                                moveTo(reasoningFractionAt(change.position.x, size.width.toFloat(), edgePx))
                                change.consume()
                            }
                        }
                    }
                },
        ) {
            drawReasoningRail(
                colors = colors,
                edgePx = ReasoningTrackTokens.EdgeInset.toPx(),
                fraction = { dragFraction.value ?: thumb.value },
                burstProgress = { burst.value },
                activeIndex = activeIndex,
                ghost = ghost,
                enabled = enabled,
                count = count,
            )
        }

        TrackLabels(
            activeIndex = activeIndex,
            ghost = ghost,
            enabled = enabled,
            maxIndex = maxIndex,
            onSelectIndex = settle,
            modifier = Modifier.fillMaxWidth(),
        )

        Text(
            text = reasoningHint(overrideValue, inheritedValue),
            style = MaterialTheme.typography.labelMedium,
            color = colors.inkTertiary,
        )
    }
}

/** 轨道、节点、金晕与爆发墨点全在一次 draw pass 内完成。 */
private fun DrawScope.drawReasoningRail(
    colors: PaperColors,
    edgePx: Float,
    fraction: () -> Float,
    burstProgress: () -> Float,
    activeIndex: Int,
    ghost: Boolean,
    enabled: Boolean,
    count: Int,
) {
    val alpha = if (enabled) 1f else ReasoningTrackTokens.DisabledAlpha
    val centerY = size.height / 2f
    val span = (size.width - edgePx * 2f).coerceAtLeast(0f)
    val position = (edgePx + fraction() * span).coerceIn(edgePx, edgePx + span)
    val maxIndex = count - 1
    val atMax = activeIndex == maxIndex
    val railStroke = ReasoningTrackTokens.RailHeight.toPx()

    drawLine(
        color = if (ghost) {
            colors.inkTertiary.copy(alpha = ReasoningTrackTokens.GhostAlpha * alpha)
        } else {
            colors.rule.copy(alpha = ReasoningTrackTokens.RailAlpha * alpha)
        },
        start = Offset(edgePx, centerY),
        end = Offset(edgePx + span, centerY),
        strokeWidth = railStroke,
        cap = StrokeCap.Round,
    )

    if (activeIndex >= 0) {
        drawLine(
            color = when {
                ghost -> colors.inkTertiary.copy(alpha = ReasoningTrackTokens.GhostAlpha * alpha)
                atMax -> colors.gold.copy(alpha = alpha)
                else -> colors.accent.copy(alpha = alpha)
            },
            start = Offset(edgePx, centerY),
            end = Offset(position, centerY),
            strokeWidth = railStroke,
            cap = StrokeCap.Round,
        )
    }

    val burstValue = burstProgress()
    if (atMax && !ghost && burstValue < 1f) {
        val haloRadius = ReasoningTrackTokens.HaloRadius.toPx()
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    colors.gold.copy(alpha = ReasoningTrackTokens.HaloAlpha * (1f - burstValue) * alpha),
                    Color.Transparent,
                ),
                center = Offset(position, centerY),
                radius = haloRadius,
            ),
            radius = haloRadius,
            center = Offset(position, centerY),
        )
    }

    repeat(count) { index ->
        val x = edgePx + reasoningFractionOf(index, count) * span
        val active = index == activeIndex
        val radius = when {
            !active -> ReasoningTrackTokens.NodeRadius
            index == maxIndex -> ReasoningTrackTokens.MaxNodeRadius
            else -> ReasoningTrackTokens.ActiveNodeRadius
        }
        val color = when {
            !active && ghost -> colors.inkTertiary.copy(alpha = ReasoningTrackTokens.GhostAlpha * alpha)
            !active -> colors.inkTertiary.copy(alpha = ReasoningTrackTokens.IdleNodeAlpha * alpha)
            ghost -> colors.inkTertiary.copy(alpha = ReasoningTrackTokens.GhostActiveAlpha * alpha)
            index == maxIndex -> colors.gold.copy(alpha = alpha)
            else -> colors.accent.copy(alpha = alpha)
        }
        if (active) {
            drawCircle(
                color = colors.paperElevated,
                radius = (ReasoningTrackTokens.ActiveNodeRadius + ReasoningTrackTokens.KnobGap).toPx(),
                center = Offset(x, centerY),
            )
        }
        drawCircle(color = color, radius = radius.toPx(), center = Offset(x, centerY))
    }

    if (atMax && !ghost && activeIndex >= 0 && burstValue < 1f) {
        val spread = ReasoningTrackTokens.MoteSpread.toPx()
        repeat(ReasoningTrackTokens.MoteCount) { index ->
            val phase = motePhase(index)
            val angle = phase * 2f * PI.toFloat()
            val distance = spread * burstValue * (0.55f + 0.45f * phase)
            drawCircle(
                color = colors.gold.copy(alpha = (1f - burstValue) * 0.75f * alpha),
                radius = (1.4f - 0.9f * burstValue).dp.toPx(),
                center = Offset(
                    x = position + cos(angle) * distance,
                    y = centerY + sin(angle) * distance * 0.7f - burstValue * 4.dp.toPx(),
                ),
            )
        }
    }
}

/** 黄金角打散墨点相位，避免每次摆放都成对称花形。 */
private fun motePhase(index: Int): Float {
    val raw = index * 0.618034f + ReasoningTrackTokens.MoteSeed
    return raw - raw.toInt()
}

/**
 * 档位标签按节点横坐标定位并夹在轨道内；字体放大到堆叠阈值时只保留当前档位。
 */
@Composable
private fun TrackLabels(
    activeIndex: Int,
    ghost: Boolean,
    enabled: Boolean,
    maxIndex: Int,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PaperTheme.colors
    val compact = LocalDensity.current.fontScale >= STACKED_FONT_SCALE
    val shown = when {
        !compact -> reasoningLevels.indices.toList()
        activeIndex >= 0 -> listOf(activeIndex)
        else -> emptyList()
    }

    Layout(
        content = {
            shown.forEach { index ->
                Text(
                    text = reasoningLevels[index].label,
                    style = MaterialTheme.typography.labelMedium,
                    color = when {
                        !enabled -> colors.inkTertiary.copy(alpha = ReasoningTrackTokens.DisabledAlpha)
                        index != activeIndex && ghost ->
                            colors.inkTertiary.copy(alpha = ReasoningTrackTokens.GhostLabelAlpha)
                        index != activeIndex -> colors.inkTertiary
                        ghost -> colors.inkTertiary.copy(alpha = 0.8f)
                        index == maxIndex -> colors.gold
                        else -> colors.accent
                    },
                    maxLines = 1,
                    modifier = Modifier
                        .clickable(enabled = enabled) { onSelectIndex(index) }
                        .padding(horizontal = 2.dp, vertical = 8.dp),
                )
            }
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else 0
        val placeables = measurables.map { it.measure(Constraints(maxWidth = width.coerceAtLeast(0))) }
        val edgePx = ReasoningTrackTokens.EdgeInset.toPx()
        layout(width, placeables.maxOfOrNull { it.height } ?: 0) {
            placeables.forEachIndexed { slot, placeable ->
                val anchor = if (compact) {
                    width / 2f
                } else {
                    reasoningNodeX(shown[slot], reasoningLevels.size, width.toFloat(), edgePx)
                }
                placeable.place(
                    x = (anchor - placeable.width / 2f).roundToInt()
                        .coerceIn(0, (width - placeable.width).coerceAtLeast(0)),
                    y = 0,
                )
            }
        }
    }
}

@Composable
private fun DefaultChip(
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = PaperTheme.colors
    val shape = RoundedCornerShape(50)
    Text(
        text = "默认",
        style = MaterialTheme.typography.labelMedium,
        color = when {
            !enabled -> colors.inkTertiary.copy(alpha = ReasoningTrackTokens.DisabledAlpha)
            selected -> colors.paper
            else -> colors.inkSecondary
        },
        modifier = Modifier
            .background(color = if (selected && enabled) colors.accent else Color.Transparent, shape = shape)
            .border(width = 1.dp, color = if (selected && enabled) colors.accent else colors.rule, shape = shape)
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}
