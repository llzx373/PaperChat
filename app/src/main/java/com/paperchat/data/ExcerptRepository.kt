package com.paperchat.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.time.ZoneId
import java.util.UUID

/** 创建摘抄的结果；[noticeText] 给出与 R-01 约定一致的提示文案。 */
sealed interface ExcerptCreateResult {
    data class Created(val excerpt: ExcerptEntity) : ExcerptCreateResult

    data object Duplicate : ExcerptCreateResult

    data object Empty : ExcerptCreateResult

    data object LimitReached : ExcerptCreateResult

    data class Failed(val message: String) : ExcerptCreateResult
}

fun ExcerptCreateResult.noticeText(): String? = when (this) {
    is ExcerptCreateResult.Created -> "已摘入摘抄本"
    ExcerptCreateResult.Duplicate -> "已在摘抄本"
    ExcerptCreateResult.Empty -> null
    ExcerptCreateResult.LimitReached -> "摘抄本已满，请先清理"
    is ExcerptCreateResult.Failed -> message
}

/**
 * 摘抄仓库：创建 / 去重 / 截断 / 快照、批注、删除与导出。
 *
 * 写入在 [Dispatchers.IO]，导出与搜索在 [Dispatchers.Default]；日志与异常信息不带摘抄正文。
 */
class ExcerptRepository(
    private val dao: ExcerptDao,
    private val chatDao: ChatDao,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {
    fun observeExcerpts(): Flow<List<ExcerptWithSource>> = dao.observeAllWithSource()

    fun observeCount(): Flow<Int> = dao.observeCount()

    suspend fun search(query: String): List<ExcerptWithSource> = withContext(Dispatchers.Default) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            emptyList()
        } else {
            dao.searchWithSource(ExcerptRules.likeQuery(trimmed))
        }
    }

    /**
     * 写入一条摘抄。文本 trim 后为空返回 [ExcerptCreateResult.Empty]；
     * 同一消息同样文本返回 [ExcerptCreateResult.Duplicate]；达到上限返回 [ExcerptCreateResult.LimitReached]。
     *
     * R-07：来源阅读页用 [sourceTitle] 顶替会话标题作为来源快照（为空时仍按会话标题回退）。
     */
    suspend fun create(
        conversationId: String?,
        messageId: String?,
        selectedText: String,
        sourceTitle: String? = null,
    ): ExcerptCreateResult = withContext(Dispatchers.IO) {
        val conversation = conversationId?.let { chatDao.getConversation(it) }
        val message = messageId?.let { chatDao.getMessage(it) }
        val draft = ExcerptRules.draft(
            selectedText = selectedText,
            messageId = messageId,
            conversationTitle = conversation?.title,
            messageRole = message?.role,
            sourceTitle = sourceTitle,
        ) ?: return@withContext ExcerptCreateResult.Empty
        if (dao.count() >= ExcerptRules.MAX_EXCERPTS) {
            return@withContext ExcerptCreateResult.LimitReached
        }
        if (dao.existsByDedupeKey(draft.dedupeKey)) {
            return@withContext ExcerptCreateResult.Duplicate
        }
        val now = clock()
        val excerpt = ExcerptEntity(
            id = UUID.randomUUID().toString(),
            text = draft.text,
            dedupeKey = draft.dedupeKey,
            conversationId = conversationId,
            messageId = messageId,
            sourceTitle = draft.sourceTitle,
            sourceRole = draft.sourceRole,
            createdAt = now,
            updatedAt = now,
        )
        try {
            dao.insert(excerpt)
            ExcerptCreateResult.Created(excerpt)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            if (runCatching { dao.existsByDedupeKey(draft.dedupeKey) }.getOrDefault(false)) {
                ExcerptCreateResult.Duplicate
            } else {
                ExcerptCreateResult.Failed("摘抄保存失败")
            }
        }
    }

    /** 清空批注即删除批注；批注长度按 [ExcerptRules.MAX_NOTE_LENGTH] 截断。 */
    suspend fun updateNote(id: String, note: String?) = withContext(Dispatchers.IO) {
        dao.updateNote(id, ExcerptRules.normalizeNote(note), clock())
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        dao.delete(id)
    }

    suspend fun deleteAll() = withContext(Dispatchers.IO) {
        dao.deleteAll()
    }

    suspend fun buildExport(): ExcerptExport = withContext(Dispatchers.Default) {
        val exportedAt = clock()
        val items = dao.getAllWithSource().map { ExcerptExportItem(it.excerpt, it.sourceValid) }
        ExcerptExport(
            fileName = ExcerptMarkdown.fileName(exportedAt, zone()),
            markdown = ExcerptMarkdown.build(items, exportedAt, zone()),
        )
    }
}
