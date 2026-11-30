package com.paperchat.data.pdf

import android.content.Context
import com.paperchat.data.attachments.BudgetedTextStripper
import com.paperchat.data.attachments.PdfParseBudget
import com.paperchat.data.attachments.PdfParseBudgetException
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import java.io.File

/**
 * R-13：按页提取 PDF 文本层（PDFBox）。
 *
 * 文档只在第一次取文字时打开，之后复用；调用方保证同一实例只在单一线程使用
 * （[pageText] / [close] 内部另加锁）。扫描页会返回空串，由调用方判定「没有可提取的文字」。
 *
 * 单页提取受 [PdfParseBudget] 约束：畸形或超大的页面不会无限占用 IO 线程，
 * 超限时转成 [PdfDocumentException]（原因可直接显示）。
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
        if (file.length() > PdfParseBudget.MAX_PDF_BYTES) {
            throw PdfDocumentException(PdfParseBudget.TOO_LARGE_MESSAGE)
        }
        val budget = PdfParseBudget()
        val doc = openDocument()
        val stripper = BudgetedTextStripper(budget).apply {
            startPage = pageIndex + 1
            endPage = pageIndex + 1
        }
        return try {
            stripper.getText(doc)
        } catch (error: PdfParseBudgetException) {
            // 畸形 / 超大页面不能拖死 IO 线程：转成与渲染失败同一套可显示原因。
            throw PdfDocumentException(error.reason, error)
        }
    }

    /**
     * R-15C：读取 PDF 自带大纲。
     *
     * 与 [pageText] 共用同一个 `PDDocument`；扫描件、没有大纲或全部条目无法解析页码时
     * 返回空列表，由界面决定不显示目录入口，不抛错。
     */
    @Synchronized
    fun outline(): List<RawOutlineItem> {
        if (!file.isFile) throw PdfDocumentException(PdfPageRenderer.ERROR_MISSING)
        val doc = openDocument()
        val outline = doc.documentCatalog.documentOutline ?: return emptyList()
        val budget = intArrayOf(PdfOutlineRules.MAX_ITEMS)
        return collectOutline(outline.children().toList(), doc, depth = 0, budget = budget)
    }

    private fun openDocument(): PDDocument {
        PDFBoxResourceLoader.init(appContext)
        return document ?: PDDocument
            .load(file, MemoryUsageSetting.setupTempFileOnly())
            .also { document = it }
    }

    private fun collectOutline(
        items: List<PDOutlineItem>,
        doc: PDDocument,
        depth: Int,
        budget: IntArray,
    ): List<RawOutlineItem> {
        if (items.isEmpty() || depth >= PdfOutlineRules.MAX_DEPTH || budget[0] <= 0) {
            return emptyList()
        }
        val result = mutableListOf<RawOutlineItem>()
        for (item in items) {
            if (budget[0] <= 0) break
            budget[0]--
            val pageIndex = runCatching {
                item.findDestinationPage(doc)?.let { page ->
                    doc.pages.indexOf(page).takeIf { it >= 0 }
                }
            }.getOrNull()
            result += RawOutlineItem(
                title = item.title.orEmpty(),
                pageIndex = pageIndex,
                children = collectOutline(
                    items = item.children().toList(),
                    doc = doc,
                    depth = depth + 1,
                    budget = budget,
                ),
            )
        }
        return result
    }

    @Synchronized
    fun close() {
        val doc = document ?: return
        document = null
        runCatching { doc.close() }
    }
}
