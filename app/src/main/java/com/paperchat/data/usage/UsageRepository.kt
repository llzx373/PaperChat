package com.paperchat.data.usage

import com.paperchat.data.ClarificationDao
import com.paperchat.data.clarify.ClarifyStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf

class UsageRepository(
    private val dao: UsageDao,
    private val clarifications: ClarificationDao? = null,
) {
    fun observeDays(start: Long, end: Long, kind: String?) = dao.observeDays(start, end, kind)

    fun observeModels(start: Long, end: Long, kind: String?) = dao.observeModels(start, end, kind)

    fun observeConversationUsage(conversationId: String): Flow<ConversationUsageSnapshot> =
        combine(
            dao.observeMessageUsage(conversationId),
            dao.observeKindUsage(conversationId),
        ) { messages, kinds ->
            ConversationUsageSnapshot(
                messages = messages.associate { it.messageId to it.toMessageUsage() },
                usage = ConversationUsage.from(kinds),
            )
        }

    fun observeClarificationCounts(start: Long, end: Long): Flow<Pair<Int, Int>> {
        val clarificationDao = clarifications ?: return flowOf(0 to 0)
        return combine(
            clarificationDao.observeCountByStatus(ClarifyStatus.ANSWERED, start, end),
            clarificationDao.observeCountByStatus(ClarifyStatus.SKIPPED, start, end),
        ) { answered, skipped -> answered to skipped }
    }

    suspend fun clearAll() = dao.clearAll()

    suspend fun markInterrupted() = dao.markInterrupted(System.currentTimeMillis())
}
