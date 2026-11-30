package com.paperchat.network

class LlmClientFactory(
    // 测试可注入假客户端；生产环境传 null，由工厂按供应商的安全选项构建 OkHttp 客户端。
    private val chatCompletions: LlmClient? = null,
    private val responses: LlmClient? = null,
    private val anthropic: LlmClient? = null,
) {
    private val builtClients =
        mutableMapOf<Triple<ProviderProtocol, Boolean, Boolean>, LlmClient>()

    fun clientFor(
        protocol: ProviderProtocol,
        allowInsecureTls: Boolean = false,
        allowCleartext: Boolean = false,
    ): LlmClient {
        injectedFor(protocol)?.let { return it }
        return synchronized(builtClients) {
            builtClients.getOrPut(Triple(protocol, allowInsecureTls, allowCleartext)) {
                val base = if (allowInsecureTls) {
                    NetworkSecurity.insecureClient()
                } else {
                    NetworkSecurity.sharedClient
                }
                val http = if (allowCleartext) base else NetworkSecurity.requireHttps(base)
                when (protocol) {
                    ProviderProtocol.OPENAI -> ChatCompletionsClient(http)
                    ProviderProtocol.OPENAI_RESPONSES -> DeepSeekResponsesClient(http)
                    ProviderProtocol.ANTHROPIC -> AnthropicClient(http)
                }
            }
        }
    }

    fun clientFor(
        protocolId: String,
        allowInsecureTls: Boolean = false,
        allowCleartext: Boolean = false,
    ): LlmClient = clientFor(
        ProviderProtocol.fromId(protocolId),
        allowInsecureTls,
        allowCleartext,
    )

    private fun injectedFor(protocol: ProviderProtocol): LlmClient? = when (protocol) {
        ProviderProtocol.OPENAI -> chatCompletions
        ProviderProtocol.OPENAI_RESPONSES -> responses
        ProviderProtocol.ANTHROPIC -> anthropic
    }
}
