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
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

class AnthropicClient(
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
        val base = baseUrl.trim().trimEnd('/')
        val endpoint = if (base.endsWith("/v1")) "$base/messages" else "$base/v1/messages"

        val system = messages
            .filterIsInstance<ChatApiMessage.Text>()
            .filter { it.role == "system" }
            .joinToString("\n\n") { it.content }

        val params = generation ?: GenerationParams(maxOutputTokens = maxOutputTokens)

        val payload = buildJsonObject {
            put("model", model)
            put("max_tokens", params.maxOutputTokens)
            put("stream", streaming)
            put("temperature", params.temperature)
            params.topP?.let { put("top_p", it) }
            params.topK?.let { put("top_k", it) }
            params.thinkingBudget?.let { budget ->
                putJsonObject("thinking") {
                    put("type", "enabled")
                    put("budget_tokens", budget)
                }
            }
            if (system.isNotBlank()) put("system", system)
            put("messages", buildMessages(messages))
            if (tools.isNotEmpty()) {
                put("tools", buildTools(tools))
            }
        }

        val request = Request.Builder()
            .url(endpoint)
            .header("x-api-key", apiKey)
            .header("anthropic-version", "2023-06-01")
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
                        send(ChatStreamEvent.Failed(readableError(response.code, response.body.string())))
                        close()
                        return@launch
                    }

                    val toolBlocks = linkedMapOf<Int, PendingToolUse>()
                    val thinkingBlocks = linkedMapOf<Int, PendingThinking>()
                    var stopReason: String? = null
                    var usage: TokenUsage? = null
                    var finished = false

                    if (!streaming) {
                        val root = runCatching {
                            json.parseToJsonElement(response.body.string()).jsonObject
                        }.getOrNull()
                        if (root == null) {
                            send(ChatStreamEvent.Failed("响应解析失败"))
                            close()
                            return@launch
                        }
                        root["content"]?.jsonArray?.forEachIndexed { index, element ->
                            val block = runCatching { element.jsonObject }.getOrNull()
                                ?: return@forEachIndexed
                            when (block["type"]?.jsonPrimitive?.contentOrNull) {
                                "text" -> block["text"]?.jsonPrimitive?.contentOrNull
                                    ?.takeIf { it.isNotEmpty() }
                                    ?.let { send(ChatStreamEvent.Delta(it)) }
                                "thinking" -> {
                                    val thinking = PendingThinking(
                                        text = block["thinking"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                                        signature = block["signature"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                                    )
                                    if (thinking.text.isNotEmpty()) {
                                        send(ChatStreamEvent.Reasoning(thinking.text.toString()))
                                    }
                                    emitThinking(thinking)
                                }
                                "tool_use" -> toolBlocks[index] = PendingToolUse(
                                    id = block["id"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                                    name = block["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                                    arguments = StringBuilder(
                                        block["input"]?.jsonObject?.toString().orEmpty(),
                                    ),
                                )
                            }
                        }
                        usage = root.readUsage(
                            inputKey = "input_tokens",
                            outputKey = "output_tokens",
                            totalKey = "total_tokens",
                        )
                        stopReason = root["stop_reason"]?.jsonPrimitive?.contentOrNull
                        finished = !stopReason.isNullOrBlank()
                    } else {
                        val source = response.body.source()
                        while (isActive) {
                            val line = source.readUtf8Line() ?: break
                            if (line.isBlank() || !line.startsWith("data:")) continue
                            val data = line.removePrefix("data:").trim()
                            if (data.isEmpty()) continue
                            if (data == "[DONE]") {
                                // 兼容只发 [DONE] 的 OpenAI→Anthropic 转换网关：
                                // 它表示整条流成功结束，不应被当成“连接中断”。
                                finished = true
                                break
                            }

                            val event = runCatching {
                                json.parseToJsonElement(data).jsonObject
                            }.getOrNull() ?: continue

                            when (event["type"]?.jsonPrimitive?.contentOrNull) {
                                "message_start" -> {
                                    usage = event["message"]?.jsonObject?.readUsage(
                                            inputKey = "input_tokens",
                                            outputKey = "output_tokens",
                                            totalKey = "total_tokens",
                                        )
                                    usage?.let { send(ChatStreamEvent.UsageUpdated(it)) }
                                }

                                "content_block_start" -> {
                                    val index = event["index"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
                                    val block = event["content_block"]?.jsonObject
                                    when (block?.get("type")?.jsonPrimitive?.contentOrNull) {
                                        "tool_use" -> toolBlocks[index] = PendingToolUse(
                                            id = block["id"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                                            name = block["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                                        )
                                        "thinking" -> thinkingBlocks[index] = PendingThinking(
                                            text = block["thinking"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                                            signature = block["signature"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                                        )
                                    }
                                }

                                "content_block_delta" -> {
                                    val index = event["index"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
                                    val delta = event["delta"]?.jsonObject
                                    when (delta?.get("type")?.jsonPrimitive?.contentOrNull) {
                                        "text_delta" -> delta["text"]?.jsonPrimitive?.contentOrNull
                                            ?.takeIf { it.isNotEmpty() }
                                            ?.let { send(ChatStreamEvent.Delta(it)) }
                                        "thinking_delta" -> delta["thinking"]?.jsonPrimitive?.contentOrNull
                                            ?.let { text ->
                                                thinkingBlocks.getOrPut(index) { PendingThinking() }
                                                    .text.append(text)
                                                if (text.isNotEmpty()) {
                                                    send(ChatStreamEvent.Reasoning(text))
                                                }
                                            }
                                        "signature_delta" -> delta["signature"]?.jsonPrimitive?.contentOrNull
                                            ?.let { signature ->
                                                thinkingBlocks.getOrPut(index) { PendingThinking() }
                                                    .signature = signature
                                            }
                                        "input_json_delta" -> delta["partial_json"]?.jsonPrimitive?.contentOrNull
                                            ?.let {
                                                toolBlocks.getOrPut(index) { PendingToolUse() }
                                                    .arguments.append(it)
                                            }
                                    }
                                }

                                "content_block_stop" -> {
                                    val index = event["index"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
                                    thinkingBlocks.remove(index)?.let { thinking -> emitThinking(thinking) }
                                }

                                "message_delta" -> {
                                    val deltaUsage = event.readUsage(
                                        inputKey = "input_tokens",
                                        outputKey = "output_tokens",
                                        totalKey = "total_tokens",
                                    )
                                    if (deltaUsage != null) {
                                        val input = deltaUsage.inputTokens ?: usage?.inputTokens
                                        val output = deltaUsage.outputTokens ?: usage?.outputTokens
                                        usage = TokenUsage(
                                            inputTokens = input,
                                            outputTokens = output,
                                            totalTokens = if (input != null && output != null) {
                                                input + output
                                            } else {
                                                usage?.totalTokens
                                            },
                                        )
                                        usage?.let { send(ChatStreamEvent.UsageUpdated(it)) }
                                    }
                                    event["delta"]?.jsonObject
                                        ?.get("stop_reason")
                                        ?.jsonPrimitive
                                        ?.contentOrNull
                                        ?.let { stopReason = it }
                                }

                                "message_stop" -> {
                                    thinkingBlocks.values.forEach { emitThinking(it) }
                                    thinkingBlocks.clear()
                                    emitToolCalls(toolBlocks)
                                    send(ChatStreamEvent.Completed(stopReason, usage))
                                    finished = true
                                    close()
                                    return@launch
                                }

                                "error" -> {
                                    val message = event["error"]?.jsonObject
                                        ?.get("message")?.jsonPrimitive?.contentOrNull
                                        ?: "请求失败"
                                    send(ChatStreamEvent.Failed(message))
                                    close()
                                    return@launch
                                }
                            }
                        }
                    }

                    if (finished) {
                        emitToolCalls(toolBlocks)
                        send(ChatStreamEvent.Completed(stopReason, usage))
                    } else if (isActive) {
                        send(ChatStreamEvent.Failed("连接中断，已保留收到的内容"))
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

    private suspend fun kotlinx.coroutines.channels.SendChannel<ChatStreamEvent>.emitThinking(
        thinking: PendingThinking,
    ) {
        if (thinking.text.isBlank() && thinking.signature.isBlank()) return
        send(
            ChatStreamEvent.ReasoningItem(
                buildJsonObject {
                    put("type", "thinking")
                    put("thinking", thinking.text.toString())
                    if (thinking.signature.isNotBlank()) {
                        put("signature", thinking.signature)
                    }
                },
            ),
        )
    }

    private suspend fun kotlinx.coroutines.channels.SendChannel<ChatStreamEvent>.emitToolCalls(
        toolBlocks: Map<Int, PendingToolUse>,
    ) {
        val calls = toolBlocks
            .filterValues { it.name.isNotBlank() }
            .map { (index, block) ->
                ToolCall(
                    id = block.id.ifBlank { "tool_$index" },
                    name = block.name,
                    arguments = block.arguments.toString().ifBlank { "{}" },
                )
            }
        if (calls.isNotEmpty()) {
            send(ChatStreamEvent.ToolCallsReady(calls))
        }
    }

    private fun buildMessages(messages: List<ChatApiMessage>): JsonArray {
        val result = mutableListOf<AnthropicMessage>()

        fun addBlock(role: String, block: JsonObject) {
            val last = result.lastOrNull()
            if (last != null && last.role == role) {
                last.blocks += block
            } else {
                result += AnthropicMessage(role, mutableListOf(block))
            }
        }

        messages.forEach { message ->
            when (message) {
                is ChatApiMessage.Text -> {
                    if (message.role != "system") {
                        addBlock(
                            role = if (message.role == "assistant") "assistant" else "user",
                            block = textBlock(message.content),
                        )
                    }
                }

                is ChatApiMessage.User -> {
                    if (message.text.isNotBlank()) {
                        addBlock("user", textBlock(message.text))
                    }
                    message.images.forEach { image ->
                        addBlock(
                            role = "user",
                            block = buildJsonObject {
                                put("type", "image")
                                putJsonObject("source") {
                                    put("type", "base64")
                                    put("media_type", image.mimeType)
                                    put("data", image.base64)
                                }
                            },
                        )
                    }
                }

                is ChatApiMessage.Assistant -> {
                    message.reasoningItems.forEach { item ->
                        if (item["type"]?.jsonPrimitive?.contentOrNull == "thinking") {
                            addBlock("assistant", item)
                        }
                    }
                    if (!message.content.isNullOrBlank()) {
                        addBlock("assistant", textBlock(message.content))
                    }
                    message.toolCalls.forEach { call ->
                        addBlock(
                            role = "assistant",
                            block = buildJsonObject {
                                put("type", "tool_use")
                                put("id", call.id)
                                put("name", call.name)
                                put("input", parseObject(call.arguments))
                            },
                        )
                    }
                }

                is ChatApiMessage.Tool -> {
                    addBlock(
                        role = "user",
                        block = buildJsonObject {
                            put("type", "tool_result")
                            put("tool_use_id", message.toolCallId)
                            put("content", message.content)
                        },
                    )
                }
            }
        }

        return buildJsonArray {
            result.forEach { message ->
                addJsonObject {
                    put("role", message.role)
                    put("content", JsonArray(message.blocks))
                }
            }
        }
    }

    private fun buildTools(tools: List<ToolDefinition>): JsonArray = buildJsonArray {
        tools.forEach { tool ->
            addJsonObject {
                put("name", tool.name)
                put("description", tool.description)
                put("input_schema", tool.parameters)
            }
        }
    }

    private fun textBlock(text: String): JsonObject = buildJsonObject {
        put("type", "text")
        put("text", text)
    }

    private fun parseObject(arguments: String): JsonObject = runCatching {
        json.parseToJsonElement(arguments).jsonObject
    }.getOrElse { JsonObject(emptyMap()) }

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
            529, in 500..599 -> "Anthropic 服务暂时不可用，请稍后重试"
            else -> detail?.take(200) ?: "请求失败（HTTP $code）"
        }
    }

    private class AnthropicMessage(
        val role: String,
        val blocks: MutableList<JsonObject>,
    )

    private class PendingToolUse(
        val id: String = "",
        val name: String = "",
        val arguments: StringBuilder = StringBuilder(),
    )

    private class PendingThinking(
        text: String = "",
        var signature: String = "",
    ) {
        val text: StringBuilder = StringBuilder(text)
    }

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
