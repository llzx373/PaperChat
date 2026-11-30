package com.paperchat.data

import androidx.room.withTransaction
import com.paperchat.data.attachments.AttachmentStore
import com.paperchat.data.attachments.DraftAttachment
import com.paperchat.data.clarify.ClarifyStatus
import com.paperchat.data.history.HistorySearch
import com.paperchat.data.history.HistorySearchRow
import com.paperchat.data.settings.GenerationOverrides
import com.paperchat.network.map.AmapWebClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

class ConversationRepository(
    private val dao: ChatDao,
    private val database: PaperChatDatabase,
    private val attachmentStore: AttachmentStore,
    private val amapWebClient: AmapWebClient = AmapWebClient(),
    /** 高德 Web Key，只用于导出时拉静态图；为空则会话包不含地图图片。 */
    private val mapApiKey: String = "",
) {
    private val generationJson = Json { ignoreUnknownKeys = true }

    fun observeConversations() = dao.observeConversations()

    fun observeArchivedConversations() = dao.observeArchivedConversations()

    suspend fun setArchived(conversationId: String, archived: Boolean) =
        dao.setArchived(conversationId, archived)

    fun observeSearchConversations(query: String) = dao.searchConversations(
        query = query.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_"),
        rawQuery = query,
    )

    fun observeMessages(conversationId: String, limit: Int? = null) = if (limit == null) {
        dao.observeActiveMessages(conversationId)
    } else {
        dao.observeRecentActiveMessages(conversationId, limit)
    }

    fun observeMessageCount(conversationId: String) = dao.observeActiveMessageCount(conversationId)

    /** R-14：目标消息在活动分支上的深度；不在分支（或已删除）时为 null。 */
    suspend fun getActiveMessageDepth(conversationId: String, messageId: String): Int? =
        dao.getActiveMessageDepth(conversationId, messageId)

    fun observeCitations(conversationId: String) = dao.observeCitations(conversationId)

    fun observeAttachments(conversationId: String) = dao.observeAttachments(conversationId)

    suspend fun getAttachments(conversationId: String) =
        dao.getAttachmentsForConversation(conversationId)

    suspend fun getAttachment(id: String) = dao.getAttachment(id)

    /**
     * 启动孤儿清理的已知路径：消息附件 + 草稿附件（R-04）。
     *
     * 草稿附件还没绑定到消息，如果漏掉它们，`cleanupOrphans` 会在冷启动时把
     * `filesDir/attachments/<conversationId>/` 下的草稿文件当孤儿删掉。
     */
    suspend fun allAttachmentPaths(): Set<String> = (
        dao.getAllAttachmentPaths() +
            database.draftDao().getAllAttachmentPaths()
        ).toSet()

    suspend fun latestConversation() = dao.latestConversation()

    suspend fun getMessages(conversationId: String) = dao.getActiveMessages(conversationId)

    suspend fun getAllMessages(conversationId: String) = dao.getMessages(conversationId)

    suspend fun getBranchTargets(query: String): Map<String, String> = dao.findBranchTargets(
        query.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_"),
    ).distinctBy { it.conversationId }.associate { it.conversationId to it.messageId }

    suspend fun getConversation(conversationId: String) = dao.getConversation(conversationId)

    /**
     * R-14：按关键词检索过往会话正文。查询词在这里 trim / 截断 / 转义后交给 SQL，
     * 只返回本机 Room 里的片段，不写搜索历史。
     */
    suspend fun searchHistoryMessages(
        currentConversationId: String,
        rawQuery: String,
        limit: Int = HistorySearch.FETCH_LIMIT,
    ): List<HistorySearchRow> {
        val query = HistorySearch.normalizeQuery(rawQuery) ?: return emptyList()
        return dao.searchHistoryMessages(
            currentConversationId = currentConversationId,
            escapedQuery = HistorySearch.escapeLike(query),
            limit = limit,
        )
    }

    suspend fun getMessage(messageId: String) = dao.getMessage(messageId)

    suspend fun getGenerationOverrides(conversationId: String): GenerationOverrides? {
        val raw = dao.getConversation(conversationId)?.generationOverridesJson ?: return null
        return runCatching { generationJson.decodeFromString<GenerationOverrides>(raw) }
            .getOrNull()
            ?.sanitized()
    }

    suspend fun updateGenerationOverrides(conversationId: String, overrides: GenerationOverrides?) {
        val normalized = overrides?.sanitized()
        val raw = if (normalized == null || normalized.isEmpty()) {
            null
        } else {
            generationJson.encodeToString(normalized)
        }
        dao.updateGenerationOverrides(conversationId, raw)
    }

    suspend fun updateConversationModel(conversationId: String, providerId: String, modelId: String) {
        dao.updateConversationModel(conversationId, providerId, modelId)
    }

    suspend fun updateConversationExpert(conversationId: String, expertId: String?) {
        dao.updateConversationExpert(conversationId, expertId)
    }

    suspend fun createConversation(
        title: String = "新纸",
        searchMode: String = SearchMode.AUTO,
        providerId: String? = null,
        modelId: String? = null,
        expertId: String? = null,
    ): ConversationEntity {
        val now = System.currentTimeMillis()
        val conversation = ConversationEntity(
            id = UUID.randomUUID().toString(),
            title = title,
            createdAt = now,
            updatedAt = now,
            searchMode = searchMode,
            providerId = providerId,
            modelId = modelId,
            expertId = expertId,
        )
        dao.insertConversation(conversation)
        return conversation
    }

    suspend fun addUserMessage(
        conversationId: String,
        text: String,
        attachments: List<DraftAttachment> = emptyList(),
        preview: String? = null,
        parentId: String? = null,
        clarificationId: String? = null,
    ): MessageEntity {
        val now = System.currentTimeMillis()
        val conversation = dao.getConversation(conversationId)
        val message = MessageEntity(
            id = UUID.randomUUID().toString(),
            conversationId = conversationId,
            role = MessageRole.USER,
            content = text,
            status = MessageStatus.COMPLETED,
            createdAt = now,
            parentId = parentId ?: conversation?.activeLeafMessageId,
        )
        database.withTransaction {
            dao.insertMessage(message)
            dao.updateActiveLeaf(conversationId, message.id)
            if (clarificationId != null) {
                database.clarificationDao().bindMessage(clarificationId, message.id, now)
            }
            if (attachments.isNotEmpty()) {
                dao.insertAttachments(
                    attachments.mapIndexed { index, draft ->
                        AttachmentEntity(
                            id = draft.id,
                            messageId = message.id,
                            kind = draft.kind,
                            fileName = draft.fileName,
                            mimeType = draft.mimeType,
                            sizeBytes = draft.sizeBytes,
                            localPath = draft.localPath,
                            sendPath = draft.sendPath,
                            width = draft.width,
                            height = draft.height,
                            extractedText = draft.extractedText,
                            textTruncated = draft.textTruncated,
                            sortOrder = index,
                            createdAt = now,
                        )
                    },
                )
            }
            dao.updatePreview(
                conversationId,
                previewOf(preview?.takeIf { it.isNotBlank() } ?: text),
                now,
            )
        }
        return message
    }

    suspend fun addUserBranch(source: MessageEntity, text: String): MessageEntity {
        val now = System.currentTimeMillis()
        val message = MessageEntity(
            id = UUID.randomUUID().toString(),
            conversationId = source.conversationId,
            role = MessageRole.USER,
            content = text,
            status = MessageStatus.COMPLETED,
            createdAt = now,
            parentId = source.parentId,
        )
        val sourceAttachments = dao.getAttachments(source.id)
        database.withTransaction {
            dao.insertMessage(message)
            dao.updateActiveLeaf(message.conversationId, message.id)
            if (sourceAttachments.isNotEmpty()) {
                dao.insertAttachments(
                    sourceAttachments.map { attachment ->
                        attachment.copy(
                            id = UUID.randomUUID().toString(),
                            messageId = message.id,
                            createdAt = now,
                        )
                    },
                )
            }
            dao.updatePreview(message.conversationId, previewOf(text), now)
        }
        return message
    }

    suspend fun addAttachments(messageId: String, attachments: List<DraftAttachment>) {
        if (attachments.isEmpty()) return
        val now = System.currentTimeMillis()
        dao.insertAttachments(
            attachments.mapIndexed { index, draft ->
                AttachmentEntity(
                    id = draft.id,
                    messageId = messageId,
                    kind = draft.kind,
                    fileName = draft.fileName,
                    mimeType = draft.mimeType,
                    sizeBytes = draft.sizeBytes,
                    localPath = draft.localPath,
                    sendPath = draft.sendPath,
                    width = draft.width,
                    height = draft.height,
                    extractedText = draft.extractedText,
                    textTruncated = draft.textTruncated,
                    sortOrder = index,
                    createdAt = now,
                )
            },
        )
    }

    suspend fun removeAttachment(attachment: AttachmentEntity) {
        dao.deleteAttachment(attachment.id)
        deleteAttachmentFiles(listOf(attachment))
    }

    suspend fun addAssistantPlaceholder(
        conversationId: String,
        parentId: String? = null,
    ): MessageEntity {
        val now = System.currentTimeMillis()
        val conversation = dao.getConversation(conversationId)
        val message = MessageEntity(
            id = UUID.randomUUID().toString(),
            conversationId = conversationId,
            role = MessageRole.ASSISTANT,
            content = "",
            status = MessageStatus.STREAMING,
            createdAt = now,
            parentId = parentId ?: conversation?.activeLeafMessageId,
        )
        database.withTransaction {
            dao.insertMessage(message)
            dao.updateActiveLeaf(conversationId, message.id)
            dao.touchConversation(conversationId, now)
        }
        return message
    }

    suspend fun updateAssistant(
        messageId: String,
        content: String,
        reasoning: String,
        status: String,
        error: String? = null,
    ) = withContext(Dispatchers.IO) {
        val conversationId = dao.getConversationIdForMessage(messageId) ?: return@withContext
        val now = System.currentTimeMillis()
        database.withTransaction {
            dao.updateAssistantContent(messageId, content, reasoning, status, error)
            if (content.isNotBlank()) {
                dao.updatePreview(conversationId, previewOf(content), now)
            } else {
                dao.touchConversation(conversationId, now)
            }
        }
    }

    suspend fun renameConversation(conversationId: String, title: String) {
        dao.renameConversation(
            conversationId,
            title.trim().ifBlank { "新纸" },
            System.currentTimeMillis(),
        )
    }

    suspend fun setPinned(conversationId: String, pinned: Boolean) {
        dao.setPinned(conversationId, pinned)
    }

    suspend fun updateSearchMode(conversationId: String, mode: String) {
        dao.updateSearchMode(conversationId, mode)
    }

    fun observeContextCapsules(conversationId: String) =
        database.contextCapsuleDao().observeForConversation(conversationId)

    suspend fun getContextCapsules(conversationId: String) =
        database.contextCapsuleDao().getForConversation(conversationId)

    fun observeClarifications(conversationId: String) =
        database.clarificationDao().observeForConversation(conversationId)

    suspend fun getClarifications(conversationId: String) =
        database.clarificationDao().getForConversation(conversationId)

    suspend fun getClarification(id: String) = database.clarificationDao().get(id)

    suspend fun insertClarification(item: ClarificationEntity): Boolean = try {
        database.clarificationDao().upsert(item)
        true
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (_: Exception) {
        false
    }

    suspend fun updateClarificationAnswers(
        id: String,
        answersJson: String?,
        answersText: String?,
        status: String,
    ) {
        database.clarificationDao().updateAnswers(
            id = id,
            answersJson = answersJson,
            answersText = answersText,
            status = status,
            updatedAt = System.currentTimeMillis(),
        )
    }

    suspend fun getPendingClarification(conversationId: String) =
        database.clarificationDao().getPending(conversationId)

    suspend fun dismissOtherPendingClarifications(conversationId: String, keepId: String) {
        database.clarificationDao().dismissOtherPending(
            conversationId = conversationId,
            keepId = keepId,
            status = ClarifyStatus.DISMISSED,
            updatedAt = System.currentTimeMillis(),
        )
    }

    suspend fun getClarificationsForMessages(messageIds: List<String>) =
        if (messageIds.isEmpty()) {
            emptyList()
        } else {
            database.clarificationDao().getForMessages(messageIds)
        }

    suspend fun deleteClarification(id: String) {
        database.clarificationDao().delete(id)
    }

    suspend fun getContextCapsule(id: String) = database.contextCapsuleDao().get(id)

    suspend fun insertContextCapsule(capsule: ContextCapsuleEntity) {
        database.contextCapsuleDao().insert(capsule)
    }

    suspend fun deleteContextCapsule(id: String) {
        database.contextCapsuleDao().delete(id)
    }

    suspend fun getBranchInfos(
        conversationId: String,
        activeMessages: List<MessageEntity>,
    ): Map<String, MessageBranchInfo> {
        // 只读 id/parentId：分支索引与兄弟数不需要正文，顺序仍是 createdAt ASC, rowid ASC。
        val siblingsByParent = dao.getMessageLinks(conversationId).groupBy { it.parentId }
        return activeMessages.mapNotNull { message ->
            val siblings = siblingsByParent[message.parentId].orEmpty()
            if (siblings.size < 2) return@mapNotNull null
            val index = siblings.indexOfFirst { it.id == message.id }
            if (index < 0) return@mapNotNull null
            message.id to MessageBranchInfo(
                index = index,
                count = siblings.size,
                previousId = siblings.getOrNull(index - 1)?.id,
                nextId = siblings.getOrNull(index + 1)?.id,
            )
        }.toMap()
    }

    suspend fun activateBranch(conversationId: String, messageId: String): Boolean {
        val links = dao.getMessageLinks(conversationId)
        if (links.none { it.id == messageId }) return false
        // 顺序与 getMessages 一致，所以同一个 parentId 后写入的会覆盖先前记录——取到的就是
        // 原来逐层 `lastOrNull { it.parentId == leaf.id }` 的「最后一个子节点」。
        val lastChildByParent = HashMap<String, String>()
        links.forEach { link -> link.parentId?.let { lastChildByParent[it] = link.id } }
        var leafId = messageId
        while (true) {
            leafId = lastChildByParent[leafId] ?: break
        }
        database.withTransaction {
            dao.updateActiveLeaf(conversationId, leafId)
            refreshPreview(conversationId, dao.getConversation(conversationId)?.updatedAt)
        }
        return true
    }

    suspend fun replaceCitations(messageId: String, citations: List<CitationEntity>) {
        database.withTransaction {
            dao.deleteCitations(messageId)
            if (citations.isNotEmpty()) dao.insertCitations(citations)
        }
    }

    suspend fun stopStaleStreams() {
        dao.updateStreamingStatus(MessageStatus.STOPPED)
    }

    suspend fun markAssistantStreaming(messageId: String) {
        dao.updateMessageStatus(messageId, MessageStatus.STREAMING)
    }

    suspend fun deleteConversation(conversationId: String) {
        // 草稿行随 conversations 外键级联删除；这里显式删一次，避免外键开关被关掉时留悬空记录。
        database.draftDao().deleteDraft(conversationId)
        dao.deleteConversation(conversationId)
        attachmentStore.deleteConversation(conversationId)
    }

    suspend fun clearAllConversations() {
        // 草稿同样级联；显式清空保证 REPLACE 之外的“清空全部”也不留草稿记录。
        database.draftDao().clearAll()
        dao.deleteAllConversations()
        attachmentStore.clearAll()
    }

    suspend fun buildConversationMarkdown(conversationId: String): ConversationExport? {
        val conversation = dao.getConversation(conversationId) ?: return null
        val messages = dao.getActiveMessages(conversationId)
        val citations = dao.getCitations(conversationId)
        val clarifications = database.clarificationDao().getForConversation(conversationId)
        return ConversationMarkdown.build(conversation, messages, citations, clarifications)
    }

    suspend fun buildConversationBundle(conversationId: String): ConversationBundle? {
        val conversation = dao.getConversation(conversationId) ?: return null
        val messages = dao.getActiveMessages(conversationId)
        val citations = dao.getCitations(conversationId)
        val clarifications = database.clarificationDao().getForConversation(conversationId)
        val messageIds = messages.map { it.id }.toSet()
        val attachments = dao.getAttachmentsForConversation(conversationId)
            .filter { it.messageId in messageIds && java.io.File(it.localPath).isFile }
        return ConversationBundleBuilder.build(
            conversation = conversation,
            messages = messages,
            citations = citations,
            clarifications = clarifications,
            attachments = attachments,
            mapImages = renderMapImages(citations),
        )
    }

    /**
     * 给会话包渲染地点 / 路线静态图（FR-MAP-16）。
     *
     * 只在「导出会话包」里调用，单文件 Markdown 导出不生成图片。Key 未配置时直接跳过；
     * 单张失败已由 [ConversationMapImages] 过滤，这里再兜一层异常，保证网络异常时仍能导出
     * 不含地图图片的包，而不是让整次导出失败。
     */
    private suspend fun renderMapImages(citations: List<CitationEntity>): List<MapExportImage> {
        if (mapApiKey.isBlank() || citations.isEmpty()) return emptyList()
        return try {
            ConversationMapImages.render(
                citations = citations,
                apiKey = mapApiKey,
                client = amapWebClient,
            )
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            emptyList()
        }
    }

    private suspend fun refreshPreview(conversationId: String, updatedAt: Long? = null) {
        // 一条投影查询拿到活动分支上最深的有效消息，附件只按它的 id 取一次。
        val last = dao.getActivePreviewMessage(conversationId)
        val attachments = last?.let { dao.getAttachments(it.id) }.orEmpty()
        val preview = when {
            last == null -> null
            last.content.isNotBlank() -> previewOf(last.content)
            attachments.isNotEmpty() -> previewOfAttachments(attachments)
            else -> null
        }
        dao.updatePreview(
            conversationId,
            preview,
            updatedAt ?: System.currentTimeMillis(),
        )
    }

    private fun deleteAttachmentFiles(attachments: List<AttachmentEntity>) {
        attachments.forEach { attachment ->
            attachmentStore.deleteFile(attachment.localPath)
            if (attachment.sendPath != attachment.localPath) {
                attachmentStore.deleteFile(attachment.sendPath)
            }
        }
    }

    private fun previewOfAttachments(attachments: List<AttachmentEntity>): String {
        val images = attachments.count { AttachmentKind.isImage(it.kind) }
        val documents = attachments.filterNot { AttachmentKind.isImage(it.kind) }
        return when {
            images > 0 && documents.isEmpty() -> "图片 ×$images"
            images > 0 -> "图片 ×$images · ${documents.first().fileName}"
            else -> documents.joinToString(" · ") { it.fileName }.take(80)
        }
    }

    private fun previewOf(text: String): String {
        val cleaned = text
            .replace(CODE_BLOCK_PATTERN, "代码")
            .replace(IMAGE_PATTERN, "图片")
            .replace(LINK_PATTERN, "$1")
            .replace(MARKDOWN_PREFIX_PATTERN, "")
            .replace(MARKDOWN_MARK_PATTERN, "")
            .replace(WHITESPACE_PATTERN, " ")
            .trim()
        return cleaned.ifBlank {
            text.trim().replace(WHITESPACE_PATTERN, " ")
        }.take(80)
    }

    private companion object {
        val CODE_BLOCK_PATTERN = Regex("```[\\s\\S]*?```")
        val IMAGE_PATTERN = Regex("!\\[[^]]*]\\([^)]*\\)")
        val LINK_PATTERN = Regex("\\[([^]]+)]\\([^)]*\\)")
        val MARKDOWN_PREFIX_PATTERN = Regex("^[#>*\\-\\d.\\s]+")
        val MARKDOWN_MARK_PATTERN = Regex("[*_`~]")
        val WHITESPACE_PATTERN = Regex("\\s+")
    }
}
