package com.paperchat.feature.usage

import com.paperchat.data.usage.UsageDayStat
import java.time.LocalDate

data class UsageHeatmapCell(
    val date: LocalDate?,
    val stat: UsageDayStat?,
)

data class UsageMonthMarker(
    val weekIndex: Int,
    val label: String,
)

data class UsageHeatmap(
    val weeks: List<List<UsageHeatmapCell>>,
    val monthMarkers: List<UsageMonthMarker>,
)

fun buildUsageHeatmap(
    stats: List<UsageDayStat>,
    today: LocalDate = LocalDate.now(),
): UsageHeatmap {
    val firstDate = today.minusDays(364)
    val gridStart = firstDate.minusDays((firstDate.dayOfWeek.value - 1).toLong())
    val statsByDate = stats.associateBy { LocalDate.parse(it.day) }
    val weeks = mutableListOf<List<UsageHeatmapCell>>()
    val markers = mutableListOf<UsageMonthMarker>()
    var weekStart = gridStart
    var previousMonth = -1

    while (weekStart <= today) {
        val week = (0L..6L).map { offset ->
            val date = weekStart.plusDays(offset)
            val visible = date >= firstDate && date <= today
            UsageHeatmapCell(
                date = date.takeIf { visible },
                stat = statsByDate[date].takeIf { visible },
            )
        }
        val weekIndex = weeks.size
        val monthDate = week.firstNotNullOfOrNull { it.date }
        if (monthDate != null) {
            val month = monthDate.year * 100 + monthDate.monthValue
            if (month != previousMonth) {
                markers += UsageMonthMarker(weekIndex, "${monthDate.monthValue}月")
                previousMonth = month
            }
        }
        weeks += week
        weekStart = weekStart.plusWeeks(1)
    }
    return UsageHeatmap(weeks = weeks, monthMarkers = markers)
}
