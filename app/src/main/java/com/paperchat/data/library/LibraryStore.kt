package com.paperchat.data.library

import android.content.Context
import com.paperchat.data.attachments.FileExtensions
import java.io.File
import java.util.UUID

/**
 * 资料架文件存储（R-06）。
 *
 * 根目录 `filesDir/library/`，文件路径 `library/<id>.<ext>`。与附件目录
 * （`filesDir/attachments/`）分开管理：
 * - 删除资料只删资料目录里的文件，历史消息附件不受影响；
 * - 清理缓存（`StorageManager.clearCache`）只清 `cacheDir`，不动资料；
 * - 孤儿清理只删不在 `library_documents.storedPath` 里的文件。
 */
class LibraryStore(context: Context) {
    private val appContext = context.applicationContext
    private val rootDir: File = File(appContext.filesDir, LibraryRules.ROOT_NAME)

    fun rootDir(): File = rootDir

    /**
     * 生成资料文件路径；目录按需创建。
     *
     * [unique] 为 true 时在文件名里附加短随机后缀：备份替换恢复沿用原资料 ID，
     * 直接用 ID 当文件名会先覆盖本机旧文件，一旦恢复失败就同时丢掉旧资料文件。
     */
    fun newFile(id: String, extension: String, unique: Boolean = false): File {
        FileExtensions.requireSafePathSegment(id)
        rootDir.mkdirs()
        val suffix = if (unique) "-${UUID.randomUUID().toString().take(8)}" else ""
        return File(rootDir, "$id$suffix.${LibraryRules.sanitizeExtension(extension)}")
    }

    /**
     * 只删除资料目录内的文件：路径来自数据库，但防御性地校验父目录，避免误删附件或
     * 用户文件。返回是否真的删掉了。
     */
    fun deleteFile(path: String?): Boolean {
        if (path.isNullOrBlank()) return false
        val file = File(path)
        val parent = file.parentFile?.canonicalPath ?: return false
        if (parent != rootDir.canonicalPath) return false
        return file.exists() && file.delete()
    }

    fun clearAll() {
        rootDir.deleteRecursively()
    }

    /** 删除不在 [knownPaths] 中的资料文件；只处理资料目录。 */
    fun cleanupOrphans(knownPaths: Set<String>) {
        if (!rootDir.exists()) return
        val known = knownPaths.mapNotNullTo(mutableSetOf()) { path ->
            runCatching { File(path).canonicalPath }.getOrNull()
        }
        rootDir.walkTopDown()
            .filter { it.isFile }
            .forEach { file ->
                val canonical = runCatching { file.canonicalPath }.getOrNull() ?: return@forEach
                if (canonical !in known) file.delete()
            }
        rootDir.walkBottomUp()
            .filter { it.isDirectory && it != rootDir }
            .forEach { dir -> if (dir.listFiles().isNullOrEmpty()) dir.delete() }
    }

    fun directoryBytes(): Long = if (!rootDir.exists()) {
        0L
    } else {
        rootDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    fun allFiles(): List<File> =
        if (!rootDir.exists()) emptyList() else rootDir.walkTopDown().filter { it.isFile }.toList()
}
