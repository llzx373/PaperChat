package com.paperchat.ui.paper

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PaperGlassTest {
    @Test
    fun sheetEffectAlphaUsesTheLowerCap() {
        assertThat(glassEffectAlpha(1f, isDark = false, weight = PaperGlassWeight.Sheet))
            .isWithin(0.0001f)
            .of(0.72f)
        assertThat(glassEffectAlpha(1f, isDark = true, weight = PaperGlassWeight.Sheet))
            .isWithin(0.0001f)
            .of(0.80f)
    }

    @Test
    fun thickGlassUsesTheHigherCap() {
        assertThat(glassEffectAlpha(1f, isDark = false, weight = PaperGlassWeight.Thick))
            .isWithin(0.0001f)
            .of(0.88f)
        assertThat(glassEffectAlpha(1f, isDark = true, weight = PaperGlassWeight.Thick))
            .isWithin(0.0001f)
            .of(0.92f)
    }

    @Test
    fun effectAlphaScalesWithOpacity() {
        assertThat(glassEffectAlpha(0.5f, isDark = false, weight = PaperGlassWeight.Sheet))
            .isWithin(0.0001f)
            .of(0.36f)
        assertThat(glassEffectAlpha(0.5f, isDark = true, weight = PaperGlassWeight.Sheet))
            .isWithin(0.0001f)
            .of(0.40f)
        assertThat(glassEffectAlpha(0.5f, isDark = false, weight = PaperGlassWeight.Thick))
            .isWithin(0.0001f)
            .of(0.44f)
        assertThat(glassEffectAlpha(0.5f, isDark = true, weight = PaperGlassWeight.Thick))
            .isWithin(0.0001f)
            .of(0.46f)
    }

    @Test
    fun effectAlphaIsClamped() {
        assertThat(glassEffectAlpha(0f, isDark = false, weight = PaperGlassWeight.Sheet)).isEqualTo(0f)
        assertThat(glassEffectAlpha(-1f, isDark = false, weight = PaperGlassWeight.Sheet)).isEqualTo(0f)
        assertThat(glassEffectAlpha(2f, isDark = false, weight = PaperGlassWeight.Sheet))
            .isWithin(0.0001f)
            .of(0.72f)
    }

    @Test
    fun quietGlassUsesTheLowestCap() {
        assertThat(glassFillCap(isDark = false, weight = PaperGlassWeight.Quiet))
            .isWithin(0.0001f)
            .of(0.50f)
        assertThat(glassFillCap(isDark = true, weight = PaperGlassWeight.Quiet))
            .isWithin(0.0001f)
            .of(0.56f)
    }

    @Test
    fun quietAlphaScalesWithOpacity() {
        assertThat(glassEffectAlpha(0.5f, isDark = false, weight = PaperGlassWeight.Quiet))
            .isWithin(0.0001f)
            .of(0.25f)
        assertThat(glassEffectAlpha(0.5f, isDark = true, weight = PaperGlassWeight.Quiet))
            .isWithin(0.0001f)
            .of(0.28f)
    }

    @Test
    fun blendInterpolatesBetweenWeightAndQuietCaps() {
        assertThat(
            glassEffectAlphaBlend(1f, isDark = false, weight = PaperGlassWeight.Thick, quiet = 0f),
        ).isWithin(0.0001f).of(0.88f)
        assertThat(
            glassEffectAlphaBlend(1f, isDark = false, weight = PaperGlassWeight.Thick, quiet = 1f),
        ).isWithin(0.0001f).of(0.50f)
        assertThat(
            glassEffectAlphaBlend(1f, isDark = false, weight = PaperGlassWeight.Thick, quiet = 0.5f),
        ).isWithin(0.0001f).of(0.69f)
        assertThat(
            glassEffectAlphaBlend(1f, isDark = false, weight = PaperGlassWeight.Sheet, quiet = 1f),
        ).isWithin(0.0001f).of(0.50f)
    }

    @Test
    fun blendClampsQuietProgress() {
        assertThat(
            glassEffectAlphaBlend(1f, isDark = false, weight = PaperGlassWeight.Thick, quiet = -1f),
        ).isWithin(0.0001f).of(0.88f)
        assertThat(
            glassEffectAlphaBlend(1f, isDark = false, weight = PaperGlassWeight.Thick, quiet = 2f),
        ).isWithin(0.0001f).of(0.50f)
    }
}
