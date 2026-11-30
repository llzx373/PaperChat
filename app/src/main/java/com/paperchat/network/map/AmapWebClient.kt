package com.paperchat.network.map

import com.paperchat.network.NetworkSecurity
import com.paperchat.network.await
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

internal fun amapClient(): OkHttpClient = NetworkSecurity.requireHttps(
    NetworkSecurity.sharedClient.newBuilder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build(),
)

class AmapWebClient(
    private val client: OkHttpClient = amapClient(),
    private val baseUrl: String = DEFAULT_BASE_URL,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    suspend fun searchPlaces(
        apiKey: String,
        keywords: String,
        city: String? = null,
        count: Int = 10,
        page: Int = 1,
    ): MapOutcome<List<MapPlace>> = request(
        apiKey = apiKey,
        path = "/v3/place/text",
        parse = { root ->
            root.placeArray().mapNotNull { element ->
                runCatching { element.jsonObject }.getOrNull()?.toPlace()
            }
        },
    ) {
        addQueryParameter("keywords", keywords.take(80))
        addQueryParameter("offset", count.coerceIn(1, 25).toString())
        addQueryParameter("page", page.coerceAtLeast(1).toString())
        addQueryParameter("extensions", "base")
        city?.takeIf { it.isNotBlank() }?.let { addQueryParameter("city", it) }
    }

    suspend fun searchAround(
        apiKey: String,
        latitude: Double,
        longitude: Double,
        radiusMeters: Int = 3_000,
        keywords: String? = null,
        count: Int = 10,
    ): MapOutcome<List<MapPlace>> = request(
        apiKey = apiKey,
        path = "/v3/place/around",
        parse = { root ->
            root.placeArray().mapNotNull { element ->
                runCatching { element.jsonObject }.getOrNull()?.toPlace()
            }
        },
    ) {
        addQueryParameter("location", formatCoordinate(longitude, latitude))
        addQueryParameter("radius", radiusMeters.coerceIn(50, 50_000).toString())
        addQueryParameter("offset", count.coerceIn(1, 25).toString())
        addQueryParameter("page", "1")
        addQueryParameter("extensions", "base")
        keywords?.takeIf { it.isNotBlank() }?.let { addQueryParameter("keywords", it.take(80)) }
    }

    suspend fun geocode(
        apiKey: String,
        address: String,
        city: String? = null,
    ): MapOutcome<MapGeocode> = request(
        apiKey = apiKey,
        path = "/v3/geocode/geo",
        parse = { root -> root.toGeocode() },
    ) {
        addQueryParameter("address", address.take(120))
        city?.takeIf { it.isNotBlank() }?.let { addQueryParameter("city", it) }
    }

    suspend fun reverseGeocode(
        apiKey: String,
        latitude: Double,
        longitude: Double,
    ): MapOutcome<MapGeocode> = request(
        apiKey = apiKey,
        path = "/v3/geocode/regeo",
        parse = { root -> root.toReverseGeocode(longitude, latitude) },
    ) {
        addQueryParameter("location", formatCoordinate(longitude, latitude))
        addQueryParameter("extensions", "base")
    }

    suspend fun route(
        apiKey: String,
        origin: MapPlace,
        destination: MapPlace,
        mode: MapRouteMode = MapRouteMode.DRIVING,
        city: String? = null,
    ): MapOutcome<MapRoute> = when (mode) {
        MapRouteMode.DRIVING -> drivingRoute(apiKey, origin, destination)
        MapRouteMode.WALKING -> walkingRoute(apiKey, origin, destination)
        MapRouteMode.BICYCLING -> bicyclingRoute(apiKey, origin, destination)
        MapRouteMode.TRANSIT -> {
            val transitCity = city?.trim().orEmpty()
            if (transitCity.isEmpty()) {
                MapOutcome.Failed(TRANSIT_CITY_REQUIRED)
            } else {
                transitRoute(apiKey, origin, destination, transitCity)
            }
        }
    }

    suspend fun drivingRoute(
        apiKey: String,
        origin: MapPlace,
        destination: MapPlace,
    ): MapOutcome<MapRoute> = request(
        apiKey = apiKey,
        path = "/v3/direction/driving",
        failureMessage = ROUTE_PARSE_FAILED,
        parse = { root -> root.toRoute(origin, destination, MapRouteMode.DRIVING) },
    ) {
        addQueryParameter("origin", origin.coordinate)
        addQueryParameter("destination", destination.coordinate)
        addQueryParameter("extensions", "all")
        addQueryParameter("strategy", "0")
    }

    suspend fun walkingRoute(
        apiKey: String,
        origin: MapPlace,
        destination: MapPlace,
    ): MapOutcome<MapRoute> = request(
        apiKey = apiKey,
        path = "/v3/direction/walking",
        failureMessage = ROUTE_PARSE_FAILED,
        parse = { root -> root.toRoute(origin, destination, MapRouteMode.WALKING) },
    ) {
        addQueryParameter("origin", origin.coordinate)
        addQueryParameter("destination", destination.coordinate)
    }

    /**
     * 骑行路径规划。高德文档给的地址是 `/v4/direction/bicycling`（不是 v3），
     * 响应把 `paths[]` 包在 `data` 里、用 `errcode` / `errmsg` 表示成败；
     * [toRoute] 同时兼容 `data.paths[]` 与 `route.paths[]` 两种外壳。
     */
    suspend fun bicyclingRoute(
        apiKey: String,
        origin: MapPlace,
        destination: MapPlace,
    ): MapOutcome<MapRoute> = request(
        apiKey = apiKey,
        path = "/v4/direction/bicycling",
        failureMessage = ROUTE_PARSE_FAILED,
        parse = { root -> root.toRoute(origin, destination, MapRouteMode.BICYCLING) },
    ) {
        addQueryParameter("origin", origin.coordinate)
        addQueryParameter("destination", destination.coordinate)
    }

    /**
     * 公交综合路径规划。`city`（城市名或 citycode）是接口必填参数，缺省直接失败、不发起请求。
     */
    suspend fun transitRoute(
        apiKey: String,
        origin: MapPlace,
        destination: MapPlace,
        city: String,
    ): MapOutcome<MapRoute> {
        val transitCity = city.trim()
        if (transitCity.isEmpty()) return MapOutcome.Failed(TRANSIT_CITY_REQUIRED)
        return request(
            apiKey = apiKey,
            path = "/v3/direction/transit/integrated",
            failureMessage = ROUTE_PARSE_FAILED,
            parse = { root -> root.toTransitRoute(origin, destination) },
        ) {
            addQueryParameter("origin", origin.coordinate)
            addQueryParameter("destination", destination.coordinate)
            addQueryParameter("city", transitCity)
            addQueryParameter("strategy", "0")
            addQueryParameter("nightflag", "0")
        }
    }

    /**
     * 静态地图地址。
     *
     * [paths] 按高德格式拼装：`weight,color,transparency,fillcolor,fillTransparency:lng,lat;lng,lat`，
     * 最多 [MAX_STATIC_PATHS] 条（多条用 `|` 分隔）；`fillcolor` / `fillTransparency` 留空表示只画线、不填充。
     * 折线点必须先抽稀（见 `MapModels.samplePolyline`）：原始折线常有几百个点，直接拼会让 URL 超长。
     * 带 [markers] / [paths] 覆盖物时高德可自动适配视野，但 `location` 与 `zoom` 继续传不影响结果。
     */
    fun staticMapUrl(
        apiKey: String,
        latitude: Double,
        longitude: Double,
        zoom: Int = 14,
        width: Int = 600,
        height: Int = 400,
        scale: Int = 2,
        markers: List<MapPlace> = emptyList(),
        paths: List<List<Pair<Double, Double>>> = emptyList(),
    ): String {
        val builder = "$baseUrl/v3/staticmap".toHttpUrl().newBuilder()
        builder.addQueryParameter("location", formatCoordinate(longitude, latitude))
        builder.addQueryParameter("zoom", zoom.coerceIn(3, 18).toString())
        builder.addQueryParameter("size", "${width.coerceIn(64, 1024)}*${height.coerceIn(64, 1024)}")
        builder.addQueryParameter("scale", if (scale == 2) "2" else "1")
        if (markers.isNotEmpty()) {
            val encoded = markers.take(MAX_STATIC_MARKERS).joinToString(";") { marker ->
                "$MARKER_STYLE,0x$MARKER_COLOR,0:${marker.longitude},${marker.latitude}"
            }
            builder.addQueryParameter("markers", encoded)
        }
        val encodedPaths = paths.take(MAX_STATIC_PATHS).mapNotNull { it.toStaticPath() }
        if (encodedPaths.isNotEmpty()) {
            builder.addQueryParameter("paths", encodedPaths.joinToString("|"))
        }
        builder.addQueryParameter("key", apiKey)
        return builder.build().toString()
    }

    /**
     * 拉取静态地图原图（`/v3/staticmap` 返回 PNG）。
     *
     * 与 [request] 不同，这里期望的是二进制图片而不是 JSON，因此不复用 JSON 解析逻辑；
     * 超时沿用 [amapClient] 的 8 秒连接 / 20 秒读取，超时按 [java.io.IOException] 归入失败。
     * [paths] 供路线缩略图 / 导出图用，编码规则见 [staticMapUrl]。
     */
    suspend fun staticMapBytes(
        apiKey: String,
        latitude: Double,
        longitude: Double,
        zoom: Int = 15,
        width: Int = 1024,
        height: Int = 768,
        markers: List<MapPlace> = emptyList(),
        paths: List<List<Pair<Double, Double>>> = emptyList(),
    ): MapOutcome<ByteArray> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext MapOutcome.Failed("高德 Web Key 未配置")

        val url = runCatching {
            staticMapUrl(
                apiKey = apiKey,
                latitude = latitude,
                longitude = longitude,
                zoom = zoom,
                width = width,
                height = height,
                markers = markers,
                paths = paths,
            )
        }.getOrElse { return@withContext MapOutcome.Failed("地图请求地址无效") }

        val request = Request.Builder().url(url).get().build()
        try {
            client.newCall(request).await().use { response ->
                if (!response.isSuccessful) {
                    return@use MapOutcome.Failed(amapErrorMessage(null, "HTTP ${response.code}"))
                }
                val contentType = response.header("Content-Type").orEmpty()
                if (!contentType.startsWith("image/", ignoreCase = true)) {
                    return@use MapOutcome.Failed("地图图片解析失败")
                }
                val bytes = response.body.bytes()
                if (bytes.isEmpty()) return@use MapOutcome.Failed("地图图片解析失败")
                MapOutcome.Success(bytes)
            }
        } catch (error: java.io.IOException) {
            MapOutcome.Failed("地图网络连接失败")
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (error: Exception) {
            MapOutcome.Failed("地图请求失败")
        }
    }

    private suspend fun <T> request(
        apiKey: String,
        path: String,
        failureMessage: String = "没有找到匹配的地点",
        parse: (JsonObject) -> T?,
        buildQuery: HttpUrl.Builder.() -> Unit,
    ): MapOutcome<T> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext MapOutcome.Failed("高德 Web Key 未配置")

        val url = runCatching {
            "$baseUrl$path".toHttpUrl().newBuilder()
                .apply(buildQuery)
                .addQueryParameter("key", apiKey)
                .build()
        }.getOrElse { return@withContext MapOutcome.Failed("地图请求地址无效") }

        val request = Request.Builder().url(url).get().build()
        try {
            client.newCall(request).await().use { response ->
                val body = response.body.string()
                if (!response.isSuccessful) {
                    return@use MapOutcome.Failed(amapErrorMessage(null, "HTTP ${response.code}"))
                }
                val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
                    ?: return@use MapOutcome.Failed("地图响应解析失败")
                amapResponseError(root)?.let { return@use MapOutcome.Failed(it) }
                val parsed = runCatching { parse(root) }.getOrNull()
                    ?: return@use MapOutcome.Failed(failureMessage)
                MapOutcome.Success(parsed)
            }
        } catch (error: java.io.IOException) {
            MapOutcome.Failed("地图网络连接失败")
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (error: Exception) {
            MapOutcome.Failed("地图请求失败")
        }
    }

    /**
     * 一条折线按 `weight,color,transparency,fillcolor,fillTransparency:lng,lat;lng,lat` 拼装。
     * `fillcolor` / `fillTransparency` 留空（只画线不填充）；少于 2 个有效点时返回 null，
     * 单点画不出折线，直接丢掉比发一条无效 `paths` 更稳妥。
     */
    private fun List<Pair<Double, Double>>.toStaticPath(): String? {
        val valid = filter { (longitude, latitude) -> longitude.isFinite() && latitude.isFinite() }
        if (valid.size < 2) return null
        val coordinates = valid.joinToString(";") { (longitude, latitude) ->
            formatCoordinate(longitude, latitude)
        }
        return "$PATH_WEIGHT,$PATH_COLOR,$PATH_TRANSPARENCY,,:$coordinates"
    }

    private companion object {
        const val DEFAULT_BASE_URL = "https://restapi.amap.com"
        const val MAX_STATIC_MARKERS = 10
        const val MARKER_STYLE = "mid"
        const val MARKER_COLOR = "8C6E4A"
        const val MAX_STATIC_PATHS = 4
        const val PATH_WEIGHT = 6
        const val PATH_COLOR = "0x8C6E4A"
        const val PATH_TRANSPARENCY = 1
    }
}

/** 公交路线缺少 `city`（接口必填参数）时回给模型的提示，与 `ChatViewModel` 共用同一文案。 */
internal const val TRANSIT_CITY_REQUIRED = "公交路线需要城市名"

private const val ROUTE_PARSE_FAILED = "路线解析失败"

/**
 * v3 接口用 `status` + `info` 表示成败（`"1"` 为成功），v4 骑行接口用 `errcode` + `errmsg` / `errdetail`
 * （`0` 为成功）。两种约定都认：先看 `errcode`，没有再看 `status`；返回 null 表示成功。
 */
internal fun amapResponseError(root: JsonObject): String? {
    root.stringValue("errcode")?.let { code ->
        if (code == "0") return null
        val detail = root.stringValue("errmsg") ?: root.stringValue("errdetail").orEmpty()
        return amapErrorMessage("0", detail)
    }
    val status = root.stringValue("status")
    if (status == "1") return null
    return amapErrorMessage(status, root.stringValue("info").orEmpty())
}

internal fun amapErrorMessage(status: String?, info: String): String = when (status) {
    null -> "高德地图请求失败${info.takeIf { it.isNotBlank() }?.let { "（$it）" }.orEmpty()}"
    "0" -> when {
        info.contains("INVALID_USER_KEY", ignoreCase = true) ||
            info.contains("USERKEY_PLAT_NOMATCH", ignoreCase = true) ->
            "高德 Web Key 无效或与平台不匹配，请检查设置"
        info.contains("DAILY_QUERY_OVER_LIMIT", ignoreCase = true) ||
            info.contains("ACCESS_TOO_FREQUENT", ignoreCase = true) ->
            "地图请求超出配额或过于频繁，请稍后再试"
        info.contains("INSUFFICIENT_PRIVILEGES", ignoreCase = true) ->
            "该 Key 没有调用此接口的权限"
        else -> "高德地图返回错误${info.takeIf { it.isNotBlank() }?.let { "：$it" }.orEmpty()}"
    }
    else -> "高德地图返回错误（status=$status）"
}

internal fun JsonObject.stringValue(key: String): String? =
    (this[key] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

internal fun JsonObject.intValue(key: String): Int? = stringValue(key)?.toIntOrNull()

private fun JsonObject.placeArray(): JsonArray = this["pois"]?.jsonArray ?: JsonArray(emptyList())

private fun JsonObject.toPlace(): MapPlace? {
    val name = stringValue("name") ?: return null
    val location = stringValue("location") ?: return null
    val (lng, lat) = location.split(',')
        .mapNotNull { it.trim().toDoubleOrNull() }
        .takeIf { it.size == 2 }
        ?: return null
    return MapPlace(
        id = stringValue("id").orEmpty(),
        name = name,
        address = stringValue("address").orEmpty(),
        latitude = lat,
        longitude = lng,
        distanceMeters = stringValue("distance")?.toDoubleOrNull()?.toInt(),
        tel = stringValue("tel"),
        category = stringValue("type"),
    )
}

private fun JsonObject.toGeocode(): MapGeocode? {
    val item = this["geocodes"]?.jsonArray?.firstOrNull()?.jsonObject ?: return null
    val location = item.stringValue("location") ?: return null
    val (lng, lat) = location.split(',')
        .mapNotNull { it.trim().toDoubleOrNull() }
        .takeIf { it.size == 2 }
        ?: return null
    return MapGeocode(
        formattedAddress = item.stringValue("formatted_address").orEmpty(),
        province = item.stringValue("province"),
        city = item.stringValue("city"),
        district = item.stringValue("district"),
        latitude = lat,
        longitude = lng,
        level = item.stringValue("level"),
    )
}

private fun JsonObject.toReverseGeocode(longitude: Double, latitude: Double): MapGeocode? {
    val item = this["regeocode"]?.jsonObject ?: return null
    val component = item["addressComponent"]?.jsonObject
    return MapGeocode(
        formattedAddress = item.stringValue("formatted_address").orEmpty(),
        province = component?.stringValue("province"),
        city = component?.stringValue("city"),
        district = component?.stringValue("district"),
        latitude = latitude,
        longitude = longitude,
        level = component?.stringValue("township"),
    )
}

/**
 * 驾车 / 步行 / 骑行响应结构一致：`paths[0].steps[]` 带 `instruction`、`distance`、`polyline`。
 * v3 把 `paths` 放在 `route` 下，v4 骑行放在 `data` 下，这里两种外壳都认。
 */
private fun JsonObject.toRoute(
    origin: MapPlace,
    destination: MapPlace,
    mode: MapRouteMode,
): MapRoute? {
    val container = (this["data"] ?: this["route"]) as? JsonObject ?: return null
    val path = container["paths"]?.jsonArray?.firstOrNull()?.jsonObject ?: return null
    val steps = path["steps"]?.jsonArray.orEmpty().mapNotNull { element ->
        val step = element.jsonObject
        val instruction = step.stringValue("instruction") ?: return@mapNotNull null
        MapRouteStep(
            instruction = instruction,
            distanceMeters = step.intValue("distance") ?: 0,
            polyline = step.stringValue("polyline"),
        )
    }
    return MapRoute(
        distanceMeters = path.intValue("distance") ?: 0,
        durationSeconds = path.intValue("duration") ?: 0,
        steps = steps,
        origin = origin,
        destination = destination,
        mode = mode,
    )
}

/**
 * 解析公交综合路径规划（`/v3/direction/transit/integrated`）。
 *
 * 字段依据见 `docs/PRD-and-Design.md` 的 FR-MAP-03：
 * - 多方案只取 `route.transits[0]`，`duration` 为方案耗时（秒）；
 * - 距离取 `transits[].distance`，缺失时累加各段 `walking.steps[].distance` 与 `bus.buslines[].distance`；
 * - 步行段说明用 `walking.steps[].instruction`，公交段用 `bus.buslines[].name`（「乘坐 …」）；
 * - 折线按 `segments[]` 顺序拼接各步行 steps 与 buslines 的 `polyline`，顺序即行驶顺序。
 *
 * steps 不在这里截断：`RouteSnapshot.stepLabels` 会按 `MAX_SNAPSHOT_STEPS` 取前 N 条做展示，
 * 折线仍需完整保留。缺 `duration`、没有可用 steps 时返回 null，由 [request] 转成失败结果。
 */
private fun JsonObject.toTransitRoute(
    origin: MapPlace,
    destination: MapPlace,
): MapRoute? {
    val transit = this["route"]?.jsonObject
        ?.get("transits")?.jsonArray
        ?.firstOrNull()
        ?.let { element -> runCatching { element.jsonObject }.getOrNull() }
        ?: return null

    val steps = mutableListOf<MapRouteStep>()
    var walkingMeters = 0
    var busMeters = 0
    for (element in transit["segments"]?.jsonArray.orEmpty()) {
        val segment = runCatching { element.jsonObject }.getOrNull() ?: continue

        val walking = segment["walking"]?.let { runCatching { it.jsonObject }.getOrNull() }
        for (stepElement in walking?.get("steps")?.jsonArray.orEmpty()) {
            val step = runCatching { stepElement.jsonObject }.getOrNull() ?: continue
            val distance = step.intValue("distance") ?: 0
            walkingMeters += distance
            steps += MapRouteStep(
                instruction = step.stringValue("instruction")
                    ?: "步行 ${formatDistance(distance)}",
                distanceMeters = distance,
                polyline = step.stringValue("polyline"),
            )
        }

        val busLines = segment["bus"]?.let { runCatching { it.jsonObject }.getOrNull() }
            ?.get("buslines")?.jsonArray.orEmpty()
        // 同一段可能并列多条线路（同一线路的不同方向 / 区间），取第一条，与「多方案只取第一套」一致。
        val line = busLines.firstNotNullOfOrNull { runCatching { it.jsonObject }.getOrNull() }
        if (line != null) {
            val distance = line.intValue("distance") ?: 0
            busMeters += distance
            val label = line.stringValue("name") ?: line.stringValue("type")
            steps += MapRouteStep(
                instruction = label?.let { "乘坐 $it" } ?: "乘坐公交",
                distanceMeters = distance,
                polyline = line.stringValue("polyline"),
            )
        }
    }

    val duration = transit.intValue("duration") ?: return null
    if (steps.isEmpty()) return null
    return MapRoute(
        distanceMeters = transit.intValue("distance") ?: (walkingMeters + busMeters),
        durationSeconds = duration,
        steps = steps,
        origin = origin,
        destination = destination,
        mode = MapRouteMode.TRANSIT,
    )
}
