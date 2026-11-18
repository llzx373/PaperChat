package com.paperchat.network.search

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test

class GeocodeRequestTest {

    @Test
    fun addressOnlyParsesToForwardGeocode() {
        val request = parseGeocodeRequest("""{"address":"杭州市西湖区文三路100号"}""")

        assertThat(request).isNotNull()
        assertThat(request!!.address).isEqualTo("杭州市西湖区文三路100号")
        assertThat(request.city).isNull()
        assertThat(request.latitude).isNull()
        assertThat(request.longitude).isNull()
    }

    @Test
    fun addressWithCityKeepsCity() {
        val request = parseGeocodeRequest("""{"address":"文三路100号","city":"杭州"}""")

        assertThat(request?.address).isEqualTo("文三路100号")
        assertThat(request?.city).isEqualTo("杭州")
    }

    @Test
    fun coordinatesParseToReverseGeocode() {
        val request = parseGeocodeRequest("""{"latitude":30.250959,"longitude":120.144675}""")

        assertThat(request).isNotNull()
        assertThat(request!!.address).isNull()
        assertThat(request.latitude).isEqualTo(30.250959)
        assertThat(request.longitude).isEqualTo(120.144675)
    }

    @Test
    fun coordinatesAcceptBoundaryValues() {
        val northEast = parseGeocodeRequest("""{"latitude":90,"longitude":180}""")
        val southWest = parseGeocodeRequest("""{"latitude":-90,"longitude":-180}""")

        assertThat(northEast?.latitude).isEqualTo(90.0)
        assertThat(northEast?.longitude).isEqualTo(180.0)
        assertThat(southWest?.latitude).isEqualTo(-90.0)
        assertThat(southWest?.longitude).isEqualTo(-180.0)
    }

    @Test
    fun outOfRangeCoordinatesAreRejected() {
        assertThat(parseGeocodeRequest("""{"latitude":90.5,"longitude":120.14}""")).isNull()
        assertThat(parseGeocodeRequest("""{"latitude":-90.5,"longitude":120.14}""")).isNull()
        assertThat(parseGeocodeRequest("""{"latitude":30.25,"longitude":180.5}""")).isNull()
        assertThat(parseGeocodeRequest("""{"latitude":30.25,"longitude":-180.5}""")).isNull()
    }

    @Test
    fun latitudeWithoutLongitudeIsRejected() {
        assertThat(parseGeocodeRequest("""{"latitude":30.25}""")).isNull()
        assertThat(parseGeocodeRequest("""{"longitude":120.14}""")).isNull()
    }

    @Test
    fun emptyArgumentsProduceNoRequest() {
        assertThat(parseGeocodeRequest("{}")).isNull()
        assertThat(parseGeocodeRequest("")).isNull()
        assertThat(parseGeocodeRequest("""{"address":"   ","city":" "}""")).isNull()
    }

    @Test
    fun invalidJsonProducesNoRequest() {
        assertThat(parseGeocodeRequest("not json")).isNull()
        assertThat(parseGeocodeRequest("""{"address":"杭州""")).isNull()
        assertThat(parseGeocodeRequest("""{"address":{"text":"杭州"}}""")).isNull()
    }

    @Test
    fun longAddressIsTrimmedToClientLimit() {
        val long = "地".repeat(GEOCODE_ADDRESS_MAX_CHARS + 60)

        val request = parseGeocodeRequest("""{"address":"$long"}""")

        assertThat(request).isNotNull()
        assertThat(request!!.address).hasLength(GEOCODE_ADDRESS_MAX_CHARS)
        assertThat(request.address).isEqualTo("地".repeat(GEOCODE_ADDRESS_MAX_CHARS))
    }

    @Test
    fun addressWinsWhenCoordinatesAreAlsoPresent() {
        val request = parseGeocodeRequest(
            """{"address":"杭州市西湖区文三路100号","latitude":30.250959,"longitude":120.144675}""",
        )

        assertThat(request).isNotNull()
        assertThat(request!!.address).isEqualTo("杭州市西湖区文三路100号")
        assertThat(request.latitude).isNull()
        assertThat(request.longitude).isNull()
    }

    @Test
    fun blankAddressFallsBackToCoordinates() {
        val request = parseGeocodeRequest(
            """{"address":"  ","latitude":30.250959,"longitude":120.144675}""",
        )

        assertThat(request?.address).isNull()
        assertThat(request?.latitude).isEqualTo(30.250959)
        assertThat(request?.longitude).isEqualTo(120.144675)
    }

    @Test
    fun numericStringsAreAccepted() {
        val request = parseGeocodeRequest("""{"latitude":"30.25","longitude":"120.14"}""")

        assertThat(request?.latitude).isEqualTo(30.25)
        assertThat(request?.longitude).isEqualTo(120.14)
    }

    @Test
    fun toolSchemaHasNoRequiredFieldsAndDocumentsBothDirections() {
        assertThat(GEOCODE_TOOL.name).isEqualTo("geocode")
        val required = GEOCODE_TOOL.parameters["required"]?.jsonArray
        assertThat(required).isEmpty()
        val properties = GEOCODE_TOOL.parameters["properties"]?.jsonObject
        assertThat(properties).containsKey("address")
        assertThat(properties).containsKey("city")
        assertThat(properties).containsKey("latitude")
        assertThat(properties).containsKey("longitude")
        assertThat(properties!!["address"]?.jsonObject?.get("type")?.jsonPrimitive?.content)
            .isEqualTo("string")
        assertThat(properties["latitude"]?.jsonObject?.get("type")?.jsonPrimitive?.content)
            .isEqualTo("number")
        assertThat(GEOCODE_TOOL.description).contains("二选一")
        assertThat(GEOCODE_TOOL.description).contains("编造")
    }

    @Test
    fun geocodeResultIsRegisteredAsSharedNumberedPlace() {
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

        val geocoded = context.registerGeocode(
            com.paperchat.network.map.MapGeocode(
                formattedAddress = "浙江省杭州市西湖区文三路100号",
                province = "浙江省",
                city = "杭州市",
                district = "西湖区",
                latitude = 30.250959,
                longitude = 120.144675,
                level = "门牌号",
            ),
        )

        assertThat(web.single().index).isEqualTo(1)
        assertThat(geocoded.single().index).isEqualTo(2)
        val source = geocoded.single().source as SourceItem.Place
        assertThat(source.place.name).isEqualTo("浙江省杭州市西湖区文三路100号")
        assertThat(source.place.address).isEqualTo("浙江省杭州市西湖区文三路100号")
        assertThat(source.place.distanceMeters).isNull()
        assertThat(source.title).isEqualTo("浙江省杭州市西湖区文三路100号")
    }

    @Test
    fun geocodeWithoutFormattedAddressFallsBackToCoordinateName() {
        val context = SearchContext()

        val added = context.registerGeocode(
            com.paperchat.network.map.MapGeocode(
                formattedAddress = "",
                province = null,
                city = null,
                district = null,
                latitude = 30.25,
                longitude = 120.14,
                level = null,
            ),
        )

        val text = context.format(added, maxChars = 4_000)
        assertThat(added.single().source.title).isEqualTo("120.140000,30.250000")
        assertThat(text).contains("[1] 120.140000,30.250000")
        assertThat(text).contains("坐标: 120.140000,30.250000")
    }
}
