package com.paperchat.feature.chat

import android.util.Log
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.amap.api.maps.AMap
import com.amap.api.maps.CameraUpdateFactory
import com.amap.api.maps.TextureMapView
import com.amap.api.maps.model.LatLng
import com.amap.api.maps.model.MarkerOptions
import com.paperchat.data.CitationEntity
import com.paperchat.network.map.AmapWebClient
import com.paperchat.network.map.MapPlace
import com.paperchat.network.map.formatDistance
import com.paperchat.ui.theme.PaperTheme

private const val TAG = "PlaceCard"

/** 地点卡 / 路线卡缩略图取不到时的占位文案，两张卡片共用同一口径。 */
internal const val MAP_UNAVAILABLE = "地图不可用"

@Composable
fun PlaceCard(
    citation: CitationEntity,
    apiKey: String,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
) {
    val colors = PaperTheme.colors
    val uriHandler = LocalUriHandler.current
    val shape = RoundedCornerShape(12.dp)
    // 与来源行同一套高亮：wash 从 SUBTLE 提到 HIGHLIGHT，240ms 颜色过渡，不新造样式。
    val background by animateColorAsState(
        targetValue = if (highlighted) colors.washHighlight else colors.washSubtle,
        animationSpec = tween(240),
        label = "placeHighlight",
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(background)
            .clickable(role = Role.Button, onClick = onOpen)
            .padding(9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(width = 84.dp, height = 62.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(colors.washContent),
            contentAlignment = Alignment.Center,
        ) {
            val latitude = citation.latitude
            val longitude = citation.longitude
            // 断网、Key 无效或缺少坐标时不留空白方块：同一块纸色区域上给一行小字。
            var thumbnailFailed by remember(latitude, longitude, apiKey) { mutableStateOf(false) }
            if (latitude != null && longitude != null && apiKey.isNotBlank() && !thumbnailFailed) {
                val url = remember(latitude, longitude, apiKey) {
                    AmapWebClient().staticMapUrl(
                        apiKey = apiKey,
                        latitude = latitude,
                        longitude = longitude,
                        zoom = 15,
                        width = 168,
                        height = 124,
                        markers = listOf(
                            com.paperchat.network.map.MapPlace(
                                id = citation.id,
                                name = citation.title,
                                latitude = latitude,
                                longitude = longitude,
                            ),
                        ),
                    )
                }
                AsyncImage(
                    model = url,
                    contentDescription = "${citation.title} 位置缩略图",
                    contentScale = ContentScale.Crop,
                    colorFilter = paperColorFilter(colors.isDark),
                    onError = { thumbnailFailed = true },
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(
                    text = MAP_UNAVAILABLE,
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 10.sp),
                    color = colors.inkTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .semantics { contentDescription = MAP_UNAVAILABLE },
                )
            }
        }

        Spacer(Modifier.width(10.dp))

        Column(Modifier.weight(1f)) {
            Text(
                text = "[${citation.idx}] ${citation.title}",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val address = citation.address
            if (!address.isNullOrBlank()) {
                Text(
                    text = address,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 1.dp),
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 2.dp),
            ) {
                Text(
                    text = citation.domain ?: "高德地图",
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 10.sp),
                    color = colors.inkTertiary,
                )
                citation.distanceMeters?.let { distance ->
                    Text(
                        text = "· ${formatDistance(distance)}",
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 10.sp),
                        color = colors.inkTertiary,
                    )
                }
            }
        }

        IconButton(
            onClick = {
                val url = citation.url
                if (url.startsWith("https://uri.amap.com/")) uriHandler.openUri(url)
            },
        ) {
            Icon(
                imageVector = Icons.Rounded.Place,
                contentDescription = "在浏览器中查看 ${citation.title}",
                tint = colors.accent,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/**
 * 全屏地点详情层（FR-MAP-07）。
 *
 * 入参是地点自身的字段而不是 [CitationEntity]：来源区地点卡和正文 `map` 围栏地点卡
 * （`MdPlace`）共用这一个查看器，后者没有实体、也没有编号与来源概念。
 */
@Composable
fun PlaceViewerDialog(
    title: String,
    address: String?,
    latitude: Double?,
    longitude: Double?,
    distanceMeters: Int?,
    apiKey: String,
    onDismiss: () -> Unit,
    onSaveSnapshot: (() -> Unit)? = null,
) {
    val colors = PaperTheme.colors
    // x86_64 等缺少 3dmap 原生库的 ABI 上不创建 TextureMapView，避免 UnsatisfiedLinkError。
    val mapSupported = MapCapability.isSupported
    // 地图实例由 Dialog 持有：搜索框要读当前相机中心，选中结果后还要移动相机。
    val mapState = remember { mutableStateOf<TextureMapView?>(null) }
    var locatedPlace by remember { mutableStateOf<MapPlace?>(null) }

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
            } else if (latitude != null && longitude != null) {
                SettledMap(
                    latitude = latitude,
                    longitude = longitude,
                    title = title,
                    mapState = mapState,
                    locatedPlace = locatedPlace,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(
                    text = "该地点没有坐标",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.inkTertiary,
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            // FR-MAP-13：ABI 不支持交互地图或地点没有坐标时不显示搜索框（没有圆心可搜）。
            if (mapSupported && latitude != null && longitude != null) {
                MapSearchOverlay(
                    apiKey = apiKey,
                    centerProvider = {
                        mapState.value.cameraCenterOrNull() ?: (latitude to longitude)
                    },
                    onPick = { place ->
                        locatedPlace = place
                        mapState.value.moveCameraTo(
                            latitude = place.latitude,
                            longitude = place.longitude,
                            zoom = SEARCH_RESULT_ZOOM,
                        )
                    },
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(top = 36.dp, start = 12.dp, end = 56.dp),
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
                // 搜索只是辅助定位：信息条仍以原地点为准，只在顶部追加一行「已定位」。
                locatedPlace?.let { place ->
                    Text(
                        text = "已定位：${place.name}",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                address?.takeIf { it.isNotBlank() }?.let { value ->
                    Text(
                        text = value,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                Text(
                    text = buildString {
                        append("高德地图")
                        distanceMeters?.let { append(" · ${formatDistance(it)}") }
                    },
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 10.sp),
                    color = colors.inkTertiary,
                    modifier = Modifier.padding(top = 4.dp),
                )
                onSaveSnapshot?.let { save ->
                    Row(
                        modifier = Modifier
                            .padding(top = 8.dp)
                            .clickable(role = Role.Button, onClick = save),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Spacer(Modifier.width(2.dp))
                        Text(
                            text = "保存为附件",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.accent,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettledMap(
    latitude: Double,
    longitude: Double,
    title: String,
    mapState: MutableState<TextureMapView?>,
    locatedPlace: MapPlace?,
    modifier: Modifier = Modifier,
) {
    val colors = PaperTheme.colors
    // 搜索结果的 marker 与原始地点 marker 分开：搜索只做辅助定位，不覆盖原地点。
    val locatedMarker = remember { SearchMarkerHolder() }
    Box(modifier = modifier.background(colors.washSubtle)) {
        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                .mapPaperRenderEffect(colors.isDark),
            factory = { context ->
                val view = TextureMapView(context)
                view.onCreate(null)
                view.map.apply {
                    setOnMapLoadedListener { Log.i(TAG, "map loaded") }
                    addMarker(
                        MarkerOptions()
                            .position(LatLng(latitude, longitude))
                            .title(title),
                    )
                    moveCamera(
                        CameraUpdateFactory.newLatLngZoom(LatLng(latitude, longitude), 16f),
                    )
                    uiSettings.isZoomControlsEnabled = true
                    uiSettings.isMyLocationButtonEnabled = false
                }
                mapState.value = view
                view
            },
            update = { view -> locatedMarker.sync(view.map, locatedPlace) },
            onRelease = { view ->
                locatedMarker.marker = null
                mapState.value = null
                view.onDestroy()
            },
        )
    }
}

@Composable
internal fun Modifier.mapPaperRenderEffect(isDark: Boolean): Modifier {
    val filter = remember(isDark) {
        val saturation = android.graphics.ColorMatrix().apply {
            setSaturation(if (isDark) 0.45f else 0.34f)
        }
        val warm = android.graphics.ColorMatrix(
            floatArrayOf(
                1.00f, 0f, 0f, 0f, if (isDark) -8f else 10f,
                0f, 0.985f, 0f, 0f, if (isDark) -6f else 5f,
                0f, 0f, 0.955f, 0f, if (isDark) -4f else -8f,
                0f, 0f, 0f, 1f, 0f,
            ),
        )
        saturation.postConcat(warm)
        android.graphics.ColorMatrixColorFilter(saturation)
    }
    return this.graphicsLayer {
        renderEffect = android.graphics.RenderEffect
            .createColorFilterEffect(filter)
            .asComposeRenderEffect()
    }
}

/** 缩略图的纸色滤镜：降饱和 + 暖色偏移；地点卡与路线卡共用。 */
internal fun paperColorFilter(isDark: Boolean): ColorFilter {
    val matrix = if (isDark) {
        ColorMatrix().apply {
            setToSaturation(0.55f)
            timesAssign(
                ColorMatrix(
                    floatArrayOf(
                        0.92f, 0f, 0f, 0f, -18f,
                        0f, 0.92f, 0f, 0f, -18f,
                        0f, 0f, 0.94f, 0f, -14f,
                        0f, 0f, 0f, 0.72f, 0f,
                    ),
                ),
            )
        }
    } else {
        ColorMatrix().apply {
            setToSaturation(0.42f)
            timesAssign(
                ColorMatrix(
                    floatArrayOf(
                        1.02f, 0f, 0f, 0f, 6f,
                        0f, 0.98f, 0f, 0f, 2f,
                        0f, 0f, 0.92f, 0f, -6f,
                        0f, 0f, 0f, 0.92f, 0f,
                    ),
                ),
            )
        }
    }
    return ColorFilter.colorMatrix(matrix)
}
