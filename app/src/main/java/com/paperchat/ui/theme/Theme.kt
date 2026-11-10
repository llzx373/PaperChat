package com.paperchat.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.paperchat.data.settings.PageTransitionStyle
import com.paperchat.data.settings.PaperTone
import com.paperchat.ui.motion.LocalMotionScale
import com.paperchat.ui.motion.LocalPageTransitionStyle

private val PaperShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun PaperChatTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    paperTone: String = PaperTone.MORNING,
    fontScale: Float = 1f,
    motionScale: Float = 1f,
    pageTransitionStyle: PageTransitionStyle = PageTransitionStyle.FADE,
    content: @Composable () -> Unit,
) {
    val paper = when {
        darkTheme -> DarkPaperColors
        paperTone == PaperTone.RICE -> RicePaperColors
        paperTone == PaperTone.COOL -> CoolPaperColors
        else -> LightPaperColors
    }
    val baseDensity = LocalDensity.current
    val scaledDensity = Density(
        density = baseDensity.density,
        fontScale = baseDensity.fontScale * fontScale.coerceIn(0.85f, 1.35f),
    )
    val scheme = if (darkTheme) {
        darkColorScheme(
            primary = paper.accent,
            onPrimary = paper.paper,
            secondary = paper.accentWarm,
            background = paper.paper,
            onBackground = paper.ink,
            surface = paper.paper,
            onSurface = paper.ink,
            surfaceVariant = paper.wash,
            onSurfaceVariant = paper.inkSecondary,
            outline = paper.rule,
            error = paper.danger,
        )
    } else {
        lightColorScheme(
            primary = paper.accent,
            onPrimary = paper.paper,
            secondary = paper.accentWarm,
            background = paper.paper,
            onBackground = paper.ink,
            surface = paper.paper,
            onSurface = paper.ink,
            surfaceVariant = paper.wash,
            onSurfaceVariant = paper.inkSecondary,
            outline = paper.rule,
            error = paper.danger,
        )
    }

    CompositionLocalProvider(
        LocalPaperColors provides paper,
        LocalMotionScale provides motionScale.coerceIn(0f, 1f),
        LocalPageTransitionStyle provides pageTransitionStyle,
        LocalDensity provides scaledDensity,
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = PaperTypography,
            shapes = PaperShapes,
            content = content,
        )
    }
}

object PaperTheme {
    val colors: PaperColors
        @Composable
        @ReadOnlyComposable
        get() = LocalPaperColors.current
}
