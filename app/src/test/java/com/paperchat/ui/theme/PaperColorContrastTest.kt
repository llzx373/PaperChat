package com.paperchat.ui.theme

import androidx.compose.ui.graphics.Color
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.pow

class PaperColorContrastTest {
    @Test
    fun secondaryTextMeetsContrastRequirementOnEveryPaperSurface() {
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

    @Test
    fun textMeetsContrastRequirementOnCompositedLayersAndGraphRules() {
        val failures = mutableListOf<String>()
        palettes.forEach { palette ->
            val layers = listOf(
                palette.washSubtle,
                palette.washContent,
                palette.washSelected,
                palette.washHighlight,
                palette.paperFloating,
            )
            listOf(palette.paperTop, palette.paper, palette.paperBottom).forEach { paper ->
                val graphRule = palette.graphRule.compositeOverOpaque(paper)
                listOf(paper, graphRule).forEach { background ->
                    layers.forEach { layer ->
                        val composited = layer.compositeOverOpaque(background)
                        listOf(palette.ink, palette.inkSecondary, palette.inkTertiary).forEach { foreground ->
                            val ratio = contrastRatio(foreground, composited)
                            if (ratio < 4.5f) {
                                failures += "paper=${palette.paperTop}, base=$paper, layer=${layer.alpha}, " +
                                    "grid=${background != paper}, foreground=$foreground, ratio=$ratio"
                            }
                        }
                    }
                }
            }
        }
        assertThat(failures).isEmpty()
    }

    private val palettes = listOf(
        LightPaperColors,
        RicePaperColors,
        CoolPaperColors,
        KraftPaperColors,
        ParchmentPaperColors,
        StickyYellowPaperColors,
        StickyGreenPaperColors,
        DarkPaperColors,
    )

    private fun Color.compositeOverOpaque(background: Color): Color = Color(
        red = red * alpha + background.red * (1f - alpha),
        green = green * alpha + background.green * (1f - alpha),
        blue = blue * alpha + background.blue * (1f - alpha),
        alpha = 1f,
    )

    private fun contrastRatio(first: Color, second: Color): Float {
        val lighter = maxOf(relativeLuminance(first), relativeLuminance(second))
        val darker = minOf(relativeLuminance(first), relativeLuminance(second))
        return (lighter + 0.05f) / (darker + 0.05f)
    }

    private fun relativeLuminance(color: Color): Float {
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
