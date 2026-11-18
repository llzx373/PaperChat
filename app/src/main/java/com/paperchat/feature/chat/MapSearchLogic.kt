package com.paperchat.feature.chat

import com.paperchat.network.map.MapPlace
import com.paperchat.network.map.RouteSnapshot
import com.paperchat.network.map.formatDistance

/**
 * 全屏地图查看器里「附近地点搜索」的纯逻辑（FR-MAP-13 / backlog C-7）。
 *
 * 只依赖 `network/map` 的数据模型，不引用 Android / Compose 类，可以直接在 JVM 单测里跑
 * （见 `MapSearchLogicTest`）；搜索框布局、请求与 marker 留在 `MapSearchOverlay.kt`。
 */

/** 搜索半径（米）与结果条数上限：查看器只做「辅助定位」，不提供翻页与类目筛选。 */
internal const val MAP_SEARCH_RADIUS_METERS = 3_000
internal const val MAP_SEARCH_RESULT_COUNT = 5

/**
 * 结果行的第二行「地址 · 距离」：地址优先，有距离时追加「· 620 m」；两者都没有时退回坐标
 * （纬度在前，与 [formatPickerCoordinate] 同口径），保证每条结果都有第二行可显示，
 * 配合界面上的 1 行省略。
 */
internal fun searchResultSubtitle(place: MapPlace): String {
    val address = place.address.trim()
    val parts = buildList {
        if (address.isNotEmpty()) add(address)
        place.distanceMeters?.let { add(formatDistance(it)) }
    }
    return if (parts.isEmpty()) {
        formatPickerCoordinate(place.latitude, place.longitude)
    } else {
        parts.joinToString(" · ")
    }
}

/**
 * 路线查看器的搜索圆心：起点与终点的中点（与路线快照的静态图中心同口径）。
 *
 * 任一端坐标不是有限数时退回起点，避免把 NaN / 无穷大传给高德接口。
 */
internal fun routeSearchCenter(route: RouteSnapshot): Pair<Double, Double> {
    val latitude = (route.originLatitude + route.destinationLatitude) / 2
    val longitude = (route.originLongitude + route.destinationLongitude) / 2
    return if (latitude.isFinite() && longitude.isFinite()) {
        latitude to longitude
    } else {
        route.originLatitude to route.originLongitude
    }
}
