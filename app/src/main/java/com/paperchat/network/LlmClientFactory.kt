package com.paperchat.network

class LlmClientFactory(
    private val chatCompletions: ChatCompletionsClient = ChatCompletionsClient(),
    private val responses: DeepSeekResponsesClient = DeepSeekResponsesClient(),
    private val anthropic: AnthropicClient = AnthropicClient(),
    private val gemini: GeminiClient = GeminiClient(),
) {
    fun clientFor(kind: String): LlmClient = when (ProviderKind.fromId(kind)) {
        ProviderKind.DEEPSEEK -> responses
        ProviderKind.OPENAI -> chatCompletions
        ProviderKind.ANTHROPIC -> anthropic
        ProviderKind.GEMINI -> gemini
    }
}
