package com.paperchat.ui.theme

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.pow

class PaperColorContrastTest {
    @Test
    fun secondaryTextMeetsContrastRequirementOnEveryPaperSurface() {
        val palettes = listOf(
            LightPaperColors,
            RicePaperColors,
            CoolPaperColors,
            KraftPaperColors,
            ParchmentPaperColors,
            StickyYellowPaperColors,
            StickyGreenPaperColors,
            DarkPaperColors,
        )

        palettes.forEach { palette ->
            val backgrounds = listOf(
                palette.paper,
                palette.paperTop,
                palette.paperBottom,
                palette.paperElevated,
                palette.wash,
            )
            backgrounds.forEach { background ->
                listOf(palette.inkSecondary, palette.inkTertiary).forEach { foreground ->
                    assertThat(contrastRatio(foreground, background))
                        .isAtLeast(4.5f)
                }
            }
        }
    }

    private fun contrastRatio(first: androidx.compose.ui.graphics.Color, second: androidx.compose.ui.graphics.Color): Float {
        val lighter = maxOf(relativeLuminance(first), relativeLuminance(second))
        val darker = minOf(relativeLuminance(first), relativeLuminance(second))
        return (lighter + 0.05f) / (darker + 0.05f)
    }

    private fun relativeLuminance(color: androidx.compose.ui.graphics.Color): Float {
        fun channel(value: Float): Float = if (value <= 0.04045f) {
            value / 12.92f
        } else {
            ((value + 0.055f) / 1.055f).pow(2.4f)
        }
        return channel(color.red) * 0.2126f +
            channel(color.green) * 0.7152f +
            channel(color.blue) * 0.0722f
    }
}
