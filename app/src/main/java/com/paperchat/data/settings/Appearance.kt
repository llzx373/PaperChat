package com.paperchat.data.settings

object PaperTone {
    const val MORNING = "morning"
    const val RICE = "rice"
    const val COOL = "cool"

    fun normalize(value: String): String = when (value) {
        RICE, COOL -> value
        else -> MORNING
    }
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
