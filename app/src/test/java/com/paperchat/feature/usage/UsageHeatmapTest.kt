package com.paperchat.feature.usage

import com.google.common.truth.Truth.assertThat
import com.paperchat.data.usage.UsageDayStat
import com.paperchat.data.usage.UsageSummary
import org.junit.Test
import java.time.LocalDate

class UsageHeatmapTest {
    private val today = LocalDate.of(2026, 11, 11)

    @Test
    fun buildsRecentYearAlignedToMondayAndHidesFutureCells() {
        val heatmap = buildUsageHeatmap(emptyList(), today)

        val cells = heatmap.weeks.flatten()
        assertThat(cells.mapNotNull { it.date }.first()).isEqualTo(today.minusDays(364))
        assertThat(cells.mapNotNull { it.date }.last()).isEqualTo(today)
        assertThat(heatmap.weeks.first()).hasSize(7)
        assertThat(cells.count { it.date == null }).isEqualTo(6)
        assertThat(cells.count { it.date == today }).isEqualTo(1)
        assertThat(heatmap.monthMarkers.first().label).isEqualTo("11月")
    }

    @Test
    fun attachesStatsToMatchingDateAndSummarizesWithoutTreatingMissingAsZeroDays() {
        val stat = UsageDayStat(
            day = today.toString(),
            requestCount = 3,
            completedCount = 2,
            failedCount = 1,
            stoppedCount = 0,
            inputTokens = 100,
            outputTokens = 40,
            totalTokens = 140,
            unreportedCount = 1,
        )
        val heatmap = buildUsageHeatmap(listOf(stat), today)
        val summary = UsageSummary.from(listOf(stat))

        assertThat(heatmap.weeks.flatten().single { it.date == today }.stat).isEqualTo(stat)
        assertThat(summary.requestCount).isEqualTo(3)
        assertThat(summary.totalTokens).isEqualTo(140)
        assertThat(summary.unreportedCount).isEqualTo(1)
    }
}
