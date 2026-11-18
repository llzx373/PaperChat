package com.paperchat.feature.chat

import com.google.common.truth.Truth.assertThat
import com.paperchat.network.map.MapPlace
import com.paperchat.network.map.RouteSnapshot
import org.junit.Test

class MapSearchLogicTest {

    private fun place(
        name: String = "西湖文化广场",
        address: String = "",
        latitude: Double = 30.250959,
        longitude: Double = 120.144675,
        distanceMeters: Int? = null,
    ) = MapPlace(
        id = "B0FF00000",
        name = name,
        address = address,
        latitude = latitude,
        longitude = longitude,
        distanceMeters = distanceMeters,
    )

    private fun route(
        originLatitude: Double = 30.0,
        originLongitude: Double = 120.0,
        destinationLatitude: Double = 31.0,
        destinationLongitude: Double = 121.0,
    ) = RouteSnapshot(
        originName = "起点",
        originLatitude = originLatitude,
        originLongitude = originLongitude,
        destinationName = "终点",
        destinationLatitude = destinationLatitude,
        destinationLongitude = destinationLongitude,
        distanceMeters = 9_800,
        durationSeconds = 1_560,
        mode = "car",
        polyline = "",
    )

    @Test
    fun subtitleKeepsAddressWhenDistanceMissing() {
        val subtitle = searchResultSubtitle(place(address = "浙江省杭州市西湖区文三路"))

        assertThat(subtitle).isEqualTo("浙江省杭州市西湖区文三路")
    }

    @Test
    fun subtitleAppendsDistanceAfterAddress() {
        val subtitle = searchResultSubtitle(
            place(address = "文三路 100 号", distanceMeters = 620),
        )

        assertThat(subtitle).isEqualTo("文三路 100 号 · 620 m")
    }

    @Test
    fun subtitleFormatsKilometreDistance() {
        val subtitle = searchResultSubtitle(
            place(address = "文三路 100 号", distanceMeters = 1_234),
        )

        assertThat(subtitle).isEqualTo("文三路 100 号 · 1.2 km")
    }

    @Test
    fun subtitleFallsBackToDistanceWhenAddressBlank() {
        val subtitle = searchResultSubtitle(place(address = "   ", distanceMeters = 620))

        assertThat(subtitle).isEqualTo("620 m")
    }

    @Test
    fun subtitleTrimsAddress() {
        val subtitle = searchResultSubtitle(place(address = "  文三路 100 号 "))

        assertThat(subtitle).isEqualTo("文三路 100 号")
    }

    @Test
    fun subtitleFallsBackToCoordinateWhenAddressAndDistanceMissing() {
        val subtitle = searchResultSubtitle(place())

        assertThat(subtitle).isEqualTo("30.250959, 120.144675")
    }

    @Test
    fun routeSearchCenterIsMidpoint() {
        val center = routeSearchCenter(
            route(originLatitude = 30.0, originLongitude = 120.0, destinationLatitude = 31.0, destinationLongitude = 121.0),
        )

        assertThat(center).isEqualTo(30.5 to 120.5)
    }

    @Test
    fun routeSearchCenterHandlesNegativeCoordinates() {
        val center = routeSearchCenter(
            route(
                originLatitude = -33.9,
                originLongitude = -70.6,
                destinationLatitude = -34.1,
                destinationLongitude = -70.8,
            ),
        )

        assertThat(center.first).isWithin(1e-9).of(-34.0)
        assertThat(center.second).isWithin(1e-9).of(-70.7)
    }

    @Test
    fun routeSearchCenterFallsBackToOriginWhenMidpointIsNotFinite() {
        val center = routeSearchCenter(
            route(
                originLatitude = 30.0,
                originLongitude = 120.0,
                destinationLatitude = Double.NaN,
                destinationLongitude = 121.0,
            ),
        )

        assertThat(center).isEqualTo(30.0 to 120.0)
    }

    @Test
    fun routeSearchCenterFallsBackToOriginWhenOriginIsNotFinite() {
        val center = routeSearchCenter(
            route(
                originLatitude = Double.POSITIVE_INFINITY,
                originLongitude = 120.0,
                destinationLatitude = 31.0,
                destinationLongitude = 121.0,
            ),
        )

        assertThat(center).isEqualTo(Double.POSITIVE_INFINITY to 120.0)
    }
}
