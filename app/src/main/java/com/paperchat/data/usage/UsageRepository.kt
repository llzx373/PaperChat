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

    /** R-08：按模型键聚合的成本输入，只含 Token 完整的记录。 */
    fun observeCostRows(start: Long, end: Long, kind: String?) = dao.observeCostRows(start, end, kind)

    fun observeUsageModelKeys() = dao.observeUsageModelKeys()

    fun observeConversationUsage(conversationId: String): Flow<ConversationUsageSnapshot> =
        combine(
            dao.observeMessageUsage(conversationId),
            dao.observeKindUsage(conversationId),
            dao.observeConversationCost(conversationId),
        ) { messages, kinds, costRows ->
            ConversationUsageSnapshot(
                messages = messages.associate { it.messageId to it.toMessageUsage() },
                usage = ConversationUsage.from(kinds),
                costRows = costRows,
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
