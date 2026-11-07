package com.paperchat.data

import java.util.UUID

class ConversationRepository(private val dao: ChatDao) {

    fun observeConversations() = dao.observeConversations()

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
        dao.touchConversation(conversationId, now)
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
        dao.touchConversation(message.conversationId, System.currentTimeMillis())
    }

    suspend fun renameConversation(conversationId: String, title: String) {
        dao.renameConversation(conversationId, title, System.currentTimeMillis())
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
        dao.deleteMessage(messageId)
    }

    suspend fun deleteConversation(conversationId: String) {
        dao.deleteConversation(conversationId)
    }
}
