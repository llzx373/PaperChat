package com.paperchat.data

import androidx.room.withTransaction
import com.paperchat.data.attachments.AttachmentStore
import com.paperchat.data.attachments.DraftAttachment
import java.util.UUID

class ConversationRepository(
    private val dao: ChatDao,
    private val database: PaperChatDatabase,
    private val attachmentStore: AttachmentStore,
) {

    fun observeConversations() = dao.observeConversations()

    fun observeSearchConversations(query: String) = dao.searchConversations(
        query.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_"),
    )

    fun observeMessages(conversationId: String) = dao.observeMessages(conversationId)

    fun observeCitations(conversationId: String) = dao.observeCitations(conversationId)

    fun observeAttachments(conversationId: String) = dao.observeAttachments(conversationId)

    suspend fun getAttachments(conversationId: String) =
        dao.getAttachmentsForConversation(conversationId)

    suspend fun allAttachmentPaths(): Set<String> = dao.getAllAttachments()
        .flatMap { listOfNotNull(it.localPath, it.sendPath) }
        .toSet()

    suspend fun latestConversation() = dao.latestConversation()

    suspend fun getMessages(conversationId: String) = dao.getMessages(conversationId)

    suspend fun getConversation(conversationId: String) = dao.getConversation(conversationId)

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
    ): MessageEntity {
        val now = System.currentTimeMillis()
        val message = MessageEntity(
            id = UUID.randomUUID().toString(),
            conversationId = conversationId,
            role = MessageRole.USER,
            content = text,
            status = MessageStatus.COMPLETED,
            createdAt = now,
        )
        database.withTransaction {
            dao.insertMessage(message)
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

    suspend fun addAssistantPlaceholder(conversationId: String): MessageEntity {
        val now = System.currentTimeMillis()
        val message = MessageEntity(
            id = UUID.randomUUID().toString(),
            conversationId = conversationId,
            role = MessageRole.ASSISTANT,
            content = "",
            status = MessageStatus.STREAMING,
            createdAt = now,
        )
        dao.insertMessage(message)
        dao.touchConversation(conversationId, now)
        return message
    }

    suspend fun updateAssistant(
        messageId: String,
        content: String,
        reasoning: String,
        status: String,
        error: String? = null,
    ) {
        val message = dao.getMessage(messageId) ?: return
        dao.updateMessage(
            message.copy(
                content = content,
                reasoning = reasoning,
                status = status,
                error = error,
            ),
        )
        val now = System.currentTimeMillis()
        if (content.isNotBlank()) {
            dao.updatePreview(message.conversationId, previewOf(content), now)
        } else {
            dao.touchConversation(message.conversationId, now)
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

    suspend fun replaceCitations(messageId: String, citations: List<CitationEntity>) {
        database.withTransaction {
            dao.deleteCitations(messageId)
            if (citations.isNotEmpty()) dao.insertCitations(citations)
        }
    }

    suspend fun stopStaleStreams() {
        dao.updateStreamingStatus(MessageStatus.STOPPED)
    }

    suspend fun deleteMessage(messageId: String) {
        val attachments = dao.getAttachments(messageId)
        val message = dao.getMessage(messageId)
        dao.deleteMessage(messageId)
        deleteAttachmentFiles(attachments)
        if (message != null) refreshPreview(message.conversationId)
    }

    suspend fun deleteMessages(conversationId: String, messageIds: List<String>) {
        if (messageIds.isEmpty()) return
        val attachments = dao.getAttachmentsForMessages(messageIds)
        dao.deleteMessages(messageIds)
        deleteAttachmentFiles(attachments)
        refreshPreview(conversationId)
    }

    suspend fun updateUserMessage(messageId: String, content: String) {
        val message = dao.getMessage(messageId) ?: return
        dao.updateMessageContent(messageId, content)
        refreshPreview(message.conversationId)
    }

    suspend fun markAssistantStreaming(messageId: String) {
        dao.updateMessageStatus(messageId, MessageStatus.STREAMING)
    }

    suspend fun deleteConversation(conversationId: String) {
        dao.deleteConversation(conversationId)
        attachmentStore.deleteConversation(conversationId)
    }

    suspend fun clearAllConversations() {
        dao.deleteAllConversations()
        attachmentStore.clearAll()
    }

    suspend fun buildConversationMarkdown(conversationId: String): ConversationExport? {
        val conversation = dao.getConversation(conversationId) ?: return null
        val messages = dao.getMessages(conversationId)
        val citations = dao.getCitations(conversationId)
        return ConversationMarkdown.build(conversation, messages, citations)
    }

    private suspend fun refreshPreview(conversationId: String) {
        val last = dao.getMessages(conversationId)
            .lastOrNull {
                it.content.isNotBlank() || dao.getAttachments(it.id).isNotEmpty()
            }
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
            System.currentTimeMillis(),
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
            .replace(Regex("```[\\s\\S]*?```"), "代码")
            .replace(Regex("!\\[[^]]*]\\([^)]*\\)"), "图片")
            .replace(Regex("\\[([^]]+)]\\([^)]*\\)"), "$1")
            .replace(Regex("^[#>*\\-\\d.\\s]+"), "")
            .replace(Regex("[*_`~]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        return cleaned.ifBlank {
            text.trim().replace(Regex("\\s+"), " ")
        }.take(80)
    }
}
