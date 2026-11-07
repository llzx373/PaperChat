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
import androidx.compose.ui.unit.dp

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
    content: @Composable () -> Unit,
) {
    val paper = if (darkTheme) DarkPaperColors else LightPaperColors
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

    CompositionLocalProvider(LocalPaperColors provides paper) {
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
