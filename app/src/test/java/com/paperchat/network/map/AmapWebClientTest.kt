package com.paperchat.network.map

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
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
}
