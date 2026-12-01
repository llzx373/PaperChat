package com.paperchat.ui.markdown

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.paperchat.BuildConfig
import com.paperchat.feature.chat.MAP_UNAVAILABLE
import com.paperchat.feature.chat.paperColorFilter
import com.paperchat.network.map.AmapWebClient
import com.paperchat.network.map.MapPlace
import com.paperchat.network.map.formatCoordinate
import com.paperchat.network.map.formatDistance
import com.paperchat.ui.theme.PaperTheme

/** 正文地点卡根节点的测试标记；卡片的点击动作挂在根节点上，不在内部 Text 上。 */
internal const val INLINE_PLACE_CARD_TAG = "inline-place-card"

/**
 * 正文内联地点卡（FR-MAP-08）：模型输出 ```map 围栏时，正文里渲染成这张卡而不是代码块。
 *
 * 视觉沿用来源区 `PlaceCard`：84×62 缩略图、名称、地址、坐标或距离、外链图钉。
 * 数据来自围栏里的 JSON（[MdPlace]），不依赖任何持久化实体，因此没有编号、没有「来源」概念。
 *
 * 点击分两条路：有坐标且上游提供了 [LocalMarkdownPlaceOpener] 时打开与来源区同一个全屏
 * 交互地图；否则退回高德网页（没有坐标时卡片只显示文字，不可点击也不报错）。
 */
@Composable
fun InlinePlaceCard(
    place: MdPlace,
    modifier: Modifier = Modifier,
    apiKey: String = BuildConfig.AMAP_WEB_KEY,
) {
    val colors = PaperTheme.colors
    val uriHandler = LocalUriHandler.current
    val mapOpener = LocalMarkdownPlaceOpener.current
    val webUri = remember(place) { inlinePlaceUri(place) }
    // key 用 Boolean 而不是 lambda 本身：上游每次重组都会新建闭包，用闭包做 key 会白算。
    val mapAvailable = mapOpener != null
    val cardTarget = remember(place, mapAvailable) {
        inlinePlaceTarget(place, mapAvailable = mapAvailable)
    }
    val onCardClick: (() -> Unit)? = when (val target = cardTarget) {
        InlinePlaceTarget.Map -> mapOpener?.let { opener -> { opener(place) } }
        is InlinePlaceTarget.Web -> ({ uriHandler.openUri(target.url) })
        InlinePlaceTarget.None -> null
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.washSubtle)
            .then(
                if (onCardClick == null) {
                    Modifier
                } else {
                    Modifier.clickable(role = Role.Button) { onCardClick() }
                },
            )
            .testTag(INLINE_PLACE_CARD_TAG)
            .padding(9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        InlinePlaceThumbnail(place = place, apiKey = apiKey)

        Spacer(Modifier.width(10.dp))

        Column(Modifier.weight(1f)) {
            Text(
                text = place.name,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (place.address.isNotBlank()) {
                Text(
                    text = place.address,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 1.dp),
                )
            }
            inlinePlaceFootnote(place)?.let { footnote ->
                Text(
                    text = footnote,
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 10.sp),
                    color = colors.inkTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }

        // 图钉始终是「在浏览器中查看」，与来源区 PlaceCard 口径一致；卡片主体才走全屏地图。
        if (webUri != null) {
            IconButton(onClick = { uriHandler.openUri(webUri) }) {
                Icon(
                    imageVector = Icons.Rounded.Place,
                    contentDescription = "在浏览器中查看 ${place.name}",
                    tint = colors.accent,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/**
 * 正文地点卡点击后去往哪里。
 *
 * [Map] 需要坐标 + 上游提供地图入口；[Web] 是有坐标但没有地图入口时的高德网页兜底；
 * [None] 表示没有坐标，卡片只显示文字。
 */
internal sealed interface InlinePlaceTarget {
    data object Map : InlinePlaceTarget
    data class Web(val url: String) : InlinePlaceTarget
    data object None : InlinePlaceTarget
}

/**
 * 决定正文地点卡的点击目标：地图优先，其次高德网页，都没有则不可点。
 *
 * 抽成纯函数是为了在单测里锁定优先级——「有坐标却点不动」和「该开地图却跳浏览器」
 * 都是这张卡曾经出过的问题。
 */
internal fun inlinePlaceTarget(place: MdPlace, mapAvailable: Boolean): InlinePlaceTarget {
    if (place.latitude == null || place.longitude == null) return InlinePlaceTarget.None
    if (mapAvailable) return InlinePlaceTarget.Map
    val url = inlinePlaceUri(place) ?: return InlinePlaceTarget.None
    return InlinePlaceTarget.Web(url)
}

/**
 * 高德地点页地址；没有坐标时返回 null（此时卡片只显示文字，不报错也不可点）。
 *
 * 复用 [MapPlace.url] 的拼接与转义，保证与来源区地点卡、导出链接完全同一口径，
 * 并用 [isSafeWebUrl] 兜住 scheme：只允许 http / https。
 */
internal fun inlinePlaceUri(place: MdPlace): String? {
    val latitude = place.latitude ?: return null
    val longitude = place.longitude ?: return null
    val url = MapPlace(
        id = "",
        name = place.name,
        address = place.address,
        latitude = latitude,
        longitude = longitude,
    ).url
    return url.takeIf(::isSafeWebUrl)
}

/** 底行：有距离显示距离，否则显示坐标；两者都没有时整行省略。 */
internal fun inlinePlaceFootnote(place: MdPlace): String? {
    place.distanceMeters?.let { return "距离 ${formatDistance(it)}" }
    val latitude = place.latitude ?: return null
    val longitude = place.longitude ?: return null
    return formatCoordinate(longitude, latitude)
}

@Composable
private fun InlinePlaceThumbnail(place: MdPlace, apiKey: String) {
    val colors = PaperTheme.colors
    val latitude = place.latitude
    val longitude = place.longitude
    // 断网、Key 无效或缺少坐标时不留空白方块：同一块纸色区域上给一行小字（与 PlaceCard 同口径）。
    var thumbnailFailed by remember(latitude, longitude, apiKey) { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .size(width = 84.dp, height = 62.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(colors.washContent),
        contentAlignment = Alignment.Center,
    ) {
        if (latitude != null && longitude != null && apiKey.isNotBlank() && !thumbnailFailed) {
            val url = remember(latitude, longitude, apiKey, place.name) {
                AmapWebClient().staticMapUrl(
                    apiKey = apiKey,
                    latitude = latitude,
                    longitude = longitude,
                    zoom = 15,
                    width = 168,
                    height = 124,
                    markers = listOf(
                        MapPlace(
                            id = place.name,
                            name = place.name,
                            address = place.address,
                            latitude = latitude,
                            longitude = longitude,
                        ),
                    ),
                )
            }
            AsyncImage(
                model = url,
                contentDescription = "${place.name} 位置缩略图",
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
