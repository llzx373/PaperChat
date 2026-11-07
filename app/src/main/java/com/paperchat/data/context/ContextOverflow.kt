package com.paperchat.data.context

object ContextOverflow {
    private val markers = listOf(
        "context_length_exceeded",
        "context length",
        "context window",
        "maximum context",
        "max context",
        "too many tokens",
        "prompt is too long",
        "input is too long",
        "reduce the length",
        "上下文长度",
        "超出上下文",
        "提示词过长",
        "输入过长",
        "token 数量",
    )

    fun isOverflow(message: String?): Boolean {
        if (message.isNullOrBlank()) return false
        val lower = message.lowercase()
        return markers.any { lower.contains(it) }
    }
}
