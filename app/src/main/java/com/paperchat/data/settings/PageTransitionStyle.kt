package com.paperchat.data.settings

enum class PageTransitionStyle(val id: String) {
    FADE("fade"),
    PAGE_COVER("page_cover"),
    INK_BLUR("ink_blur"),
    ;

    companion object {
        fun fromId(value: String?): PageTransitionStyle =
            entries.firstOrNull { it.id == value } ?: FADE
    }
}
