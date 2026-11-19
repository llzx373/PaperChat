package com.paperchat.data.reader

import com.paperchat.data.SearchCredentials
import com.paperchat.network.search.DeepSeekSearchClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** 阅读页一次加载的结果。 */
sealed interface ReaderLoad {
    /**
     * [fromCache] 为 true 表示正文来自本地缓存；[stale] 为 true 表示已超过 7 天 TTL；
     * [warning] 是需要行内提示的一句话（例如刷新失败仍显示旧内容）。
     */
    data class Success(
        val page: ReaderPage,
        val fromCache: Boolean,
        val stale: Boolean,
        val warning: String? = null,
    ) : ReaderLoad

    data class Failure(val reason: String) : ReaderLoad
}

/** 供应商抓取的可注入入口，默认走 [DeepSeekSearchClient.fetchContent]。 */
fun interface ReaderRemoteFetch {
    suspend fun fetch(apiKey: String, baseUrl: String, url: String): String?
}

/**
 * R-07：来源阅读页的数据层。
 *
 * 加载顺序严格按需求文档 FR-R07-02：缓存（7 天）→ DeepSeek `/v1/tools/fetch` → 设备直连。
 * 缓存写入只在真正抓到正文后发生；抓取失败保留旧缓存，并给出「刷新失败，仍显示上次内容」。
 * 同一规范化 URL 的并发请求合并在同一个任务上：后到的调用复用前一个结果。
 */
class ReaderRepository(
    private val cache: ReaderCache,
    private val direct: DirectPageFetcher = DirectPageFetcher(),
    private val remote: ReaderRemoteFetch = ReaderRemoteFetch { apiKey, baseUrl, url ->
        DeepSeekSearchClient().fetchContent(apiKey, baseUrl, url)
    },
    private val credentials: suspend () -> SearchCredentials = {
        SearchCredentials(apiKey = "", baseUrl = DEFAULT_BASE_URL)
    },
    /** 离线时不尝试联网，直接给过期缓存（标记「缓存已过期」）。 */
    private val online: () -> Boolean = { true },
    private val clock: () -> Long = System::currentTimeMillis,
    /** 仅测试使用：与 [DirectPageFetcher] 的宽松策略保持一致，允许本机地址。 */
    private val policy: ReaderUrlPolicy = ReaderUrlPolicy(),
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private val inFlight = mutableMapOf<String, SharedLoad>()

    /** 只读缓存（不联网）；阅读页重进时可以先亮出上次的正文。 */
    suspend fun cached(url: String): ReaderPage? {
        val normalized = ReaderUrls.normalize(url) ?: return null
        return withContext(Dispatchers.IO) { cache.read(normalized) }
    }

    /**
     * 加载一页。调用方取消（返回上一页）时，如果这是最后一个等待者，抓取任务一起取消。
     */
    suspend fun load(
        url: String,
        fallbackTitle: String? = null,
        forceRefresh: Boolean = false,
    ): ReaderLoad {
        val normalized = ReaderUrls.normalize(url)
            ?: return ReaderLoad.Failure("链接无效，无法在应用内读取")

        val shared = lock.withLock {
            val existing = inFlight[normalized]
            if (existing != null) {
                existing.waiters++
                existing
            } else {
                SharedLoad(scope.async { runLoad(normalized, fallbackTitle, forceRefresh) })
                    .also { inFlight[normalized] = it }
            }
        }

        try {
            return shared.deferred.await()
        } catch (cancel: CancellationException) {
            // 最后一个等待者离开时才终止抓取；其余情况只是这个调用方自己走了。
            val lastWaiter = lock.withLock {
                val current = inFlight[normalized]
                if (current === shared) {
                    shared.waiters--
                    if (shared.waiters <= 0) {
                        inFlight.remove(normalized)
                        true
                    } else {
                        false
                    }
                } else {
                    false
                }
            }
            if (lastWaiter && shared.deferred.isActive) shared.deferred.cancel()
            throw cancel
        } finally {
            lock.withLock {
                if (inFlight[normalized] === shared && shared.deferred.isCompleted) {
                    inFlight.remove(normalized)
                }
            }
        }
    }

    /** 清理阅读缓存（设置页「清理缓存」会整目录删除，这里给阅读页自己用）。 */
    suspend fun clearCache() = withContext(Dispatchers.IO) { cache.clear() }

    private suspend fun runLoad(
        normalizedUrl: String,
        fallbackTitle: String?,
        forceRefresh: Boolean,
    ): ReaderLoad {
        val url = ReaderUrls.parse(normalizedUrl)
            ?: return ReaderLoad.Failure("链接无效，无法在应用内读取")
        ReaderUrls.rejectionForReader(normalizedUrl, policy)?.let { return ReaderLoad.Failure(it) }

        val cachedPage = withContext(Dispatchers.IO) { cache.read(normalizedUrl) }
        if (!forceRefresh && cachedPage != null) {
            if (cache.isFresh(cachedPage)) {
                return ReaderLoad.Success(cachedPage, fromCache = true, stale = false)
            }
            // 过期缓存：离线时直接显示（标记已过期），不白等超时。
            if (!online()) {
                return ReaderLoad.Success(cachedPage, fromCache = true, stale = true)
            }
        }

        val outcome = fetchPage(url, normalizedUrl, fallbackTitle)
        return when (outcome) {
            is FetchOutcome.Page -> {
                withContext(Dispatchers.IO) { cache.write(outcome.page) }
                ReaderLoad.Success(outcome.page, fromCache = false, stale = false)
            }

            is FetchOutcome.Error -> {
                if (cachedPage != null) {
                    ReaderLoad.Success(
                        page = cachedPage,
                        fromCache = true,
                        stale = !cache.isFresh(cachedPage),
                        warning = "刷新失败，仍显示上次内容",
                    )
                } else {
                    ReaderLoad.Failure(outcome.reason)
                }
            }
        }
    }

    private suspend fun fetchPage(
        url: okhttp3.HttpUrl,
        normalizedUrl: String,
        fallbackTitle: String?,
    ): FetchOutcome {
        var deepSeekReason: String? = null
        var directReason: String? = null

        // 1) DeepSeek 抓取：有凭据才尝试；明显非法的 URL 不发给供应商。
        val fetchRejection = ReaderUrls.rejectionForFetch(url)
        if (fetchRejection != null) return FetchOutcome.Error(fetchRejection)
        val config = runCatching { credentials() }.getOrNull()
        if (config != null && config.apiKey.isNotBlank()) {
            val content = try {
                remote.fetch(config.apiKey, config.baseUrl, normalizedUrl)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                null
            }
            val document = content?.let { ReaderText.fromRemoteContent(it, fallbackTitle) }
            if (document != null) {
                return FetchOutcome.Page(document.toPage(url, normalizedUrl, ReaderMethod.DEEPSEEK))
            }
            deepSeekReason = if (content.isNullOrBlank()) "正文为空" else "响应无法解析为正文"
        }

        // 2) 设备直连：传输规则（https + 443 + 非内网）由 DirectPageFetcher 统一判定，
        //    http 来源会在这里直接得到「只支持 HTTPS」的原因，不会真的发请求。
        when (val result = direct.fetch(url, fallbackTitle)) {
            is DirectFetchResult.Success -> {
                // 缓存键始终用点击时的规范化 URL：重定向后的地址只用于标题回退。
                return FetchOutcome.Page(
                    result.document.toPage(url, normalizedUrl, ReaderMethod.DIRECT),
                )
            }

            is DirectFetchResult.Failure -> directReason = result.reason
        }

        val reasons = buildList {
            deepSeekReason?.let { add("DeepSeek 抓取失败：$it") }
            add("直连失败：$directReason")
        }
        return FetchOutcome.Error(reasons.joinToString("；").ifBlank { "读取失败" })
    }

    private fun ReaderDocument.toPage(
        url: okhttp3.HttpUrl,
        normalizedUrl: String,
        method: String,
    ): ReaderPage = ReaderPage(
        url = normalizedUrl,
        title = title?.takeIf { it.isNotBlank() } ?: url.host,
        domain = url.host,
        text = text,
        fetchedAt = clock(),
        method = method,
        truncated = truncated,
    )

    private sealed interface FetchOutcome {
        data class Page(val page: ReaderPage) : FetchOutcome
        data class Error(val reason: String) : FetchOutcome
    }

    private class SharedLoad(val deferred: Deferred<ReaderLoad>) {
        var waiters: Int = 1
    }

    companion object {
        private const val DEFAULT_BASE_URL = "https://api.deepseek.com"
    }
}
