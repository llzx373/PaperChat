package com.paperchat.network.map

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MapPolylineTest {

    @Test
    fun emptyListStaysEmpty() {
        assertThat(samplePolyline(emptyList())).isEmpty()
        assertThat(samplePolyline(emptyList(), maxPoints = 4)).isEmpty()
    }

    @Test
    fun shortListIsReturnedUnchanged() {
        val points = listOf(120.1 to 30.2, 120.15 to 30.25, 120.2 to 30.3)

        val sampled = samplePolyline(points)

        assertThat(sampled).isEqualTo(points)
        // 点数已经在上限内时原样返回，不做复制
        assertThat(sampled).isSameInstanceAs(points)
    }

    @Test
    fun exactCapIsReturnedUnchanged() {
        val points = (0 until MAP_POLYLINE_MAX_POINTS).map { it.toDouble() to it.toDouble() }

        assertThat(samplePolyline(points)).isSameInstanceAs(points)
    }

    @Test
    fun longListIsThinnedToTheCap() {
        val points = (0 until 200).map { index -> 120.0 + index * 0.001 to 30.0 + index * 0.001 }

        val sampled = samplePolyline(points)

        assertThat(sampled).hasSize(MAP_POLYLINE_MAX_POINTS)
        assertThat(sampled.first()).isEqualTo(points.first())
        assertThat(sampled.last()).isEqualTo(points.last())
        // 下标严格递增：均匀取样不会取到重复点，也不会打乱顺序
        val indices = sampled.map { points.indexOf(it) }
        assertThat(indices.toSet()).hasSize(indices.size)
        assertThat(indices).isEqualTo(indices.sorted())
    }

    @Test
    fun samplingIsEvenlySpaced() {
        val points = (0 until 120).map { it.toDouble() to it.toDouble() }

        // 0..119 抽 4 个点：首、1/3、2/3、尾
        assertThat(samplePolyline(points, maxPoints = 4))
            .containsExactly(0.0 to 0.0, 39.0 to 39.0, 79.0 to 79.0, 119.0 to 119.0)
            .inOrder()
    }

    @Test
    fun capBelowTwoKeepsBothEnds() {
        val points = (0 until 10).map { it.toDouble() to it.toDouble() }

        // maxPoints < 2 时按 2 处理：抽稀至少要保住首尾，否则折线失形
        assertThat(samplePolyline(points, maxPoints = 1))
            .containsExactly(points.first(), points.last())
            .inOrder()
    }
}
