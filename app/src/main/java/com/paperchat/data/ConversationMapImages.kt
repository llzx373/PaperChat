package com.paperchat.data

import com.paperchat.network.map.AmapWebClient
import com.paperchat.network.map.MapOutcome
import com.paperchat.network.map.MapPlace
import com.paperchat.network.map.RouteSnapshot
import com.paperchat.network.map.mapZoomForSpan
import com.paperchat.network.map.samplePolyline
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

/** 会话包里的一张地图静态图：来源 citation、zip 内 entry 名与图片字节。 */
data class MapExportImage(
    val citationId: String,
    val entryName: String,
    val bytes: ByteArray,
)

/**
 * 把会话里的地点 / 路线来源渲染成静态地图图片，供「导出会话包」内嵌（FR-MAP-16 / backlog C-8）。
 *
 * 约束：
 * - 只处理 [CitationEntity.isPlace]（必须有经纬度）与 [CitationEntity.isRoute]（`routeJson` 能解出
 *   [RouteSnapshot]），按 `idx` 排序，最多 [MAX_IMAGES] 张；
 * - 地点单标记、`zoom = 15`；路线标起终点、折线先 [samplePolyline] 抽稀，中心取起终点中点、
 *   `zoom` 由 [mapZoomForSpan] 按跨度算；
 * - Key 为空直接返回空列表；单张失败（HTTP 错误、非图片响应、网络异常、超时）、路线解析失败都只跳过该张，
 *   不抛出，整次导出照常完成（退化为纯文本来源行）；
 * - entry 名形如 `maps/001-西湖.jpg`，编号只按成功出图的顺序连续排列。
 */
object ConversationMapImages {
    const val MAX_IMAGES = 20

    /** 导出图按 480×360（`scale=2`，实际 960×720）出图，够看清地名又不至于把 zip 撑大。 */
    const val IMAGE_WIDTH = 480
    const val IMAGE_HEIGHT = 360

    /** 地点导出的固定 zoom，与地图快照的 16 略有区别：导出图块更小，15 能多带一点周边。 */
    const val PLACE_ZOOM = 15

    internal const val MAX_TITLE_LENGTH = 40
    internal const val ENTRY_DIRECTORY = "maps"

    private const val FALLBACK_TITLE = "地图"

    private val json = Json { ignoreUnknownKeys = true }
    private val IMAGE_EXTENSION_PATTERN = Regex("\\.(jpe?g|png|webp)$", RegexOption.IGNORE_CASE)

    suspend fun render(
        citations: List<CitationEntity>,
        apiKey: String,
        client: AmapWebClient,
    ): List<MapExportImage> {
        if (apiKey.isBlank()) return emptyList()

        val targets = citations
            .mapNotNull { citation -> targetOf(citation) }
            .sortedWith(compareBy({ it.idx }, { it.citationId }))
            .take(MAX_IMAGES)

        val images = mutableListOf<MapExportImage>()
        for (target in targets) {
            val bytes = try {
                target.load(apiKey, client)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                null
            } ?: continue
            images += MapExportImage(
                citationId = target.citationId,
                entryName = entryName(index = images.size + 1, title = target.title),
                bytes = bytes,
            )
        }
        return images
    }

    /** `maps/001-<安全标题>.jpg`：序号按成功张数递增，标题截断到 [MAX_TITLE_LENGTH]。 */
    internal fun entryName(index: Int, title: String): String {
        val prefix = index.toString().padStart(3, '0')
        return "$ENTRY_DIRECTORY/$prefix-${labelFor(title)}.jpg"
    }

    /** 标题先去掉可能自带的图片后缀，再复用附件那套清洗规则，空标题用「地图」。 */
    private fun labelFor(title: String): String {
        val stripped = title.trim().replace(IMAGE_EXTENSION_PATTERN, "")
        return sanitizeExportName(stripped, FALLBACK_TITLE, MAX_TITLE_LENGTH)
    }

    private fun targetOf(citation: CitationEntity): MapTarget? = when {
        citation.isPlace -> {
            val latitude = citation.latitude
            val longitude = citation.longitude
            if (latitude == null || longitude == null || !latitude.isFinite() || !longitude.isFinite()) {
                null
            } else {
                PlaceTarget(
                    citationId = citation.id,
                    idx = citation.idx,
                    title = citation.title,
                    latitude = latitude,
                    longitude = longitude,
                )
            }
        }

        citation.isRoute -> citation.routeSnapshot()?.let { snapshot ->
            RouteTarget(
                citationId = citation.id,
                idx = citation.idx,
                title = citation.title,
                snapshot = snapshot,
            )
        }

        else -> null
    }

    private fun CitationEntity.routeSnapshot(): RouteSnapshot? {
        val raw = routeJson?.takeIf { it.isNotBlank() } ?: return null
        return runCatching { json.decodeFromString<RouteSnapshot>(raw) }.getOrNull()
    }
}

private sealed interface MapTarget {
    val citationId: String
    val idx: Int
    val title: String

    /** 出图；失败返回 null（调用方跳过该张，不影响其余图片与导出）。 */
    suspend fun load(apiKey: String, client: AmapWebClient): ByteArray?
}

private class PlaceTarget(
    override val citationId: String,
    override val idx: Int,
    override val title: String,
    private val latitude: Double,
    private val longitude: Double,
) : MapTarget {
    override suspend fun load(apiKey: String, client: AmapWebClient): ByteArray? = client.staticMapBytes(
        apiKey = apiKey,
        latitude = latitude,
        longitude = longitude,
        zoom = ConversationMapImages.PLACE_ZOOM,
        width = ConversationMapImages.IMAGE_WIDTH,
        height = ConversationMapImages.IMAGE_HEIGHT,
        markers = listOf(
            MapPlace(
                id = citationId,
                name = title,
                latitude = latitude,
                longitude = longitude,
            ),
        ),
    ).bytesOrNull()
}

private class RouteTarget(
    override val citationId: String,
    override val idx: Int,
    override val title: String,
    private val snapshot: RouteSnapshot,
) : MapTarget {
    override suspend fun load(apiKey: String, client: AmapWebClient): ByteArray? {
        val origin = snapshot.origin
        val destination = snapshot.destination
        if (!origin.isExportable() || !destination.isExportable()) return null
        return client.staticMapBytes(
            apiKey = apiKey,
            latitude = (origin.latitude + destination.latitude) / 2,
            longitude = (origin.longitude + destination.longitude) / 2,
            zoom = mapZoomForSpan(
                latitudeSpan = origin.latitude - destination.latitude,
                longitudeSpan = origin.longitude - destination.longitude,
            ),
            width = ConversationMapImages.IMAGE_WIDTH,
            height = ConversationMapImages.IMAGE_HEIGHT,
            markers = listOf(origin, destination),
            // 原始折线常有几百个点，抽稀后再拼 paths，避免 URL 超长。
            paths = listOf(samplePolyline(snapshot.points)),
        ).bytesOrNull()
    }

    private fun MapPlace.isExportable(): Boolean =
        latitude.isFinite() && longitude.isFinite()
}

private fun MapOutcome<ByteArray>.bytesOrNull(): ByteArray? = when (this) {
    is MapOutcome.Success -> value.takeIf { it.isNotEmpty() }
    is MapOutcome.Failed -> null
}
