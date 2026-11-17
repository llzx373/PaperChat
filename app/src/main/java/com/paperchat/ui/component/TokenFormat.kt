package com.paperchat.ui.component

import java.text.NumberFormat
import java.util.Locale

object TokenFormat {
    fun exact(value: Long): String = NumberFormat.getIntegerInstance().format(value)

    fun compact(value: Long): String = when {
        value >= 100_000_000 -> String.format(Locale.CHINA, "%.1f 亿", value / 100_000_000.0)
        value >= 10_000 -> String.format(Locale.CHINA, "%.1f 万", value / 10_000.0)
        else -> exact(value)
    }

    fun speed(value: Double?): String? = value
        ?.takeIf { it > 0.0 }
        ?.let { String.format(Locale.CHINA, "%.1f Token/秒", it) }
}
