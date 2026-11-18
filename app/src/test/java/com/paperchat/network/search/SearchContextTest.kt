package com.paperchat.network.search

import com.google.common.truth.Truth.assertThat
import com.paperchat.network.map.MapPlace
import org.junit.Test

class SearchContextTest {

    @Test
    fun placesAndWebShareOneIndexSpace() {
        val context = SearchContext()

        val web = context.register(
            listOf(
                SearchResult(
                    title = "网页结果",
                    url = "https://example.com/a",
                    snippet = "摘要",
                    provider = SearchKind.BOCHA,
                ),
            ),
        )
        val places = context.registerPlaces(
            listOf(MapPlace(id = "B001", name = "咖啡馆", latitude = 30.25, longitude = 120.14)),
        )

        assertThat(web.single().index).isEqualTo(1)
        assertThat(places.single().index).isEqualTo(2)
    }

    @Test
    fun duplicateUrlsAreNotNumberedTwice() {
        val context = SearchContext()
        val result = SearchResult(
            title = "标题",
            url = "https://example.com/a",
            snippet = "",
            provider = SearchKind.BOCHA,
        )

        val first = context.register(listOf(result))
        val second = context.register(listOf(result))

        assertThat(first).hasSize(1)
        assertThat(second).isEmpty()
    }

    @Test
    fun citedResolvesPlaceReference() {
        val context = SearchContext()
        context.registerPlaces(
            listOf(
                MapPlace(id = "B001", name = "咖啡馆", latitude = 30.25, longitude = 120.14),
                MapPlace(id = "B002", name = "书店", latitude = 30.26, longitude = 120.15),
            ),
        )

        val cited = context.cited("去 [2] 吧，[9] 不存在。")

        assertThat(cited).hasSize(1)
        assertThat(cited.single().index).isEqualTo(2)
        assertThat((cited.single().source as SourceItem.Place).place.name).isEqualTo("书店")
    }

    @Test
    fun formatRendersPlaceFields() {
        val context = SearchContext()
        val added = context.registerPlaces(
            listOf(
                MapPlace(
                    id = "B001",
                    name = "咖啡馆",
                    address = "西湖区某路1号",
                    latitude = 30.25,
                    longitude = 120.14,
                    distanceMeters = 103,
                ),
            ),
        )

        val text = context.format(added, maxChars = 4_000)

        assertThat(text).contains("[1] 咖啡馆")
        assertThat(text).contains("地址: 西湖区某路1号")
        assertThat(text).contains("坐标: 120.140000,30.250000")
        assertThat(text).contains("距离: 103 m")
        assertThat(text).contains("<search_results>")
    }

    @Test
    fun webResultStillRendersAsBefore() {
        val context = SearchContext()
        val added = context.register(
            listOf(
                SearchResult(
                    title = "标题",
                    url = "https://example.com/a",
                    snippet = "摘要内容",
                    provider = SearchKind.BOCHA,
                ),
            ),
        )

        val text = context.format(added, maxChars = 4_000)

        assertThat(text).contains("[1] 标题")
        assertThat(text).contains("URL: https://example.com/a")
        assertThat(text).contains("摘要: 摘要内容")
    }

    @Test
    fun citationParserIgnoresMarkdownLinksAndCode() {
        val indexes = CitationParser.indexes(
            "正文 [1] 和 [2](http://link) 和 `[3]` 以及\n```\n[4]\n```\n",
        )

        assertThat(indexes).containsExactly(1)
    }

    @Test
    fun placeSourceExposesDistanceInExcerpt() {
        val context = SearchContext()
        val added = context.registerPlaces(
            listOf(
                MapPlace(
                    id = "B001",
                    name = "咖啡馆",
                    address = "西湖区某路1号",
                    latitude = 30.25,
                    longitude = 120.14,
                    distanceMeters = 103,
                ),
            ),
        )

        val source = added.single().source
        assertThat(source.providerId).isEqualTo("amap")
        assertThat(source.excerpt).contains("西湖区某路1号")
        assertThat(source.excerpt).contains("103 m")
        assertThat(source.url).startsWith("https://uri.amap.com/marker")
    }

    @Test
    fun routeSourceSharesIndexWithPlacesAndWeb() {
        val context = SearchContext()
        context.register(
            listOf(
                SearchResult(
                    title = "网页",
                    url = "https://example.com/a",
                    snippet = "",
                    provider = SearchKind.BOCHA,
                ),
            ),
        )
        context.registerPlaces(
            listOf(MapPlace(id = "A", name = "起点", latitude = 30.25, longitude = 120.14)),
        )
        val route = context.registerRoute(sampleRoute())

        assertThat(route.single().index).isEqualTo(3)
        assertThat(route.single().source.title).isEqualTo("起点 → 终点")
        assertThat(route.single().source.excerpt).isEqualTo("驾车 · 8.6 km · 16 分钟")
    }

    @Test
    fun routeFormatListsStepsAndNeverUsesNativeScheme() {
        val context = SearchContext()
        val added = context.registerRoute(sampleRoute())

        val text = context.format(added, maxChars = 4_000)

        assertThat(text).contains("[1] 起点 → 终点")
        assertThat(text).contains("距离: 8.6 km")
        assertThat(text).contains("主要路段:")
        assertThat(text).contains("向东行驶")
        assertThat(text).doesNotContain("androidamap://")
        assertThat(text).doesNotContain("intent://")
    }

    @Test
    fun routeSnapshotRoundTripsThroughPolyline() {
        val route = sampleRoute()
        val snapshot = route

        assertThat(snapshot.points).hasSize(2)
        assertThat(snapshot.points.first().first).isEqualTo(120.14)
        assertThat(snapshot.points.first().second).isEqualTo(30.25)
        assertThat(snapshot.modeLabel).isEqualTo("驾车")
    }

    private fun sampleRoute() = com.paperchat.network.map.RouteSnapshot(
        originName = "起点",
        originLatitude = 30.25,
        originLongitude = 120.14,
        destinationName = "终点",
        destinationLatitude = 30.26,
        destinationLongitude = 120.15,
        distanceMeters = 8_561,
        durationSeconds = 1_019,
        mode = "car",
        polyline = "120.14,30.25;120.15,30.26",
        stepLabels = listOf("向东行驶 500 米"),
    )
}
