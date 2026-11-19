package com.paperchat.feature.chat

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.ZoneId

/** R-07：阅读页副标题时间与段落切分的纯逻辑。 */
class ReaderPageStateTest {

    private val zone = ZoneId.of("Asia/Shanghai")

    @Test
    fun justFetchedShowsCurrentRead() {
        assertThat(readerStampLabel(fetchedAt = 0L, fromCache = false, zone = zone))
            .isEqualTo("刚刚读取")
    }

    @Test
    fun cachedShowsLocalDateTime() {
        val fetchedAt = java.time.LocalDateTime.of(2026, 11, 19, 14, 32)
            .atZone(zone)
            .toInstant()
            .toEpochMilli()

        assertThat(readerStampLabel(fetchedAt = fetchedAt, fromCache = true, zone = zone))
            .isEqualTo("缓存于 2026-11-19 14:32")
    }

    @Test
    fun paragraphsDropBlankLinesAndTrim() {
        val text = " 第一段 \n\n  第二段  \n第三段\n"

        assertThat(readerParagraphs(text)).containsExactly("第一段", "第二段", "第三段").inOrder()
        assertThat(readerParagraphs("   ")).isEmpty()
    }
}
