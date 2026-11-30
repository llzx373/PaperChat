package com.paperchat.network.models

import com.paperchat.network.NetworkErrors
import com.paperchat.network.NetworkSecurity
import com.paperchat.network.ProviderProtocol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

data class FetchedModel(
    val apiName: String,
    val displayName: String? = null,
)

sealed interface ModelListOutcome {
    data class Success(val models: List<FetchedModel>) : ModelListOutcome
    data class Failed(val message: String) : ModelListOutcome
}

class ModelListClient(
    private val client: OkHttpClient = NetworkSecurity.sharedClient.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build(),
    private val insecureClient: OkHttpClient? = null,
) {
    private val defaultInsecureClient by lazy { NetworkSecurity.insecureClient() }
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    suspend fun fetch(
        protocol: ProviderProtocol,
        baseUrl: String,
        apiKey: String,
        allowCleartext: Boolean = false,
        allowInsecureTls: Boolean = false,
    ): ModelListOutcome = withContext(Dispatchers.IO) {
        NetworkSecurity.validateEndpoint(baseUrl, allowCleartext)?.let { message ->
            return@withContext ModelListOutcome.Failed(message)
        }
        if (apiKey.isBlank() && protocol != ProviderProtocol.OPENAI) {
            return@withContext ModelListOutcome.Failed("请先填写 API Key")
        }

        val baseClient = if (allowInsecureTls) {
            insecureClient ?: defaultInsecureClient
        } else {
            client
        }
        val httpClient = if (allowCleartext) baseClient else NetworkSecurity.requireHttps(baseClient)

        when (protocol) {
            ProviderProtocol.OPENAI,
            ProviderProtocol.OPENAI_RESPONSES,
            -> fetchOpenAiCompatible(httpClient, baseUrl, apiKey)

            ProviderProtocol.ANTHROPIC -> fetchAnthropic(httpClient, baseUrl, apiKey)
        }
    }

    private fun fetchOpenAiCompatible(
        httpClient: OkHttpClient,
        baseUrl: String,
        apiKey: String,
    ): ModelListOutcome {
        val url = baseUrl.trim().trimEnd('/') + "/models"
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $apiKey")
            .header("Accept", "application/json")
            .header("User-Agent", "PaperChat/0.4 Android")
            .get()
            .build()

        return try {
            httpClient.newCall(request).execute().use { response ->
                val body = response.body.string()
                if (!response.isSuccessful) {
                    return@use ModelListOutcome.Failed(readableError(response.code, body))
                }
                val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
                    ?: return@use ModelListOutcome.Failed("模型列表响应解析失败")
                val items = (root["data"]?.jsonArray ?: root["models"]?.jsonArray).orEmpty()
                val models = items.mapNotNull { element ->
                    val item = runCatching { element.jsonObject }.getOrNull() ?: return@mapNotNull null
                    val id = item["id"]?.jsonPrimitive?.contentOrNull
                        ?: item["name"]?.jsonPrimitive?.contentOrNull
                        ?: return@mapNotNull null
                    if (id.isBlank()) return@mapNotNull null
                    FetchedModel(apiName = id)
                }.distinctBy { it.apiName }
                ModelListOutcome.Success(models)
            }
        } catch (error: IOException) {
            ModelListOutcome.Failed(NetworkErrors.readable(error))
        } catch (error: Exception) {
            ModelListOutcome.Failed(error.message ?: "模型列表请求失败")
        }
    }

    private fun fetchAnthropic(
        httpClient: OkHttpClient,
        baseUrl: String,
        apiKey: String,
    ): ModelListOutcome {
        val base = baseUrl.trim().trimEnd('/')
        val firstUrl = if (base.endsWith("/v1")) {
            "$base/models?limit=1000"
        } else {
            "$base/v1/models?limit=1000"
        }

        val collected = mutableListOf<FetchedModel>()
        var url = firstUrl
        repeat(5) { page ->
            val request = Request.Builder()
                .url(url)
                .header("x-api-key", apiKey)
                .header("anthropic-version", "2023-06-01")
                .header("Accept", "application/json")
                .header("User-Agent", "PaperChat/0.4 Android")
                .get()
                .build()

            try {
                httpClient.newCall(request).execute().use { response ->
                    val body = response.body.string()
                    if (!response.isSuccessful) {
                        return ModelListOutcome.Failed(readableError(response.code, body))
                    }
                    val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
                        ?: return ModelListOutcome.Failed("模型列表响应解析失败")

                    root["data"]?.jsonArray.orEmpty().forEach { element ->
                        val item = runCatching { element.jsonObject }.getOrNull() ?: return@forEach
                        val id = item["id"]?.jsonPrimitive?.contentOrNull ?: return@forEach
                        if (id.isBlank()) return@forEach
                        collected += FetchedModel(
                            apiName = id,
                            displayName = item["display_name"]?.jsonPrimitive?.contentOrNull,
                        )
                    }

                    val hasMore = root["has_more"]?.jsonPrimitive?.contentOrNull == "true"
                    val lastId = root["last_id"]?.jsonPrimitive?.contentOrNull
                    if (page < 4 && hasMore && !lastId.isNullOrBlank()) {
                        url = if (base.endsWith("/v1")) {
                            "$base/models?limit=1000&after_id=$lastId"
                        } else {
                            "$base/v1/models?limit=1000&after_id=$lastId"
                        }
                    } else {
                        return ModelListOutcome.Success(collected.distinctBy { it.apiName })
                    }
                }
            } catch (error: IOException) {
                return ModelListOutcome.Failed(NetworkErrors.readable(error))
            } catch (error: Exception) {
                return ModelListOutcome.Failed(error.message ?: "模型列表请求失败")
            }
        }
        return ModelListOutcome.Success(collected.distinctBy { it.apiName })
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
            401, 403 -> "密钥无效或没有权限，无法读取模型列表"
            404 -> "模型列表接口不可用（HTTP 404），请检查接入端点或手动添加模型"
            429 -> "读取模型列表过于频繁，请稍后再试"
            in 500..599 -> "服务商暂时不可用，无法读取模型列表"
            else -> detail?.take(200) ?: "读取模型列表失败（HTTP $code）"
        }
    }
}
