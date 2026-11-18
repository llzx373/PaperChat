package com.paperchat.data

import com.google.common.truth.Truth.assertThat
import com.paperchat.network.map.AmapWebClient
import com.paperchat.network.map.mapZoomForSpan
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Test

class ConversationMapImagesTest {

    private lateinit var server: MockWebServer
    private lateinit var client: AmapWebClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = AmapWebClient(OkHttpClient(), baseUrl = server.url("/").toString().trimEnd('/'))
    }

    @After
    fun tearDown() {
        server.close()
    }

    @Test
    fun blankKeySkipsRenderingWithoutRequests() = runBlocking {
        val images = ConversationMapImages.render(
            citations = listOf(place(idx = 1, title = "西湖")),
            apiKey = "",
            client = client,
        )

        assertThat(images).isEmpty()
        assertThat(server.requestCount).isEqualTo(0)
    }

    @Test
    fun skipsPlaceWithoutCoordinateWebCitationAndBrokenRoute() = runBlocking {
        server.enqueue(imageResponse("img-place"))
        val citations = listOf(
            place(idx = 1, id = "no-coordinate", title = "缺坐标", latitude = null, longitude = null),
            CitationEntity(
                id = "web",
                messageId = "message",
                idx = 2,
                title = "网页",
                url = "https://example.com",
                domain = "example.com",
                snippet = null,
                provider = "deepseek",
            ),
            route(idx = 3, id = "broken-route", routeJson = "{not json"),
            route(idx = 4, id = "blank-route", routeJson = "  "),
            place(idx = 5, id = "place", title = "西湖"),
        )

        val images = ConversationMapImages.render(citations, apiKey = "web-key", client = client)

        assertThat(images).hasSize(1)
        assertThat(images.single().citationId).isEqualTo("place")
        assertThat(images.single().entryName).isEqualTo("maps/001-西湖.jpg")
        assertThat(server.requestCount).isEqualTo(1)
        val request = server.takeRequest()
        assertThat(request.url.encodedPath).isEqualTo("/v3/staticmap")
        assertThat(request.url.queryParameter("zoom")).isEqualTo("15")
        assertThat(request.url.queryParameter("size")).isEqualTo("480*360")
        assertThat(request.url.queryParameter("markers")).contains("120.14,30.25")
    }

    @Test
    fun namesEntriesSequentiallyAndSanitizesTitles() = runBlocking {
        server.enqueue(imageResponse("img-1"))
        server.enqueue(imageResponse("img-2"))
        server.enqueue(imageResponse("img-3"))
        val citations = listOf(
            place(idx = 1, id = "first", title = "图(1)[终].jpg"),
            place(idx = 2, id = "second", title = "   "),
            place(idx = 3, id = "third", title = "a/b:c*d"),
        )

        val images = ConversationMapImages.render(citations, apiKey = "web-key", client = client)

        assertThat(images.map { it.entryName }).containsExactly(
            "maps/001-图_1__终.jpg",
            "maps/002-地图.jpg",
            "maps/003-a_b_c_d.jpg",
        ).inOrder()
        assertThat(images.map { it.bytes.toList() }).containsExactly(
            "img-1".toByteArray().toList(),
            "img-2".toByteArray().toList(),
            "img-3".toByteArray().toList(),
        ).inOrder()
    }

    @Test
    fun truncatesLongTitleToFortyCharacters() {
        val entry = ConversationMapImages.entryName(index = 7, title = "长".repeat(100))

        assertThat(entry).isEqualTo("maps/007-${"长".repeat(40)}.jpg")
    }

    @Test
    fun skipsFailedImageAndKeepsNumberingContiguous() = runBlocking {
        server.enqueue(MockResponse.Builder().code(500).build())
        server.enqueue(
            MockResponse.Builder()
                .addHeader("Content-Type", "image/png")
                .body("img-second")
                .build(),
        )
        val citations = listOf(
            place(idx = 1, id = "failed", title = "失败"),
            place(idx = 2, id = "second", title = "第二张"),
        )

        val images = ConversationMapImages.render(citations, apiKey = "web-key", client = client)

        assertThat(images).hasSize(1)
        assertThat(images.single().citationId).isEqualTo("second")
        // 失败的图不占编号，第一张成功出图的仍是 001
        assertThat(images.single().entryName).isEqualTo("maps/001-第二张.jpg")
    }

    @Test
    fun rendersAtMostMaxImagesInIdxOrder() = runBlocking {
        val citations = (1..25).map { index ->
            place(idx = 26 - index, id = "place-$index", title = "地点$index")
        }
        repeat(25) { index -> server.enqueue(imageResponse("img-$index")) }

        val images = ConversationMapImages.render(citations, apiKey = "web-key", client = client)

        assertThat(images).hasSize(ConversationMapImages.MAX_IMAGES)
        assertThat(server.requestCount).isEqualTo(ConversationMapImages.MAX_IMAGES)
        assertThat(images.first().entryName).isEqualTo("maps/001-地点25.jpg")
        assertThat(images.last().entryName).isEqualTo("maps/020-地点6.jpg")
    }

    @Test
    fun routeUsesBothMarkersSampledPathAndSpanZoom() = runBlocking {
        server.enqueue(imageResponse("img-route"))
        val citation = route(idx = 1, id = "route", title = "西湖 → 灵隐寺")

        val images = ConversationMapImages.render(listOf(citation), apiKey = "web-key", client = client)

        assertThat(images.single().entryName).isEqualTo("maps/001-西湖_→_灵隐寺.jpg")
        val request = server.takeRequest()
        val url = request.url
        assertThat(url.queryParameter("size")).isEqualTo("480*360")
        assertThat(url.queryParameter("zoom")).isEqualTo(
            mapZoomForSpan(
                latitudeSpan = 30.2 - 30.3,
                longitudeSpan = 120.1 - 120.2,
            ).toString(),
        )
        assertThat(url.queryParameter("location")).isEqualTo("120.150000,30.250000")
        assertThat(url.queryParameter("markers")).isEqualTo(
            "mid,0x8C6E4A,0:120.1,30.2;mid,0x8C6E4A,0:120.2,30.3",
        )
        assertThat(url.queryParameter("paths")).contains("120.100000,30.200000")
    }

    @Test
    fun routeWithUnparseableRouteJsonIsSkippedWithoutRequest() = runBlocking {
        val images = ConversationMapImages.render(
            citations = listOf(route(idx = 1, id = "route", routeJson = """{"mode":"car"}""")),
            apiKey = "web-key",
            client = client,
        )

        assertThat(images).isEmpty()
        assertThat(server.requestCount).isEqualTo(0)
    }

    private fun imageResponse(body: String): MockResponse = MockResponse.Builder()
        .addHeader("Content-Type", "image/png")
        .body(body)
        .build()

    private fun place(
        idx: Int,
        id: String = "place",
        title: String = "西湖",
        latitude: Double? = 30.25,
        longitude: Double? = 120.14,
    ): CitationEntity = CitationEntity(
        id = id,
        messageId = "message",
        idx = idx,
        title = title,
        url = "https://uri.amap.com/marker?position=120.14,30.25",
        domain = null,
        snippet = null,
        provider = "amap",
        kind = CitationKind.PLACE,
        latitude = latitude,
        longitude = longitude,
    )

    private fun route(
        idx: Int,
        id: String = "route",
        title: String = "起点 → 终点",
        routeJson: String? = ROUTE_JSON,
    ): CitationEntity = CitationEntity(
        id = id,
        messageId = "message",
        idx = idx,
        title = title,
        url = "https://uri.amap.com/navigation?from=120.1,30.2&to=120.2,30.3",
        domain = null,
        snippet = null,
        provider = "amap",
        kind = CitationKind.ROUTE,
        routeJson = routeJson,
    )

    private companion object {
        val ROUTE_JSON = """
            {"originName":"起点","originLatitude":30.2,"originLongitude":120.1,
             "destinationName":"终点","destinationLatitude":30.3,"destinationLongitude":120.2,
             "distanceMeters":1200,"durationSeconds":600,"mode":"car",
             "polyline":"120.1,30.2;120.15,30.25;120.2,30.3","stepLabels":["向东行驶"]}
        """.trimIndent()
    }
}
