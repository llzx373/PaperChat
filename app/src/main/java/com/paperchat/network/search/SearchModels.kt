package com.paperchat.network.search

import java.net.URI

enum class SearchKind(val id: String, val label: String) {
    DEEPSEEK("deepseek", "DeepSeek 搜索"),
    BOCHA("bocha", "Bocha 搜索");

    companion object {
        fun fromId(id: String): SearchKind = entries.firstOrNull { it.id == id } ?: DEEPSEEK
    }
}

object SearchProviderPolicy {
    fun isAvailable(
        kind: SearchKind,
        deepSeekEnabled: Boolean,
        bochaEnabled: Boolean,
        bochaKeyConfigured: Boolean,
    ): Boolean = when (kind) {
        SearchKind.DEEPSEEK -> deepSeekEnabled
        SearchKind.BOCHA -> bochaEnabled && bochaKeyConfigured
    }

    fun resolve(
        selected: SearchKind,
        deepSeekEnabled: Boolean,
        bochaEnabled: Boolean,
        bochaKeyConfigured: Boolean,
    ): SearchKind? {
        if (isAvailable(selected, deepSeekEnabled, bochaEnabled, bochaKeyConfigured)) {
            return selected
        }
        return SearchKind.entries.firstOrNull {
            isAvailable(it, deepSeekEnabled, bochaEnabled, bochaKeyConfigured)
        }
    }
}

data class SearchConfig(
    val kind: SearchKind,
    val deepSeekApiKey: String,
    val deepSeekBaseUrl: String,
    val bochaApiKey: String,
    val bochaBaseUrl: String = "https://api.bocha.cn",
    val count: Int = 5,
    val fetchContent: Boolean = true,
    val timeoutMs: Long = 8_000,
    val freshness: String = "noLimit",
)

data class SearchResult(
    val title: String,
    val url: String,
    val snippet: String,
    val summary: String? = null,
    val siteName: String? = null,
    val publishedAt: String? = null,
    val score: Double? = null,
    val provider: SearchKind,
    val content: String? = null,
) {
    val domain: String
        get() = runCatching { URI(url).host }.getOrNull()
            ?.removePrefix("www.")
            .orEmpty()
            .ifBlank { runCatching { URI(url).authority }.getOrNull().orEmpty() }

    val excerpt: String
        get() = summary?.takeIf { it.isNotBlank() }
            ?: snippet.takeIf { it.isNotBlank() }
            ?: content.orEmpty()
}

sealed interface SearchOutcome {
    data class Success(val results: List<SearchResult>) : SearchOutcome
    data class Failed(val message: String) : SearchOutcome
}
