package com.paperchat.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

data class ConnectionTestResult(
    val ok: Boolean,
    val latencyMs: Long,
    val message: String,
)

class ConnectionTester(
    private val factory: LlmClientFactory,
) {
    suspend fun test(config: ProviderConfig): ConnectionTestResult = withContext(Dispatchers.IO) {
        if (config.model.isBlank()) {
            return@withContext ConnectionTestResult(false, 0, "请填写模型名")
        }
        if (config.baseUrl.isBlank()) {
            return@withContext ConnectionTestResult(false, 0, "请填写 Base URL")
        }
        if (config.apiKey.isBlank() && config.providerKind != ProviderKind.OPENAI) {
            return@withContext ConnectionTestResult(false, 0, "请填写 API Key")
        }

        val start = System.currentTimeMillis()
        var firstOutputAt: Long? = null
        var completed = false
        val reply = StringBuilder()
        var failure: String? = null

        try {
            withTimeout(20_000) {
                factory.clientFor(config.kind).streamChat(
                    apiKey = config.apiKey,
                    baseUrl = config.baseUrl,
                    model = config.model,
                    messages = listOf(ChatApiMessage.Text("user", "只回复 ok")),
                ).collect { event ->
                    when (event) {
                        is ChatStreamEvent.Delta -> {
                            if (firstOutputAt == null) firstOutputAt = System.currentTimeMillis()
                            reply.append(event.text)
                        }

                        is ChatStreamEvent.Reasoning -> {
                            if (firstOutputAt == null) firstOutputAt = System.currentTimeMillis()
                        }

                        is ChatStreamEvent.Completed -> {
                            completed = true
                        }

                        is ChatStreamEvent.Failed -> {
                            failure = event.message
                        }

                        else -> Unit
                    }
                }
            }
        } catch (timeout: TimeoutCancellationException) {
            failure = "连接超时"
        } catch (error: Exception) {
            failure = error.message ?: "连接失败"
        }

        val latency = (firstOutputAt ?: System.currentTimeMillis()) - start
        val error = failure
        when {
            error != null -> ConnectionTestResult(false, latency, error)
            !completed -> ConnectionTestResult(false, latency, "连接未完成")
            else -> ConnectionTestResult(
                ok = true,
                latencyMs = latency,
                message = "连接成功 · ${latency}ms" +
                    reply.toString().trim().takeIf { it.isNotBlank() }
                        ?.let { " · ${it.take(40)}" }
                        .orEmpty(),
            )
        }
    }
}
