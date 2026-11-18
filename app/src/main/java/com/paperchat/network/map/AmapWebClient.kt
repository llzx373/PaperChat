package com.paperchat.network.map

import com.paperchat.network.NetworkSecurity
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

internal fun amapClient(): OkHttpClient = NetworkSecurity.sharedClient.newBuilder()
    .connectTimeout(8, TimeUnit.SECONDS)
    .writeTimeout(8, TimeUnit.SECONDS)
    .readTimeout(20, TimeUnit.SECONDS)
    .build()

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
    ): MapOutcome<MapRoute> = when (mode) {
        MapRouteMode.DRIVING -> drivingRoute(apiKey, origin, destination)
        MapRouteMode.WALKING -> walkingRoute(apiKey, origin, destination)
    }

    suspend fun drivingRoute(
        apiKey: String,
        origin: MapPlace,
        destination: MapPlace,
    ): MapOutcome<MapRoute> = request(
        apiKey = apiKey,
        path = "/v3/direction/driving",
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
        parse = { root -> root.toRoute(origin, destination, MapRouteMode.WALKING) },
    ) {
        addQueryParameter("origin", origin.coordinate)
        addQueryParameter("destination", destination.coordinate)
    }

    fun staticMapUrl(
        apiKey: String,
        latitude: Double,
        longitude: Double,
        zoom: Int = 14,
        width: Int = 600,
        height: Int = 400,
        scale: Int = 2,
        markers: List<MapPlace> = emptyList(),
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
        builder.addQueryParameter("key", apiKey)
        return builder.build().toString()
    }

    /**
     * 拉取静态地图原图（`/v3/staticmap` 返回 PNG）。
     *
     * 与 [request] 不同，这里期望的是二进制图片而不是 JSON，因此不复用 JSON 解析逻辑；
     * 超时沿用 [amapClient] 的 8 秒连接 / 20 秒读取。
     */
    suspend fun staticMapBytes(
        apiKey: String,
        latitude: Double,
        longitude: Double,
        zoom: Int = 15,
        width: Int = 1024,
        height: Int = 768,
        markers: List<MapPlace> = emptyList(),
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
            )
        }.getOrElse { return@withContext MapOutcome.Failed("地图请求地址无效") }

        val request = Request.Builder().url(url).get().build()
        try {
            client.newCall(request).execute().use { response ->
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
            client.newCall(request).execute().use { response ->
                val body = response.body.string()
                if (!response.isSuccessful) {
                    return@use MapOutcome.Failed(amapErrorMessage(null, "HTTP ${response.code}"))
                }
                val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
                    ?: return@use MapOutcome.Failed("地图响应解析失败")
                val status = root.stringValue("status")
                if (status != "1") {
                    return@use MapOutcome.Failed(
                        amapErrorMessage(status, root.stringValue("info").orEmpty()),
                    )
                }
                val parsed = runCatching { parse(root) }.getOrNull()
                    ?: return@use MapOutcome.Failed("没有找到匹配的地点")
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

    private companion object {
        const val DEFAULT_BASE_URL = "https://restapi.amap.com"
        const val MAX_STATIC_MARKERS = 10
        const val MARKER_STYLE = "mid"
        const val MARKER_COLOR = "8C6E4A"
    }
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

private fun JsonObject.toRoute(
    origin: MapPlace,
    destination: MapPlace,
    mode: MapRouteMode,
): MapRoute? {
    val path = this["route"]?.jsonObject?.get("paths")?.jsonArray?.firstOrNull()?.jsonObject
        ?: return null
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
