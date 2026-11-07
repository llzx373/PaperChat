package com.paperchat.network

class LlmClientFactory(
    private val chatCompletions: ChatCompletionsClient = ChatCompletionsClient(),
    private val responses: DeepSeekResponsesClient = DeepSeekResponsesClient(),
    private val anthropic: AnthropicClient = AnthropicClient(),
) {
    fun clientFor(protocol: ProviderProtocol): LlmClient = when (protocol) {
        ProviderProtocol.OPENAI -> chatCompletions
        ProviderProtocol.OPENAI_RESPONSES -> responses
        ProviderProtocol.ANTHROPIC -> anthropic
    }

    fun clientFor(protocolId: String): LlmClient =
        clientFor(ProviderProtocol.fromId(protocolId))
}
