package com.paperchat.network.search

import com.paperchat.network.ToolDefinition
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

sealed interface SourceItem {
    val title: String
    val url: String
    val providerId: String
    val excerpt: String

    data class Web(val result: SearchResult) : SourceItem {
        override val title: String get() = result.title
        override val url: String get() = result.url
        override val providerId: String get() = result.provider.id
        override val excerpt: String get() = result.excerpt
    }

    data class Place(val place: com.paperchat.network.map.MapPlace) : SourceItem {
        override val title: String get() = place.name
        override val url: String get() = place.url
        override val providerId: String get() = place.provider.id
        override val excerpt: String get() = place.excerpt
    }
}

data class IndexedSource(
    val index: Int,
    val source: SourceItem,
)

class SearchContext {
    private val items = mutableListOf<SourceItem>()
    private val indexByKey = mutableMapOf<String, Int>()

    fun register(results: List<SearchResult>): List<IndexedSource> =
        registerAll(results.map { SourceItem.Web(it) })

    fun registerPlaces(places: List<com.paperchat.network.map.MapPlace>): List<IndexedSource> =
        registerAll(places.map { SourceItem.Place(it) })

    private fun registerAll(sources: List<SourceItem>): List<IndexedSource> {
        val added = mutableListOf<IndexedSource>()
        sources.forEach { source ->
            val key = normalizeUrl(source.url)
            if (key.isEmpty() || indexByKey.containsKey(key)) return@forEach
            items += source
            val index = items.size
            indexByKey[key] = index
            added += IndexedSource(index, source)
        }
        return added
    }

    fun applyContent(contentByUrl: Map<String, String>) {
        contentByUrl.forEach { (url, content) ->
            val index = indexByKey[normalizeUrl(url)] ?: return@forEach
            val current = items[index - 1]
            if (current !is SourceItem.Web) return@forEach
            items[index - 1] = SourceItem.Web(current.result.copy(content = content.take(MAX_PAGE_CHARS)))
        }
    }

    fun results(): List<SearchResult> = items.mapNotNull { (it as? SourceItem.Web)?.result }

    fun cited(markdown: String): List<IndexedSource> = CitationParser.indexes(markdown)
        .mapNotNull { index -> items.getOrNull(index - 1)?.let { IndexedSource(index, it) } }

    fun format(entries: List<IndexedSource>, maxChars: Int): String {
        if (entries.isEmpty()) return "没有找到可用的搜索结果。"

        val builder = StringBuilder("<search_results>\n")
        var used = 0
        for (entry in entries) {
            val block = when (val source = entry.source) {
                is SourceItem.Web -> source.formatWebBlock(entry.index)
                is SourceItem.Place -> source.formatPlaceBlock(entry.index)
            }
            if (used + block.length > maxChars) break
            builder.append(block)
            used += block.length
        }
        builder.append("</search_results>")
        return builder.toString()
    }

    private companion object {
        const val MAX_PAGE_CHARS = 4_000
    }
}

private fun SourceItem.Web.formatWebBlock(index: Int): String {
    val result = this.result
    val hasContent = !result.content.isNullOrBlank()
    val body = when {
        hasContent -> result.content.orEmpty().take(4_000)
        !result.summary.isNullOrBlank() -> result.summary.take(800)
        else -> result.snippet.take(800)
    }
    return buildString {
        append('[').append(index).append("] ").append(result.title).append('\n')
        append("URL: ").append(result.url).append('\n')
        append(if (hasContent) "正文: " else "摘要: ").append(body).append('\n')
    }
}

private fun SourceItem.Place.formatPlaceBlock(index: Int): String {
    val place = this.place
    return buildString {
        append('[').append(index).append("] ").append(place.name).append('\n')
        append("地点: ").append(place.provider.label).append('\n')
        if (place.address.isNotBlank()) append("地址: ").append(place.address).append('\n')
        append("坐标: ").append(place.coordinate).append('\n')
        if (place.distanceMeters != null) {
            append("距离: ").append(com.paperchat.network.map.formatDistance(place.distanceMeters)).append('\n')
        }
        if (!place.tel.isNullOrBlank()) append("电话: ").append(place.tel).append('\n')
        val category = place.category
        if (!category.isNullOrBlank()) append("类型: ").append(category).append('\n')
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

val MAP_SEARCH_TOOL = ToolDefinition(
    name = "map_search",
    description = "搜索真实存在的地点（POI），用于回答「哪里 / 附近 / 怎么走」这类地理问题。" +
        "只在问题确实涉及具体地点、门店、地址或路线时调用；一次回答最多调用两次。" +
        "返回结果包含名称、地址、坐标与距离，引用时使用与网页搜索相同的编号。",
    parameters = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            putJsonObject("query") {
                put("type", "string")
                put("description", "地点关键词，例如「咖啡馆」「西湖」「杭州东站」")
            }
            putJsonObject("city") {
                put("type", "string")
                put("description", "限定城市名，例如「杭州」。用户已设置地理参照时可省略")
            }
            putJsonObject("around") {
                put("type", "object")
                put("description", "以某坐标为圆心做周边搜索；省略则按关键词搜索")
                putJsonObject("properties") {
                    putJsonObject("latitude") { put("type", "number") }
                    putJsonObject("longitude") { put("type", "number") }
                    putJsonObject("radius") {
                        put("type", "integer")
                        put("description", "搜索半径，单位米，默认 3000")
                    }
                }
                putJsonArray("required") {
                    add("latitude")
                    add("longitude")
                }
            }
        }
        putJsonArray("required") {
            add("query")
        }
    },
)
