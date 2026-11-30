package com.paperchat.network.search

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeout

class SearchService(
    private val deepSeek: DeepSeekSearchClient = DeepSeekSearchClient(),
    private val bocha: BochaSearchClient = BochaSearchClient(),
) {
    suspend fun search(
        config: SearchConfig,
        query: String,
        originalQuestion: String,
    ): SearchOutcome {
        val clean = query.trim().take(128)
        if (clean.isEmpty()) return SearchOutcome.Failed("搜索词为空")

        return try {
            withTimeout(config.timeoutMs) {
                when (config.kind) {
                    SearchKind.DEEPSEEK -> deepSeek.search(
                        apiKey = config.deepSeekApiKey,
                        baseUrl = config.deepSeekBaseUrl,
                        query = clean,
                        originalQuestion = originalQuestion,
                        count = config.count,
                    )

                    SearchKind.BOCHA -> bocha.search(
                        apiKey = config.bochaApiKey,
                        baseUrl = config.bochaBaseUrl,
                        query = clean,
                        count = config.count,
                        freshness = config.freshness,
                    )
                }
            }
        } catch (timeout: TimeoutCancellationException) {
            SearchOutcome.Failed("搜索超时，请稍后再试")
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            SearchOutcome.Failed(error.message ?: "搜索失败")
        }
    }

    suspend fun fetchTop(
        config: SearchConfig,
        results: List<SearchResult>,
    ): Map<String, String> {
        if (!config.fetchContent || config.kind != SearchKind.DEEPSEEK) return emptyMap()
        if (config.deepSeekApiKey.isBlank()) return emptyMap()

        return try {
            withTimeout(config.timeoutMs) {
                coroutineScope {
                    results.take(3).map { result ->
                        async {
                            val content = deepSeek.fetchContent(
                                apiKey = config.deepSeekApiKey,
                                baseUrl = config.deepSeekBaseUrl,
                                url = result.url,
                            )
                            if (content.isNullOrBlank()) null else result.url to content
                        }
                    }.awaitAll().filterNotNull().toMap()
                }
            }
        } catch (timeout: TimeoutCancellationException) {
            emptyMap()
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            emptyMap()
        }
    }
}
