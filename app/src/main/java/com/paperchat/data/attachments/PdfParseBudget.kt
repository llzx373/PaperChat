package com.paperchat.data.attachments

import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.IOException

/**
 * PDF 文本层提取的时间 / 字符预算（纯 JVM，不依赖 Android，便于单测）。
 *
 * 用户提供的 PDF 可能是畸形或超大的：PDFBox 的 `getText` 会在一条有问题的内容流上
 * 一直跑下去，占住 IO 线程且没有上限。预算在每输出一个词、以及每处理 512 个字形时
 * 检查一次，超时或超长就抛 [PdfParseBudgetException]，由调用方转成用户可读的错误。
 *
 * 不用 `Thread.stop` 打断解析——那会在 PDFBox 内部留下半关闭的临时文件与流。
 * 代价是 `PDDocument.load` 本身无法中断，预算只能在它返回后生效。
 *
 * @param maxChars 一次解析最多输出的字符数。
 * @param maxMillis 一次解析（含首次加载）最多占用的毫秒数。
 * @param clockNanos 单调时钟；单测注入固定值以覆盖超时分支。
 */
class PdfParseBudget(
    val maxChars: Int = MAX_TEXT_CHARS,
    val maxMillis: Long = MAX_MILLIS,
    private val clockNanos: () -> Long = System::nanoTime,
) {
    private val startNanos: Long = clockNanos()

    private val timeoutNanos: Long =
        maxMillis.coerceIn(0L, Long.MAX_VALUE / NANOS_PER_MILLI) * NANOS_PER_MILLI

    /** 已记录的字符数，单测用来断言累计口径。 */
    var writtenChars: Int = 0
        private set

    /**
     * 记录一段输出并按「截止时间 → 字符数」判定；超限抛 [PdfParseBudgetException]。
     *
     * [nowNanos] 必须与构造时注入的时钟同源（默认取 [System.nanoTime]）。
     */
    fun record(chars: Int, nowNanos: Long = clockNanos()) {
        writtenChars += chars.coerceAtLeast(0)
        check(nowNanos)
        if (writtenChars > maxChars) {
            throw PdfParseBudgetException(TOO_LONG_MESSAGE)
        }
    }

    /** 只检查截止时间；超时抛 [PdfParseBudgetException]。 */
    fun check(nowNanos: Long = clockNanos()) {
        if (nowNanos - startNanos >= timeoutNanos) {
            throw PdfParseBudgetException(TIMEOUT_MESSAGE)
        }
    }

    companion object {
        /** 单次解析的截止时间：10 页文本正常不到 1 秒，10 秒足够宽松。 */
        const val MAX_MILLIS = 10_000L

        /** 单次解析最多输出的字符数：10 页 × 5 万字，约为 40,000 字截断上限的 12 倍。 */
        const val MAX_TEXT_CHARS = 500_000

        /** 提取器自身的体积防线；与附件 / 资料架的 20MB 上限一致（单测保证不漂移）。 */
        const val MAX_PDF_BYTES = 20L * 1024 * 1024

        const val TIMEOUT_MESSAGE = "PDF 解析超时，请尝试拆分或压缩后重试"
        const val TOO_LONG_MESSAGE = "PDF 文字过多，已停止解析，请尝试拆分后重试"
        const val TOO_LARGE_MESSAGE = "PDF 文件超过 20MB，无法解析"

        private const val NANOS_PER_MILLI = 1_000_000L
    }
}

/** PDF 解析超出预算；[reason] 是可直接显示给用户的简体中文说明。 */
class PdfParseBudgetException(
    val reason: String,
    cause: Throwable? = null,
) : IOException(reason, cause)

/**
 * 带预算的 [PDFTextStripper]。
 *
 * 输出内容与原生 stripper 完全一致（两个重写都先记账再调 `super`），
 * 预算内正常完成时结果与改动前逐字相同；只有超限时才会提前抛出。
 */
internal class BudgetedTextStripper(
    private val budget: PdfParseBudget,
) : PDFTextStripper() {
    private var glyphsSinceCheck = 0

    override fun writeString(text: String, textPositions: List<TextPosition>) {
        budget.record(text.length)
        super.writeString(text, textPositions)
    }

    /**
     * `writeString` 一次只覆盖一个词：没有空格的畸形内容流可能整页只有一个词，
     * 所以再按字形数定期检查截止时间（512 个字形一次，检查本身不构成开销）。
     */
    override fun processTextPosition(text: TextPosition) {
        glyphsSinceCheck++
        if (glyphsSinceCheck >= GLYPHS_PER_CHECK) {
            glyphsSinceCheck = 0
            budget.check()
        }
        super.processTextPosition(text)
    }

    private companion object {
        const val GLYPHS_PER_CHECK = 512
    }
}
