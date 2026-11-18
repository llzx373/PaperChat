package com.paperchat.image

import coil3.Uri
import coil3.intercept.Interceptor
import coil3.request.ImageResult

/**
 * 给 http(s) 图片补一个稳定的磁盘缓存键。
 *
 * Coil 3 的磁盘缓存键默认直接使用 URL（`NetworkFetcher.diskCacheKey = options.diskCacheKey ?: url`），
 * 而 [StableHttpKeyer] 只影响内存缓存；不在这里改写的话，高德 Key 轮换后同一张缩略图仍会在磁盘上多存一份。
 */
internal class StableDiskCacheKeyInterceptor : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val request = chain.request
        // 调用方显式指定了磁盘键时不覆盖。
        if (request.diskCacheKey != null) return chain.proceed()
        val key = httpCacheKeyOf(request.data) ?: return chain.proceed()
        return chain.withRequest(request.newBuilder().diskCacheKey(key).build()).proceed()
    }

    private fun httpCacheKeyOf(data: Any?): String? = when (data) {
        is String -> stableHttpCacheKey(data)
        is Uri -> stableHttpCacheKey(data.toString())
        else -> null
    }
}
