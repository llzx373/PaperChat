package com.paperchat.data

import android.content.Context
import java.io.File

data class StorageUsage(
    val databaseBytes: Long = 0,
    val attachmentBytes: Long = 0,
) {
    val totalBytes: Long get() = databaseBytes + attachmentBytes
}

class StorageManager(context: Context) {
    private val appContext = context.applicationContext

    fun usage(): StorageUsage = StorageUsage(
        databaseBytes = databaseFiles().sumOf { it.length() },
        attachmentBytes = directorySize(attachmentsDir()) + directorySize(cacheDir()),
    )

    fun clearAttachments(): Long {
        val freed = directorySize(attachmentsDir()) + directorySize(cacheDir())
        attachmentsDir().deleteRecursively()
        cacheDir().listFiles()?.forEach { it.deleteRecursively() }
        return freed
    }

    private fun databaseFiles(): List<File> {
        val base = appContext.getDatabasePath("paperchat.db")
        return listOf(base, File("${base.path}-wal"), File("${base.path}-shm"))
            .filter { it.exists() }
    }

    private fun attachmentsDir(): File = File(appContext.filesDir, "attachments")

    private fun cacheDir(): File = appContext.cacheDir

    private fun directorySize(dir: File): Long = if (!dir.exists()) {
        0L
    } else {
        dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }
}
