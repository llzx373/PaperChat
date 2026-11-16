package com.paperchat.feature.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.paperchat.ui.component.LocalPaperPageWidth
import com.paperchat.ui.component.paperPageInset
import com.paperchat.ui.theme.PaperTheme
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect

private val LocalPaperHazeState = compositionLocalOf<HazeState?> { null }
private val PAPER_GLASS_BLUR_RADIUS = 48.dp

@Composable
fun PaperTopBar(
    modifier: Modifier = Modifier,
    start: @Composable RowScope.() -> Unit,
    center: @Composable RowScope.() -> Unit = {},
    end: @Composable RowScope.() -> Unit,
    hazeState: HazeState? = null,
) {
    val statusTop = WindowInsets.statusBars
        .asPaddingValues()
        .calculateTopPadding()
    val pageWidth = LocalPaperPageWidth.current
    val fullWidthModifier = if (pageWidth == null) {
        Modifier
    } else {
        Modifier
            .offset(x = -paperPageInset(pageWidth))
            .requiredWidth(pageWidth)
    }

    CompositionLocalProvider(LocalPaperHazeState provides hazeState) {
        Row(
            modifier = modifier
                .then(fullWidthModifier)
                .fillMaxWidth()
                .padding(top = statusTop + 4.dp, start = 6.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            start()
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                center()
            }
            end()
        }
    }
}

@Composable
internal fun Modifier.paperGlass(shape: Shape, opacity: Float = 1f): Modifier {
    val colors = PaperTheme.colors
    val hazeState = LocalPaperHazeState.current
    val surfaceAlpha = opacity.coerceIn(0f, 1f)
    val blurModifier = if (hazeState == null || surfaceAlpha <= 0f || surfaceAlpha >= 1f) {
        Modifier
    } else {
        Modifier.hazeEffect(state = hazeState) {
            blurRadius = PAPER_GLASS_BLUR_RADIUS
            noiseFactor = 0f
            tints = emptyList()
            alpha = surfaceAlpha
        }
    }
    return this
        .clip(shape)
        .then(blurModifier)
        .background(colors.glassFill.copy(alpha = surfaceAlpha), shape)
        .background(
            Brush.verticalGradient(
                listOf(
                    colors.glassHighlight.copy(
                        alpha = colors.glassHighlight.alpha * surfaceAlpha,
                    ),
                    Color.Transparent,
                ),
            ),
            shape,
        )
        .border(
            width = 1.dp,
            color = colors.glassBorder.copy(alpha = colors.glassBorder.alpha * surfaceAlpha),
            shape = shape,
        )
}

@Composable
fun PaperIcon(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    tint: Color = PaperTheme.colors.inkSecondary,
    glass: Boolean = false,
    opacity: Float = 1f,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val surfaceAlpha = opacity.coerceIn(0f, 1f)

    Box(
        modifier = Modifier
            .size(48.dp)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                enabled = enabled,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(if (glass) 36.dp else 48.dp)
                .then(if (glass) Modifier.paperGlass(CircleShape, surfaceAlpha) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint.copy(
                    alpha = (if (!enabled) 0.35f else if (pressed) 0.45f else 1f) * surfaceAlpha,
                ),
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

@Composable
fun PaperTextButton(
    text: String,
    onClick: () -> Unit,
    color: Color = PaperTheme.colors.inkSecondary,
    style: TextStyle = MaterialTheme.typography.labelLarge,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()

    Text(
        text = text,
        style = style,
        color = color.copy(
            alpha = when {
                !enabled -> 0.4f
                pressed -> 0.5f
                else -> 1f
            },
        ),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                enabled = enabled,
                onClick = onClick,
            )
            .padding(horizontal = 10.dp, vertical = 12.dp),
    )
}
