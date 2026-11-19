package com.paperchat.data

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 摘抄列表与导出共用的按天标签：今天 / 昨天 / `YYYY年M月D日`。 */
object ExcerptDates {
    private val labelFormatter = DateTimeFormatter.ofPattern("yyyy年M月d日")
    private val headingFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")
    private val clockFormatter = DateTimeFormatter.ofPattern("HH:mm")

    fun dayKey(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate().toString()

    fun dayLabel(
        epochMillis: Long,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val day = Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate()
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        return when (day) {
            today -> "今天"
            today.minusDays(1) -> "昨天"
            else -> day.format(labelFormatter)
        }
    }

    fun dayHeading(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate().format(headingFormatter)

    fun clockLabel(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(epochMillis).atZone(zone).format(clockFormatter)
}
