package com.paperchat.network.search

import com.paperchat.network.ToolDefinition
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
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

    data class Route(val route: com.paperchat.network.map.RouteSnapshot) : SourceItem {
        override val title: String get() = "${route.originName} → ${route.destinationName}"
        override val url: String get() = routeUrl(route)
        override val providerId: String get() = com.paperchat.network.map.MapKind.AMAP.id
        override val excerpt: String
            get() = "${route.modeLabel} · ${route.summary}"
    }
}

private fun routeUrl(route: com.paperchat.network.map.RouteSnapshot): String {
    val encoder = { value: String -> java.net.URLEncoder.encode(value, "UTF-8") }
    // 工具枚举 id 与高德 URI 的 mode 取值不完全一致（bike → ride），链接统一取 uriMode。
    val uriMode = com.paperchat.network.map.MapRouteMode.fromId(route.mode).uriMode
    return "https://uri.amap.com/navigation" +
        "?from=%.6f,%.6f,%s&to=%.6f,%.6f,%s&mode=%s&policy=1".format(
            route.originLongitude,
            route.originLatitude,
            encoder(route.originName),
            route.destinationLongitude,
            route.destinationLatitude,
            encoder(route.destinationName),
            uriMode,
        )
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

    fun registerRoute(
        route: com.paperchat.network.map.RouteSnapshot,
    ): List<IndexedSource> = registerAll(listOf(SourceItem.Route(route)))

    fun registerGeocode(
        result: com.paperchat.network.map.MapGeocode,
    ): List<IndexedSource> = registerPlaces(listOf(result.toMapPlace()))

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
                is SourceItem.Route -> source.formatRouteBlock(entry.index)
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

private fun SourceItem.Route.formatRouteBlock(index: Int): String {
    val route = this.route
    return buildString {
        append('[').append(index).append("] ")
        append(route.originName).append(" → ").append(route.destinationName).append('\n')
        append("方式: ").append(route.modeLabel).append('\n')
        append("距离: ").append(com.paperchat.network.map.formatDistance(route.distanceMeters)).append('\n')
        append("耗时: ").append(com.paperchat.network.map.formatDuration(route.durationSeconds)).append('\n')
        if (route.stepLabels.isNotEmpty()) {
            append("主要路段:\n")
            route.stepLabels.forEach { label -> append("- ").append(label).append('\n') }
        }
    }
}

// 地理编码结果复用地点来源：名称与地址都取格式化地址，缺地址时退回坐标字符串。
private fun com.paperchat.network.map.MapGeocode.toMapPlace(): com.paperchat.network.map.MapPlace {
    val label = formattedAddress.takeIf { it.isNotBlank() }
        ?: "%.6f,%.6f".format(longitude, latitude)
    return com.paperchat.network.map.MapPlace(
        id = "",
        name = label,
        address = formattedAddress,
        latitude = latitude,
        longitude = longitude,
        distanceMeters = null,
    )
}

internal fun normalizeUrl(url: String): String =
    url.trim().substringBefore('#').trimEnd('/')

object CitationParser {
    private val fencedCode = Regex("```[\\s\\S]*?```")
    private val inlineCode = Regex("`[^`\\n]*`")
    private val marker = Regex("\\[(\\d{1,3})](?!\\()")

    /**
     * 屏蔽围栏代码块与行内代码；`[n]` 与 `[hN]` 共用同一套屏蔽规则，
     * 保证代码里的示例编号不会被当成引用（R-14 复用）。
     */
    internal fun stripCode(markdown: String): String =
        markdown.replace(fencedCode, " ").replace(inlineCode, " ")

    fun indexes(markdown: String): List<Int> {
        if (markdown.isBlank()) return emptyList()
        val text = stripCode(markdown)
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

val ROUTE_PLAN_TOOL = ToolDefinition(
    name = "route_plan",
    description = "规划起点到终点的驾车、步行、公交或骑行路线，返回距离、耗时与主要路段。" +
        "先确认起终点名称与坐标（可来自 map_search 结果），再调用。" +
        "公交路线（mode=bus）必须同时给出起点城市名 city，城市不明时先追问，不要猜；" +
        "其它方式会忽略 city。" +
        "只提供查询到的路线信息，不要声称已开始导航。",
    parameters = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            putJsonObject("origin") {
                put("type", "object")
                put("description", "起点")
                putJsonObject("properties") {
                    putJsonObject("name") { put("type", "string") }
                    putJsonObject("latitude") { put("type", "number") }
                    putJsonObject("longitude") { put("type", "number") }
                }
                putJsonArray("required") {
                    add("latitude")
                    add("longitude")
                }
            }
            putJsonObject("destination") {
                put("type", "object")
                put("description", "终点")
                putJsonObject("properties") {
                    putJsonObject("name") { put("type", "string") }
                    putJsonObject("latitude") { put("type", "number") }
                    putJsonObject("longitude") { put("type", "number") }
                }
                putJsonArray("required") {
                    add("latitude")
                    add("longitude")
                }
            }
            putJsonObject("mode") {
                put("type", "string")
                put("description", "car（驾车，默认）、walk（步行）、bus（公交）或 bike（骑行）")
                putJsonArray("enum") {
                    add("car")
                    add("walk")
                    add("bus")
                    add("bike")
                }
            }
            putJsonObject("city") {
                put("type", "string")
                put("description", "公交路线的起点城市名或城市编码，例如「杭州」；mode=bus 时必填，其它方式可省略")
            }
        }
        putJsonArray("required") {
            add("origin")
            add("destination")
        }
    },
)

val MERGE_SOURCES_RULE = "map_search 与 route_plan 的结果与 web_search 共用同一套 [1]、[2] 编号，引用方式完全相同。"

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

const val GEOCODE_ADDRESS_MAX_CHARS = 120

val GEOCODE_TOOL = ToolDefinition(
    name = "geocode",
    description = "地理解析，二选一：给 address（可加 city）则把地址解析为坐标；给 latitude 与 longitude 则把坐标反查为地址。" +
        "只有用户明确问「某地址在哪里」或「这个坐标是什么地方」时才调用；已有 map_search 结果时不要重复解析。" +
        "不要编造地址或坐标，只使用工具返回的格式化地址；一次回答最多调用两次。" +
        "结果与网页搜索共用同一套编号。",
    parameters = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            putJsonObject("address") {
                put("type", "string")
                put("description", "要解析的地址，例如「杭州市西湖区文三路 100 号」。与 latitude / longitude 二选一")
            }
            putJsonObject("city") {
                put("type", "string")
                put("description", "限定城市名，例如「杭州」；仅在给 address 时有效")
            }
            putJsonObject("latitude") {
                put("type", "number")
                put("description", "纬度，范围 -90..90；反查地址时与 longitude 一起提供")
            }
            putJsonObject("longitude") {
                put("type", "number")
                put("description", "经度，范围 -180..180；反查地址时与 latitude 一起提供")
            }
        }
        // 双向能力：地址与坐标二选一，因此没有任何必填字段。
        putJsonArray("required") {
        }
    },
)

data class GeocodeRequest(
    val address: String?,
    val city: String?,
    val latitude: Double?,
    val longitude: Double?,
)

private val geocodeJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
}

private fun kotlinx.serialization.json.JsonObject.primitiveText(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull

/**
 * 解析 `geocode` 的参数：address 非空优先走地址 → 坐标；
 * 否则要求 latitude / longitude 同时合法（-90..90 / -180..180）走坐标 → 地址；
 * 两者都不满足时返回 null。
 */
fun parseGeocodeRequest(arguments: String): GeocodeRequest? {
    val root = runCatching { geocodeJson.parseToJsonElement(arguments).jsonObject }.getOrNull()
        ?: return null

    val address = root.primitiveText("address")
        ?.trim()
        ?.take(GEOCODE_ADDRESS_MAX_CHARS)
        ?.takeIf { it.isNotEmpty() }
    val city = root.primitiveText("city")?.trim()?.takeIf { it.isNotEmpty() }
    if (address != null) {
        return GeocodeRequest(address = address, city = city, latitude = null, longitude = null)
    }

    val latitude = root.primitiveText("latitude")?.trim()?.toDoubleOrNull() ?: return null
    val longitude = root.primitiveText("longitude")?.trim()?.toDoubleOrNull() ?: return null
    if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0) return null
    return GeocodeRequest(address = null, city = null, latitude = latitude, longitude = longitude)
}
