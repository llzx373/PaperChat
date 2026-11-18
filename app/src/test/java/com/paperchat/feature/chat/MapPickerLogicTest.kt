package com.paperchat.feature.chat

import com.google.common.truth.Truth.assertThat
import com.paperchat.network.map.MapGeocode
import org.junit.Test

class MapPickerLogicTest {

    private fun reverseGeocode(
        city: String? = null,
        district: String? = null,
        formattedAddress: String = "浙江省杭州市西湖区文三路",
    ) = MapGeocode(
        formattedAddress = formattedAddress,
        province = "浙江省",
        city = city,
        district = district,
        latitude = 30.250959,
        longitude = 120.144675,
        level = "兴趣点",
    )

    @Test
    fun cityWinsOverDistrict() {
        val result = resolvePickerCity(
            result = reverseGeocode(city = "杭州市", district = "西湖区"),
            fallback = "宁波",
        )

        assertThat(result).isEqualTo("杭州市")
    }

    @Test
    fun blankCityFallsBackToDistrict() {
        val result = resolvePickerCity(
            result = reverseGeocode(city = " ", district = "西湖区"),
            fallback = "宁波",
        )

        assertThat(result).isEqualTo("西湖区")
    }

    @Test
    fun nullCityFallsBackToDistrict() {
        val result = resolvePickerCity(
            result = reverseGeocode(city = null, district = "浦东新区"),
            fallback = "宁波",
        )

        assertThat(result).isEqualTo("浦东新区")
    }

    @Test
    fun blankDistrictFallsBackToInitialCity() {
        val result = resolvePickerCity(
            result = reverseGeocode(city = "", district = ""),
            fallback = "杭州",
        )

        assertThat(result).isEqualTo("杭州")
    }

    @Test
    fun missingReverseGeocodeFallsBackToInitialCity() {
        val result = resolvePickerCity(result = null, fallback = "杭州")

        assertThat(result).isEqualTo("杭州")
    }

    @Test
    fun fallbackIsTrimmed() {
        val result = resolvePickerCity(result = null, fallback = "  杭州 ")

        assertThat(result).isEqualTo("杭州")
    }

    @Test
    fun emptyFallbackStaysEmpty() {
        val result = resolvePickerCity(
            result = reverseGeocode(city = null, district = null),
            fallback = "",
        )

        assertThat(result).isEmpty()
    }

    @Test
    fun formatPickerCoordinatePutsLatitudeFirst() {
        assertThat(formatPickerCoordinate(30.250959, 120.144675))
            .isEqualTo("30.250959, 120.144675")
    }

    @Test
    fun formatPickerCoordinateKeepsSixDecimals() {
        assertThat(formatPickerCoordinate(34.0, 108.0)).isEqualTo("34.000000, 108.000000")
    }

    @Test
    fun pickerSubtitleShowsCoordinateWhenBothPresent() {
        assertThat(pickerSubtitle(30.250959, 120.144675))
            .isEqualTo("30.250959, 120.144675")
    }

    @Test
    fun pickerSubtitleHintsWhenCoordinatesMissing() {
        assertThat(pickerSubtitle(null, null)).isEqualTo(MAP_PICKER_HINT)
        assertThat(pickerSubtitle(30.250959, null)).isEqualTo(MAP_PICKER_HINT)
        assertThat(pickerSubtitle(null, 120.144675)).isEqualTo(MAP_PICKER_HINT)
    }
}
