package com.paperchat.feature.chat

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.amap.api.maps.CameraUpdateFactory
import com.amap.api.maps.TextureMapView
import com.amap.api.maps.model.LatLng
import com.amap.api.maps.model.LatLngBounds
import com.amap.api.maps.model.MarkerOptions
import com.amap.api.maps.model.PolylineOptions
import com.paperchat.data.CitationEntity
import com.paperchat.network.map.AmapWebClient
import com.paperchat.network.map.MapPlace
import com.paperchat.network.map.RouteSnapshot
import com.paperchat.network.map.mapZoomForSpan
import com.paperchat.network.map.samplePolyline
import com.paperchat.ui.theme.PaperTheme
import kotlinx.serialization.json.Json

private const val TAG = "RouteCard"

// 与 PlaceCard 同为 84×62 dp 的缩略图，按 scale=2 拉 168×124 的原图，显示时不缩放。
private const val ROUTE_THUMBNAIL_WIDTH = 168
private const val ROUTE_THUMBNAIL_HEIGHT = 124

private val routeJsonCodec = Json { ignoreUnknownKeys = true }

internal fun CitationEntity.decodeRoute(): RouteSnapshot? {
    if (!isRoute) return null
    val raw = routeJson ?: return null
    return runCatching { routeJsonCodec.decodeFromString<RouteSnapshot>(raw) }.getOrNull()
}

@Composable
fun RouteCard(
    citation: CitationEntity,
    apiKey: String,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PaperTheme.colors
    val route = remember(citation.routeJson) { citation.decodeRoute() }
    val shape = RoundedCornerShape(12.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.washSubtle)
            .clickable(role = Role.Button, onClick = onOpen)
            .padding(horizontal = 11.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RouteThumbnail(citation = citation, route = route, apiKey = apiKey)

        Spacer(Modifier.width(10.dp))

        Column(Modifier.weight(1f)) {
            Text(
                text = "[${citation.idx}] ${citation.title}",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = route?.let { "${it.modeLabel} · ${it.summary}" }
                    ?: citation.snippet.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
            Text(
                text = "高德地图",
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 10.sp),
                color = colors.inkTertiary,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Icon(
            imageVector = Icons.Rounded.Place,
            contentDescription = null,
            tint = colors.accent,
            modifier = Modifier.size(18.dp),
        )
    }
}

/**
 * 路线卡左侧的静态图缩略图，尺寸 / 圆角 / 纸色滤镜与 `PlaceCard` 一致。
 *
 * 折线不足两个点、Key 未配置或图片加载失败时不留空白方块，改为纸色占位 +「地图不可用」。
 */
@Composable
private fun RouteThumbnail(
    citation: CitationEntity,
    route: RouteSnapshot?,
    apiKey: String,
) {
    val colors = PaperTheme.colors
    val points = remember(route?.polyline) { route?.points.orEmpty() }
    // 断网、Key 无效或折线不足两个点时不显示空图：同一块纸色区域上给一行小字。
    var thumbnailFailed by remember(citation.routeJson, apiKey) { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .size(width = 84.dp, height = 62.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(colors.washContent),
        contentAlignment = Alignment.Center,
    ) {
        if (route != null && points.size >= 2 && apiKey.isNotBlank() && !thumbnailFailed) {
            val url = remember(citation.routeJson, apiKey) {
                routeThumbnailUrl(
                    route = route,
                    points = points,
                    apiKey = apiKey,
                )
            }
            AsyncImage(
                model = url,
                contentDescription = "${citation.title} 路线缩略图",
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
}

/**
 * 缩略图地址：起终点两个标记 + 抽稀后的折线。
 *
 * `location` 取起终点中点；`zoom` 由起点、终点与抽稀点的包围盒跨度交给 `mapZoomForSpan`，
 * 这样绕行路线不会被裁掉。折线必须先抽稀，几百个原始点会让 URL 超出服务端可接受的长度。
 */
private fun routeThumbnailUrl(
    route: RouteSnapshot,
    points: List<Pair<Double, Double>>,
    apiKey: String,
): String {
    val sampled = samplePolyline(points)
    var minLatitude = minOf(route.originLatitude, route.destinationLatitude)
    var maxLatitude = maxOf(route.originLatitude, route.destinationLatitude)
    var minLongitude = minOf(route.originLongitude, route.destinationLongitude)
    var maxLongitude = maxOf(route.originLongitude, route.destinationLongitude)
    for ((longitude, latitude) in sampled) {
        if (longitude < minLongitude) minLongitude = longitude
        if (longitude > maxLongitude) maxLongitude = longitude
        if (latitude < minLatitude) minLatitude = latitude
        if (latitude > maxLatitude) maxLatitude = latitude
    }
    return AmapWebClient().staticMapUrl(
        apiKey = apiKey,
        latitude = (route.originLatitude + route.destinationLatitude) / 2,
        longitude = (route.originLongitude + route.destinationLongitude) / 2,
        zoom = mapZoomForSpan(
            latitudeSpan = maxLatitude - minLatitude,
            longitudeSpan = maxLongitude - minLongitude,
        ),
        width = ROUTE_THUMBNAIL_WIDTH,
        height = ROUTE_THUMBNAIL_HEIGHT,
        markers = listOf(route.origin, route.destination),
        paths = listOf(sampled),
    )
}

@Composable
fun RouteViewerDialog(
    citation: CitationEntity,
    apiKey: String,
    onDismiss: () -> Unit,
    onSaveSnapshot: (() -> Unit)? = null,
) {
    val colors = PaperTheme.colors
    val route = remember(citation.routeJson) { citation.decodeRoute() }
    val uriHandler = LocalUriHandler.current
    // x86_64 等缺少 3dmap 原生库的 ABI 上不创建 TextureMapView，避免 UnsatisfiedLinkError。
    val mapSupported = MapCapability.isSupported
    // 地图实例由 Dialog 持有：选中搜索结果后要移动相机。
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
            } else if (route != null && route.points.size >= 2) {
                RouteMap(
                    route = route,
                    mapState = mapState,
                    locatedPlace = locatedPlace,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(
                    text = "该路线没有可绘制的坐标",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.inkTertiary,
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            // FR-MAP-13：圆心取起终点中点；不支持交互地图或路线画不出来时不显示搜索框。
            if (mapSupported && route != null && route.points.size >= 2) {
                MapSearchOverlay(
                    apiKey = apiKey,
                    centerProvider = { routeSearchCenter(route) },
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
                Text(
                    text = citation.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                route?.let { snapshot ->
                    Text(
                        text = "${snapshot.modeLabel} · ${snapshot.summary}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkSecondary,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                    if (snapshot.stepLabels.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .heightIn(max = 132.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(top = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            snapshot.stepLabels.forEach { label ->
                                Text(
                                    text = "· $label",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.inkTertiary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.clickable(role = Role.Button) {
                            val url = citation.url
                            if (url.startsWith("https://uri.amap.com/")) uriHandler.openUri(url)
                        },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Spacer(Modifier.width(2.dp))
                        Text(
                            text = "在浏览器中查看路线",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.accent,
                        )
                    }
                    onSaveSnapshot?.let { save ->
                        Spacer(Modifier.width(20.dp))
                        Row(
                            modifier = Modifier.clickable(role = Role.Button, onClick = save),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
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
}

@Composable
private fun RouteMap(
    route: RouteSnapshot,
    mapState: MutableState<TextureMapView?>,
    locatedPlace: MapPlace?,
    modifier: Modifier = Modifier,
) {
    val colors = PaperTheme.colors
    val points = remember(route.polyline) { route.points }
    // 搜索结果的临时 marker：不动路线折线与起终点标记。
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
                    setOnMapLoadedListener { Log.i(TAG, "route loaded") }
                    val latLngs = points.map { LatLng(it.second, it.first) }
                    if (latLngs.size >= 2) {
                        addPolyline(
                            PolylineOptions()
                                .addAll(latLngs)
                                .width(10f)
                                .color(0xFF3E5C76.toInt()),
                        )
                    }
                    addMarker(
                        MarkerOptions()
                            .position(LatLng(route.originLatitude, route.originLongitude))
                            .title(route.originName),
                    )
                    addMarker(
                        MarkerOptions()
                            .position(LatLng(route.destinationLatitude, route.destinationLongitude))
                            .title(route.destinationName),
                    )
                    val builder = LatLngBounds.Builder()
                    latLngs.forEach { builder.include(it) }
                    builder.include(LatLng(route.originLatitude, route.originLongitude))
                    builder.include(LatLng(route.destinationLatitude, route.destinationLongitude))
                    runCatching {
                        moveCamera(
                            CameraUpdateFactory.newLatLngBounds(builder.build(), 96),
                        )
                    }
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
