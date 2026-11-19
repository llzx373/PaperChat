package com.paperchat.data.reader

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/** 抓取方式：供应商抓取或设备直连。 */
object ReaderMethod {
    const val DEEPSEEK = "deepseek"
    const val DIRECT = "direct"
}

/**
 * R-07：一条阅读缓存。
 *
 * 字段与需求文档一致：`url` 是规范化 URL（无 fragment、保留查询），
 * `method` 记录正文来自 [ReaderMethod]；[text] 已截断到 [HtmlReader.MAX_TEXT_LENGTH]。
 */
@Serializable
data class ReaderPage(
    val url: String,
    val title: String,
    val domain: String,
    val text: String,
    val fetchedAt: Long,
    val method: String,
    val truncated: Boolean = false,
) {
    val charCount: Int get() = text.length
}

/**
 * R-07：`cacheDir/reader/<sha256(normalizedUrl)>.json` 的读写与淘汰。
 *
 * - 写入先写临时文件再原子重命名，进程被杀不会留下半截 JSON；
 * - 上限 200 条 / 20MB，按 `fetchedAt` 从旧到新淘汰；
 * - 只存在缓存目录，不进入 `.paperchat`、备份、统计与模型上下文。
 *
 * 所有方法都是阻塞 IO，调用方必须在 `Dispatchers.IO` 上执行（仓库层负责）。
 */
class ReaderCache(
    private val dir: File,
    private val clock: () -> Long = System::currentTimeMillis,
    private val maxEntries: Int = MAX_ENTRIES,
    private val maxBytes: Long = MAX_BYTES,
) {
    private val lock = Any()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun fileFor(normalizedUrl: String): File =
        File(dir, "${ReaderUrls.cacheKey(normalizedUrl)}.json")

    /** 命中返回缓存；文件缺失、损坏或 URL 对不上都按未命中处理。 */
    fun read(normalizedUrl: String): ReaderPage? = synchronized(lock) {
        val file = fileFor(normalizedUrl)
        if (!file.isFile) return@synchronized null
        runCatching { json.decodeFromString(ReaderPage.serializer(), file.readText()) }
            .getOrNull()
            ?.takeIf { it.url == normalizedUrl && it.text.isNotBlank() }
    }

    /** 是否仍在 7 天 TTL 内。 */
    fun isFresh(page: ReaderPage): Boolean =
        clock() - page.fetchedAt <= ReaderUrls.CACHE_TTL_MS

    /** 写入（覆盖）并顺带淘汰；失败时返回 false，不影响已经读到的正文。 */
    fun write(page: ReaderPage): Boolean = synchronized(lock) {
        return try {
            dir.mkdirs()
            val target = fileFor(page.url)
            val temp = File(dir, "${target.name}.tmp")
            temp.writeText(json.encodeToString(ReaderPage.serializer(), page))
            if (!temp.renameTo(target)) {
                target.delete()
                check(temp.renameTo(target)) { "无法重命名阅读缓存" }
            }
            pruneLocked()
            true
        } catch (_: Exception) {
            false
        }
    }

    /** 按 `fetchedAt` 从旧到新淘汰，直到条目与体积都在上限内。 */
    fun prune() = synchronized(lock) { pruneLocked() }

    /** 清空阅读缓存；返回删除的文件数。只动本目录，不碰附件、图片与资料架。 */
    fun clear(): Int = synchronized(lock) {
        val files = dir.listFiles()?.toList().orEmpty()
        var removed = 0
        files.forEach { file ->
            if (file.deleteRecursively()) removed++
        }
        removed
    }

    fun entryCount(): Int = synchronized(lock) {
        dir.listFiles { file -> file.isFile && file.name.endsWith(".json") }?.size ?: 0
    }

    private fun pruneLocked() {
        val files = dir.listFiles { file -> file.isFile && file.name.endsWith(".json") }
            ?.toList()
            .orEmpty()
        if (files.isEmpty()) return

        // 快路径：没超上限就不解析任何文件（缓存命中是常态，没必要每次写入都读一遍全部条目）。
        var totalBytes = files.sumOf { it.length() }
        if (files.size <= maxEntries && totalBytes <= maxBytes) return

        val entries = mutableListOf<Pair<File, Long>>()
        files.forEach { file ->
            val page = runCatching {
                json.decodeFromString(ReaderPage.serializer(), file.readText())
            }.getOrNull()
            if (page == null) {
                // 损坏的缓存不可用，直接删掉；下次点击会重新抓取。
                totalBytes -= file.length()
                file.delete()
            } else {
                entries += file to page.fetchedAt
            }
        }

        var count = entries.size
        entries.sortedBy { it.second }.forEach { (file, _) ->
            if (count <= maxEntries && totalBytes <= maxBytes) return
            val size = file.length()
            if (file.delete()) {
                count--
                totalBytes -= size
            }
        }
    }

    companion object {
        const val MAX_ENTRIES = 200
        const val MAX_BYTES = 20L * 1024L * 1024L
        const val DIRECTORY_NAME = "reader"

        fun forContextCacheDir(cacheDir: File): ReaderCache =
            ReaderCache(File(cacheDir, DIRECTORY_NAME))
    }
}
