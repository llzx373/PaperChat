package com.paperchat.network

import com.paperchat.data.settings.GenerationParams
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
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

class ChatCompletionsClient(
    private val client: OkHttpClient = NetworkSecurity.sharedClient,
) : LlmClient {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    override fun streamChat(
        apiKey: String,
        baseUrl: String,
        model: String,
        messages: List<ChatApiMessage>,
        tools: List<ToolDefinition>,
        maxOutputTokens: Int,
        streaming: Boolean,
        generation: GenerationParams?,
    ): Flow<ChatStreamEvent> = streamChatInternal(
        apiKey = apiKey,
        baseUrl = baseUrl,
        model = model,
        messages = messages,
        tools = tools,
        maxOutputTokens = maxOutputTokens,
        streaming = streaming,
        generation = generation,
        includeStreamUsage = true,
    )

    private fun streamChatInternal(
        apiKey: String,
        baseUrl: String,
        model: String,
        messages: List<ChatApiMessage>,
        tools: List<ToolDefinition>,
        maxOutputTokens: Int,
        streaming: Boolean,
        generation: GenerationParams?,
        includeStreamUsage: Boolean,
    ): Flow<ChatStreamEvent> = callbackFlow {
        val endpoint = baseUrl.trimEnd('/') + "/chat/completions"
        val params = generation ?: GenerationParams(maxOutputTokens = maxOutputTokens)

        val payload = buildJsonObject {
            put("model", model)
            put("stream", streaming)
            if (streaming && includeStreamUsage) {
                putJsonObject("stream_options") {
                    put("include_usage", true)
                }
            }
            put("temperature", params.temperature)
            put("max_tokens", params.maxOutputTokens)
            params.topP?.let { put("top_p", it) }
            params.topK?.let { put("top_k", it) }
            params.frequencyPenalty?.let { put("frequency_penalty", it) }
            params.presencePenalty?.let { put("presence_penalty", it) }
            params.reasoningEffort?.let { put("reasoning_effort", it) }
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
            .header("Accept", if (streaming) "text/event-stream" else "application/json")
            .header("User-Agent", "PaperChat/0.4 Android")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val call = client.newCall(request)

        val reader = launch(Dispatchers.IO) {
            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        val detail = response.body.string()
                        val unsupportedUsage = response.code == 400 &&
                            (detail.contains("stream_options", ignoreCase = true) ||
                                detail.contains("include_usage", ignoreCase = true))
                        if (streaming && includeStreamUsage && unsupportedUsage) {
                            streamChatInternal(
                                apiKey = apiKey,
                                baseUrl = baseUrl,
                                model = model,
                                messages = messages,
                                tools = tools,
                                maxOutputTokens = maxOutputTokens,
                                streaming = true,
                                generation = generation,
                                includeStreamUsage = false,
                            ).collect { send(it) }
                        } else {
                            send(ChatStreamEvent.Failed(readableError(response.code, detail)))
                        }
                        close()
                        return@launch
                    }

                    val pendingCalls = sortedMapOf<Int, PendingToolCall>()
                    var finishReason: String? = null
                    var usage: TokenUsage? = null

                    if (!streaming) {
                        val root = runCatching {
                            json.parseToJsonElement(response.body.string()).jsonObject
                        }.getOrNull()
                        root?.readErrorMessage()?.let { message ->
                            send(ChatStreamEvent.Failed(message))
                            close()
                            return@launch
                        }
                        usage = root?.readUsage(
                            inputKey = "prompt_tokens",
                            outputKey = "completion_tokens",
                            totalKey = "total_tokens",
                        )
                        val choice = root?.get("choices")?.jsonArray?.firstOrNull()?.jsonObject
                        val message = choice?.get("message")?.jsonObject
                        if (choice == null || message == null) {
                            send(ChatStreamEvent.Failed("响应解析失败"))
                            close()
                            return@launch
                        }
                        message["content"]?.jsonPrimitive?.contentOrNull
                            ?.takeIf { it.isNotEmpty() }
                            ?.let { send(ChatStreamEvent.Delta(it)) }
                        reasoningText(message)
                            ?.let { send(ChatStreamEvent.Reasoning(it)) }
                        message["tool_calls"]?.jsonArray?.forEachIndexed { index, element ->
                            val item = runCatching { element.jsonObject }.getOrNull()
                                ?: return@forEachIndexed
                            val function = item["function"]?.jsonObject
                            val name = function?.get("name")?.jsonPrimitive?.contentOrNull
                                ?: return@forEachIndexed
                            pendingCalls[index] = PendingToolCall(
                                id = item["id"]?.jsonPrimitive?.contentOrNull
                                    ?.ifBlank { null } ?: "call_$index",
                                name = name,
                                arguments = StringBuilder(
                                    function["arguments"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                                ),
                            )
                        }
                        finishReason = choice["finish_reason"]?.jsonPrimitive?.contentOrNull
                    } else {
                        val source = response.body.source()
                        while (isActive) {
                            val line = source.readUtf8Line() ?: break
                            if (line.isBlank() || !line.startsWith("data:")) continue
                            val data = line.removePrefix("data:").trim()
                            if (data == "[DONE]") {
                                if (finishReason == null) finishReason = "stop"
                                break
                            }
                            if (data.isEmpty()) continue

                            val root = runCatching {
                                json.parseToJsonElement(data).jsonObject
                            }.getOrNull() ?: continue
                            root.readErrorMessage()?.let { message ->
                                send(ChatStreamEvent.Failed(message))
                                close()
                                return@launch
                            }
                            root.readUsage(
                                inputKey = "prompt_tokens",
                                outputKey = "completion_tokens",
                                totalKey = "total_tokens",
                            )?.let {
                                usage = it
                                send(ChatStreamEvent.UsageUpdated(it))
                            }
                            val choice = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
                                ?: continue

                            val delta = choice["delta"]?.jsonObject
                            val content = delta?.get("content")?.jsonPrimitive?.contentOrNull
                            if (!content.isNullOrEmpty()) {
                                send(ChatStreamEvent.Delta(content))
                            }

                            reasoningText(delta)?.let { send(ChatStreamEvent.Reasoning(it)) }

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
                    val completedReason = finishReason
                    if (completedReason == null) {
                        send(ChatStreamEvent.Failed("连接中断，已保留收到的内容"))
                    } else {
                        if (calls.isNotEmpty()) {
                            send(ChatStreamEvent.ToolCallsReady(calls))
                        }
                        send(ChatStreamEvent.Completed(completedReason, usage))
                    }
                    close()
                }
            } catch (error: IOException) {
                if (isActive) {
                    send(ChatStreamEvent.Failed(NetworkErrors.readable(error)))
                }
                close()
            } catch (error: Exception) {
                if (isActive) {
                    send(ChatStreamEvent.Failed(error.message ?: "请求失败"))
                }
                close()
            }
        }

        awaitClose {
            call.cancel()
            reader.cancel()
        }
    }.buffer(Channel.BUFFERED).flowOn(Dispatchers.IO)

    private fun ChatApiMessage.toJson(): JsonObject = when (this) {
        is ChatApiMessage.Text -> buildJsonObject {
            put("role", role)
            put("content", content)
        }

        is ChatApiMessage.User -> buildJsonObject {
            put("role", "user")
            if (images.isEmpty()) {
                put("content", text)
            } else {
                putJsonArray("content") {
                    if (text.isNotBlank()) {
                        addJsonObject {
                            put("type", "text")
                            put("text", text)
                        }
                    }
                    images.forEach { image ->
                        addJsonObject {
                            put("type", "image_url")
                            putJsonObject("image_url") {
                                put("url", "data:${image.mimeType};base64,${image.base64}")
                            }
                        }
                    }
                }
            }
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
            402 -> "账户余额不足，请前往服务商充值"
            429 -> "请求过于频繁，请稍后再试"
            in 500..599 -> "服务暂时不可用，请稍后重试"
            else -> detail?.take(200) ?: "请求失败（HTTP $code）"
        }
    }

    private fun JsonObject.readErrorMessage(): String? = runCatching {
        get("error")?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
    }.getOrNull()?.takeIf { it.isNotBlank() }

    private fun reasoningText(payload: JsonObject?): String? =
        payload?.get("reasoning_content").textOrNull()
            ?: payload?.get("reasoning").textOrNull()

    private fun JsonElement?.textOrNull(): String? =
        this?.let { element -> runCatching { element.jsonPrimitive.contentOrNull }.getOrNull() }
            ?.takeIf { it.isNotEmpty() }

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
