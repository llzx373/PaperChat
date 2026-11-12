package com.paperchat.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal val LocalPaperPageWidth = staticCompositionLocalOf<Dp?> { null }

@Composable
fun PaperAdaptivePage(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    BoxWithConstraints(modifier) {
        CompositionLocalProvider(LocalPaperPageWidth provides maxWidth) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = paperPageInset(maxWidth)),
            ) {
                content()
            }
        }
    }
}

internal fun paperPageInset(width: Dp, maxContentWidth: Dp = 760.dp): Dp =
    ((width - maxContentWidth) / 2).coerceAtLeast(0.dp)
