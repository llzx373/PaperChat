package com.paperchat.image

import coil3.Uri
import coil3.key.Keyer
import coil3.request.Options
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * 只用于鉴权、不影响画面内容的查询参数。
 *
 * 高德 Web Key 轮换后 `key` 会变化，但坐标 / 缩放 / 尺寸 / 标注都没变时仍是同一张静态图；
 * 把这类参数留在缓存键里会让同一张图重复占盘。
 */
private val AUTH_QUERY_PARAMS = setOf("key")

/**
 * 把 http(s) URL 规范化成稳定缓存键：去掉 [AUTH_QUERY_PARAMS] 中的查询参数，
 * `location` / `zoom` / `size` / `scale` / `markers` 等决定图像内容的参数原样保留。
 *
 * 其它 scheme（`file` / `content` / `data` 等）和无法解析的输入返回 `null`，交给 Coil 默认 Keyer。
 */
internal fun stableHttpCacheKey(url: String?): String? {
    val httpUrl = url?.toHttpUrlOrNull() ?: return null
    if (httpUrl.scheme != "http" && httpUrl.scheme != "https") return null
    val builder = httpUrl.newBuilder()
    var stripped = false
    AUTH_QUERY_PARAMS.forEach { name ->
        if (name in httpUrl.queryParameterNames) {
            builder.removeAllQueryParameters(name)
            stripped = true
        }
    }
    // 没有需要剔除的参数时原样返回，避免把 URL 重新序列化后产生与默认 Keyer 不一致的键。
    return if (stripped) builder.build().toString() else url
}

/**
 * http(s) 图片的稳定缓存键（内存缓存）。
 *
 * Coil 3 在计算 key 前会先用 `StringMapper` 把 String 模型映射成 [Uri]，
 * 所以 Keyer 注册的类型是 [Uri]；非 http(s) 的 URI 返回 `null`，继续交给默认的 FileUriKeyer / UriKeyer。
 */
internal class StableHttpKeyer : Keyer<Uri> {
    override fun key(data: Uri, options: Options): String? = stableHttpCacheKey(data.toString())
}
