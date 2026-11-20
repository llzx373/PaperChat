package com.paperchat.data.library

import android.content.ContentResolver
import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import android.net.Uri
import com.paperchat.data.AttachmentKind
import com.paperchat.data.attachments.AttachmentStore
import com.paperchat.data.attachments.DocumentTextExtractor
import com.paperchat.data.attachments.DraftAttachment
import com.paperchat.data.attachments.ScannedPdfException
import com.paperchat.data.attachments.UriMetadata
import com.paperchat.data.reader.ReaderArticle
import com.paperchat.data.reader.ReaderArticleRules
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.HexFormat
import java.util.UUID

/** 导入失败项：文件名 + 原因，行内展开显示，不弹窗。 */
data class LibraryImportFailure(
    val fileName: String,
    val reason: String,
)

/** 一次导入的结果汇总：成功 / 已存在 / 失败；[cancelled] 表示用户中途取消并已回滚。 */
data class LibraryImportResult(
    val added: List<LibraryDocumentEntity> = emptyList(),
    val duplicates: List<String> = emptyList(),
    val failures: List<LibraryImportFailure> = emptyList(),
    val cancelled: Boolean = false,
) {
    val hasContent: Boolean
        get() = added.isNotEmpty() || duplicates.isNotEmpty() || failures.isNotEmpty() || cancelled
}

/** 资料架用量：份数与总大小，供配额判定与顶栏副标题使用。 */
data class LibraryUsage(
    val count: Int,
    val totalBytes: Long,
)

/** 挂载结果：成功时带一个已复制到会话附件目录的草稿附件。 */
sealed interface LibraryMountResult {
    data class Success(val draft: DraftAttachment) : LibraryMountResult

    data class Failure(val message: String) : LibraryMountResult
}

/** R-15B：网页来源存入资料架的结果。 */
sealed interface LibrarySaveResult {
    data class Saved(val document: LibraryDocumentEntity) : LibrarySaveResult

    data class Duplicate(val existing: LibraryDocumentEntity) : LibrarySaveResult

    data class Failed(val message: String) : LibrarySaveResult
}

/**
 * 资料架仓储（R-06）。
 *
 * 导入流程严格按文档顺序：读元数据 → 复制临时文件 + SHA-256 → 哈希去重 → 提取文本 →
 * 写入资料目录与数据库。失败 / 取消 / 超限都在这里完成清理，页面只展示结果。
 */
class LibraryRepository(
    context: Context,
    private val dao: LibraryDao,
    private val store: LibraryStore,
    private val extractor: DocumentTextExtractor,
    private val attachmentStore: AttachmentStore,
) {
    private val appContext = context.applicationContext
    private val resolver: ContentResolver = appContext.contentResolver
    private val tempRoot = File(appContext.cacheDir, TEMP_DIR_NAME)

    fun observeAll(): Flow<List<LibraryDocumentEntity>> = dao.observeAll()

    fun observeCount(): Flow<Int> = dao.observeCount()

    fun observeTotalBytes(): Flow<Long> = dao.observeTotalBytes()

    /** 只按名称搜索；防抖在 ViewModel 里做。 */
    fun search(query: String): Flow<List<LibraryDocumentEntity>> =
        dao.searchByName(LibraryRules.likePattern(query))

    suspend fun get(id: String): LibraryDocumentEntity? = withContext(Dispatchers.IO) { dao.get(id) }

    suspend fun usage(): LibraryUsage = withContext(Dispatchers.IO) {
        LibraryUsage(count = dao.count(), totalBytes = dao.totalBytes())
    }

    suspend fun getAll(): List<LibraryDocumentEntity> = withContext(Dispatchers.IO) { dao.getAll() }

    /**
     * 导入 [uris]（最多 [LibraryRules.MAX_IMPORT_FILES] 个），逐文件串行处理。
     *
     * [onProgress] 在开始处理每个文件前回调（当前序号, 总数）；[cancelled] 在每个文件
     * 开始前检查，取消时删除本次已插入的资料与临时文件（[NonCancellable] 保证清理完成）。
     */
    suspend fun import(
        uris: List<Uri>,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
        cancelled: () -> Boolean = { false },
    ): LibraryImportResult = withContext(Dispatchers.IO) {
        val added = mutableListOf<LibraryDocumentEntity>()
        val duplicates = mutableListOf<String>()
        val failures = mutableListOf<LibraryImportFailure>()

        val selected = uris.take(LibraryRules.MAX_IMPORT_FILES)
        if (uris.size > LibraryRules.MAX_IMPORT_FILES) {
            failures += LibraryImportFailure(
                fileName = "其余 ${uris.size - LibraryRules.MAX_IMPORT_FILES} 个文件",
                reason = "一次最多导入 ${LibraryRules.MAX_IMPORT_FILES} 个文件",
            )
        }
        val total = selected.size
        var stopped = false

        for ((index, uri) in selected.withIndex()) {
            if (cancelled()) {
                stopped = true
                break
            }
            onProgress(index + 1, total)
            val fileName = UriMetadata.fileName(resolver, uri) ?: "文件"
            val tempDir = File(tempRoot, UUID.randomUUID().toString())
            try {
                tempDir.mkdirs()
                when (val outcome = importOne(uri, fileName, tempDir)) {
                    is SingleImport.Added -> added += outcome.document
                    is SingleImport.Duplicate -> duplicates += fileName
                    is SingleImport.Failed -> failures += LibraryImportFailure(fileName, outcome.reason)
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                failures += LibraryImportFailure(fileName, error.message ?: "导入失败")
            } finally {
                tempDir.deleteRecursively()
            }
        }
        if (!stopped && cancelled()) stopped = true

        if (stopped) {
            discard(added)
            LibraryImportResult(
                duplicates = duplicates,
                failures = failures,
                cancelled = true,
            )
        } else {
            LibraryImportResult(added = added, duplicates = duplicates, failures = failures)
        }
    }

    private sealed interface SingleImport {
        data class Added(val document: LibraryDocumentEntity) : SingleImport

        data class Duplicate(val existing: LibraryDocumentEntity) : SingleImport

        data class Failed(val reason: String) : SingleImport
    }

    private suspend fun importOne(uri: Uri, fileName: String, tempDir: File): SingleImport {
        // 1. 元数据 + 大小（能看到大小时先拒绝，避免白复制 20MB）
        val declaredSize = UriMetadata.size(resolver, uri)
        if (declaredSize != null && declaredSize > LibraryRules.MAX_FILE_BYTES) {
            return SingleImport.Failed("文件超过 20MB")
        }
        val mimeType = resolver.getType(uri)
        val format = LibraryRules.formatOf(fileName, mimeType)
            ?: return SingleImport.Failed("暂不支持该文件类型")

        // 2. 复制到临时文件并计算 SHA-256
        val temp = File(tempDir, "source.bin")
        val contentHash = copyAndHash(uri, temp)
        if (temp.length() > LibraryRules.MAX_FILE_BYTES) {
            return SingleImport.Failed("文件超过 20MB")
        }

        // 3. 哈希去重（先于配额：资料架已满时重复导入仍提示「已存在」而不是配额）
        dao.getByHash(contentHash)?.let { return SingleImport.Duplicate(it) }

        // 配额：份数与总大小都是软上限，达到即拒绝，不自动删除旧资料
        val quota = LibraryRules.quota(dao.count(), dao.totalBytes(), temp.length())
        LibraryRules.quotaMessage(quota)?.let { return SingleImport.Failed(it) }

        // 4. 文本提取（扫描版 PDF / 无文字在这里失败）
        val extracted = try {
            extractor.extractDocument(temp, format, mimeType)
        } catch (scanned: ScannedPdfException) {
            return SingleImport.Failed(LibraryRules.SCANNED_PDF_MESSAGE)
        } catch (error: Exception) {
            return SingleImport.Failed(error.message ?: "文本提取失败")
        }
        if (extracted.text.isBlank()) {
            return SingleImport.Failed(
                if (format == "pdf") LibraryRules.SCANNED_PDF_MESSAGE else LibraryRules.EMPTY_TEXT_MESSAGE,
            )
        }

        // 5. 写入资料目录与数据库
        val id = UUID.randomUUID().toString()
        val target = store.newFile(id, format)
        val entity = LibraryDocumentEntity(
            id = id,
            displayName = LibraryRules.defaultDisplayName(fileName),
            fileName = fileName.take(LibraryRules.MAX_FILE_NAME_CHARS),
            mimeType = mimeType ?: LibraryRules.mimeTypeOf(format),
            format = format,
            sizeBytes = temp.length(),
            contentHash = contentHash,
            storedPath = target.absolutePath,
            extractedText = extracted.text,
            textTruncated = extracted.truncated,
            pageCount = extracted.pageCount,
            createdAt = System.currentTimeMillis(),
        )
        try {
            temp.copyTo(target, overwrite = true)
            dao.insert(entity)
        } catch (conflict: SQLiteConstraintException) {
            target.delete()
            return SingleImport.Duplicate(dao.getByHash(contentHash) ?: entity)
        } catch (error: Exception) {
            target.delete()
            return SingleImport.Failed(error.message ?: "写入资料失败")
        }
        return SingleImport.Added(entity)
    }

    private fun copyAndHash(uri: Uri, target: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val input = resolver.openInputStream(uri) ?: error("无法读取文件")
        input.use { source ->
            target.outputStream().buffered().use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val read = source.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                    output.write(buffer, 0, read)
                }
            }
        }
        return HexFormat.of().formatHex(digest.digest())
    }

    /** 回滚本次导入：先删数据库行，再删文件（顺序与删除资料一致）。 */
    suspend fun discard(documents: List<LibraryDocumentEntity>) {
        if (documents.isEmpty()) return
        withContext(NonCancellable + Dispatchers.IO) {
            documents.forEach { document ->
                runCatching { dao.delete(document.id) }
                runCatching { store.deleteFile(document.storedPath) }
            }
        }
    }

    suspend fun rename(id: String, displayName: String): Boolean = withContext(Dispatchers.IO) {
        if (!LibraryRules.isValidDisplayName(displayName)) return@withContext false
        dao.rename(id, LibraryRules.truncateDisplayName(displayName))
        true
    }

    /**
     * 删除资料：先删数据库行，再删文件。
     *
     * 与挂载并发时，挂载读不到文件会失败并提示，不会产生半个附件。
     */
    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        val document = dao.get(id)
        dao.delete(id)
        store.deleteFile(document?.storedPath)
    }

    /**
     * R-15B：把来源阅读页的正文保存为一份本地资料。
     *
     * 先按规范化 URL 去重，再按内容哈希去重；同一来源更新后再次保存不会覆盖旧快照，
     * 而是提示已存在。文件为 UTF-8 `.md`，模型可见文本截断到 40,000 字。
     */
    suspend fun saveReaderPage(article: ReaderArticle): LibrarySaveResult =
        withContext(Dispatchers.IO) {
            val url = LibraryRules.safeSourceUrl(article.url)
                ?: return@withContext LibrarySaveResult.Failed("链接无效，无法保存")
            val text = article.text.trim()
            if (text.isEmpty()) {
                return@withContext LibrarySaveResult.Failed("正文为空，无法保存")
            }

            dao.getBySourceUrl(url)?.let { return@withContext LibrarySaveResult.Duplicate(it) }
            val hash = ReaderArticleRules.contentHash(text)
            dao.getByHash(hash)?.let { return@withContext LibrarySaveResult.Duplicate(it) }

            val bytes = text.toByteArray(Charsets.UTF_8)
            val quota = LibraryRules.quota(
                documentCount = dao.count(),
                totalBytes = dao.totalBytes(),
                incomingBytes = bytes.size.toLong(),
            )
            LibraryRules.quotaMessage(quota)?.let {
                return@withContext LibrarySaveResult.Failed(it)
            }

            val id = UUID.randomUUID().toString()
            val target = store.newFile(id, "md")
            try {
                target.writeBytes(bytes)
                val entity = LibraryDocumentEntity(
                    id = id,
                    displayName = ReaderArticleRules.displayName(article.title),
                    fileName = ReaderArticleRules.fileName(article.title),
                    mimeType = "text/markdown",
                    format = "md",
                    sizeBytes = target.length(),
                    contentHash = hash,
                    storedPath = target.absolutePath,
                    extractedText = ReaderArticleRules.extractedText(text),
                    textTruncated = ReaderArticleRules.isTruncated(text, article.truncated),
                    pageCount = null,
                    createdAt = System.currentTimeMillis(),
                    sourceUrl = url,
                )
                dao.insert(entity)
                LibrarySaveResult.Saved(entity)
            } catch (cancel: CancellationException) {
                target.delete()
                throw cancel
            } catch (conflict: SQLiteConstraintException) {
                target.delete()
                val existing = dao.getByHash(hash) ?: dao.getBySourceUrl(url)
                if (existing != null) {
                    LibrarySaveResult.Duplicate(existing)
                } else {
                    LibrarySaveResult.Failed("保存资料失败")
                }
            } catch (error: Exception) {
                target.delete()
                LibrarySaveResult.Failed(error.message ?: "保存资料失败")
            }
        }

    /**
     * 挂载到会话：复制资料文件到会话附件目录，以已有提取文本生成草稿附件。
     *
     * 复制而非引用：删除资料不影响历史消息，删除会话也不影响资料。不占图片配额
     * （`kind = DOCUMENT`）。成功后更新 `lastUsedAt` / `useCount`。
     */
    suspend fun mount(conversationId: String, documentId: String): LibraryMountResult =
        withContext(Dispatchers.IO) {
            val document = dao.get(documentId)
                ?: return@withContext LibraryMountResult.Failure("资料已不存在")
            val source = File(document.storedPath)
            if (!source.isFile) {
                return@withContext LibraryMountResult.Failure("文件丢失，无法插入到当前会话")
            }
            if (source.length() > LibraryRules.MAX_FILE_BYTES) {
                return@withContext LibraryMountResult.Failure("文件超过 20MB，无法插入")
            }
            val target = attachmentStore.newFile(conversationId, document.format)
            try {
                source.copyTo(target, overwrite = true)
            } catch (cancel: CancellationException) {
                target.delete()
                throw cancel
            } catch (error: Exception) {
                target.delete()
                return@withContext LibraryMountResult.Failure(
                    error.message ?: "复制资料失败，未加入附件",
                )
            }
            dao.markUsed(document.id, System.currentTimeMillis())
            LibraryMountResult.Success(
                DraftAttachment(
                    id = UUID.randomUUID().toString(),
                    kind = AttachmentKind.DOCUMENT,
                    fileName = document.fileName,
                    mimeType = document.mimeType,
                    sizeBytes = target.length(),
                    localPath = target.absolutePath,
                    extractedText = document.extractedText,
                    textTruncated = document.textTruncated,
                ),
            )
        }

    /** 启动时的资料目录孤儿清理：只删不在库中的文件，不动附件目录。 */
    suspend fun cleanupOrphans() = withContext(Dispatchers.IO) {
        // 上次进程在导入途中被杀会留下 cacheDir/library-import/*；这里一并清掉。
        runCatching { tempRoot.deleteRecursively() }
        val known = dao.getAll().mapTo(mutableSetOf()) { it.storedPath }
        store.cleanupOrphans(known)
    }

    /** 资料文件是否还在；缺失时页面显示「文件丢失」标记，保留元数据不自动删除。 */
    fun fileExists(document: LibraryDocumentEntity): Boolean = File(document.storedPath).isFile

    private companion object {
        const val TEMP_DIR_NAME = "library-import"
    }
}
