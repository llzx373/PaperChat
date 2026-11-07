package com.paperchat.network

enum class ProviderKind(
    val id: String,
    val label: String,
    val defaultBaseUrl: String,
    val defaultModel: String,
) {
    DEEPSEEK(
        id = "deepseek",
        label = "DeepSeek",
        defaultBaseUrl = "https://api.deepseek.com",
        defaultModel = "deepseek-flash",
    ),
    OPENAI(
        id = "openai",
        label = "OpenAI 兼容",
        defaultBaseUrl = "https://api.openai.com/v1",
        defaultModel = "gpt-4o-mini",
    ),
    ANTHROPIC(
        id = "anthropic",
        label = "Anthropic",
        defaultBaseUrl = "https://api.anthropic.com",
        defaultModel = "claude-sonnet-4-5",
    ),
    GEMINI(
        id = "gemini",
        label = "Gemini",
        defaultBaseUrl = "https://generativelanguage.googleapis.com",
        defaultModel = "gemini-2.5-flash",
    );

    companion object {
        fun fromId(id: String): ProviderKind = entries.firstOrNull { it.id == id } ?: DEEPSEEK
    }
}

data class ProviderConfig(
    val kind: String = ProviderKind.DEEPSEEK.id,
    val apiKey: String = "",
    val model: String = ProviderKind.DEEPSEEK.defaultModel,
    val baseUrl: String = ProviderKind.DEEPSEEK.defaultBaseUrl,
) {
    val providerKind: ProviderKind
        get() = ProviderKind.fromId(kind)

    companion object {
        fun defaultFor(kind: ProviderKind): ProviderConfig = ProviderConfig(
            kind = kind.id,
            model = kind.defaultModel,
            baseUrl = kind.defaultBaseUrl,
        )
    }
}
