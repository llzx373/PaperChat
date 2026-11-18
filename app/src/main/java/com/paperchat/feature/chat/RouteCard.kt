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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.amap.api.maps.CameraUpdateFactory
import com.amap.api.maps.TextureMapView
import com.amap.api.maps.model.LatLng
import com.amap.api.maps.model.LatLngBounds
import com.amap.api.maps.model.MarkerOptions
import com.amap.api.maps.model.PolylineOptions
import com.paperchat.data.CitationEntity
import com.paperchat.network.map.RouteSnapshot
import com.paperchat.ui.theme.PaperTheme
import kotlinx.serialization.json.Json

private const val TAG = "RouteCard"
private val routeJsonCodec = Json { ignoreUnknownKeys = true }

internal fun CitationEntity.decodeRoute(): RouteSnapshot? {
    if (!isRoute) return null
    val raw = routeJson ?: return null
    return runCatching { routeJsonCodec.decodeFromString<RouteSnapshot>(raw) }.getOrNull()
}

@Composable
fun RouteCard(
    citation: CitationEntity,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PaperTheme.colors
    val route = remember(citation.routeJson) { citation.decodeRoute() }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.washSubtle)
            .clickable(role = Role.Button, onClick = onOpen)
            .padding(horizontal = 11.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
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

@Composable
fun RouteViewerDialog(
    citation: CitationEntity,
    onDismiss: () -> Unit,
    onSaveSnapshot: (() -> Unit)? = null,
) {
    val colors = PaperTheme.colors
    val route = remember(citation.routeJson) { citation.decodeRoute() }
    val uriHandler = LocalUriHandler.current
    // x86_64 等缺少 3dmap 原生库的 ABI 上不创建 TextureMapView，避免 UnsatisfiedLinkError。
    val mapSupported = MapCapability.isSupported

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
                RouteMap(route = route, modifier = Modifier.fillMaxSize())
            } else {
                Text(
                    text = "该路线没有可绘制的坐标",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.inkTertiary,
                    modifier = Modifier.align(Alignment.Center),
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
    modifier: Modifier = Modifier,
) {
    val colors = PaperTheme.colors
    val points = remember(route.polyline) { route.points }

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
                view
            },
            onRelease = { view -> view.onDestroy() },
        )
    }
}
