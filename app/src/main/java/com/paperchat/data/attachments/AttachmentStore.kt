package com.paperchat.data.attachments

import android.content.Context
import java.io.File
import java.util.UUID

class AttachmentStore(context: Context) {
    private val appContext = context.applicationContext
    private val rootDir: File = File(appContext.filesDir, ROOT_NAME)

    fun conversationDir(conversationId: String): File {
        FileExtensions.requireSafePathSegment(conversationId)
        return File(rootDir, conversationId).apply { mkdirs() }
    }

    fun newFile(conversationId: String, extension: String): File {
        val safeExtension = sanitizeExtension(extension)
        return File(
            conversationDir(conversationId),
            "${UUID.randomUUID()}.$safeExtension",
        )
    }

    fun deleteFile(path: String?) {
        if (path.isNullOrBlank()) return
        val file = File(path)
        if (file.exists()) file.delete()
    }

    fun deleteConversation(conversationId: String) {
        if (runCatching { FileExtensions.requireSafePathSegment(conversationId) }.isFailure) return
        File(rootDir, conversationId).deleteRecursively()
    }

    fun clearAll() {
        rootDir.deleteRecursively()
    }

    fun cleanupOrphans(knownPaths: Set<String>) {
        if (!rootDir.exists()) return
        rootDir.walkTopDown()
            .filter { it.isFile }
            .forEach { file ->
                if (file.absolutePath !in knownPaths) file.delete()
            }
        rootDir.walkBottomUp()
            .filter { it.isDirectory && it != rootDir }
            .forEach { dir ->
                if (dir.listFiles().isNullOrEmpty()) dir.delete()
            }
    }

    companion object {
        const val ROOT_NAME = "attachments"

        /** 扩展名清洗：与资料架共用 [FileExtensions] 的规则。 */
        fun sanitizeExtension(extension: String): String = FileExtensions.sanitize(extension)
    }
}
