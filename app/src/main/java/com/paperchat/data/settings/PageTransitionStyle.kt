package com.paperchat.data.settings

enum class PageTransitionStyle(val id: String) {
    FADE("fade"),
    INK_BLUR("ink_blur"),
    ;

    companion object {
        fun fromId(value: String?): PageTransitionStyle =
            entries.firstOrNull { it.id == value } ?: FADE
    }
}
