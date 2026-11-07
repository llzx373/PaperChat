package com.paperchat.network.search

import com.paperchat.network.ToolDefinition
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

data class IndexedResult(
    val index: Int,
    val result: SearchResult,
)

class SearchContext {
    private val items = mutableListOf<SearchResult>()
    private val indexByUrl = mutableMapOf<String, Int>()

    fun register(results: List<SearchResult>): List<IndexedResult> {
        val added = mutableListOf<IndexedResult>()
        results.forEach { result ->
            val key = normalizeUrl(result.url)
            if (key.isEmpty() || indexByUrl.containsKey(key)) return@forEach
            items += result
            val index = items.size
            indexByUrl[key] = index
            added += IndexedResult(index, result)
        }
        return added
    }

    fun applyContent(contentByUrl: Map<String, String>) {
        contentByUrl.forEach { (url, content) ->
            val index = indexByUrl[normalizeUrl(url)] ?: return@forEach
            val current = items[index - 1]
            items[index - 1] = current.copy(content = content.take(MAX_PAGE_CHARS))
        }
    }

    fun results(): List<SearchResult> = items

    fun cited(markdown: String): List<IndexedResult> = CitationParser.indexes(markdown)
        .mapNotNull { index -> items.getOrNull(index - 1)?.let { IndexedResult(index, it) } }

    fun format(entries: List<IndexedResult>, maxChars: Int): String {
        if (entries.isEmpty()) return "没有找到可用的搜索结果。"

        val builder = StringBuilder("<search_results>\n")
        var used = 0
        for (entry in entries) {
            val result = entry.result
            val hasContent = !result.content.isNullOrBlank()
            val body = when {
                hasContent -> result.content.orEmpty().take(MAX_PAGE_CHARS)
                !result.summary.isNullOrBlank() -> result.summary.take(SUMMARY_CHARS)
                else -> result.snippet.take(SUMMARY_CHARS)
            }
            val block = buildString {
                append('[').append(entry.index).append("] ").append(result.title).append('\n')
                append("URL: ").append(result.url).append('\n')
                append(if (hasContent) "正文: " else "摘要: ").append(body).append('\n')
            }
            if (used + block.length > maxChars) break
            builder.append(block)
            used += block.length
        }
        builder.append("</search_results>")
        return builder.toString()
    }

    private companion object {
        const val SUMMARY_CHARS = 800
        const val MAX_PAGE_CHARS = 4_000
    }
}

internal fun normalizeUrl(url: String): String =
    url.trim().substringBefore('#').trimEnd('/')

object CitationParser {
    private val fencedCode = Regex("```[\\s\\S]*?```")
    private val inlineCode = Regex("`[^`\\n]*`")
    private val marker = Regex("\\[(\\d{1,3})](?!\\()")

    fun indexes(markdown: String): List<Int> {
        if (markdown.isBlank()) return emptyList()
        val text = markdown.replace(fencedCode, " ").replace(inlineCode, " ")
        return marker.findAll(text)
            .mapNotNull { match -> match.groupValues[1].toIntOrNull() }
            .filter { it > 0 }
            .distinct()
            .sorted()
            .toList()
    }
}

val WEB_SEARCH_TOOL = ToolDefinition(
    name = "web_search",
    description = "搜索网页以获取最新或可核查的信息。需要事实、新闻、价格、文档等外部信息时先调用。" +
        "一次回答最多调用两次，每次只接受一个简洁的检索词。",
    parameters = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            putJsonObject("query") {
                put("type", "string")
                put("description", "检索词，尽量具体，可包含时间或站点限制")
            }
        }
        putJsonArray("required") {
            add("query")
        }
    },
)
