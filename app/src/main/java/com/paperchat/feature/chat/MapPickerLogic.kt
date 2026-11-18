package com.paperchat.feature.chat

import com.paperchat.network.map.MapGeocode
import java.util.Locale

/**
 * 地图选点的纯逻辑：只依赖 `network/map` 的数据模型，不引用 Android / Compose 类，
 * 因此可以直接在 JVM 单测里跑（见 `MapPickerLogicTest`）。
 */

/** 未设置坐标时，设置页操作行与选点弹窗共用的提示文案。 */
internal const val MAP_PICKER_HINT = "长按地图选择位置"

/**
 * 选点后要写回的地理参照城市：反查结果的 `city` → `district` → 调用方给的兜底城市。
 *
 * 高德逆地理编码在直辖市、港澳台等地会返回空的 `city`（`[]`），此时用 `district` 兜底；
 * 反查整体失败（`result == null`）时退回设置里已有的城市名，保证「有坐标就一定保存得下」。
 * 返回结果去掉首尾空白；三者都为空时返回空串（此时不写入城市，只写坐标）。
 */
internal fun resolvePickerCity(result: MapGeocode?, fallback: String): String {
    val resolved = result?.let { geocode ->
        listOfNotNull(geocode.city, geocode.district).firstOrNull { it.isNotBlank() }
    }
    return (resolved ?: fallback).trim()
}

/**
 * 选点坐标的展示格式：纬度在前、逗号加空格、固定 6 位小数（`30.250959, 120.144675`）。
 *
 * 与 `MapModels.formatCoordinate`（经度在前、逗号无空格、供接口传参）区分：这里的顺序
 * 与用户在高德地图里看到的坐标一致，方便对照。
 */
internal fun formatPickerCoordinate(latitude: Double, longitude: Double): String =
    String.format(Locale.US, "%.6f, %.6f", latitude, longitude)

/** 设置页「在地图上选点」操作行的副标题：已设坐标时显示坐标，否则提示长按地图选点。 */
internal fun pickerSubtitle(latitude: Double?, longitude: Double?): String =
    if (latitude != null && longitude != null) {
        formatPickerCoordinate(latitude, longitude)
    } else {
        MAP_PICKER_HINT
    }
