package com.paperchat.network.map

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Test

class AmapWebClientTest {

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
    fun parsesPoisAndDistance() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .body(
                    """
                    {"status":"1","info":"OK","count":"1","pois":[
                      {"id":"B001","name":"咖啡馆","address":"西湖区某路1号","location":"120.144675,30.250959","distance":"103","tel":"0571-1234","type":"餐饮服务;咖啡厅"}
                    ]}
                    """.trimIndent(),
                )
                .build(),
        )

        val outcome = client.searchPlaces(apiKey = "web-key", keywords = "咖啡馆", city = "杭州")

        assertThat(outcome).isInstanceOf(MapOutcome.Success::class.java)
        val place = (outcome as MapOutcome.Success).value.single()
        assertThat(place.name).isEqualTo("咖啡馆")
        assertThat(place.address).isEqualTo("西湖区某路1号")
        assertThat(place.latitude).isEqualTo(30.250959)
        assertThat(place.longitude).isEqualTo(120.144675)
        assertThat(place.distanceMeters).isEqualTo(103)
        assertThat(place.tel).isEqualTo("0571-1234")
        assertThat(place.coordinate).isEqualTo("120.144675,30.250959")

        val request = server.takeRequest()
        assertThat(request.url.encodedPath).isEqualTo("/v3/place/text")
        assertThat(request.url.queryParameter("keywords")).isEqualTo("咖啡馆")
        assertThat(request.url.queryParameter("city")).isEqualTo("杭州")
        assertThat(request.url.queryParameter("key")).isEqualTo("web-key")
    }

    @Test
    fun missingKeyFailsWithoutRequest() = runBlocking {
        val outcome = client.searchPlaces(apiKey = "", keywords = "咖啡馆")

        assertThat((outcome as MapOutcome.Failed).message).isEqualTo("高德 Web Key 未配置")
        assertThat(server.requestCount).isEqualTo(0)
    }

    @Test
    fun invalidKeyMapsToReadableChineseMessage() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .body("""{"status":"0","info":"INVALID_USER_KEY","infocode":"10001"}""")
                .build(),
        )

        val outcome = client.searchPlaces(apiKey = "bad", keywords = "咖啡馆")

        assertThat((outcome as MapOutcome.Failed).message).contains("Key 无效")
    }

    @Test
    fun quotaExceededMapsToReadableChineseMessage() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .body("""{"status":"0","info":"DAILY_QUERY_OVER_LIMIT","infocode":"10003"}""")
                .build(),
        )

        val outcome = client.searchPlaces(apiKey = "key", keywords = "咖啡馆")

        assertThat((outcome as MapOutcome.Failed).message).contains("配额")
    }

    @Test
    fun emptyPoisIsNotAnError() = runBlocking {
        server.enqueue(
            MockResponse.Builder().body("""{"status":"1","info":"OK","count":"0"}""").build(),
        )

        val outcome = client.searchPlaces(apiKey = "key", keywords = "不存在的地方")

        assertThat((outcome as MapOutcome.Success).value).isEmpty()
    }

    @Test
    fun invalidJsonFailsWithoutCrashing() = runBlocking {
        server.enqueue(MockResponse.Builder().body("not json").build())

        val outcome = client.searchPlaces(apiKey = "key", keywords = "咖啡馆")

        assertThat(outcome).isInstanceOf(MapOutcome.Failed::class.java)
    }

    @Test
    fun reverseGeocodeParsesAdministrativeFields() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .body(
                    """
                    {"status":"1","info":"OK","regeocode":{
                      "formatted_address":"浙江省杭州市拱墅区米市巷街道",
                      "addressComponent":{"province":"浙江省","city":"杭州市","district":"拱墅区","township":"米市巷街道"}
                    }}
                    """.trimIndent(),
                )
                .build(),
        )

        val outcome = client.reverseGeocode(apiKey = "key", latitude = 30.250959, longitude = 120.144675)

        val geocode = (outcome as MapOutcome.Success).value
        assertThat(geocode.province).isEqualTo("浙江省")
        assertThat(geocode.city).isEqualTo("杭州市")
        assertThat(geocode.district).isEqualTo("拱墅区")
        assertThat(geocode.formattedAddress).contains("米市巷街道")
    }

    @Test
    fun drivingRouteParsesDistanceAndSteps() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .body(
                    """
                    {"status":"1","info":"OK","route":{"paths":[{
                      "distance":"8561","duration":"1019",
                      "steps":[{"instruction":"向东行驶 500 米","distance":"500","polyline":"120.1,30.2;120.2,30.3"}]
                    }]}}
                    """.trimIndent(),
                )
                .build(),
        )

        val outcome = client.drivingRoute(
            apiKey = "key",
            origin = MapPlace(id = "A", name = "起点", latitude = 30.2, longitude = 120.1),
            destination = MapPlace(id = "B", name = "终点", latitude = 30.3, longitude = 120.2),
        )

        val route = (outcome as MapOutcome.Success).value
        assertThat(route.distanceMeters).isEqualTo(8561)
        assertThat(route.durationSeconds).isEqualTo(1019)
        assertThat(route.steps).hasSize(1)
        assertThat(route.summary).contains("8.6 km")
    }

    @Test
    fun staticMapUrlCarriesKeyAndMarkers() {
        val url = client.staticMapUrl(
            apiKey = "web-key",
            latitude = 30.25,
            longitude = 120.14,
            markers = listOf(MapPlace(id = "A", name = "点", latitude = 30.25, longitude = 120.14)),
        )

        assertThat(url).contains("/v3/staticmap")
        assertThat(url).contains("key=web-key")
        assertThat(url).contains("markers=mid%2C0x8C6E4A%2C0%3A120.14%2C30.25")
        // 没有折线时不拼 paths，既有请求保持原样
        assertThat(url).doesNotContain("paths=")
    }

    @Test
    fun staticMapUrlCarriesPathsWithPaperColor() {
        val url = client.staticMapUrl(
            apiKey = "web-key",
            latitude = 30.25,
            longitude = 120.15,
            zoom = 13,
            width = 168,
            height = 124,
            markers = listOf(
                MapPlace(id = "A", name = "起点", latitude = 30.2, longitude = 120.1),
                MapPlace(id = "B", name = "终点", latitude = 30.3, longitude = 120.2),
            ),
            paths = listOf(
                listOf(120.1 to 30.2, 120.15 to 30.25, 120.2 to 30.3),
            ),
        )

        // paths=weight,color,transparency,fillcolor,fillTransparency:lng,lat;lng,lat
        // fillcolor / fillTransparency 留空（只画线不填充），折线点是 lng,lat 顺序
        assertThat(url).contains(
            "paths=6%2C0x8C6E4A%2C1%2C%2C%3A120.100000%2C30.200000%3B" +
                "120.150000%2C30.250000%3B120.200000%2C30.300000",
        )
        assertThat(url.toHttpUrl().queryParameter("paths"))
            .isEqualTo("6,0x8C6E4A,1,,:120.100000,30.200000;120.150000,30.250000;120.200000,30.300000")
        // markers 行为不变
        assertThat(url.toHttpUrl().queryParameter("markers"))
            .isEqualTo("mid,0x8C6E4A,0:120.1,30.2;mid,0x8C6E4A,0:120.2,30.3")
        assertThat(url.toHttpUrl().queryParameter("size")).isEqualTo("168*124")
        assertThat(url.toHttpUrl().queryParameter("zoom")).isEqualTo("13")
    }

    @Test
    fun staticMapUrlDropsPathsWithLessThanTwoPoints() {
        val url = client.staticMapUrl(
            apiKey = "web-key",
            latitude = 30.25,
            longitude = 120.14,
            paths = listOf(listOf(120.1 to 30.2), emptyList()),
        )

        assertThat(url).doesNotContain("paths=")
    }

    @Test
    fun sampledLongPolylineKeepsUrlShort() {
        // 真实驾车折线常有几百个点：抽稀到 60 个再拼 URL，长度必须留在服务端可接受的范围
        val polyline = (0 until 400).map { index ->
            (120.1 + index * 0.0005) to (30.2 + index * 0.0003)
        }
        val url = client.staticMapUrl(
            apiKey = "web-key",
            latitude = 30.26,
            longitude = 120.2,
            zoom = 12,
            width = 168,
            height = 124,
            markers = listOf(
                MapPlace(id = "A", name = "起点", latitude = 30.2, longitude = 120.1),
                MapPlace(id = "B", name = "终点", latitude = 30.4, longitude = 120.3),
            ),
            paths = listOf(samplePolyline(polyline)),
        )

        assertThat(url.toHttpUrl().queryParameter("paths").orEmpty().count { it == ';' })
            .isEqualTo(MAP_POLYLINE_MAX_POINTS - 1)
        assertThat(url.length).isLessThan(2_048)
    }

    @Test
    fun staticMapBytesReturnsImageBody() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .addHeader("Content-Type", "image/png")
                .body("fake-png-bytes")
                .build(),
        )

        val outcome = client.staticMapBytes(
            apiKey = "web-key",
            latitude = 30.25,
            longitude = 120.14,
            markers = listOf(MapPlace(id = "A", name = "点", latitude = 30.25, longitude = 120.14)),
        )

        assertThat(outcome).isInstanceOf(MapOutcome.Success::class.java)
        val bytes = (outcome as MapOutcome.Success<ByteArray>).value
        assertThat(bytes.toList()).isEqualTo("fake-png-bytes".toByteArray().toList())

        val request = server.takeRequest()
        assertThat(request.url.encodedPath).isEqualTo("/v3/staticmap")
        assertThat(request.url.queryParameter("zoom")).isEqualTo("15")
        assertThat(request.url.queryParameter("size")).isEqualTo("1024*768")
        assertThat(request.url.queryParameter("key")).isEqualTo("web-key")
        assertThat(request.url.queryParameter("markers")).contains("120.14,30.25")
    }

    @Test
    fun staticMapHttpErrorMapsToReadableMessage() = runBlocking {
        server.enqueue(MockResponse.Builder().code(500).build())

        val outcome = client.staticMapBytes(apiKey = "web-key", latitude = 30.25, longitude = 120.14)

        assertThat((outcome as MapOutcome.Failed).message)
            .isEqualTo("高德地图请求失败（HTTP 500）")
    }

    @Test
    fun staticMapNonImageContentTypeFails() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .addHeader("Content-Type", "application/json")
                .body("""{"status":"0","info":"INVALID_USER_KEY"}""")
                .build(),
        )

        val outcome = client.staticMapBytes(apiKey = "web-key", latitude = 30.25, longitude = 120.14)

        assertThat((outcome as MapOutcome.Failed).message).isEqualTo("地图图片解析失败")
    }

    @Test
    fun placeUrlUsesWebSchemeOnly() {
        val place = MapPlace(id = "A", name = "西湖 景区", latitude = 30.25, longitude = 120.14)

        assertThat(place.url).startsWith("https://uri.amap.com/")
        assertThat(place.url).doesNotContain("androidamap://")
        assertThat(place.url).doesNotContain("intent://")
    }

    @Test
    fun transitRouteSendsCityAndParsesSegments() = runBlocking {
        server.enqueue(MockResponse.Builder().body(TRANSIT_BODY).build())

        val outcome = client.route(
            apiKey = "key",
            origin = originPlace(),
            destination = destinationPlace(),
            mode = MapRouteMode.TRANSIT,
            city = "杭州",
        )

        val request = server.takeRequest()
        assertThat(request.url.encodedPath).isEqualTo("/v3/direction/transit/integrated")
        assertThat(request.url.queryParameter("city")).isEqualTo("杭州")
        assertThat(request.url.queryParameter("origin")).isEqualTo("120.100000,30.200000")
        assertThat(request.url.queryParameter("destination")).isEqualTo("120.200000,30.300000")

        val route = (outcome as MapOutcome.Success).value
        assertThat(route.mode).isEqualTo(MapRouteMode.TRANSIT)
        assertThat(route.distanceMeters).isEqualTo(5_120)
        assertThat(route.durationSeconds).isEqualTo(1_620)
        assertThat(route.steps).hasSize(3)
        assertThat(route.steps[0].instruction).isEqualTo("向东步行 180 米")
        // 公交段用 buslines[].name：「乘坐 <线路名>」
        assertThat(route.steps[1].instruction).isEqualTo("乘坐 地铁1号线(湘湖--下沙江滨)")
        assertThat(route.steps[1].distanceMeters).isEqualTo(4_200)
        assertThat(route.steps[2].instruction).isEqualTo("向北步行 240 米")
        // 折线按 segments 顺序拼接：步行 2 点 + 线路 3 点 + 步行 2 点
        assertThat(route.points).hasSize(7)
        assertThat(route.points.first()).isEqualTo(120.1 to 30.2)
        assertThat(route.points.last()).isEqualTo(120.14 to 30.24)
        assertThat(route.url).contains("mode=bus")

        val snapshot = route.snapshot
        // 持久化继续用工具枚举 id，旧数据 car / walk 不受影响
        assertThat(snapshot.mode).isEqualTo("bus")
        assertThat(snapshot.modeLabel).isEqualTo("公交")
    }

    @Test
    fun transitRouteSumsSegmentsWhenDistanceMissing() = runBlocking {
        server.enqueue(
            MockResponse.Builder().body(TRANSIT_BODY.replace("\"distance\":\"5120\",", "")).build(),
        )

        val outcome = client.transitRoute(
            apiKey = "key",
            origin = originPlace(),
            destination = destinationPlace(),
            city = "杭州",
        )

        // 180（步行）+ 4200（地铁）+ 240（步行）
        assertThat((outcome as MapOutcome.Success).value.distanceMeters).isEqualTo(4_620)
    }

    @Test
    fun transitRouteWithoutCityFailsWithoutRequest() = runBlocking {
        val outcome = client.route(
            apiKey = "key",
            origin = originPlace(),
            destination = destinationPlace(),
            mode = MapRouteMode.TRANSIT,
            city = "  ",
        )

        assertThat((outcome as MapOutcome.Failed).message).isEqualTo("公交路线需要城市名")
        assertThat(server.requestCount).isEqualTo(0)
    }

    @Test
    fun transitRouteWithoutPlansFailsWithoutCrashing() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .body("""{"status":"1","info":"OK","count":"0","route":{"transits":[]}}""")
                .build(),
        )

        val outcome = client.transitRoute(
            apiKey = "key",
            origin = originPlace(),
            destination = destinationPlace(),
            city = "杭州",
        )

        assertThat((outcome as MapOutcome.Failed).message).isEqualTo("路线解析失败")
    }

    @Test
    fun bicyclingRouteParsesV4DataWrapper() = runBlocking {
        server.enqueue(MockResponse.Builder().body(BICYCLING_BODY).build())

        val outcome = client.bicyclingRoute(
            apiKey = "key",
            origin = originPlace(),
            destination = destinationPlace(),
        )

        val request = server.takeRequest()
        assertThat(request.url.encodedPath).isEqualTo("/v4/direction/bicycling")
        assertThat(request.url.queryParameter("origin")).isEqualTo("120.100000,30.200000")

        val route = (outcome as MapOutcome.Success).value
        assertThat(route.mode).isEqualTo(MapRouteMode.BICYCLING)
        assertThat(route.distanceMeters).isEqualTo(3_320)
        assertThat(route.durationSeconds).isEqualTo(900)
        assertThat(route.steps).hasSize(1)
        assertThat(route.steps.single().instruction).isEqualTo("骑行54米右转")
        assertThat(route.points).hasSize(2)
        // 工具枚举是 bike，高德 URI 的出行方式取 ride
        assertThat(route.url).contains("mode=ride")
        assertThat(route.snapshot.mode).isEqualTo("bike")
        assertThat(route.snapshot.modeLabel).isEqualTo("骑行")
    }

    @Test
    fun bicyclingRouteWithNonZeroErrcodeFails() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .body("""{"errcode":20000,"errmsg":"INVALID_PARAMS","data":{}}""")
                .build(),
        )

        val outcome = client.bicyclingRoute(
            apiKey = "key",
            origin = originPlace(),
            destination = destinationPlace(),
        )

        assertThat((outcome as MapOutcome.Failed).message).contains("高德地图返回错误")
    }

    @Test
    fun routeModeIdsStayStableAndMapToUriModes() {
        // 旧数据的 car / walk 仍能 fromId；新 id 是唯一且稳定的持久化内容
        assertThat(MapRouteMode.fromId("car")).isEqualTo(MapRouteMode.DRIVING)
        assertThat(MapRouteMode.fromId("walk")).isEqualTo(MapRouteMode.WALKING)
        assertThat(MapRouteMode.fromId("bus")).isEqualTo(MapRouteMode.TRANSIT)
        assertThat(MapRouteMode.fromId("bike")).isEqualTo(MapRouteMode.BICYCLING)
        assertThat(MapRouteMode.fromId("unknown")).isEqualTo(MapRouteMode.DRIVING)

        assertThat(MapRouteMode.TRANSIT.id).isEqualTo("bus")
        assertThat(MapRouteMode.TRANSIT.label).isEqualTo("公交")
        assertThat(MapRouteMode.BICYCLING.id).isEqualTo("bike")
        assertThat(MapRouteMode.BICYCLING.label).isEqualTo("骑行")
        // URI 的 mode 取值：驾车 car、公交 bus、步行 walk、骑行 ride
        assertThat(MapRouteMode.DRIVING.uriMode).isEqualTo("car")
        assertThat(MapRouteMode.WALKING.uriMode).isEqualTo("walk")
        assertThat(MapRouteMode.TRANSIT.uriMode).isEqualTo("bus")
        assertThat(MapRouteMode.BICYCLING.uriMode).isEqualTo("ride")
    }

    private fun originPlace() = MapPlace(id = "A", name = "起点", latitude = 30.2, longitude = 120.1)

    private fun destinationPlace() = MapPlace(id = "B", name = "终点", latitude = 30.3, longitude = 120.2)

    private companion object {
        // 公交综合路径规划：route.transits[0]，segments 里 walking / bus 交替。
        const val TRANSIT_BODY = """
            {"status":"1","info":"OK","count":"1","route":{
              "origin":"120.1,30.2","destination":"120.2,30.3","taxi_cost":"18",
              "transits":[{
                "cost":"4.0","duration":"1620","nightflag":"0","walking_distance":"420","distance":"5120",
                "segments":[
                  {"walking":{"origin":"120.1,30.2","destination":"120.11,30.21","distance":"180","steps":[
                    {"instruction":"向东步行 180 米","road":"","distance":"180","polyline":"120.1,30.2;120.105,30.205"}
                  ]}},
                  {"bus":{"buslines":[{
                    "name":"地铁1号线(湘湖--下沙江滨)","type":"地铁线路","distance":"4200","duration":"1200",
                    "departure_stop":{"name":"龙翔桥"},"arrival_stop":{"name":"火车东站"},
                    "polyline":"120.11,30.21;120.12,30.22;120.13,30.23"
                  }]}},
                  {"walking":{"distance":"240","steps":[
                    {"instruction":"向北步行 240 米","distance":"240","polyline":"120.13,30.23;120.14,30.24"}
                  ]}}
                ]
              }]
            }}
        """

        // 骑行：v4 把 paths 包在 data 里，用 errcode / errmsg 表示成败。
        const val BICYCLING_BODY = """
            {"errcode":0,"errmsg":"OK","data":{
              "origin":"120.1,30.2","destination":"120.2,30.3",
              "paths":[{
                "distance":"3320","duration":"900",
                "steps":[{"instruction":"骑行54米右转","road":"文三路","distance":"54","polyline":"120.1,30.2;120.11,30.21"}]
              }]
            }}
        """
    }
}

