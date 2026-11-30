package com.paperchat.data.attachments

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * 解析预算的三条分支：正常通过、超时、超字符数。
 *
 * 时钟由构造参数注入固定值，不依赖真实耗时，也不会因为机器快慢而不稳定；
 * 真实 PDF 的「卡住」无法在 JVM 单测里稳定复现，因此不写这类脆弱测试。
 */
class PdfParseBudgetTest {

    @Test
    fun normalParseStaysWithinBudget() {
        val budget = PdfParseBudget(maxChars = 100, maxMillis = 1_000, clockNanos = { 0L })

        // 40 + 40 = 80 字，999ms < 1000ms：两个上限都没碰到。
        budget.record(chars = 40, nowNanos = 1_000)
        budget.record(chars = 40, nowNanos = 999_000_000)

        assertThat(budget.writtenChars).isEqualTo(80)
    }

    @Test
    fun reachingCharacterLimitThrowsTooLong() {
        val budget = PdfParseBudget(maxChars = 10, maxMillis = 1_000, clockNanos = { 0L })

        // 恰好等于上限仍算通过（与 40,000 字截断的「不超过」口径一致）。
        budget.record(chars = 10, nowNanos = 0)
        assertThat(budget.writtenChars).isEqualTo(10)

        val error = assertThrows(PdfParseBudgetException::class.java) {
            budget.record(chars = 1, nowNanos = 0)
        }

        assertThat(error.reason).isEqualTo(PdfParseBudget.TOO_LONG_MESSAGE)
        assertThat(error.message).isEqualTo(PdfParseBudget.TOO_LONG_MESSAGE)
    }

    @Test
    fun reachingDeadlineThrowsTimeoutEvenWithoutOutput() {
        val budget = PdfParseBudget(maxChars = 100, maxMillis = 100, clockNanos = { 0L })

        // 99ms 还没有超时：`check` 只比较截止时间，没有输出也不影响判定。
        budget.check(nowNanos = 99_999_999)

        val error = assertThrows(PdfParseBudgetException::class.java) {
            budget.check(nowNanos = 100_000_000)
        }

        assertThat(error.reason).isEqualTo(PdfParseBudget.TIMEOUT_MESSAGE)
    }

    @Test
    fun recordAlsoChecksDeadline() {
        val budget = PdfParseBudget(maxChars = 1_000, maxMillis = 50, clockNanos = { 0L })

        val error = assertThrows(PdfParseBudgetException::class.java) {
            budget.record(chars = 1, nowNanos = 1_000_000_000)
        }

        assertThat(error.reason).isEqualTo(PdfParseBudget.TIMEOUT_MESSAGE)
    }

    @Test
    fun defaultsAreGenerousAndMatchUploadLimit() {
        // 10 页 × 5 万字、10 秒：正常论文远低于该上限，只在畸形文档上生效。
        assertThat(PdfParseBudget.MAX_MILLIS).isEqualTo(10_000L)
        assertThat(PdfParseBudget.MAX_TEXT_CHARS)
            .isGreaterThan(DocumentTextDensity.MAX_TEXT_CHARS * 10)
        // 提取器自身的体积防线必须与附件 / 资料架的 20MB 上限保持一致。
        assertThat(PdfParseBudget.MAX_PDF_BYTES).isEqualTo(AttachmentProcessor.MAX_FILE_BYTES)
    }
}
