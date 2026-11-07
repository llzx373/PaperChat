package com.paperchat.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

data class ToolCall(
    val id: String,
    val name: String,
    val arguments: String,
)

data class ToolDefinition(
    val name: String,
    val description: String,
    val parameters: JsonObject,
)

sealed interface ChatApiMessage {
    data class Text(val role: String, val content: String) : ChatApiMessage
    data class Assistant(val content: String?, val toolCalls: List<ToolCall>) : ChatApiMessage
    data class Tool(val toolCallId: String, val name: String, val content: String) : ChatApiMessage
}

sealed interface ChatStreamEvent {
    data class Delta(val text: String) : ChatStreamEvent
    data class Reasoning(val text: String) : ChatStreamEvent
    data class ToolCallsReady(val calls: List<ToolCall>) : ChatStreamEvent
    data class Completed(val finishReason: String?) : ChatStreamEvent
    data class Failed(val message: String) : ChatStreamEvent
}

class DeepSeekClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build(),
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun streamChat(
        apiKey: String,
        baseUrl: String,
        model: String,
        messages: List<ChatApiMessage>,
        tools: List<ToolDefinition> = emptyList(),
    ): Flow<ChatStreamEvent> = callbackFlow {
        val endpoint = baseUrl.trimEnd('/') + "/chat/completions"

        val payload = buildJsonObject {
            put("model", model)
            put("stream", true)
            put("temperature", 0.7)
            put("max_tokens", 4096)
            putJsonArray("messages") {
                messages.forEach { message -> add(message.toJson()) }
            }
            if (tools.isNotEmpty()) {
                putJsonArray("tools") {
                    tools.forEach { tool ->
                        addJsonObject {
                            put("type", "function")
                            putJsonObject("function") {
                                put("name", tool.name)
                                put("description", tool.description)
                                put("parameters", tool.parameters)
                            }
                        }
                    }
                }
            }
        }

        val request = Request.Builder()
            .url(endpoint)
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
            .header("Accept", "text/event-stream")
            .header("User-Agent", "PaperChat/0.2 Android")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val call = client.newCall(request)

        val reader = launch(Dispatchers.IO) {
            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        val detail = response.body.string()
                        trySend(ChatStreamEvent.Failed(readableError(response.code, detail)))
                        close()
                        return@launch
                    }

                    val source = response.body.source()
                    val pendingCalls = sortedMapOf<Int, PendingToolCall>()
                    var finishReason: String? = null

                    while (isActive) {
                        val line = source.readUtf8Line() ?: break
                        if (line.isBlank() || !line.startsWith("data:")) continue
                        val data = line.removePrefix("data:").trim()
                        if (data == "[DONE]") break
                        if (data.isEmpty()) continue

                        val choice = runCatching {
                            json.parseToJsonElement(data)
                                .jsonObject["choices"]
                                ?.jsonArray
                                ?.firstOrNull()
                                ?.jsonObject
                        }.getOrNull() ?: continue

                        val delta = choice["delta"]?.jsonObject
                        val content = delta?.get("content")?.jsonPrimitive?.contentOrNull
                        if (!content.isNullOrEmpty()) {
                            trySend(ChatStreamEvent.Delta(content))
                        }

                        val reasoning = delta?.get("reasoning_content")?.jsonPrimitive?.contentOrNull
                        if (!reasoning.isNullOrEmpty()) {
                            trySend(ChatStreamEvent.Reasoning(reasoning))
                        }

                        delta?.get("tool_calls")?.jsonArray?.forEach { element ->
                            val item = runCatching { element.jsonObject }.getOrNull() ?: return@forEach
                            val index = item["index"]?.jsonPrimitive?.intOrNull ?: pendingCalls.size
                            val pending = pendingCalls.getOrPut(index) { PendingToolCall() }

                            item["id"]?.jsonPrimitive?.contentOrNull
                                ?.takeIf { it.isNotBlank() }
                                ?.let { pending.id = it }

                            item["function"]?.jsonObject?.let { function ->
                                function["name"]?.jsonPrimitive?.contentOrNull
                                    ?.takeIf { it.isNotBlank() }
                                    ?.let { pending.name = it }
                                function["arguments"]?.jsonPrimitive?.contentOrNull
                                    ?.let { pending.arguments.append(it) }
                            }
                        }

                        choice["finish_reason"]?.jsonPrimitive?.contentOrNull
                            ?.takeIf { it != "null" }
                            ?.let { finishReason = it }
                    }

                    val calls = pendingCalls.values
                        .filter { it.name.isNotBlank() }
                        .mapIndexed { index, pending ->
                            ToolCall(
                                id = pending.id.ifBlank { "call_$index" },
                                name = pending.name,
                                arguments = pending.arguments.toString(),
                            )
                        }
                    if (calls.isNotEmpty()) {
                        trySend(ChatStreamEvent.ToolCallsReady(calls))
                    }
                    trySend(ChatStreamEvent.Completed(finishReason))
                    close()
                }
            } catch (error: IOException) {
                if (isActive) {
                    trySend(ChatStreamEvent.Failed(error.message ?: "网络连接失败"))
                }
                close()
            } catch (error: Exception) {
                if (isActive) {
                    trySend(ChatStreamEvent.Failed(error.message ?: "请求失败"))
                }
                close()
            }
        }

        awaitClose {
            call.cancel()
            reader.cancel()
        }
    }.buffer(Channel.UNLIMITED)

    private fun ChatApiMessage.toJson(): JsonObject = when (this) {
        is ChatApiMessage.Text -> buildJsonObject {
            put("role", role)
            put("content", content)
        }

        is ChatApiMessage.Assistant -> buildJsonObject {
            put("role", "assistant")
            if (content.isNullOrBlank()) {
                put("content", JsonNull)
            } else {
                put("content", content)
            }
            putJsonArray("tool_calls") {
                toolCalls.forEach { call ->
                    addJsonObject {
                        put("id", call.id)
                        put("type", "function")
                        putJsonObject("function") {
                            put("name", call.name)
                            put("arguments", call.arguments)
                        }
                    }
                }
            }
        }

        is ChatApiMessage.Tool -> buildJsonObject {
            put("role", "tool")
            put("tool_call_id", toolCallId)
            put("name", name)
            put("content", content)
        }
    }

    private class PendingToolCall(
        var id: String = "",
        var name: String = "",
        val arguments: StringBuilder = StringBuilder(),
    )

    private fun readableError(code: Int, body: String): String {
        val detail = runCatching {
            json.parseToJsonElement(body)
                .jsonObject["error"]
                ?.jsonObject
                ?.get("message")
                ?.jsonPrimitive
                ?.contentOrNull
        }.getOrNull()

        return when (code) {
            401, 403 -> "密钥无效或没有权限，请检查设置"
            402 -> "账户余额不足，请前往 DeepSeek 充值"
            429 -> "请求过于频繁，请稍后再试"
            in 500..599 -> "DeepSeek 服务暂时不可用，请稍后重试"
            else -> detail?.take(200) ?: "请求失败（HTTP $code）"
        }
    }

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
