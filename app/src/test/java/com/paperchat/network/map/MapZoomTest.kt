package com.paperchat.network.map

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MapZoomTest {

    @Test
    fun zeroSpanUsesMaxZoom() {
        assertThat(mapZoomForSpan(0.0, 0.0)).isEqualTo(MAP_SNAPSHOT_MAX_ZOOM)
    }

    @Test
    fun singlePlaceRouteStaysAtMaxZoom() {
        // 同一地点附近的起终点（百米级）远小于 15 级视野。
        assertThat(mapZoomForSpan(0.002, 0.003)).isEqualTo(MAP_SNAPSHOT_MAX_ZOOM)
        // 负跨度按绝对值处理：起点在东 / 北侧不影响结果。
        assertThat(mapZoomForSpan(-0.002, -0.003)).isEqualTo(MAP_SNAPSHOT_MAX_ZOOM)
    }

    @Test
    fun typicalCityRouteUsesFourteen() {
        assertThat(mapZoomForSpan(0.01, 0.02)).isEqualTo(14)
    }

    @Test
    fun longerSpansStepDownZoom() {
        assertThat(mapZoomForSpan(0.05, 0.05)).isEqualTo(12)
        assertThat(mapZoomForSpan(0.3, 0.3)).isEqualTo(10)
        assertThat(mapZoomForSpan(1.2, 0.4)).isEqualTo(MAP_SNAPSHOT_MIN_ZOOM)
    }

    @Test
    fun zoomNeverIncreasesWithSpan() {
        var previous = MAP_SNAPSHOT_MAX_ZOOM
        var span = 0.0
        repeat(24) {
            val zoom = mapZoomForSpan(span, span)
            assertThat(zoom).isAtMost(previous)
            assertThat(zoom in MAP_SNAPSHOT_MIN_ZOOM..MAP_SNAPSHOT_MAX_ZOOM).isTrue()
            previous = zoom
            span = if (span == 0.0) 0.004 else span * 2
        }
        assertThat(previous).isEqualTo(MAP_SNAPSHOT_MIN_ZOOM)
    }

    @Test
    fun boundaryValuesAreStable() {
        // 纬度方向 15 级视野上限约 0.01154°，两侧各取一个采样点。
        assertThat(mapZoomForSpan(0.0115, 0.0)).isEqualTo(15)
        assertThat(mapZoomForSpan(0.0116, 0.0)).isEqualTo(14)
        // 经度方向 15 级视野上限约 0.01538°。
        assertThat(mapZoomForSpan(0.0, 0.0153)).isEqualTo(15)
        assertThat(mapZoomForSpan(0.0, 0.0155)).isEqualTo(14)
    }

    @Test
    fun invalidSpansFallBackToMinZoom() {
        assertThat(mapZoomForSpan(Double.NaN, 0.0)).isEqualTo(MAP_SNAPSHOT_MIN_ZOOM)
        assertThat(mapZoomForSpan(0.0, Double.POSITIVE_INFINITY)).isEqualTo(MAP_SNAPSHOT_MIN_ZOOM)
        assertThat(mapZoomForSpan(0.0, Double.NEGATIVE_INFINITY)).isEqualTo(MAP_SNAPSHOT_MIN_ZOOM)
    }
}
