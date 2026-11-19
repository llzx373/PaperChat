package com.paperchat.data.pdf

import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File

/**
 * R-13：按页提取 PDF 文本层（PDFBox）。
 *
 * 文档只在第一次取文字时打开，之后复用；调用方保证同一实例只在单一线程使用
 * （[pageText] / [close] 内部另加锁）。扫描页会返回空串，由调用方判定「没有可提取的文字」。
 *
 * 不记录页面文本到日志，也不把结果写入数据库。
 */
class PdfPageTextReader(
    context: Context,
    private val file: File,
) {
    private val appContext = context.applicationContext
    private var document: PDDocument? = null

    @Synchronized
    fun pageText(pageIndex: Int): String {
        if (!file.isFile) throw PdfDocumentException(PdfPageRenderer.ERROR_MISSING)
        PDFBoxResourceLoader.init(appContext)
        val doc = document ?: PDDocument
            .load(file, MemoryUsageSetting.setupTempFileOnly())
            .also { document = it }
        val stripper = PDFTextStripper().apply {
            startPage = pageIndex + 1
            endPage = pageIndex + 1
        }
        return stripper.getText(doc)
    }

    @Synchronized
    fun close() {
        val doc = document ?: return
        document = null
        runCatching { doc.close() }
    }
}
