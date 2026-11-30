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

class BochaSearchClient(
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
        count: Int,
        freshness: String = "noLimit",
    ): SearchOutcome = withContext(Dispatchers.IO) {
        com.paperchat.network.NetworkSecurity.validateEndpoint(baseUrl, allowCleartext = allowCleartext)
            ?.let { return@withContext SearchOutcome.Failed(it) }
        if (apiKey.isBlank()) return@withContext SearchOutcome.Failed("Bocha API Key 未配置")

        val payload = buildJsonObject {
            put("query", query.take(128))
            put("count", count.coerceIn(1, 50))
            put("summary", true)
            put("freshness", freshness)
        }

        val request = Request.Builder()
            .url(toolsUrl(baseUrl, "/web-search"))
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
                        searchErrorMessage(response.code, "Bocha", errorDetail(body)),
                    )
                }

                val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
                    ?: return@use SearchOutcome.Failed("搜索响应解析失败")

                val pages = root["data"]
                    ?.jsonObject
                    ?.get("webPages")
                    ?.jsonObject
                    ?.get("value")
                    ?.jsonArray
                    .orEmpty()

                val results = pages.mapNotNull { element ->
                    val item = runCatching { element.jsonObject }.getOrNull() ?: return@mapNotNull null
                    val url = item.stringValue("url") ?: return@mapNotNull null
                    SearchResult(
                        title = item.stringValue("name", "title") ?: url,
                        url = url,
                        snippet = item.stringValue("snippet").orEmpty(),
                        summary = item.stringValue("summary"),
                        siteName = item.stringValue("siteName", "site_name"),
                        publishedAt = item.stringValue("datePublished", "date"),
                        score = null,
                        provider = SearchKind.BOCHA,
                    )
                }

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

    private fun errorDetail(body: String): String? = runCatching {
        json.parseToJsonElement(body)
            .jsonObject
            .let { root ->
                root["error"]?.jsonObject?.get("message")
                    ?: root["message"]
            }
            ?.jsonPrimitive
            ?.contentOrNull
            ?.take(160)
    }.getOrNull()

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
