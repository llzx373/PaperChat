package com.paperchat.data.usage

import com.paperchat.network.TokenUsage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.util.UUID

data class UsageRequest(
    val conversationId: String? = null,
    val messageId: String? = null,
    val providerId: String?,
    val providerName: String,
    val modelId: String?,
    val modelApiName: String,
    val modelDisplayName: String,
    val protocol: String,
    val requestKind: String,
)

data class UsageSession(internal val id: String)

class UsageRecorder(private val dao: UsageDao) {
    suspend fun start(request: UsageRequest): UsageSession? = withContext(Dispatchers.IO) {
        runCatching {
            val session = UsageSession(UUID.randomUUID().toString())
            dao.upsert(
                UsageRecordEntity(
                    id = session.id,
                    createdAt = System.currentTimeMillis(),
                    conversationId = request.conversationId,
                    messageId = request.messageId,
                    providerId = request.providerId,
                    providerName = request.providerName,
                    modelId = request.modelId,
                    modelApiName = request.modelApiName,
                    modelDisplayName = request.modelDisplayName,
                    protocol = request.protocol,
                    requestKind = request.requestKind,
                ),
            )
            session
        }.getOrNull()
    }

    suspend fun complete(
        session: UsageSession?,
        usage: TokenUsage?,
        finishReason: String?,
        firstTokenAt: Long? = null,
    ) {
        session ?: return
        withContext(NonCancellable + Dispatchers.IO) {
            runCatching {
                dao.complete(
                    id = session.id,
                    completedAt = System.currentTimeMillis(),
                    status = UsageStatus.COMPLETED,
                    inputTokens = usage?.inputTokens,
                    outputTokens = usage?.outputTokens,
                    totalTokens = usage?.totalTokens,
                    finishReason = finishReason,
                    firstTokenAt = firstTokenAt,
                )
            }
        }
    }

    /** 流中途收到的用量先落库；之后 stop/fail 只改状态，不会把已回报的 Token 抹掉。 */
    suspend fun updateUsage(session: UsageSession?, usage: TokenUsage?) {
        session ?: return
        usage ?: return
        if (usage.inputTokens == null && usage.outputTokens == null && usage.totalTokens == null) return
        withContext(NonCancellable + Dispatchers.IO) {
            runCatching {
                dao.updateUsage(
                    id = session.id,
                    inputTokens = usage.inputTokens,
                    outputTokens = usage.outputTokens,
                    totalTokens = usage.totalTokens,
                )
            }
        }
    }

    suspend fun fail(session: UsageSession?, errorKind: String) = finish(
        session = session,
        status = UsageStatus.FAILED,
        errorKind = errorKind,
    )

    suspend fun stop(session: UsageSession?, interrupted: Boolean = false) = finish(
        session = session,
        status = if (interrupted) UsageStatus.INTERRUPTED else UsageStatus.STOPPED,
        errorKind = if (interrupted) "PROCESS_INTERRUPTED" else "USER_STOPPED",
    )

    suspend fun markInterrupted() = withContext(Dispatchers.IO) {
        runCatching { dao.markInterrupted(System.currentTimeMillis()) }
    }

    private suspend fun finish(session: UsageSession?, status: String, errorKind: String) {
        session ?: return
        withContext(NonCancellable + Dispatchers.IO) {
            runCatching {
                dao.finishWithoutUsage(
                    id = session.id,
                    completedAt = System.currentTimeMillis(),
                    status = status,
                    errorKind = errorKind,
                )
            }
        }
    }
}
