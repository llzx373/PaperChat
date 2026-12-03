package com.paperchat.ui.paper

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.util.lerp
import com.paperchat.ui.theme.PaperTheme
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect

internal enum class PaperGlassWeight {
    /** 外层薄玻璃带：大面模糊，退在背景层。 */
    Sheet,

    /** 厚玻璃片：标题、按钮、浮动输入条，接近实心的纸色底。 */
    Thick,

    /** 静息纸纱：背后是空白纸面时的低填充层。 */
    Quiet,
}

internal object PaperGlassTokens {
    val TopBarBlur = 32.dp
    val ComposerBlur = 28.dp
    const val InputScale = 0.5f
    const val SheetEffectCapLight = 0.72f
    const val SheetEffectCapDark = 0.80f
    const val ThickFillLight = 0.88f
    const val ThickFillDark = 0.92f
    const val SheetBorderFactor = 0.55f
    const val ThickBorderFactor = 1f
    const val SheetHighlightFactor = 0.75f
    const val ThickHighlightFactor = 1.55f
    const val ThickEdgeLight = 0.14f
    const val ThickEdgeDark = 0.22f
    const val QuietCapLight = 0.50f
    const val QuietCapDark = 0.56f
    const val QuietHighlightFactor = 0.55f
    const val QuietBorderFactor = 0.45f
    const val QuietEdgeLight = 0.09f
    const val QuietEdgeDark = 0.14f
    const val QuietNestedFillLight = 0.20f
    const val QuietNestedFillDark = 0.26f
    const val QuietNestedBorderFactor = 0.50f
    const val ShadowAlphaLight = 0.10f
    const val ShadowAlphaDark = 0.24f
    val SheetShadowElevation = 1.dp
    val ThickShadowElevation = 1.5.dp
    val DockShadowElevation = 2.dp
    val QuietShadowElevation = 0.75.dp
    val QuietNestedShadowElevation = 0.5.dp
    val TopBarRadius = 26.dp
    val ComposerRadius = 28.dp
    val ComposerSideMargin = 12.dp
    val ComposerBottomMargin = 10.dp
    val ComposerInnerHorizontal = 12.dp
    val ComposerInnerVertical = 8.dp
    const val QuietSettleMillis = 240
}

/** 页面级 Haze 源；没有提供时 [paperGlass] 退化为纸色表面。 */
internal val LocalPaperHazeState = staticCompositionLocalOf<HazeState?> { null }

/** 玻璃带内部控件：只叠一层厚玻璃，不再各自采样模糊。 */
internal val LocalPaperGlassNested = staticCompositionLocalOf { false }

/** 静息过渡进度（0 = 现观感，1 = 静息纸纱）；由外层玻璃提供，嵌套控件跟随。 */
internal val LocalPaperGlassNestedQuiet = staticCompositionLocalOf { 0f }

internal fun glassFillCap(isDark: Boolean, weight: PaperGlassWeight): Float = when (weight) {
    PaperGlassWeight.Sheet ->
        if (isDark) PaperGlassTokens.SheetEffectCapDark else PaperGlassTokens.SheetEffectCapLight

    PaperGlassWeight.Thick ->
        if (isDark) PaperGlassTokens.ThickFillDark else PaperGlassTokens.ThickFillLight

    PaperGlassWeight.Quiet ->
        if (isDark) PaperGlassTokens.QuietCapDark else PaperGlassTokens.QuietCapLight
}

internal fun glassEffectAlpha(
    opacity: Float,
    isDark: Boolean,
    weight: PaperGlassWeight = PaperGlassWeight.Sheet,
): Float = opacity.coerceIn(0f, 1f) * glassFillCap(isDark, weight)

/** weight 的填充上限按 quiet（0..1）向 Quiet 上限线性过渡。 */
internal fun glassEffectAlphaBlend(
    opacity: Float,
    isDark: Boolean,
    weight: PaperGlassWeight,
    quiet: Float,
): Float {
    val cap = lerp(
        glassFillCap(isDark, weight),
        glassFillCap(isDark, PaperGlassWeight.Quiet),
        quiet.coerceIn(0f, 1f),
    )
    return opacity.coerceIn(0f, 1f) * cap
}

@Composable
private fun Modifier.paperGlassShadow(
    shape: Shape,
    opacity: Float,
    elevation: Dp,
    alphaScale: Float,
): Modifier {
    val surfaceAlpha = opacity.coerceIn(0f, 1f)
    if (surfaceAlpha <= 0.001f) return this
    val isDark = PaperTheme.colors.isDark
    val alpha = (if (isDark) {
        PaperGlassTokens.ShadowAlphaDark
    } else {
        PaperGlassTokens.ShadowAlphaLight
    }) * surfaceAlpha * alphaScale
    val color = Color.Black.copy(alpha = alpha)
    return this.shadow(
        elevation = elevation,
        shape = shape,
        clip = false,
        ambientColor = color,
        spotColor = color,
    )
}

@OptIn(ExperimentalHazeApi::class)
@Composable
internal fun Modifier.paperGlass(
    shape: Shape,
    opacity: Float = 1f,
    blurRadius: Dp = PaperGlassTokens.TopBarBlur,
    nested: Boolean = LocalPaperGlassNested.current,
    weight: PaperGlassWeight = PaperGlassWeight.Sheet,
    quiet: Float = 0f,
    nestedQuiet: Float = LocalPaperGlassNestedQuiet.current,
): Modifier {
    val colors = PaperTheme.colors
    val surfaceAlpha = opacity.coerceIn(0f, 1f)
    val effectiveWeight = if (nested) PaperGlassWeight.Thick else weight
    val isThick = effectiveWeight == PaperGlassWeight.Thick
    // 一次静息进度：嵌套层跟随外层玻璃带，独立玻璃读自己的 quiet。
    val settle = (if (nested) nestedQuiet else quiet).coerceIn(0f, 1f)
    // 两端直接取原色，避免 Oklab 往返给静息前的颜色带来量化偏差。
    val fillColor = when {
        settle <= 0f -> colors.glassFill
        settle >= 1f -> colors.glassQuietFill
        else -> lerp(colors.glassFill, colors.glassQuietFill, settle)
    }
    val baseElevation = when {
        nested -> PaperGlassTokens.ThickShadowElevation
        isThick -> PaperGlassTokens.DockShadowElevation
        else -> PaperGlassTokens.SheetShadowElevation
    }
    val elevation = lerp(
        baseElevation,
        if (nested) {
            PaperGlassTokens.QuietNestedShadowElevation
        } else {
            PaperGlassTokens.QuietShadowElevation
        },
        settle,
    )
    val shadowModifier = Modifier.paperGlassShadow(
        shape = shape,
        opacity = surfaceAlpha,
        elevation = elevation,
        alphaScale = if (isThick) 1f else 0.8f,
    )
    val highlightFactor = lerp(
        if (isThick) {
            PaperGlassTokens.ThickHighlightFactor
        } else {
            PaperGlassTokens.SheetHighlightFactor
        },
        PaperGlassTokens.QuietHighlightFactor,
        settle,
    )
    val borderFactor = lerp(
        if (isThick) {
            PaperGlassTokens.ThickBorderFactor
        } else {
            PaperGlassTokens.SheetBorderFactor
        },
        if (nested) {
            PaperGlassTokens.QuietNestedBorderFactor
        } else {
            PaperGlassTokens.QuietBorderFactor
        },
        settle,
    )
    val topHighlight = Brush.verticalGradient(
        listOf(
            colors.glassHighlight.copy(
                alpha = colors.glassHighlight.alpha * highlightFactor * surfaceAlpha,
            ),
            Color.Transparent,
        ),
    )
    // 底部暗缘：厚片本来就有，薄带静息时才浮现。
    val edgeAlpha = lerp(
        if (isThick) {
            if (colors.isDark) PaperGlassTokens.ThickEdgeDark else PaperGlassTokens.ThickEdgeLight
        } else {
            0f
        },
        if (colors.isDark) PaperGlassTokens.QuietEdgeDark else PaperGlassTokens.QuietEdgeLight,
        settle,
    ) * surfaceAlpha
    val bottomEdge = Brush.verticalGradient(
        colorStops = arrayOf(
            0f to Color.Transparent,
            0.82f to Color.Transparent,
            1f to colors.rule.copy(alpha = edgeAlpha),
        ),
    )
    // 静息前只有厚片有暗缘：薄带基础 alpha 为 0，随静息进度浮现。
    val showBottomEdge = edgeAlpha > 0.001f
    val borderColor = colors.glassBorder.copy(
        alpha = colors.glassBorder.alpha * borderFactor * surfaceAlpha,
    )

    if (nested) {
        val fillFactor = lerp(
            if (colors.isDark) {
                PaperGlassTokens.ThickFillDark
            } else {
                PaperGlassTokens.ThickFillLight
            },
            if (colors.isDark) {
                PaperGlassTokens.QuietNestedFillDark
            } else {
                PaperGlassTokens.QuietNestedFillLight
            },
            settle,
        )
        return this
            .then(shadowModifier)
            .clip(shape)
            .background(fillColor.copy(alpha = surfaceAlpha * fillFactor), shape)
            .background(topHighlight, shape)
            .then(if (showBottomEdge) Modifier.background(bottomEdge, shape) else Modifier)
            .border(1.dp, borderColor, shape)
    }

    val hazeState = LocalPaperHazeState.current
    val quietAlpha = surfaceAlpha * glassFillCap(colors.isDark, PaperGlassWeight.Quiet)
    val effectAlpha = when {
        hazeState != null -> glassEffectAlphaBlend(surfaceAlpha, colors.isDark, effectiveWeight, settle)
        isThick -> lerp(
            surfaceAlpha * if (colors.isDark) {
                PaperGlassTokens.ThickFillDark
            } else {
                PaperGlassTokens.ThickFillLight
            },
            quietAlpha,
            settle,
        )

        else -> lerp(surfaceAlpha, quietAlpha, settle)
    }
    val radius = blurRadius
    val blurModifier = if (hazeState == null || effectAlpha <= 0.001f) {
        Modifier
    } else {
        Modifier.hazeEffect(state = hazeState) {
            this.blurRadius = radius
            noiseFactor = 0f
            backgroundColor = fillColor
            alpha = effectAlpha
            inputScale = HazeInputScale.Fixed(PaperGlassTokens.InputScale)
            tints = emptyList()
        }
    }
    val fillModifier = if (hazeState == null) {
        Modifier.background(fillColor.copy(alpha = effectAlpha), shape)
    } else {
        Modifier
    }

    return this
        .then(shadowModifier)
        .clip(shape)
        .then(blurModifier)
        .then(fillModifier)
        .background(topHighlight, shape)
        .then(if (showBottomEdge) Modifier.background(bottomEdge, shape) else Modifier)
        .border(1.dp, borderColor, shape)
}
