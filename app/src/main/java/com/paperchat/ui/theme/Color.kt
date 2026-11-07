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
)

val LightPaperColors = PaperColors(
    isDark = false,
    desk = Color(0xFF171512),
    paper = Color(0xFFF6F1E7),
    paperTop = Color(0xFFFAF6EE),
    paperBottom = Color(0xFFF0E9DB),
    paperElevated = Color(0xFFFFFBF3),
    ink = Color(0xFF201D18),
    inkSecondary = Color(0xFF6B6459),
    inkTertiary = Color(0xFF9A9184),
    rule = Color(0xFFE2D9C9),
    wash = Color(0xFFEDE5D6),
    accent = Color(0xFF3E5C76),
    accentWarm = Color(0xFFA65A3A),
    danger = Color(0xFFB3402E),
    gold = Color(0xFFC2A15A),
    success = Color(0xFF4F6B4A),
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
    inkTertiary = Color(0xFF7A7267),
    rule = Color(0xFF332F29),
    wash = Color(0xFF262219),
    accent = Color(0xFF8FA9C4),
    accentWarm = Color(0xFFC58A6A),
    danger = Color(0xFFD97A66),
    gold = Color(0xFFC2A15A),
    success = Color(0xFF8FAF88),
)

val LocalPaperColors = staticCompositionLocalOf { LightPaperColors }
