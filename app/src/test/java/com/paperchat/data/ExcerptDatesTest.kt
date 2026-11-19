package com.paperchat.data

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class ExcerptDatesTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val now = at(2026, 11, 19, 21, 30)

    @Test
    fun todayAndYesterdayUseRelativeLabels() {
        assertThat(ExcerptDates.dayLabel(at(2026, 11, 19, 8, 0), now, zone)).isEqualTo("今天")
        assertThat(ExcerptDates.dayLabel(at(2026, 11, 18, 23, 59), now, zone)).isEqualTo("昨天")
    }

    @Test
    fun olderDaysUseAbsoluteLabel() {
        assertThat(ExcerptDates.dayLabel(at(2026, 11, 17, 9, 5), now, zone))
            .isEqualTo("2026年11月17日")
        assertThat(ExcerptDates.dayLabel(at(2025, 12, 31, 23, 0), now, zone))
            .isEqualTo("2025年12月31日")
    }

    @Test
    fun dayKeyGroupsByLocalDate() {
        assertThat(ExcerptDates.dayKey(at(2026, 11, 19, 0, 1), zone)).isEqualTo("2026-11-19")
        assertThat(ExcerptDates.dayKey(at(2026, 11, 19, 23, 59), zone)).isEqualTo("2026-11-19")
        assertThat(ExcerptDates.dayKey(at(2026, 11, 18, 23, 59), zone)).isEqualTo("2026-11-18")
    }

    @Test
    fun clockLabelIsLocalTime() {
        assertThat(ExcerptDates.clockLabel(at(2026, 11, 19, 20, 12), zone)).isEqualTo("20:12")
        assertThat(ExcerptDates.clockLabel(at(2026, 11, 19, 0, 5), zone)).isEqualTo("00:05")
    }

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        LocalDateTime.of(year, month, day, hour, minute).atZone(zone).toInstant().toEpochMilli()
}
