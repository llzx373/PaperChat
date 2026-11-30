package com.paperchat.network.search

import com.paperchat.network.await
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

class DeepSeekSearchClient(
    private val client: OkHttpClient = searchClient(),
    private val allowCleartext: Boolean = false,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    suspend fun search(
        apiKey: String,
        baseUrl: String,
        query: String,
        originalQuestion: String?,
        count: Int,
    ): SearchOutcome = withContext(Dispatchers.IO) {
        com.paperchat.network.NetworkSecurity.validateEndpoint(baseUrl, allowCleartext = allowCleartext)
            ?.let { return@withContext SearchOutcome.Failed(it) }
        if (apiKey.isBlank()) return@withContext SearchOutcome.Failed("DeepSeek API Key 未配置")

        val payload = buildJsonObject {
            put("query", query.take(128))
            put("count", count.coerceIn(1, 50))
            if (!originalQuestion.isNullOrBlank()) {
                put("ori_question", originalQuestion.take(200))
            }
            put("need_content", false)
        }

        val request = Request.Builder()
            .url(toolsUrl(baseUrl, "/tools/search"))
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .header("User-Agent", "PaperChat/0.2 Android")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        try {
            client.newCall(request).await().use { response ->
                val body = response.body.string()
                if (!response.isSuccessful) {
                    return@use SearchOutcome.Failed(
                        searchErrorMessage(response.code, "DeepSeek 搜索", errorDetail(body)),
                    )
                }

                val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
                    ?: return@use SearchOutcome.Failed("搜索响应解析失败")

                val results = root["results"]?.jsonArray.orEmpty().mapNotNull { element ->
                    val item = runCatching { element.jsonObject }.getOrNull() ?: return@mapNotNull null
                    val url = item.stringValue("url") ?: return@mapNotNull null
                    SearchResult(
                        title = item.stringValue("title") ?: url,
                        url = url,
                        snippet = item.stringValue("snippet").orEmpty(),
                        summary = item.stringValue("summary"),
                        siteName = item.stringValue("site_name", "siteName"),
                        publishedAt = item.stringValue("date", "datePublished"),
                        score = item.doubleValue("rerank_score", "score"),
                        provider = SearchKind.DEEPSEEK,
                    )
                }.sortedByDescending { it.score ?: 0.0 }

                SearchOutcome.Success(results)
            }
        } catch (error: IOException) {
            SearchOutcome.Failed(error.message ?: "搜索网络连接失败")
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (error: Exception) {
            SearchOutcome.Failed(error.message ?: "搜索请求失败")
        }
    }

    suspend fun fetchContent(
        apiKey: String,
        baseUrl: String,
        url: String,
    ): String? = withContext(Dispatchers.IO) {
        if (apiKey.isBlank() || url.isBlank()) return@withContext null

        val payload = buildJsonObject {
            put("url", url)
        }

        val request = Request.Builder()
            .url(toolsUrl(baseUrl, "/tools/fetch"))
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .header("User-Agent", "PaperChat/0.2 Android")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        try {
            client.newCall(request).await().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body.string()
                val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
                root?.get("content")?.jsonPrimitive?.contentOrNull
                    ?.takeIf { it.isNotBlank() }
            }
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (error: Exception) {
            null
        }
    }

    private fun errorDetail(body: String): String? = runCatching {
        json.parseToJsonElement(body)
            .jsonObject["error"]
            ?.jsonObject
            ?.get("message")
            ?.jsonPrimitive
            ?.contentOrNull
            ?.take(160)
    }.getOrNull()

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
