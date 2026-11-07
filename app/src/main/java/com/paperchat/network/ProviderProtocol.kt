package com.paperchat.network

enum class ProviderProtocol(
    val id: String,
    val label: String,
    val endpointHint: String,
    val modelListHint: String,
) {
    OPENAI(
        id = "openai",
        label = "OpenAI",
        endpointHint = "https://api.siliconflow.cn/v1",
        modelListHint = "GET /models",
    ),
    OPENAI_RESPONSES(
        id = "openai_responses",
        label = "OpenAI Responses",
        endpointHint = "https://api.deepseek.com",
        modelListHint = "GET /models",
    ),
    ANTHROPIC(
        id = "anthropic",
        label = "Anthropic",
        endpointHint = "https://your-gateway.example.com",
        modelListHint = "GET /v1/models",
    );

    companion object {
        fun fromId(id: String): ProviderProtocol =
            entries.firstOrNull { it.id == id } ?: OPENAI
    }
}
