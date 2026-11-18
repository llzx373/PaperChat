package com.paperchat.network.map

import kotlin.math.absoluteValue

enum class MapKind(val id: String, val label: String) {
    AMAP("amap", "高德地图");

    companion object {
        fun fromId(id: String): MapKind = entries.firstOrNull { it.id == id } ?: AMAP
    }
}

data class MapPlace(
    val id: String,
    val name: String,
    val address: String = "",
    val latitude: Double,
    val longitude: Double,
    val distanceMeters: Int? = null,
    val tel: String? = null,
    val category: String? = null,
    val provider: MapKind = MapKind.AMAP,
) {
    val coordinate: String
        get() = formatCoordinate(longitude, latitude)

    val url: String
        get() = "https://uri.amap.com/marker?position=$longitude,$latitude&name=${encodeQuery(name)}"

    val excerpt: String
        get() = listOfNotNull(
            address.takeIf { it.isNotBlank() },
            distanceMeters?.let { "距离 ${formatDistance(it)}" },
            tel?.takeIf { it.isNotBlank() },
        ).joinToString(" · ")
}

data class MapRoute(
    val distanceMeters: Int,
    val durationSeconds: Int,
    val steps: List<MapRouteStep>,
    val origin: MapPlace,
    val destination: MapPlace,
    val mode: MapRouteMode = MapRouteMode.DRIVING,
) {
    val summary: String
        get() = "${formatDistance(distanceMeters)} · ${formatDuration(durationSeconds)}"

    val url: String
        get() = "https://uri.amap.com/navigation?from=${origin.coordinate},${encodeQuery(origin.name)}" +
            "&to=${destination.coordinate},${encodeQuery(destination.name)}" +
            "&mode=${mode.uriMode}&policy=1"

    val points: List<Pair<Double, Double>>
        get() = steps.flatMap { it.points }

    val snapshot: RouteSnapshot
        get() = RouteSnapshot(
            originName = origin.name,
            originLatitude = origin.latitude,
            originLongitude = origin.longitude,
            destinationName = destination.name,
            destinationLatitude = destination.latitude,
            destinationLongitude = destination.longitude,
            distanceMeters = distanceMeters,
            durationSeconds = durationSeconds,
            mode = mode.id,
            polyline = steps.mapNotNull { it.polyline }.joinToString(";"),
            stepLabels = steps.map { it.instruction }.take(MAX_SNAPSHOT_STEPS),
        )
}

/**
 * [id] 是工具枚举值，也是 `RouteSnapshot.mode` 的持久化内容（旧数据里的 `car` / `walk` 必须继续可读）。
 * [uriMode] 是高德 URI API 的 `mode` 取值（文档：驾车 car、公交 bus、步行 walk、骑行 ride）。
 * 骑行的工具枚举用 `bike`，与 URI 的 `ride` 不一致，因此两者解耦，不为了链接改动工具语义。
 */
enum class MapRouteMode(val id: String, val label: String, val uriMode: String) {
    DRIVING("car", "驾车", "car"),
    WALKING("walk", "步行", "walk"),
    TRANSIT("bus", "公交", "bus"),
    BICYCLING("bike", "骑行", "ride");

    companion object {
        fun fromId(id: String?): MapRouteMode = entries.firstOrNull { it.id == id } ?: DRIVING
    }
}

data class MapRouteStep(
    val instruction: String,
    val distanceMeters: Int,
    val polyline: String?,
) {
    val points: List<Pair<Double, Double>>
        get() = parsePolyline(polyline.orEmpty())
}

@kotlinx.serialization.Serializable
data class RouteSnapshot(
    val originName: String,
    val originLatitude: Double,
    val originLongitude: Double,
    val destinationName: String,
    val destinationLatitude: Double,
    val destinationLongitude: Double,
    val distanceMeters: Int,
    val durationSeconds: Int,
    val mode: String,
    val polyline: String,
    val stepLabels: List<String> = emptyList(),
) {
    val summary: String
        get() = "${formatDistance(distanceMeters)} · ${formatDuration(durationSeconds)}"

    val origin: MapPlace
        get() = MapPlace(
            id = "origin",
            name = originName,
            latitude = originLatitude,
            longitude = originLongitude,
        )

    val destination: MapPlace
        get() = MapPlace(
            id = "destination",
            name = destinationName,
            latitude = destinationLatitude,
            longitude = destinationLongitude,
        )

    val points: List<Pair<Double, Double>>
        get() = parsePolyline(polyline)

    val modeLabel: String
        get() = MapRouteMode.fromId(mode).label
}

internal const val MAX_SNAPSHOT_STEPS = 12

data class MapGeocode(
    val formattedAddress: String,
    val province: String?,
    val city: String?,
    val district: String?,
    val latitude: Double,
    val longitude: Double,
    val level: String?,
)

sealed interface MapOutcome<out T> {
    data class Success<T>(val value: T) : MapOutcome<T>
    data class Failed(val message: String) : MapOutcome<Nothing>
}

internal fun formatCoordinate(longitude: Double, latitude: Double): String =
    "%.6f,%.6f".format(longitude, latitude)

internal fun formatDistance(meters: Int): String = when {
    meters < 1000 -> "$meters m"
    else -> "%.1f km".format(meters / 1000.0)
}

internal fun formatDuration(seconds: Int): String {
    val minutes = seconds / 60
    return when {
        minutes < 1 -> "不到 1 分钟"
        minutes < 60 -> "$minutes 分钟"
        else -> "${minutes / 60} 小时 ${minutes % 60} 分钟"
    }
}

internal const val MAP_SNAPSHOT_MIN_ZOOM = 9
internal const val MAP_SNAPSHOT_MAX_ZOOM = 15

// 静态图按 1024×768、scale=2 出图：逻辑像素 512×384，即横向 2 个、纵向 1.5 个瓦片。
private const val MAP_SNAPSHOT_TILES_WIDE = 2.0
private const val MAP_SNAPSHOT_TILES_TALL = 1.5

// 只占视野的 70%，给起终点标记与「高德地图」水印留边距。
private const val MAP_SNAPSHOT_FIT_RATIO = 0.7

/**
 * 按经纬度跨度挑选静态图 zoom：跨度越大 zoom 越小，结果恒在 [MAP_SNAPSHOT_MIN_ZOOM]
 * 与 [MAP_SNAPSHOT_MAX_ZOOM] 之间。纯函数，可在 JVM 单测直接调用；NaN / 无穷大等
 * 异常跨度退化为最小 zoom，保证边界稳定。
 */
internal fun mapZoomForSpan(latitudeSpan: Double, longitudeSpan: Double): Int {
    val latitude = latitudeSpan.absoluteValue
    val longitude = longitudeSpan.absoluteValue
    if (!latitude.isFinite() || !longitude.isFinite()) return MAP_SNAPSHOT_MIN_ZOOM
    for (zoom in MAP_SNAPSHOT_MAX_ZOOM downTo MAP_SNAPSHOT_MIN_ZOOM) {
        val tiles = (1 shl zoom).toDouble()
        val latitudeCoverage = MAP_SNAPSHOT_TILES_TALL * 360.0 / tiles * MAP_SNAPSHOT_FIT_RATIO
        val longitudeCoverage = MAP_SNAPSHOT_TILES_WIDE * 360.0 / tiles * MAP_SNAPSHOT_FIT_RATIO
        if (latitude <= latitudeCoverage && longitude <= longitudeCoverage) return zoom
    }
    return MAP_SNAPSHOT_MIN_ZOOM
}

private fun encodeQuery(value: String): String =
    java.net.URLEncoder.encode(value, "UTF-8")

// 列表缩略图只有 84×62 dp，60 个点足够表现走向；原始折线常有几百个点，直接拼 URL 会超长。
internal const val MAP_POLYLINE_MAX_POINTS = 60

/**
 * 均匀抽稀折线。
 *
 * 点数不超过 [maxPoints] 时原样返回（不复制、不改顺序）；否则按下标等距取样，
 * 第 0 个与最后一个点一定保留，保证折线走向与起终点不漂移。
 * 纯函数，可在 JVM 单测直接调用；空列表返回空，[maxPoints] 小于 2 时按 2 处理。
 */
internal fun samplePolyline(
    points: List<Pair<Double, Double>>,
    maxPoints: Int = MAP_POLYLINE_MAX_POINTS,
): List<Pair<Double, Double>> {
    val limit = maxPoints.coerceAtLeast(2)
    if (points.size <= limit) return points
    val lastIndex = points.lastIndex
    return List(limit) { index ->
        points[(index.toLong() * lastIndex / (limit - 1)).toInt()]
    }
}

private fun parsePolyline(polyline: String): List<Pair<Double, Double>> {
    val points = mutableListOf<Pair<Double, Double>>()
    for (pair in polyline.split(";")) {
        val parts = pair.split(",")
        if (parts.size != 2) continue
        val lng = parts[0].trim().toDoubleOrNull()
        val lat = parts[1].trim().toDoubleOrNull()
        if (lng != null && lat != null) points += lng to lat
    }
    return points
}
