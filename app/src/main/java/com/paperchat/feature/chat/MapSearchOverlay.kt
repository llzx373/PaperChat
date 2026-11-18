package com.paperchat.feature.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.amap.api.maps.AMap
import com.amap.api.maps.CameraUpdateFactory
import com.amap.api.maps.TextureMapView
import com.amap.api.maps.model.BitmapDescriptorFactory
import com.amap.api.maps.model.LatLng
import com.amap.api.maps.model.Marker
import com.amap.api.maps.model.MarkerOptions
import com.paperchat.network.map.AmapWebClient
import com.paperchat.network.map.MapOutcome
import com.paperchat.network.map.MapPlace
import com.paperchat.ui.theme.PaperTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** 搜索框占位与各类结果文案，地点 / 路线两个查看器共用同一口径。 */
internal const val MAP_SEARCH_PLACEHOLDER = "搜索附近地点"
internal const val MAP_SEARCHING = "正在搜索…"
internal const val MAP_SEARCH_EMPTY = "附近没有找到地点"

/** 搜索结果的 marker 标题，与查看器原有的地点 / 起终点 marker 区分开。 */
internal const val MAP_SEARCH_MARKER_TITLE = "搜索结果"

/** 选中搜索结果后相机落到该点的缩放级别（街道尺度，与地点查看器初始视野一致）。 */
internal const val SEARCH_RESULT_ZOOM = 16f

/** 搜索请求的可变句柄：只在下一次提交时读写，不需要触发重组。 */
private class SearchRequest {
    var job: Job? = null
    var sequence: Int = 0
}

/**
 * FR-MAP-13 全屏地图内的 POI 搜索框（backlog C-7）。
 *
 * 以 [centerProvider] 给出的地图中心为圆心，半径 3 km、最多 5 条，走
 * [AmapWebClient.searchAround]；结果覆盖在地图上方，点一条回调 [onPick] 并收起列表。
 * 进入地图页不自动聚焦（不弹键盘），IME 动作用「搜索」；提交新关键词时取消上一次请求，
 * 旧结果不会覆盖新结果。失败只把 [MapOutcome.Failed.message] 显示在列表位置，不弹 Toast。
 *
 * 只服务于查看器：不改 `map_search` 工具行为、不申请定位权限；ABI 不支持交互地图时
 * 由宿主决定不渲染本组件。
 */
@Composable
internal fun MapSearchOverlay(
    apiKey: String,
    centerProvider: () -> Pair<Double, Double>,
    onPick: (MapPlace) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PaperTheme.colors
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val client = remember { AmapWebClient() }
    val request = remember { SearchRequest() }

    var keyword by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<MapPlace>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    var searched by remember { mutableStateOf(false) }

    fun submit() {
        val keywords = keyword.trim()
        if (keywords.isEmpty()) return
        keyboard?.hide()
        request.job?.cancel()
        request.sequence += 1
        val token = request.sequence
        searching = true
        failure = null
        results = emptyList()
        searched = false
        request.job = scope.launch {
            val center = centerProvider()
            val outcome = client.searchAround(
                apiKey = apiKey,
                latitude = center.first,
                longitude = center.second,
                radiusMeters = MAP_SEARCH_RADIUS_METERS,
                keywords = keywords,
                count = MAP_SEARCH_RESULT_COUNT,
            )
            // 期间又提交了新的关键词：丢弃旧结果，不覆盖新请求的状态。
            if (token != request.sequence) return@launch
            when (outcome) {
                is MapOutcome.Success -> results = outcome.value.take(MAP_SEARCH_RESULT_COUNT)
                is MapOutcome.Failed -> failure = outcome.message
            }
            searched = true
            searching = false
        }
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(colors.paperElevated.copy(alpha = 0.94f))
                .padding(start = 10.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = colors.inkTertiary,
                modifier = Modifier.size(16.dp),
            )
            BasicTextField(
                value = keyword,
                onValueChange = { keyword = it },
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp, vertical = 12.dp),
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.ink),
                cursorBrush = SolidColor(colors.accent),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit() }),
                decorationBox = { innerTextField ->
                    Box {
                        if (keyword.isEmpty()) {
                            Text(
                                text = MAP_SEARCH_PLACEHOLDER,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.inkTertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        innerTextField()
                    }
                },
            )
            if (keyword.isNotBlank()) {
                PaperTextButton(
                    text = "搜索",
                    onClick = { submit() },
                    color = colors.accent,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }

        if (searching || failure != null || searched) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.paperElevated.copy(alpha = 0.94f))
                    .padding(vertical = 4.dp),
            ) {
                when {
                    searching -> SearchStatusText(text = MAP_SEARCHING)
                    failure != null -> SearchStatusText(text = failure.orEmpty())
                    results.isEmpty() -> SearchStatusText(text = MAP_SEARCH_EMPTY)
                    else -> results.forEach { place ->
                        SearchResultRow(
                            place = place,
                            onClick = {
                                onPick(place)
                                // 收起列表，保留关键词，方便再点同一条或改词重搜。
                                results = emptyList()
                                searched = false
                                failure = null
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchStatusText(text: String) {
    val colors = PaperTheme.colors
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = colors.inkSecondary,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

@Composable
private fun SearchResultRow(
    place: MapPlace,
    onClick: () -> Unit,
) {
    val colors = PaperTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(
            text = place.name,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = searchResultSubtitle(place),
            style = MaterialTheme.typography.bodySmall,
            color = colors.inkSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 1.dp),
        )
    }
}

/**
 * 搜索结果 marker 的句柄：只在 [androidx.compose.ui.viewinterop.AndroidView] 的 `update`
 * 与 `onRelease` 里读写，不需要触发重组，因此不放 Compose 状态。
 */
internal class SearchMarkerHolder {
    var marker: Marker? = null
}

/**
 * 同步搜索结果 marker：没有选中点时移除，首次选中时新建（蓝色 + 标题「搜索结果」，
 * 与查看器原有的地点 / 起终点 marker 区分），之后只移动位置。
 */
internal fun SearchMarkerHolder.sync(map: AMap, place: MapPlace?) {
    val current = marker
    when {
        place == null -> {
            current?.remove()
            marker = null
        }

        current == null -> marker = map.addMarker(
            MarkerOptions()
                .position(LatLng(place.latitude, place.longitude))
                .title(MAP_SEARCH_MARKER_TITLE)
                .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_AZURE)),
        )

        else -> current.position = LatLng(place.latitude, place.longitude)
    }
}

/** 读取交互地图当前相机中心；地图尚未创建或已销毁时返回 null，由调用方回退到固定坐标。 */
internal fun TextureMapView?.cameraCenterOrNull(): Pair<Double, Double>? = runCatching {
    this?.map?.cameraPosition?.target
}.getOrNull()?.let { target -> target.latitude to target.longitude }

/** 把相机移动到指定点；地图尚未创建或已销毁时静默忽略。 */
internal fun TextureMapView?.moveCameraTo(latitude: Double, longitude: Double, zoom: Float) {
    runCatching {
        this?.map?.moveCamera(
            CameraUpdateFactory.newLatLngZoom(LatLng(latitude, longitude), zoom),
        )
    }
}
