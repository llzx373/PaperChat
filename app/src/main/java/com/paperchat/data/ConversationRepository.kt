package com.paperchat.data

import java.util.UUID

class ConversationRepository(private val dao: ChatDao) {

    fun observeConversations() = dao.observeConversations()

    fun observeSearchConversations(query: String) = dao.searchConversations(query)

    fun observeMessages(conversationId: String) = dao.observeMessages(conversationId)

    fun observeCitations(conversationId: String) = dao.observeCitations(conversationId)

    suspend fun latestConversation() = dao.latestConversation()

    suspend fun getMessages(conversationId: String) = dao.getMessages(conversationId)

    suspend fun getConversation(conversationId: String) = dao.getConversation(conversationId)

    suspend fun updateConversationModel(conversationId: String, providerId: String, modelId: String) {
        dao.updateConversationModel(conversationId, providerId, modelId)
    }

    suspend fun createConversation(
        title: String = "新纸",
        searchMode: String = SearchMode.AUTO,
        providerId: String? = null,
        modelId: String? = null,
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
        )
        dao.insertConversation(conversation)
        return conversation
    }

    suspend fun addUserMessage(conversationId: String, text: String): MessageEntity {
        val now = System.currentTimeMillis()
        val message = MessageEntity(
            id = UUID.randomUUID().toString(),
            conversationId = conversationId,
            role = MessageRole.USER,
            content = text,
            status = MessageStatus.COMPLETED,
            createdAt = now,
        )
        dao.insertMessage(message)
        dao.updatePreview(conversationId, previewOf(text), now)
        return message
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
        dao.deleteCitations(messageId)
        if (citations.isNotEmpty()) dao.insertCitations(citations)
    }

    suspend fun stopStaleStreams() {
        dao.updateStreamingStatus(MessageStatus.STOPPED)
    }

    suspend fun deleteMessage(messageId: String) {
        val message = dao.getMessage(messageId)
        dao.deleteMessage(messageId)
        if (message != null) refreshPreview(message.conversationId)
    }

    suspend fun deleteMessages(conversationId: String, messageIds: List<String>) {
        if (messageIds.isEmpty()) return
        dao.deleteMessages(messageIds)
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
    }

    suspend fun clearAllConversations() {
        dao.deleteAllConversations()
    }

    suspend fun buildConversationMarkdown(conversationId: String): ConversationExport? {
        val conversation = dao.getConversation(conversationId) ?: return null
        val messages = dao.getMessages(conversationId)
        val citations = dao.getCitations(conversationId)
        return ConversationMarkdown.build(conversation, messages, citations)
    }

    private suspend fun refreshPreview(conversationId: String) {
        val last = dao.getMessages(conversationId)
            .lastOrNull { it.content.isNotBlank() }
        dao.updatePreview(
            conversationId,
            last?.content?.let(::previewOf),
            System.currentTimeMillis(),
        )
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
