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
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.booleanOrNull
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
import java.util.concurrent.TimeUnit

class GeminiClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build(),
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
    ): Flow<ChatStreamEvent> = callbackFlow {
        val base = baseUrl.trim().trimEnd('/')
        val versionedBase = if (base.contains("/v1beta")) base else "$base/v1beta"
        val modelName = model.trim().removePrefix("models/")
        val endpoint = "$versionedBase/models/$modelName:streamGenerateContent?alt=sse"

        val system = messages
            .filterIsInstance<ChatApiMessage.Text>()
            .filter { it.role == "system" }
            .joinToString("\n\n") { it.content }

        val payload = buildJsonObject {
            if (system.isNotBlank()) {
                putJsonObject("systemInstruction") {
                    putJsonArray("parts") {
                        addJsonObject { put("text", system) }
                    }
                }
            }
            put("contents", buildContents(messages))
            if (tools.isNotEmpty()) {
                putJsonArray("tools") {
                    addJsonObject {
                        putJsonArray("functionDeclarations") {
                            tools.forEach { tool ->
                                addJsonObject {
                                    put("name", tool.name)
                                    put("description", tool.description)
                                    put("parameters", tool.parameters)
                                }
                            }
                        }
                    }
                }
            }
            putJsonObject("generationConfig") {
                put("temperature", 0.7)
                put("maxOutputTokens", 4096)
            }
        }

        val request = Request.Builder()
            .url(endpoint)
            .header("x-goog-api-key", apiKey)
            .header("Content-Type", "application/json")
            .header("Accept", "text/event-stream")
            .header("User-Agent", "PaperChat/0.3 Android")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val call = client.newCall(request)

        val reader = launch(Dispatchers.IO) {
            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        trySend(ChatStreamEvent.Failed(readableError(response.code, response.body.string())))
                        close()
                        return@launch
                    }

                    val source = response.body.source()
                    val calls = mutableListOf<ToolCall>()
                    var finishReason: String? = null
                    var finished = false

                    while (isActive) {
                        val line = source.readUtf8Line() ?: break
                        if (line.isBlank() || !line.startsWith("data:")) continue
                        val data = line.removePrefix("data:").trim()
                        if (data.isEmpty()) continue
                        if (data == "[DONE]") {
                            finished = true
                            break
                        }

                        val event = runCatching {
                            json.parseToJsonElement(data).jsonObject
                        }.getOrNull() ?: continue

                        if (event["error"] != null) {
                            val message = event["error"]?.jsonObject
                                ?.get("message")?.jsonPrimitive?.contentOrNull
                                ?: "请求失败"
                            trySend(ChatStreamEvent.Failed(message))
                            close()
                            return@launch
                        }

                        val candidate = event["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
                            ?: continue

                        candidate["content"]?.jsonObject
                            ?.get("parts")
                            ?.jsonArray
                            ?.forEach { partElement ->
                                val part = runCatching { partElement.jsonObject }.getOrNull()
                                    ?: return@forEach
                                val text = part["text"]?.jsonPrimitive?.contentOrNull
                                if (!text.isNullOrEmpty()) {
                                    val thought = part["thought"]?.jsonPrimitive?.booleanOrNull == true
                                    if (thought) {
                                        trySend(ChatStreamEvent.Reasoning(text))
                                    } else {
                                        trySend(ChatStreamEvent.Delta(text))
                                    }
                                }

                                part["functionCall"]?.jsonObject?.let { functionCall ->
                                    val name = functionCall["name"]?.jsonPrimitive?.contentOrNull
                                        ?: return@let
                                    val args = functionCall["args"]?.jsonObject
                                    if (name.isNotBlank()) {
                                        calls += ToolCall(
                                            id = "gemini_${calls.size}",
                                            name = name,
                                            arguments = (args ?: JsonObject(emptyMap())).toString(),
                                        )
                                    }
                                }
                            }

                        candidate["finishReason"]?.jsonPrimitive?.contentOrNull
                            ?.let { finishReason = it }
                    }

                    if (isActive) {
                        if (calls.isNotEmpty()) {
                            trySend(ChatStreamEvent.ToolCallsReady(calls))
                        }
                        trySend(ChatStreamEvent.Completed(finishReason))
                    }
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

    private fun buildContents(messages: List<ChatApiMessage>): JsonArray {
        val result = mutableListOf<GeminiContent>()

        fun addParts(role: String, parts: List<JsonObject>) {
            val last = result.lastOrNull()
            if (last != null && last.role == role) {
                last.parts += parts
            } else {
                result += GeminiContent(role, parts.toMutableList())
            }
        }

        messages.forEach { message ->
            when (message) {
                is ChatApiMessage.Text -> {
                    if (message.role != "system") {
                        addParts(
                            role = if (message.role == "assistant") "model" else "user",
                            parts = listOf(buildJsonObject { put("text", message.content) }),
                        )
                    }
                }

                is ChatApiMessage.Assistant -> {
                    val parts = mutableListOf<JsonObject>()
                    if (!message.content.isNullOrBlank()) {
                        parts += buildJsonObject { put("text", message.content) }
                    }
                    message.toolCalls.forEach { call ->
                        parts += buildJsonObject {
                            putJsonObject("functionCall") {
                                put("name", call.name)
                                put("args", parseObject(call.arguments))
                            }
                        }
                    }
                    if (parts.isNotEmpty()) addParts("model", parts)
                }

                is ChatApiMessage.Tool -> {
                    addParts(
                        role = "user",
                        parts = listOf(
                            buildJsonObject {
                                putJsonObject("functionResponse") {
                                    put("name", message.name)
                                    putJsonObject("response") {
                                        put("result", message.content)
                                    }
                                }
                            },
                        ),
                    )
                }
            }
        }

        return buildJsonArray {
            result.forEach { content ->
                addJsonObject {
                    put("role", content.role)
                    put("parts", JsonArray(content.parts))
                }
            }
        }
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
            400 -> "请求参数有误${detail?.let { "：$it" }.orEmpty()}"
            401, 403 -> "密钥无效或没有权限，请检查设置"
            429 -> "请求过于频繁，请稍后再试"
            in 500..599 -> "Gemini 服务暂时不可用，请稍后重试"
            else -> detail?.take(200) ?: "请求失败（HTTP $code）"
        }
    }

    private class GeminiContent(
        val role: String,
        val parts: MutableList<JsonObject>,
    )

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
