package com.paperchat.data.settings

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * R-16「最少轮数」值域的单测。
 *
 * 该值既是持久化设置的约束，也决定刻度带是否出现，所以边界必须稳定：
 * 默认 1（两轮及以上就出现），非法输入一律夹回 1–20。
 */
class RoundRailRangeTest {

    @Test
    fun defaultIsOneSoTwoRoundsShowTheRail() {
        assertThat(ROUND_RAIL_MIN_ROUNDS_DEFAULT).isEqualTo(1)
        assertThat(normalizeMinRounds(ROUND_RAIL_MIN_ROUNDS_DEFAULT)).isEqualTo(1)
    }

    @Test
    fun valuesInsideRangePassThrough() {
        assertThat(normalizeMinRounds(1)).isEqualTo(1)
        assertThat(normalizeMinRounds(6)).isEqualTo(6)
        assertThat(normalizeMinRounds(ROUND_RAIL_MIN_ROUNDS_MAX)).isEqualTo(ROUND_RAIL_MIN_ROUNDS_MAX)
    }

    @Test
    fun valuesBelowRangeClampToMinimum() {
        // 旧备份手改成 0 / 负数时不能变成「永远不显示」。
        assertThat(normalizeMinRounds(0)).isEqualTo(ROUND_RAIL_MIN_ROUNDS_MIN)
        assertThat(normalizeMinRounds(-5)).isEqualTo(ROUND_RAIL_MIN_ROUNDS_MIN)
        assertThat(normalizeMinRounds(Int.MIN_VALUE)).isEqualTo(ROUND_RAIL_MIN_ROUNDS_MIN)
    }

    @Test
    fun valuesAboveRangeClampToMaximum() {
        assertThat(normalizeMinRounds(ROUND_RAIL_MIN_ROUNDS_MAX + 1))
            .isEqualTo(ROUND_RAIL_MIN_ROUNDS_MAX)
        assertThat(normalizeMinRounds(Int.MAX_VALUE)).isEqualTo(ROUND_RAIL_MIN_ROUNDS_MAX)
    }
}
