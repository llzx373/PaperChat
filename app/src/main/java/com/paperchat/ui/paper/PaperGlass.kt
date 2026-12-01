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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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
    const val ShadowAlphaLight = 0.10f
    const val ShadowAlphaDark = 0.24f
    val SheetShadowElevation = 1.dp
    val ThickShadowElevation = 1.5.dp
    val DockShadowElevation = 2.dp
    val TopBarRadius = 26.dp
    val ComposerRadius = 28.dp
    val ComposerSideMargin = 12.dp
    val ComposerBottomMargin = 10.dp
    val ComposerInnerHorizontal = 12.dp
    val ComposerInnerVertical = 8.dp
}

/** 页面级 Haze 源；没有提供时 [paperGlass] 退化为纸色表面。 */
internal val LocalPaperHazeState = staticCompositionLocalOf<HazeState?> { null }

/** 玻璃带内部控件：只叠一层厚玻璃，不再各自采样模糊。 */
internal val LocalPaperGlassNested = staticCompositionLocalOf { false }

internal fun glassEffectAlpha(
    opacity: Float,
    isDark: Boolean,
    weight: PaperGlassWeight = PaperGlassWeight.Sheet,
): Float {
    val clamped = opacity.coerceIn(0f, 1f)
    val cap = when (weight) {
        PaperGlassWeight.Sheet ->
            if (isDark) PaperGlassTokens.SheetEffectCapDark else PaperGlassTokens.SheetEffectCapLight

        PaperGlassWeight.Thick ->
            if (isDark) PaperGlassTokens.ThickFillDark else PaperGlassTokens.ThickFillLight
    }
    return clamped * cap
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
): Modifier {
    val colors = PaperTheme.colors
    val surfaceAlpha = opacity.coerceIn(0f, 1f)
    val effectiveWeight = if (nested) PaperGlassWeight.Thick else weight
    val isThick = effectiveWeight == PaperGlassWeight.Thick
    val elevation = when {
        nested -> PaperGlassTokens.ThickShadowElevation
        isThick -> PaperGlassTokens.DockShadowElevation
        else -> PaperGlassTokens.SheetShadowElevation
    }
    val shadowModifier = Modifier.paperGlassShadow(
        shape = shape,
        opacity = surfaceAlpha,
        elevation = elevation,
        alphaScale = if (isThick) 1f else 0.8f,
    )
    val highlightFactor = if (isThick) {
        PaperGlassTokens.ThickHighlightFactor
    } else {
        PaperGlassTokens.SheetHighlightFactor
    }
    val borderFactor = if (isThick) {
        PaperGlassTokens.ThickBorderFactor
    } else {
        PaperGlassTokens.SheetBorderFactor
    }
    val topHighlight = Brush.verticalGradient(
        listOf(
            colors.glassHighlight.copy(
                alpha = colors.glassHighlight.alpha * highlightFactor * surfaceAlpha,
            ),
            Color.Transparent,
        ),
    )
    val bottomEdge = Brush.verticalGradient(
        colorStops = arrayOf(
            0f to Color.Transparent,
            0.82f to Color.Transparent,
            1f to colors.rule.copy(
                alpha = (if (colors.isDark) {
                    PaperGlassTokens.ThickEdgeDark
                } else {
                    PaperGlassTokens.ThickEdgeLight
                }) * surfaceAlpha,
            ),
        ),
    )
    val borderColor = colors.glassBorder.copy(
        alpha = colors.glassBorder.alpha * borderFactor * surfaceAlpha,
    )

    if (nested) {
        val fillFactor = if (colors.isDark) {
            PaperGlassTokens.ThickFillDark
        } else {
            PaperGlassTokens.ThickFillLight
        }
        return this
            .then(shadowModifier)
            .clip(shape)
            .background(colors.glassFill.copy(alpha = surfaceAlpha * fillFactor), shape)
            .background(topHighlight, shape)
            .background(bottomEdge, shape)
            .border(1.dp, borderColor, shape)
    }

    val hazeState = LocalPaperHazeState.current
    val effectAlpha = when {
        hazeState != null -> glassEffectAlpha(surfaceAlpha, colors.isDark, effectiveWeight)
        isThick -> surfaceAlpha * if (colors.isDark) {
            PaperGlassTokens.ThickFillDark
        } else {
            PaperGlassTokens.ThickFillLight
        }

        else -> surfaceAlpha
    }
    val radius = blurRadius
    val blurModifier = if (hazeState == null || effectAlpha <= 0.001f) {
        Modifier
    } else {
        Modifier.hazeEffect(state = hazeState) {
            this.blurRadius = radius
            noiseFactor = 0f
            backgroundColor = colors.glassFill
            alpha = effectAlpha
            inputScale = HazeInputScale.Fixed(PaperGlassTokens.InputScale)
            tints = emptyList()
        }
    }
    val fillModifier = if (hazeState == null) {
        Modifier.background(colors.glassFill.copy(alpha = effectAlpha), shape)
    } else {
        Modifier
    }

    return this
        .then(shadowModifier)
        .clip(shape)
        .then(blurModifier)
        .then(fillModifier)
        .background(topHighlight, shape)
        .then(if (isThick) Modifier.background(bottomEdge, shape) else Modifier)
        .border(1.dp, borderColor, shape)
}
