package com.paperchat.ui.markdown

import android.content.ComponentCallbacks2
import android.util.LruCache

/**
 * Mermaid 图表（20MB）与公式（16MB）的位图缓存是进程级对象，不随页面销毁，
 * 只能由 `PaperChatApp.onTrimMemory` / `onLowMemory` 主动回收。
 *
 * 回收分级（level 越大表示内存越紧张）：
 * - 小于 [ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE]：保留不动，前台仍有余量；
 * - [ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE]：只保留 3/4，先丢最久未用的；
 * - [ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW]：至少清掉一半；
 * - [ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL] 及以上（含 UI_HIDDEN / BACKGROUND /
 *   MODERATE / COMPLETE，以及没有 level 的 `onLowMemory`）：全部清空。
 *
 * [LruCache] 只把条目移出缓存，不会 `Bitmap.recycle()`：正在显示的位图仍被组合层持有，
 * 继续绘制安全；回收后再遇到同一张图表 / 公式会缓存未命中并重新渲染。
 */
internal fun trimBitmapCacheOnMemoryPressure(cache: LruCache<*, *>, level: Int) {
    if (level < ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE) return
    // LruCache 内部方法本身已经 synchronized，这里再套上调用点同款 cache 锁，
    // 让「读占用 → 算保留量 → 清理」相对渲染线程的 get / put 保持原子。
    synchronized(cache) {
        val retained = retainedBitmapCacheBytes(level, cache.size())
        if (retained <= 0) cache.evictAll() else cache.trimToSize(retained)
    }
}

/** 纯函数，便于 JVM 单测：返回回收后应保留的缓存字节数，0 表示清空。 */
internal fun retainedBitmapCacheBytes(level: Int, currentBytes: Int): Int {
    if (currentBytes <= 0) return 0
    return when {
        level < ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE -> currentBytes
        level < ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> currentBytes / 4 * 3
        level < ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> currentBytes / 2
        else -> 0
    }
}
