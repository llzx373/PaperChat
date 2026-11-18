package com.paperchat.feature.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.amap.api.maps.CameraUpdateFactory
import com.amap.api.maps.TextureMapView
import com.amap.api.maps.model.LatLng
import com.amap.api.maps.model.Marker
import com.amap.api.maps.model.MarkerOptions
import com.paperchat.network.map.AmapWebClient
import com.paperchat.network.map.MapGeocode
import com.paperchat.network.map.MapOutcome
import com.paperchat.ui.theme.PaperTheme

// 初始视野：已有坐标用 15 级（街道尺度）；只有城市名时用 12 级（城市尺度）；
// 两者都拿不到时退到全国视野 4 级 + 中国中心，保证地图一定有内容可看。
private const val PICKER_POINT_ZOOM = 15f
private const val PICKER_CITY_ZOOM = 12f
private const val PICKER_CHINA_ZOOM = 4f
private const val CHINA_CENTER_LATITUDE = 34.0
private const val CHINA_CENTER_LONGITUDE = 108.0

private data class PickerCamera(
    val latitude: Double,
    val longitude: Double,
    val zoom: Float,
)

/** 原生地图实例上的可变句柄：marker 与「相机是否已定位」，不需要触发重组，因此不放进 Compose 状态。 */
private class PickerMapHolder {
    var marker: Marker? = null
    var cameraApplied: Boolean = false
}

/**
 * FR-MAP-12 地图选点弹窗（backlog C-4）。
 *
 * 交互：长按地图取点 → marker 跟随 → 底部信息条显示坐标与反查地址 → 「设为地理参照」写回设置草稿。
 * 城市取反查结果的 `city`，为空再 `district`，都为空时退回 [initialCity]（见 [resolvePickerCity]）。
 * 反查失败只影响地址文案，坐标仍可保存；关闭按钮 / 返回键直接回退，不修改设置。
 *
 * `TextureMapView` 只在 [AndroidView] 的 `factory` 里创建、`onRelease` 里 `onDestroy`，
 * 关闭即释放；缺少 `3dmap` 原生库的 ABI 上不创建地图，降级为 [UnsupportedMapPlaceholder]。
 */
@Composable
fun MapPickerDialog(
    initialCity: String,
    initialLatitude: Double?,
    initialLongitude: Double?,
    apiKey: String,
    onConfirm: (city: String, latitude: Double, longitude: Double) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = PaperTheme.colors
    val mapSupported = MapCapability.isSupported
    // 已有坐标时直接作为初始选中点：打开即看到 marker，也能原样确认或长按改点。
    var selection by remember {
        mutableStateOf(
            if (initialLatitude != null && initialLongitude != null) {
                LatLng(initialLatitude, initialLongitude)
            } else {
                null
            },
        )
    }
    var geocode by remember { mutableStateOf<MapGeocode?>(null) }
    var resolving by remember { mutableStateOf(false) }
    var resolveError by remember { mutableStateOf<String?>(null) }
    val client = remember { AmapWebClient() }

    // 选中点变化就重新反查；协程随弹窗关闭与选点切换自动取消，旧结果不会覆盖新结果。
    LaunchedEffect(selection, mapSupported) {
        val point = selection
        geocode = null
        resolveError = null
        if (point == null || !mapSupported) {
            resolving = false
            return@LaunchedEffect
        }
        resolving = true
        when (val outcome = client.reverseGeocode(apiKey, point.latitude, point.longitude)) {
            is MapOutcome.Success -> geocode = outcome.value
            is MapOutcome.Failed -> resolveError = outcome.message
        }
        resolving = false
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.paper),
        ) {
            if (!mapSupported) {
                UnsupportedMapPlaceholder(modifier = Modifier.fillMaxSize())
            } else {
                PickerMap(
                    initialCity = initialCity,
                    initialLatitude = initialLatitude,
                    initialLongitude = initialLongitude,
                    apiKey = apiKey,
                    selection = selection,
                    onSelect = { selection = it },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 36.dp, start = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "在地图上选点",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                )
            }

            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 36.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "关闭",
                        tint = colors.ink,
                    )
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(colors.paperElevated.copy(alpha = 0.94f))
                    .padding(horizontal = 20.dp, vertical = 16.dp),
            ) {
                if (!mapSupported) {
                    // 没有 3dmap 原生库时无法长按取点：只保留关闭，已有坐标原样不动。
                    Text(
                        text = "此设备不支持交互地图，无法长按选点",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.inkSecondary,
                    )
                    Text(
                        text = "可返回后手动填写城市；已保存的坐标不会被修改。",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkTertiary,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Spacer(Modifier.weight(1f))
                        PaperTextButton(
                            text = "关闭",
                            onClick = onDismiss,
                            color = colors.accent,
                        )
                    }
                } else {
                    Text(
                        text = selection
                            ?.let { formatPickerCoordinate(it.latitude, it.longitude) }
                            ?: MAP_PICKER_HINT,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.ink,
                    )
                    Text(
                        text = pickerStatusText(
                            hasSelection = selection != null,
                            resolving = resolving,
                            geocode = geocode,
                            resolveError = resolveError,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                    if (resolveError != null && selection != null && !resolving) {
                        Text(
                            text = resolveError.orEmpty(),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.inkTertiary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    if (selection != null && !resolving) {
                        Text(
                            text = "将保存城市：${resolvePickerCity(geocode, initialCity)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.inkTertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PaperTextButton(
                            text = "取消",
                            onClick = onDismiss,
                            color = colors.inkTertiary,
                        )
                        Spacer(Modifier.weight(1f))
                        PaperTextButton(
                            text = "设为地理参照",
                            onClick = {
                                val point = selection
                                if (point != null) {
                                    onConfirm(
                                        resolvePickerCity(geocode, initialCity),
                                        point.latitude,
                                        point.longitude,
                                    )
                                }
                            },
                            color = colors.accent,
                            enabled = selection != null,
                        )
                    }
                }
            }
        }
    }
}

/** 底部信息条的第二行：选中状态 → 解析中 → 失败 → 成功地址。 */
private fun pickerStatusText(
    hasSelection: Boolean,
    resolving: Boolean,
    geocode: MapGeocode?,
    resolveError: String?,
): String = when {
    !hasSelection -> MAP_PICKER_HINT
    resolving -> "正在解析地址…"
    resolveError != null -> "地址解析失败，仍可保存坐标"
    else -> geocode?.formattedAddress?.takeIf { it.isNotBlank() }
        ?: "未解析到详细地址，仍可保存坐标"
}

@Composable
private fun PickerMap(
    initialCity: String,
    initialLatitude: Double?,
    initialLongitude: Double?,
    apiKey: String,
    selection: LatLng?,
    onSelect: (LatLng) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PaperTheme.colors
    val client = remember { AmapWebClient() }
    // null 表示初始视野还在解析中（geocode 是网络请求），解析完成后再移动相机。
    var camera by remember {
        mutableStateOf(
            if (initialLatitude != null && initialLongitude != null) {
                PickerCamera(initialLatitude, initialLongitude, PICKER_POINT_ZOOM)
            } else {
                null
            },
        )
    }
    LaunchedEffect(Unit) {
        if (camera != null) return@LaunchedEffect
        camera = resolveInitialCamera(initialCity = initialCity, apiKey = apiKey, client = client)
    }
    val holder = remember { PickerMapHolder() }

    AndroidView(
        modifier = modifier.mapPaperRenderEffect(colors.isDark),
        factory = { context ->
            TextureMapView(context).apply {
                onCreate(null)
                map.uiSettings.isZoomControlsEnabled = true
                map.uiSettings.isMyLocationButtonEnabled = false
                // 长按取点：回调只更新选中点，marker 由下面的 update 同步。
                map.setOnMapLongClickListener { point -> onSelect(point) }
            }
        },
        update = { view ->
            val target = camera
            if (!holder.cameraApplied && target != null) {
                view.map.moveCamera(
                    CameraUpdateFactory.newLatLngZoom(
                        LatLng(target.latitude, target.longitude),
                        target.zoom,
                    ),
                )
                holder.cameraApplied = true
            }
            val point = selection
            val marker = holder.marker
            when {
                point == null -> {
                    marker?.remove()
                    holder.marker = null
                }

                marker == null -> {
                    holder.marker = view.map.addMarker(
                        MarkerOptions().position(point).title("地理参照"),
                    )
                }

                else -> marker.position = point
            }
        },
        onRelease = { view ->
            holder.marker = null
            view.onDestroy()
        },
    )
}

/**
 * 初始视野：城市名地理编码成功 → 城市中心（12 级）；Key 为空、城市名为空或请求失败 → 中国中心（4 级）。
 * 已有经纬度的情形在上层直接命中，不走这里。
 */
private suspend fun resolveInitialCamera(
    initialCity: String,
    apiKey: String,
    client: AmapWebClient,
): PickerCamera {
    val fallback = PickerCamera(CHINA_CENTER_LATITUDE, CHINA_CENTER_LONGITUDE, PICKER_CHINA_ZOOM)
    val city = initialCity.trim()
    if (city.isEmpty() || apiKey.isBlank()) return fallback
    return when (val outcome = client.geocode(apiKey, city)) {
        is MapOutcome.Success -> PickerCamera(
            latitude = outcome.value.latitude,
            longitude = outcome.value.longitude,
            zoom = PICKER_CITY_ZOOM,
        )

        is MapOutcome.Failed -> fallback
    }
}
