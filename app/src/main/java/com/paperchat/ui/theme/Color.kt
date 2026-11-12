package com.paperchat.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

data class PaperColors(
    val isDark: Boolean,
    val desk: Color,
    val paper: Color,
    val paperTop: Color,
    val paperBottom: Color,
    val paperElevated: Color,
    val ink: Color,
    val inkSecondary: Color,
    val inkTertiary: Color,
    val rule: Color,
    val wash: Color,
    val accent: Color,
    val accentWarm: Color,
    val danger: Color,
    val gold: Color,
    val success: Color,
) {
    val graphRule: Color
        get() = accent.copy(
            alpha = if (isDark) PaperLayerAlpha.GRAPH_RULE_DARK else PaperLayerAlpha.GRAPH_RULE_LIGHT,
        )

    val washSubtle: Color
        get() = wash.copy(alpha = PaperLayerAlpha.SUBTLE)

    val washContent: Color
        get() = wash.copy(alpha = PaperLayerAlpha.CONTENT)

    val washSelected: Color
        get() = wash.copy(alpha = PaperLayerAlpha.SELECTED)

    val washHighlight: Color
        get() = wash.copy(alpha = PaperLayerAlpha.HIGHLIGHT)

    val paperFloating: Color
        get() = paperElevated.copy(alpha = PaperLayerAlpha.FLOATING)

    val glassHighlight: Color
        get() = Color.White.copy(
            alpha = if (isDark) PaperLayerAlpha.GLASS_HIGHLIGHT_DARK else PaperLayerAlpha.GLASS_HIGHLIGHT_LIGHT,
        )

    val glassFill: Color
        get() = paperElevated.copy(
            alpha = if (isDark) PaperLayerAlpha.GLASS_FILL_DARK else PaperLayerAlpha.GLASS_FILL_LIGHT,
        )

    val glassBorder: Color
        get() = rule.copy(
            alpha = if (isDark) PaperLayerAlpha.GLASS_BORDER_DARK else PaperLayerAlpha.GLASS_BORDER_LIGHT,
        )
}

object PaperLayerAlpha {
    const val SUBTLE = 0.32f
    const val CONTENT = 0.46f
    const val SELECTED = 0.60f
    const val HIGHLIGHT = 0.72f
    const val FLOATING = 0.90f
    const val GRAPH_RULE_LIGHT = 0.10f
    const val GRAPH_RULE_DARK = 0.14f
    const val GLASS_HIGHLIGHT_LIGHT = 0.18f
    const val GLASS_HIGHLIGHT_DARK = 0.08f
    const val GLASS_FILL_LIGHT = 0.78f
    const val GLASS_FILL_DARK = 0.82f
    const val GLASS_BORDER_LIGHT = 0.72f
    const val GLASS_BORDER_DARK = 0.82f
}

val LightPaperColors = PaperColors(
    isDark = false,
    desk = Color(0xFF171512),
    paper = Color(0xFFF6F1E7),
    paperTop = Color(0xFFFAF6EE),
    paperBottom = Color(0xFFF0E9DB),
    paperElevated = Color(0xFFFFFBF3),
    ink = Color(0xFF201D18),
    inkSecondary = Color(0xFF625C52),
    inkTertiary = Color(0xFF645E55),
    rule = Color(0xFFE2D9C9),
    wash = Color(0xFFEDE5D6),
    accent = Color(0xFF3E5C76),
    accentWarm = Color(0xFFA65A3A),
    danger = Color(0xFFB3402E),
    gold = Color(0xFFC2A15A),
    success = Color(0xFF4F6B4A),
)

val RicePaperColors = PaperColors(
    isDark = false,
    desk = Color(0xFF171410),
    paper = Color(0xFFF4EDDD),
    paperTop = Color(0xFFF8F3E5),
    paperBottom = Color(0xFFEDE4D1),
    paperElevated = Color(0xFFFCF7EA),
    ink = Color(0xFF211D16),
    inkSecondary = Color(0xFF625B4E),
    inkTertiary = Color(0xFF625B4E),
    rule = Color(0xFFE1D6C0),
    wash = Color(0xFFEAE0CB),
    accent = Color(0xFF4C5F76),
    accentWarm = Color(0xFFA65A3A),
    danger = Color(0xFFB3402E),
    gold = Color(0xFFC2A15A),
    success = Color(0xFF4F6B4A),
)

val CoolPaperColors = PaperColors(
    isDark = false,
    desk = Color(0xFF141518),
    paper = Color(0xFFF1F1EC),
    paperTop = Color(0xFFF7F7F2),
    paperBottom = Color(0xFFE9E9E3),
    paperElevated = Color(0xFFFAFAF5),
    ink = Color(0xFF1D1F21),
    inkSecondary = Color(0xFF5A5F62),
    inkTertiary = Color(0xFF5B5F62),
    rule = Color(0xFFDCDDD7),
    wash = Color(0xFFE5E6E0),
    accent = Color(0xFF3F5E6B),
    accentWarm = Color(0xFF9E5C42),
    danger = Color(0xFFB3402E),
    gold = Color(0xFFC2A15A),
    success = Color(0xFF4F6B4A),
)

val KraftPaperColors = PaperColors(
    isDark = false,
    desk = Color(0xFF17130E),
    paper = Color(0xFFCDAF82),
    paperTop = Color(0xFFD8BE93),
    paperBottom = Color(0xFFBE9C6C),
    paperElevated = Color(0xFFE2CBA4),
    ink = Color(0xFF30261B),
    inkSecondary = Color(0xFF3E3224),
    inkTertiary = Color(0xFF3E3224),
    rule = Color(0xFFB4966C),
    wash = Color(0xFFC4A476),
    accent = Color(0xFF4A5D54),
    accentWarm = Color(0xFF915438),
    danger = Color(0xFFA43E2D),
    gold = Color(0xFF9C7738),
    success = Color(0xFF4F6542),
)

val ParchmentPaperColors = PaperColors(
    isDark = false,
    desk = Color(0xFF17140F),
    paper = Color(0xFFEFE0BC),
    paperTop = Color(0xFFF5E9CC),
    paperBottom = Color(0xFFE4D1A8),
    paperElevated = Color(0xFFFAF0D8),
    ink = Color(0xFF33291D),
    inkSecondary = Color(0xFF60513E),
    inkTertiary = Color(0xFF5E513F),
    rule = Color(0xFFD7C398),
    wash = Color(0xFFE7D5AE),
    accent = Color(0xFF5C644D),
    accentWarm = Color(0xFF985D3D),
    danger = Color(0xFFAA4634),
    gold = Color(0xFFAE8845),
    success = Color(0xFF5C704B),
)

val StickyYellowPaperColors = PaperColors(
    isDark = false,
    desk = Color(0xFF19170D),
    paper = Color(0xFFF4E688),
    paperTop = Color(0xFFFAEF9C),
    paperBottom = Color(0xFFEBD872),
    paperElevated = Color(0xFFFFF4AA),
    ink = Color(0xFF37321C),
    inkSecondary = Color(0xFF5C5632),
    inkTertiary = Color(0xFF5C5634),
    rule = Color(0xFFD8C866),
    wash = Color(0xFFEDE07B),
    accent = Color(0xFF58623E),
    accentWarm = Color(0xFF9B6138),
    danger = Color(0xFFA74331),
    gold = Color(0xFFA18135),
    success = Color(0xFF5E7041),
)

val StickyGreenPaperColors = PaperColors(
    isDark = false,
    desk = Color(0xFF121710),
    paper = Color(0xFFDCE8C7),
    paperTop = Color(0xFFE8F0D5),
    paperBottom = Color(0xFFCDDBB4),
    paperElevated = Color(0xFFF0F6E2),
    ink = Color(0xFF273023),
    inkSecondary = Color(0xFF4D5845),
    inkTertiary = Color(0xFF4E5847),
    rule = Color(0xFFBDCDA6),
    wash = Color(0xFFD2DFBA),
    accent = Color(0xFF496758),
    accentWarm = Color(0xFF966044),
    danger = Color(0xFFA74636),
    gold = Color(0xFFA38A4B),
    success = Color(0xFF507047),
)

val DarkPaperColors = PaperColors(
    isDark = true,
    desk = Color(0xFF0B0A09),
    paper = Color(0xFF1B1916),
    paperTop = Color(0xFF211E1A),
    paperBottom = Color(0xFF171512),
    paperElevated = Color(0xFF24201B),
    ink = Color(0xFFE9E2D5),
    inkSecondary = Color(0xFFA79E90),
    inkTertiary = Color(0xFF9D9589),
    rule = Color(0xFF332F29),
    wash = Color(0xFF262219),
    accent = Color(0xFF8FA9C4),
    accentWarm = Color(0xFFC58A6A),
    danger = Color(0xFFD97A66),
    gold = Color(0xFFC2A15A),
    success = Color(0xFF8FAF88),
)

val LocalPaperColors = staticCompositionLocalOf { LightPaperColors }
