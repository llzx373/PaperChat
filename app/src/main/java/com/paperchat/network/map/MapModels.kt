package com.paperchat.network.map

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
) {
    val summary: String
        get() = "${formatDistance(distanceMeters)} · ${formatDuration(durationSeconds)}"
}

data class MapRouteStep(
    val instruction: String,
    val distanceMeters: Int,
    val polyline: String?,
)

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

private fun encodeQuery(value: String): String =
    java.net.URLEncoder.encode(value, "UTF-8")
