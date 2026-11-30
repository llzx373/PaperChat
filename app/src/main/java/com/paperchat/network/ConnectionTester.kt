package com.paperchat.network

import com.paperchat.data.usage.UsageRecorder
import com.paperchat.data.usage.UsageRequest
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
    private val usageRecorder: UsageRecorder? = null,
) {
    suspend fun test(
        protocol: ProviderProtocol,
        apiKey: String,
        baseUrl: String,
        model: String,
        allowCleartext: Boolean = false,
        allowInsecureTls: Boolean = false,
        streaming: Boolean = true,
        usageRequest: UsageRequest? = null,
    ): ConnectionTestResult = withContext(Dispatchers.IO) {
        if (model.isBlank()) {
            return@withContext ConnectionTestResult(false, 0, "请先添加并启用一个模型")
        }
        NetworkSecurity.validateEndpoint(baseUrl, allowCleartext)?.let { message ->
            return@withContext ConnectionTestResult(false, 0, message)
        }
        if (apiKey.isBlank() && protocol != ProviderProtocol.OPENAI) {
            return@withContext ConnectionTestResult(false, 0, "请填写 API Key")
        }

        val start = System.currentTimeMillis()
        var firstOutputAt: Long? = null
        var completed = false
        var completion: ChatStreamEvent.Completed? = null
        var failure: String? = null
        val reply = StringBuilder()
        val usageSession = usageRequest?.let { usageRecorder?.start(it) }

        try {
            withTimeout(20_000) {
                factory.clientFor(protocol, allowInsecureTls, allowCleartext).streamChat(
                    apiKey = apiKey,
                    baseUrl = baseUrl,
                    model = model,
                    messages = listOf(ChatApiMessage.Text("user", "只回复 ok")),
                    streaming = streaming,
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
                            completion = event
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
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            usageRecorder?.stop(usageSession)
            throw cancel
        } catch (error: Exception) {
            failure = NetworkErrors.readable(error)
        }

        val latency = (firstOutputAt ?: System.currentTimeMillis()) - start
        val error = failure
        when {
            error != null -> {
                usageRecorder?.fail(usageSession, "CONNECTION_TEST_FAILED")
                ConnectionTestResult(false, latency, error)
            }
            !completed -> {
                usageRecorder?.fail(usageSession, "CONNECTION_INCOMPLETE")
                ConnectionTestResult(false, latency, "连接未完成")
            }
            else -> {
                usageRecorder?.complete(usageSession, completion?.usage, completion?.finishReason)
                ConnectionTestResult(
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
}
