package com.paperchat.network

class LlmClientFactory(
    private val chatCompletions: LlmClient = ChatCompletionsClient(),
    private val responses: LlmClient = DeepSeekResponsesClient(),
    private val anthropic: LlmClient = AnthropicClient(),
) {
    private val insecureClients: Map<ProviderProtocol, LlmClient> by lazy {
        val client = NetworkSecurity.insecureClient()
        mapOf(
            ProviderProtocol.OPENAI to ChatCompletionsClient(client),
            ProviderProtocol.OPENAI_RESPONSES to DeepSeekResponsesClient(client),
            ProviderProtocol.ANTHROPIC to AnthropicClient(client),
        )
    }

    fun clientFor(
        protocol: ProviderProtocol,
        allowInsecureTls: Boolean = false,
    ): LlmClient = if (allowInsecureTls) {
        insecureClients.getValue(protocol)
    } else {
        secureClientFor(protocol)
    }

    fun clientFor(
        protocolId: String,
        allowInsecureTls: Boolean = false,
    ): LlmClient = clientFor(ProviderProtocol.fromId(protocolId), allowInsecureTls)

    private fun secureClientFor(protocol: ProviderProtocol): LlmClient = when (protocol) {
        ProviderProtocol.OPENAI -> chatCompletions
        ProviderProtocol.OPENAI_RESPONSES -> responses
        ProviderProtocol.ANTHROPIC -> anthropic
    }
}
