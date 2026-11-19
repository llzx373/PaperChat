package com.paperchat.data.pdf

import android.content.Context

/**
 * R-13：PDF 阅读页「上次读到第几页」的偏好存储。
 *
 * 只写独立的 `pdf_reader` SharedPreferences，不新增 Room 表、不进入 `.paperchat` 备份；
 * 删除附件 / 资料后残留的键允许惰性忽略（不同文档按 sourceKey 互不影响）。
 *
 * 存储接口拆出来是为了 JVM 单测能覆盖「写入 → 读回 → 越界回第 1 页」，
 * 不必在单测里加载 Android 的 SharedPreferences。
 */
interface PdfPagePreferenceStore {
    /** 读回 1 基页码；没有记录返回 null。 */
    fun readPage(sourceKey: String): Int?

    /** 写入 1 基页码。 */
    fun writePage(sourceKey: String, pageNumber: Int)
}

class PdfPagePreferences(private val store: PdfPagePreferenceStore) {

    /** 已记录的页码（可能超出当前文档页数，由 [resolvedPageNumber] 收敛）。 */
    fun storedPageNumber(sourceKey: String): Int? =
        store.readPage(sourceKey)?.takeIf { it >= 1 }

    /** 打开时定位的页码：记录有效（1..pageCount）就用它，否则第 1 页。 */
    fun resolvedPageNumber(sourceKey: String, pageCount: Int): Int =
        PdfReaderRules.initialPageNumber(store.readPage(sourceKey), pageCount)

    /** 只在页码合法时写入，避免把 0 / 负数记成偏好。 */
    fun savePageNumber(sourceKey: String, pageNumber: Int) {
        if (sourceKey.isBlank() || pageNumber < 1) return
        store.writePage(sourceKey, pageNumber)
    }
}

/** 真实实现：`pdf_reader` 单独文件，不与其他设置混写。 */
class SharedPreferencesPdfPageStore(context: Context) : PdfPagePreferenceStore {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun readPage(sourceKey: String): Int? {
        val value = prefs.getInt(prefKey(sourceKey), 0)
        return if (value >= 1) value else null
    }

    override fun writePage(sourceKey: String, pageNumber: Int) {
        prefs.edit().putInt(prefKey(sourceKey), pageNumber).apply()
    }

    fun clear(sourceKey: String) {
        prefs.edit().remove(prefKey(sourceKey)).apply()
    }

    private fun prefKey(sourceKey: String): String = "page:$sourceKey"

    companion object {
        const val PREFS_NAME = "pdf_reader"
    }
}
