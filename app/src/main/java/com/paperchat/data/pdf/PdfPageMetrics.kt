package com.paperchat.data.pdf

import android.content.res.Resources
import kotlin.math.min

/**
 * R-13：页面渲染宽度与缩放辅助（纯计算，JVM 单测可覆盖）。
 *
 * 阅读页全幅显示：可用宽度取屏幕宽度减 32dp，最大 1,000dp；渲染像素宽度还要乘屏幕密度，
 * 最终由 [PdfPageRenderer.renderPage] 限制最长边 ≤ 2,048px。
 */
object PdfPageMetrics {

    /** 阅读页内容宽度（dp）：可用宽度减 32dp，最大 1,000dp，至少 1dp。 */
    fun contentWidthDp(availableWidthDp: Float): Float =
        (availableWidthDp - PdfReaderRules.PAGE_HORIZONTAL_INSET_DP * 2)
            .coerceAtMost(PdfReaderRules.PAGE_MAX_WIDTH_DP.toFloat())
            .coerceAtLeast(1f)

    /** 页面渲染目标宽度（px）= 内容宽度 dp × density。 */
    fun targetWidthPx(
        availableWidthDp: Float,
        density: Float,
        screenWidthPx: Int = 0,
    ): Int {
        val widthDp = if (availableWidthDp > 0f) {
            contentWidthDp(availableWidthDp)
        } else {
            // 首帧还没拿到 Compose 约束时退到屏幕宽度：仍然保证左右各 16dp 的纸色边。
            val densitySafe = density.coerceAtLeast(1f)
            contentWidthDp(screenWidthPx / densitySafe)
        }
        return (widthDp * density.coerceAtLeast(1f)).toInt().coerceIn(1, Int.MAX_VALUE)
    }

    /** 页面显示缩放夹取；双击在 1× 与 2× 之间切换。 */
    fun clampZoom(zoom: Float): Float =
        zoom.coerceIn(PdfReaderRules.MIN_ZOOM, PdfReaderRules.MAX_ZOOM)

    fun doubleTapZoom(current: Float): Float =
        if (current > PdfReaderRules.MIN_ZOOM + 0.01f) {
            PdfReaderRules.MIN_ZOOM
        } else {
            PdfReaderRules.DOUBLE_TAP_ZOOM
        }

    /**
     * 放大后可拖动的最大位移：内容半宽 × (缩放 - 1)，保证页面不会被拖出可视区太远。
     */
    fun maxPan(sizePx: Float, zoom: Float): Float =
        (sizePx * (clampZoom(zoom) - 1f) / 2f).coerceAtLeast(0f)

    fun clampPan(offset: Float, sizePx: Float, zoom: Float): Float {
        val limit = maxPan(sizePx, zoom)
        return offset.coerceIn(-limit, limit)
    }

    /** 供 `ParcelFileDescriptor` 之外的调用方复用的内存换算：位图缓存上限。 */
    fun cacheBudgetBytes(resources: Resources? = null): Int {
        val maxHeap = Runtime.getRuntime().maxMemory()
        val byHeap = (maxHeap / 8).coerceAtMost(PdfReaderRules.MAX_RENDER_CACHE_BYTES.toLong())
        return min(
            PdfReaderRules.MAX_RENDER_CACHE_BYTES.toLong(),
            byHeap.coerceAtLeast(16L * 1024 * 1024),
        ).toInt()
    }
}
