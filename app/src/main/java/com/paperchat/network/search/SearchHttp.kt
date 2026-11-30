package com.paperchat.network.search

import com.paperchat.network.NetworkSecurity
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

internal fun searchClient(): OkHttpClient = NetworkSecurity.requireHttps(
    NetworkSecurity.sharedClient.newBuilder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build(),
)

internal fun toolsUrl(baseUrl: String, path: String): String {
    val base = baseUrl.trim().trimEnd('/')
    val normalized = if (base.isEmpty()) "https://api.deepseek.com" else base
    return if (normalized.endsWith("/v1")) "$normalized$path" else "$normalized/v1$path"
}

internal fun searchErrorMessage(code: Int, provider: String, detail: String?): String = when (code) {
    400 -> "$provider 请求参数有误${detail?.let { "：$it" }.orEmpty()}"
    401 -> "密钥无效，请检查服务商设置"
    402, 403 -> "$provider 余额不足或没有权限"
    429 -> "搜索请求过于频繁，请稍后再试"
    in 500..599 -> "$provider 服务暂时不可用"
    else -> "$provider 请求失败（HTTP $code）"
}

internal fun JsonObject.stringValue(vararg keys: String): String? = keys.firstNotNullOfOrNull { key ->
    (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
}

internal fun JsonObject.doubleValue(vararg keys: String): Double? = keys.firstNotNullOfOrNull { key ->
    (this[key] as? JsonPrimitive)?.doubleOrNull
}
