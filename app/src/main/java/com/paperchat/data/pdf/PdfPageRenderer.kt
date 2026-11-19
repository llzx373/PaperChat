package com.paperchat.data.pdf

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** 打开 / 渲染 PDF 失败，[reason] 是可直接显示给用户的简体中文说明。 */
class PdfDocumentException(
    val reason: String,
    cause: Throwable? = null,
) : Exception(reason, cause)

/**
 * R-13：`android.graphics.pdf.PdfRenderer` 的薄封装。
 *
 * 只在调用方给定的单一线程上使用；[renderPage] 与 [close] 内部再加一把锁，
 * 保证「返回时关闭」不会撞上正在进行的渲染。每次渲染后立刻关闭 `Page`，
 * 不长期持有原生页面对象。
 */
class PdfPageRenderer private constructor(
    private val descriptor: ParcelFileDescriptor,
    private val renderer: PdfRenderer,
) {
    private val lock = Any()
    private var closed = false

    val pageCount: Int
        get() = synchronized(lock) {
            if (closed) 0 else renderer.pageCount
        }

    /**
     * 渲染一页。
     *
     * 目标宽度 = 页面可用宽度像素；同时限制最长边 ≤ [maxLongEdgePx]，
     * ARGB_8888、白底、`RENDER_MODE_FOR_DISPLAY`。
     */
    fun renderPage(
        pageIndex: Int,
        targetWidthPx: Int,
        maxLongEdgePx: Int = PdfReaderRules.MAX_PAGE_LONG_EDGE_PX,
    ): Bitmap = synchronized(lock) {
        if (closed) throw PdfDocumentException(ERROR_CLOSED)
        val safeWidth = targetWidthPx.coerceAtLeast(1)
        val safeLongEdge = maxLongEdgePx.coerceAtLeast(1)
        try {
            renderer.openPage(pageIndex).use { page ->
                val pageWidth = page.width
                val pageHeight = page.height
                if (pageWidth <= 0 || pageHeight <= 0) {
                    throw PdfDocumentException("页面尺寸异常，无法显示")
                }
                val scale = min(
                    safeWidth.toFloat() / pageWidth,
                    safeLongEdge.toFloat() / max(pageWidth, pageHeight),
                ).coerceAtLeast(0.01f)
                val width = (pageWidth * scale).roundToInt().coerceAtLeast(1)
                val height = (pageHeight * scale).roundToInt().coerceAtLeast(1)
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                try {
                    Canvas(bitmap).drawColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                } catch (error: Exception) {
                    bitmap.recycle()
                    throw PdfDocumentException("页面渲染失败", error)
                }
                bitmap
            }
        } catch (error: PdfDocumentException) {
            throw error
        } catch (error: Exception) {
            throw PdfDocumentException("页面渲染失败", error)
        }
    }

    fun close() {
        synchronized(lock) {
            if (closed) return
            closed = true
            runCatching { renderer.close() }
            runCatching { descriptor.close() }
        }
    }

    companion object {
        const val ERROR_CLOSED = "PDF 已关闭"
        const val ERROR_MISSING = "文件不存在或已被删除"
        const val ERROR_ENCRYPTED = "已加密，暂不支持"
        const val ERROR_CORRUPT = "PDF 格式损坏，无法打开"

        /**
         * 打开一个 PDF。
         *
         * 加密文档在 `PdfRenderer` 构造时抛 `SecurityException`，映射为
         * 「已加密，暂不支持」；文件不存在的错误与「损坏」分开，方便错误态给出不同动作。
         */
        fun open(file: File): PdfPageRenderer {
            if (!file.isFile || !file.canRead()) throw PdfDocumentException(ERROR_MISSING)
            val descriptor = try {
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            } catch (error: FileNotFoundException) {
                throw PdfDocumentException(ERROR_MISSING, error)
            } catch (error: Exception) {
                throw PdfDocumentException(ERROR_MISSING, error)
            }
            val renderer = try {
                PdfRenderer(descriptor)
            } catch (error: SecurityException) {
                runCatching { descriptor.close() }
                throw PdfDocumentException(ERROR_ENCRYPTED, error)
            } catch (error: IOException) {
                runCatching { descriptor.close() }
                throw PdfDocumentException(ERROR_CORRUPT, error)
            } catch (error: Exception) {
                runCatching { descriptor.close() }
                throw PdfDocumentException(ERROR_CORRUPT, error)
            }
            return try {
                if (renderer.pageCount <= 0) {
                    throw PdfDocumentException("PDF 没有页面")
                }
                PdfPageRenderer(descriptor, renderer)
            } catch (error: Exception) {
                runCatching { renderer.close() }
                runCatching { descriptor.close() }
                throw if (error is PdfDocumentException) error else PdfDocumentException(ERROR_CORRUPT, error)
            }
        }
    }
}
