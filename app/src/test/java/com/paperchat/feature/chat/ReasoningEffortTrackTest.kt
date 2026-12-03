package com.paperchat.feature.chat

import com.google.common.truth.Truth.assertThat
import com.paperchat.data.settings.REASONING_EFFORT_LEVELS
import org.junit.Test

class ReasoningEffortTrackTest {

    @Test
    fun levelsFollowValueDomainOrder() {
        assertThat(reasoningLevels.map { it.value }).isEqualTo(REASONING_EFFORT_LEVELS)
        assertThat(reasoningLevels.map { it.label }).isEqualTo(
            listOf("最低", "低", "中", "高", "极高", "最高"),
        )
    }

    @Test
    fun fractionRoundTripsThroughEveryLevel() {
        val count = reasoningLevels.size
        reasoningLevels.indices.forEach { index ->
            val fraction = reasoningFractionOf(index, count)
            assertThat(reasoningNearestIndex(fraction, count)).isEqualTo(index)
        }
    }

    @Test
    fun nearestIndexBreaksAtMidpoints() {
        val count = 6
        assertThat(reasoningNearestIndex(0f, count)).isEqualTo(0)
        assertThat(reasoningNearestIndex(0.19f, count)).isEqualTo(1)
        assertThat(reasoningNearestIndex(0.21f, count)).isEqualTo(1)
        assertThat(reasoningNearestIndex(0.29f, count)).isEqualTo(1)
        assertThat(reasoningNearestIndex(0.31f, count)).isEqualTo(2)
        assertThat(reasoningNearestIndex(1f, count)).isEqualTo(5)
    }

    @Test
    fun nearestIndexClampsOutOfRangeFractions() {
        val count = 6
        assertThat(reasoningNearestIndex(-0.4f, count)).isEqualTo(0)
        assertThat(reasoningNearestIndex(1.7f, count)).isEqualTo(5)
    }

    @Test
    fun singleNodeDegeneratesSafely() {
        assertThat(reasoningFractionOf(3, 1)).isEqualTo(0f)
        assertThat(reasoningNearestIndex(0.8f, 1)).isEqualTo(0)
        assertThat(reasoningNodeX(3, 1, 300f, 14f)).isEqualTo(14f)
    }

    @Test
    fun nodeXSpansBetweenEdgeInsets() {
        val count = 6
        val width = 320f
        val inset = 14f
        assertThat(reasoningNodeX(0, count, width, inset)).isEqualTo(inset)
        assertThat(reasoningNodeX(count - 1, count, width, inset)).isEqualTo(width - inset)
        // 中间节点等距分布
        val stride = (width - inset * 2f) / (count - 1)
        assertThat(reasoningNodeX(2, count, width, inset)).isWithin(0.001f).of(inset + stride * 2f)
    }

    @Test
    fun fractionAtInvertsNodeX() {
        val count = 6
        val width = 280f
        val inset = 14f
        reasoningLevels.indices.forEach { index ->
            val x = reasoningNodeX(index, count, width, inset)
            val fraction = reasoningFractionAt(x, width, inset)
            assertThat(reasoningNearestIndex(fraction, count)).isEqualTo(index)
        }
    }

    @Test
    fun fractionAtClampsOutsideTrack() {
        val width = 280f
        val inset = 14f
        assertThat(reasoningFractionAt(-120f, width, inset)).isEqualTo(0f)
        assertThat(reasoningFractionAt(900f, width, inset)).isEqualTo(1f)
    }

    @Test
    fun labelsFallBackToDefault() {
        assertThat(reasoningLevelLabel("max")).isEqualTo("最高")
        assertThat(reasoningLevelLabel("xhigh")).isEqualTo("极高")
        assertThat(reasoningLevelLabel(null)).isEqualTo("默认")
        assertThat(reasoningLevelLabel("unsupported")).isEqualTo("默认")
    }

    @Test
    fun hintReflectsOverrideAndInheritance() {
        assertThat(reasoningHint("high", "low")).isEqualTo("仅对当前对话生效")
        assertThat(reasoningHint(null, "medium")).isEqualTo("跟随全局：中")
        assertThat(reasoningHint(null, null)).isEqualTo("跟随全局设置")
    }
}
