package com.paperchat.data.settings

object PaperTone {
    const val MORNING = "morning"
    const val RICE = "rice"
    const val COOL = "cool"
    const val RULED = "ruled"
    const val GRAPH = "graph"
    const val DOT_GRID = "dot_grid"
    const val KRAFT = "kraft"
    const val PARCHMENT = "parchment"
    const val STICKY_YELLOW = "sticky_yellow"
    const val STICKY_GREEN = "sticky_green"

    val all = listOf(
        MORNING,
        RICE,
        COOL,
        RULED,
        GRAPH,
        DOT_GRID,
        KRAFT,
        PARCHMENT,
        STICKY_YELLOW,
        STICKY_GREEN,
    )

    fun normalize(value: String): String = if (value in all) value else MORNING
}

object DarkMode {
    const val SYSTEM = "system"
    const val LIGHT = "light"
    const val DARK = "dark"

    fun normalize(value: String): String = when (value) {
        LIGHT, DARK -> value
        else -> SYSTEM
    }
}

object FontScale {
    const val SMALL = 0.9f
    const val STANDARD = 1f
    const val LARGE = 1.15f
    const val EXTRA_LARGE = 1.3f

    fun normalize(value: Float): Float = when {
        value <= SMALL -> SMALL
        value <= STANDARD -> STANDARD
        value <= LARGE -> LARGE
        else -> EXTRA_LARGE
    }
}

object MotionScale {
    const val FULL = 1f
    const val REDUCED = 0.55f
    const val OFF = 0f

    fun normalize(value: Float): Float = when {
        value <= OFF -> OFF
        value <= REDUCED -> REDUCED
        else -> FULL
    }
}
