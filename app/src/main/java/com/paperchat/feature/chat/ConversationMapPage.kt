package com.paperchat.feature.chat

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.amap.api.maps.AMap
import com.amap.api.maps.CameraUpdateFactory
import com.amap.api.maps.TextureMapView
import com.amap.api.maps.model.LatLng
import com.amap.api.maps.model.LatLngBounds
import com.amap.api.maps.model.MarkerOptions
import com.paperchat.data.CitationEntity
import com.paperchat.ui.theme.PaperTheme
import kotlinx.coroutines.delay

private const val TAG = "ConversationMap"

/** 单点没有可适配的跨度，用街道尺度（与地点查看器初始视野一致）。 */
private const val MAP_SINGLE_POINT_ZOOM = 15f

/** `newLatLngBounds` 的留白：避免贴边的 marker 被裁掉一半。 */
private const val MAP_BOUNDS_PADDING_PX = 96

/**
 * D-2：进入地图页后先铺纸色占位，延迟这么久再挂载 `TextureMapView`。
 *
 * `InkPageTransition` 在转场期间会同时渲染「旧页 + 新页」两层 content，同一个页面在两层之间
 * 搬家时 Compose 会把 `AndroidView` 判定为重建（旧实例 `onRelease`、新实例 `factory`），
 * 地图会闪一下并重新拉一遍瓦片（`docs/AMap-3DMap-Requirements.md` §12.3 实测记录）。
 * 页面覆盖转场在精简模式下约 264 ms（`InkTransitionDefaults.PageCoverDurationMillis` 480ms
 * × `MotionScale.REDUCED` 0.55），因此 350 ms 已经跨过转场：进入时只有一层 content，
 * 退出时残留的那一层还没到 350 ms 就被移出组合，不会创建第二个地图实例。
 */
internal const val MAP_MOUNT_DELAY_MILLIS = 350L

/**
 * 会话地图页上的一个标记。
 *
 * 同一坐标的多条来源合并成一条：[citation] 取最近一条消息里的来源（点击跳回它），
 * [sourceCount] 是被合并的条数，用于副标题「N 处来源」。
 */
internal data class ConversationMapPlace(
    val citation: CitationEntity,
    val sourceCount: Int,
)

/**
 * 过滤出可以上图的地点（纯函数，JVM 单测可直接跑）。
 *
 * - 只保留 [CitationEntity.isPlace] 且经纬度都齐全的来源，路线与网页来源不上图。
 * - 同一坐标（经纬度完全相等）合并成一条，保留**入参里最后出现**的那条，也就是最近消息里的来源；
 *   其余计入 `sourceCount`，顺序沿用该坐标首次出现的位置。
 *
 * [citations] 必须按消息先后排列（`ChatScreen` 用 `state.messages` 的顺序拼装），
 * 「最近」才有意义。
 */
internal fun placesForMap(citations: List<CitationEntity>): List<ConversationMapPlace> {
    val groups = LinkedHashMap<Pair<Double, Double>, MutableList<CitationEntity>>()
    citations.forEach { citation ->
        if (!citation.isPlace) return@forEach
        val latitude = citation.latitude ?: return@forEach
        val longitude = citation.longitude ?: return@forEach
        groups.getOrPut(latitude to longitude) { mutableListOf() }.add(citation)
    }
    return groups.values.map { group ->
        ConversationMapPlace(citation = group.last(), sourceCount = group.size)
    }
}

/**
 * 消息在对话列表里的下标：`headerCount` 是消息之前占用的条目数（空会话头部、省略提示等）。
 *
 * 目标消息不在列表里（例如已被历史裁剪）时返回 null，调用方应直接消费掉焦点请求，
 * 而不是让高亮一直悬着等一条永远不会出现的消息。
 */
internal fun messageListIndex(
    messageIds: List<String>,
    messageId: String,
    headerCount: Int,
): Int? {
    val position = messageIds.indexOf(messageId)
    return if (position < 0) null else headerCount + position
}

/** 顶栏返回按钮占位宽度：让标题在「返回 + 对称留白」之间真正居中。 */
private val MAP_TOP_BAR_SIDE = 48.dp

/**
 * FR-MAP-09 会话地图页（backlog C-5）。
 *
 * 把当前会话里所有带坐标的地点标在一张交互地图上；点标记回调 [onOpenPlace]，
 * 由 `ChatScreen` 切回对话页并把对应消息滚到眼前、展开来源并高亮。
 *
 * 原生地图只在 [AndroidView] 的 `factory` 里创建、`onRelease` 里 `onDestroy`，离开页面即释放；
 * 进入时按 D-2 延迟 [MAP_MOUNT_DELAY_MILLIS] 挂载，避开 `InkPageTransition` 的双层渲染。
 * 设备缺少 `3dmap` 原生库时整页降级为 [UnsupportedMapPlaceholder]，不创建任何原生 View。
 * 页面不套 `PaperAdaptivePage`：地图需要横向出血到纸面两边（全幅特例，见 PRD §4.4）。
 *
 * @param places 已经过 [placesForMap] 过滤与同坐标合并的地点
 * @param apiKey 与地点 / 路线查看器同一签名；原生地图由 manifest 里的
 *   `com.amap.api.v2.apikey` 初始化，Web Key 不参与渲染，留给后续「无原生库时改用静态图」的降级
 */
@Composable
internal fun ConversationMapPage(
    places: List<ConversationMapPlace>,
    @Suppress("UNUSED_PARAMETER") apiKey: String,
    onBack: () -> Unit,
    onOpenPlace: (messageId: String, citationIdx: Int) -> Unit,
) {
    val colors = PaperTheme.colors
    val mapSupported = MapCapability.isSupported

    Column(Modifier.fillMaxSize()) {
        PaperTopBar(
            start = {
                PaperIcon(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回",
                    onClick = onBack,
                )
            },
            center = {
                Column(Modifier.fillMaxWidth()) {
                    Text(
                        text = "会话地图",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (places.isEmpty()) {
                            "暂无地点"
                        } else {
                            "共 ${places.size} 个地点"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.inkTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            },
            end = { Spacer(Modifier.width(MAP_TOP_BAR_SIDE)) },
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                // 地图贴到导航栏上方就收住：左下角是高德的图钉水印与审图号，不能被系统栏压住。
                .navigationBarsPadding(),
        ) {
            when {
                places.isEmpty() -> ConversationMapEmptyState()
                !mapSupported -> UnsupportedMapPlaceholder()
                else -> ConversationMapHost(
                    places = places,
                    onOpenPlace = onOpenPlace,
                )
            }
        }
    }
}

@Composable
private fun ConversationMapEmptyState() {
    val colors = PaperTheme.colors
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.washSubtle),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "本会话还没有带坐标的地点",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.inkTertiary,
        )
    }
}

/**
 * D-2 的宿主：先渲染纸色占位，等 [MAP_MOUNT_DELAY_MILLIS] 之后再把地图挂进组合树。
 *
 * 状态只在这一个页面实例里有效，页面被移出组合（转场结束 / 返回对话）时连同地图一起销毁。
 */
@Composable
private fun ConversationMapHost(
    places: List<ConversationMapPlace>,
    onOpenPlace: (messageId: String, citationIdx: Int) -> Unit,
) {
    val colors = PaperTheme.colors
    var mounted by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        delay(MAP_MOUNT_DELAY_MILLIS)
        mounted = true
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (mounted) {
            ConversationMapView(places = places, onOpenPlace = onOpenPlace)
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.washSubtle),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "正在铺开地图…",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkTertiary,
                )
            }
        }
    }
}

@Composable
private fun ConversationMapView(
    places: List<ConversationMapPlace>,
    onOpenPlace: (messageId: String, citationIdx: Int) -> Unit,
) {
    val colors = PaperTheme.colors
    // 点击回调只在 factory 的监听器里读取，用 rememberUpdatedState 保证拿到的始终是最新闭包。
    val currentOpenPlace = rememberUpdatedState(onOpenPlace)

    AndroidView(
        modifier = Modifier
            .fillMaxSize()
            .mapPaperRenderEffect(colors.isDark),
        factory = { context ->
            val view = TextureMapView(context)
            view.onCreate(null)
            view.map.apply {
                setOnMapLoadedListener { Log.i(TAG, "map loaded") }
                uiSettings.isZoomControlsEnabled = true
                uiSettings.isMyLocationButtonEnabled = false
                places.forEach { place ->
                    val point = place.citation.mapPoint ?: return@forEach
                    addMarker(
                        MarkerOptions()
                            .position(point)
                            .title(place.citation.title)
                            .snippet(place.subtitle()),
                    )?.setObject(place.citation)
                }
                setOnMarkerClickListener { marker ->
                    val citation = marker?.getObject() as? CitationEntity
                    if (citation == null) {
                        false
                    } else {
                        currentOpenPlace.value(citation.messageId, citation.idx)
                        // 消费这次点击：不弹高德自带的信息窗，直接跳回消息。
                        true
                    }
                }
                fitCameraTo(places.mapNotNull { it.citation.mapPoint })
            }
            view
        },
        onRelease = { view ->
            // 离开地图页必须销毁原生地图，纹理与原生库不常驻消息列表。
            view.onDestroy()
        },
    )
}

/** 副标题：同坐标多条来源时显示「N 处来源」，否则退回地址。 */
private fun ConversationMapPlace.subtitle(): String? {
    if (sourceCount > 1) return "${sourceCount} 处来源"
    return citation.address?.takeIf { it.isNotBlank() }
}

private val CitationEntity.mapPoint: LatLng?
    get() {
        val lat = latitude ?: return null
        val lng = longitude ?: return null
        return LatLng(lat, lng)
    }

/** 单点落 15 级，多点用 `LatLngBounds` 适配全部标记；坐标非法时 `newLatLngBounds` 会抛异常，兜一层。 */
private fun AMap.fitCameraTo(points: List<LatLng>) {
    when {
        points.isEmpty() -> Unit
        points.size == 1 -> moveCamera(
            CameraUpdateFactory.newLatLngZoom(points.first(), MAP_SINGLE_POINT_ZOOM),
        )

        else -> {
            val builder = LatLngBounds.Builder()
            points.forEach { builder.include(it) }
            runCatching {
                moveCamera(CameraUpdateFactory.newLatLngBounds(builder.build(), MAP_BOUNDS_PADDING_PX))
            }
        }
    }
}
