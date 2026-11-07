package com.paperchat.data

import java.util.UUID

class ConversationRepository(private val dao: ChatDao) {

    fun observeConversations() = dao.observeConversations()

    fun observeMessages(conversationId: String) = dao.observeMessages(conversationId)

    suspend fun latestConversation() = dao.latestConversation()

    suspend fun getMessages(conversationId: String) = dao.getMessages(conversationId)

    suspend fun createConversation(title: String = "新纸"): ConversationEntity {
        val now = System.currentTimeMillis()
        val conversation = ConversationEntity(
            id = UUID.randomUUID().toString(),
            title = title,
            createdAt = now,
            updatedAt = now,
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

    suspend fun deleteMessage(messageId: String) {
        dao.deleteMessage(messageId)
    }

    suspend fun deleteConversation(conversationId: String) {
        dao.deleteConversation(conversationId)
    }
}
