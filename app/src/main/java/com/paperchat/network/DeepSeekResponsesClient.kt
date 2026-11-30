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
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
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

class DeepSeekResponsesClient(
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
    ): Flow<ChatStreamEvent> = callbackFlow {
        val endpoint = baseUrl.trim().trimEnd('/') + "/responses"
        val params = generation ?: GenerationParams(maxOutputTokens = maxOutputTokens)

        val payload = buildJsonObject {
            put("model", model)
            put("stream", streaming)
            put("temperature", params.temperature)
            put("max_output_tokens", params.maxOutputTokens)
            params.topP?.let { put("top_p", it) }
            params.reasoningEffort?.let { effort ->
                putJsonObject("reasoning") {
                    put("effort", effort)
                }
            }
            put("input", buildInput(messages))
            if (tools.isNotEmpty()) {
                putJsonArray("tools") {
                    tools.forEach { tool ->
                        addJsonObject {
                            put("type", "function")
                            put("name", tool.name)
                            put("description", tool.description)
                            put("parameters", tool.parameters)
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
                        send(ChatStreamEvent.Failed(readableError(response.code, detail)))
                        close()
                        return@launch
                    }

                    val calls = linkedMapOf<String, ToolCall>()
                    var finishReason: String? = null
                    var usage: TokenUsage? = null
                    var completed = false

                    suspend fun collectOutputItem(item: JsonObject) {
                        when (item["type"]?.jsonPrimitive?.contentOrNull) {
                            "reasoning" -> send(ChatStreamEvent.ReasoningItem(item))
                            "function_call" -> {
                                val callId = item["call_id"]?.jsonPrimitive?.contentOrNull
                                val name = item["name"]?.jsonPrimitive?.contentOrNull
                                if (!callId.isNullOrBlank() && !name.isNullOrBlank()) {
                                    calls[callId] = ToolCall(
                                        id = callId,
                                        name = name,
                                        arguments = item["arguments"]?.jsonPrimitive?.contentOrNull
                                            ?: "{}",
                                    )
                                }
                            }
                            "message" -> {
                                item["content"]?.jsonArray?.forEach { part ->
                                    val content = runCatching { part.jsonObject }.getOrNull()
                                    if (content?.get("type")?.jsonPrimitive?.contentOrNull == "output_text") {
                                        content["text"]?.jsonPrimitive?.contentOrNull
                                            ?.takeIf { it.isNotEmpty() }
                                            ?.let { send(ChatStreamEvent.Delta(it)) }
                                    }
                                }
                            }
                        }
                    }

                    if (!streaming) {
                        val result = runCatching {
                            json.parseToJsonElement(response.body.string()).jsonObject
                        }.getOrNull()
                        if (result == null) {
                            send(ChatStreamEvent.Failed("响应解析失败"))
                            close()
                            return@launch
                        }
                        usage = result.readUsage(
                            inputKey = "input_tokens",
                            outputKey = "output_tokens",
                            totalKey = "total_tokens",
                        )
                        val status = result["status"]?.jsonPrimitive?.contentOrNull
                        if (status == "failed" || status == "incomplete") {
                            val message = result["error"]?.jsonObject
                                ?.get("message")?.jsonPrimitive?.contentOrNull
                                ?: "响应未完成"
                            send(ChatStreamEvent.Failed(message))
                            close()
                            return@launch
                        }
                        result["output"]?.jsonArray?.forEach { item ->
                            runCatching { item.jsonObject }.getOrNull()?.let { collectOutputItem(it) }
                        }
                        completed = status != "failed" && status != "incomplete"
                        finishReason = status
                    } else {
                        val source = response.body.source()
                        while (isActive) {
                            val line = source.readUtf8Line() ?: break
                            if (line.isBlank() || !line.startsWith("data:")) continue
                            val data = line.removePrefix("data:").trim()
                            if (data == "[DONE]") {
                                completed = true
                                break
                            }
                            if (data.isEmpty()) continue

                            val event = runCatching {
                                json.parseToJsonElement(data).jsonObject
                            }.getOrNull() ?: continue

                            when (event["type"]?.jsonPrimitive?.contentOrNull) {
                                "response.output_text.delta" -> {
                                    event["delta"]?.jsonPrimitive?.contentOrNull
                                        ?.takeIf { it.isNotEmpty() }
                                        ?.let { send(ChatStreamEvent.Delta(it)) }
                                }

                                "response.reasoning_text.delta" -> {
                                    event["delta"]?.jsonPrimitive?.contentOrNull
                                        ?.takeIf { it.isNotEmpty() }
                                        ?.let { send(ChatStreamEvent.Reasoning(it)) }
                                }

                                "response.output_item.done" -> {
                                    runCatching { event["item"]?.jsonObject }.getOrNull()
                                        ?.takeIf {
                                            it["type"]?.jsonPrimitive?.contentOrNull != "message"
                                        }
                                        ?.let { collectOutputItem(it) }
                                }

                                "response.completed" -> {
                                    val result = event["response"]?.jsonObject
                                    if (calls.isEmpty()) {
                                        result?.get("output")?.jsonArray?.forEach { item ->
                                            runCatching { item.jsonObject }.getOrNull()
                                                ?.takeIf {
                                                    it["type"]?.jsonPrimitive?.contentOrNull == "function_call"
                                                }
                                                ?.let { collectOutputItem(it) }
                                        }
                                    }
                                    usage = result?.readUsage(
                                        inputKey = "input_tokens",
                                        outputKey = "output_tokens",
                                        totalKey = "total_tokens",
                                    )
                                    finishReason = result?.get("status")?.jsonPrimitive?.contentOrNull
                                    // 收到 response.completed 就代表流成功结束；部分兼容实现
                                    // 会省略 status 或返回 succeeded，不能因此判失败。
                                    completed = true
                                    if (completed) {
                                        if (calls.isNotEmpty()) {
                                            send(ChatStreamEvent.ToolCallsReady(calls.values.toList()))
                                        }
                                        send(ChatStreamEvent.Completed(finishReason, usage))
                                    } else {
                                        send(ChatStreamEvent.Failed("响应未完成"))
                                    }
                                    close()
                                    return@launch
                                }

                                "response.failed", "response.incomplete" -> {
                                    val result = event["response"]?.jsonObject
                                    val message = result
                                        ?.get("error")
                                        ?.jsonObject
                                        ?.get("message")
                                        ?.jsonPrimitive
                                        ?.contentOrNull
                                        ?: "响应未完成"
                                    send(ChatStreamEvent.Failed(message))
                                    close()
                                    return@launch
                                }

                                "error" -> {
                                    val message = event["message"]?.jsonPrimitive?.contentOrNull
                                        ?: event["error"]?.jsonObject
                                            ?.get("message")
                                            ?.jsonPrimitive
                                            ?.contentOrNull
                                        ?: "请求失败"
                                    send(ChatStreamEvent.Failed(message))
                                    close()
                                    return@launch
                                }
                            }
                        }
                    }

                    if (isActive) {
                        if (completed) {
                            if (calls.isNotEmpty()) {
                                send(ChatStreamEvent.ToolCallsReady(calls.values.toList()))
                            }
                            send(ChatStreamEvent.Completed(finishReason, usage))
                        } else {
                            send(ChatStreamEvent.Failed("连接中断，已保留收到的内容"))
                        }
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

    private fun buildInput(messages: List<ChatApiMessage>) = buildJsonArray {
        messages.forEach { message ->
            when (message) {
                is ChatApiMessage.Text -> addJsonObject {
                    put("role", message.role)
                    put("content", message.content)
                }

                is ChatApiMessage.User -> addJsonObject {
                    put("role", "user")
                    if (message.images.isEmpty()) {
                        put("content", message.text)
                    } else {
                        putJsonArray("content") {
                            if (message.text.isNotBlank()) {
                                addJsonObject {
                                    put("type", "input_text")
                                    put("text", message.text)
                                }
                            }
                            message.images.forEach { image ->
                                addJsonObject {
                                    put("type", "input_image")
                                    put(
                                        "image_url",
                                        "data:${image.mimeType};base64,${image.base64}",
                                    )
                                }
                            }
                        }
                    }
                }

                is ChatApiMessage.Assistant -> {
                    message.reasoningItems.forEach { item -> add(item) }
                    if (!message.content.isNullOrBlank()) {
                        addJsonObject {
                            put("role", "assistant")
                            put("content", message.content)
                        }
                    }
                    message.toolCalls.forEach { call ->
                        addJsonObject {
                            put("type", "function_call")
                            put("call_id", call.id)
                            put("name", call.name)
                            put("arguments", call.arguments)
                        }
                    }
                }

                is ChatApiMessage.Tool -> addJsonObject {
                    put("type", "function_call_output")
                    put("call_id", message.toolCallId)
                    put("output", message.content)
                }
            }
        }
    }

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

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
