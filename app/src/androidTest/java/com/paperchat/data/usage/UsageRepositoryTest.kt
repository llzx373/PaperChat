package com.paperchat.data.usage

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.paperchat.data.PaperChatDatabase
import com.paperchat.network.TokenUsage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UsageRepositoryTest {
    private lateinit var database: PaperChatDatabase
    private lateinit var dao: UsageDao
    private lateinit var recorder: UsageRecorder

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            PaperChatDatabase::class.java,
        ).build()
        dao = database.usageDao()
        recorder = UsageRecorder(dao)
    }

    @After
    fun tearDown() = database.close()

    @Test
    fun aggregatesActualUsageSeparatelyFromUnreportedRequests() = runBlocking {
        val first = recorder.start(request("model-a"))
        recorder.complete(first, TokenUsage(100, 40, 140), "stop")
        val second = recorder.start(request("model-a"))
        recorder.fail(second, "REQUEST_FAILED")

        val day = dao.observeDays(0, Long.MAX_VALUE, null).first().single()
        val model = dao.observeModels(0, Long.MAX_VALUE, null).first().single()

        assertThat(day.requestCount).isEqualTo(2)
        assertThat(day.completedCount).isEqualTo(1)
        assertThat(day.failedCount).isEqualTo(1)
        assertThat(day.totalTokens).isEqualTo(140)
        assertThat(day.unreportedCount).isEqualTo(1)
        assertThat(model.totalTokens).isEqualTo(140)
        assertThat(model.requestCount).isEqualTo(2)
    }

    @Test
    fun kindFilterAndClearWork() = runBlocking {
        val chat = recorder.start(request("model-a", UsageKind.CHAT))
        recorder.complete(chat, TokenUsage(10, 5, 15), "stop")
        val continuation = recorder.start(request("model-a", UsageKind.CONTINUE))
        recorder.complete(continuation, TokenUsage(1, 1, 2), "stop")
        val compact = recorder.start(request("model-b", UsageKind.COMPACT))
        recorder.complete(compact, TokenUsage(20, 5, 25), "completed")

        assertThat(dao.observeDays(0, Long.MAX_VALUE, UsageKind.CHAT).first().single().totalTokens)
            .isEqualTo(17)
        assertThat(dao.observeModels(0, Long.MAX_VALUE, UsageKind.COMPACT).first().single().modelApiName)
            .isEqualTo("model-b")

        UsageRepository(dao).clearAll()
        assertThat(dao.getAll()).isEmpty()
    }

    @Test
    fun clarificationAnsweredAndSkippedCountsAreObservable() = runBlocking {
        val conversation = com.paperchat.data.ConversationEntity(
            id = "c1",
            title = "会话",
            createdAt = 1,
            updatedAt = 1,
        )
        val message = com.paperchat.data.MessageEntity(
            id = "m1",
            conversationId = "c1",
            role = com.paperchat.data.MessageRole.USER,
            content = "问题",
            createdAt = 1,
        )
        database.chatDao().insertConversation(conversation)
        database.chatDao().insertMessage(message)
        database.clarificationDao().upsert(
            com.paperchat.data.ClarificationEntity(
                id = "answered",
                conversationId = "c1",
                messageId = "m1",
                sourceText = "问题",
                questionsJson = "[]",
                status = com.paperchat.data.clarify.ClarifyStatus.ANSWERED,
                createdAt = 10,
                updatedAt = 10,
            ),
        )
        database.clarificationDao().upsert(
            com.paperchat.data.ClarificationEntity(
                id = "skipped",
                conversationId = "c1",
                sourceText = "问题",
                questionsJson = "[]",
                status = com.paperchat.data.clarify.ClarifyStatus.SKIPPED,
                createdAt = 11,
                updatedAt = 11,
            ),
        )
        val repository = UsageRepository(dao, database.clarificationDao())

        val counts = repository.observeClarificationCounts(0, Long.MAX_VALUE).first()

        assertThat(counts).isEqualTo(1 to 1)
        assertThat(repository.observeClarificationCounts(0, 10).first()).isEqualTo(0 to 0)
    }

    @Test
    fun staleRunningRecordsBecomeInterrupted() = runBlocking {
        recorder.start(request("model-a"))

        UsageRepository(dao).markInterrupted()

        val record = dao.getAll().single()
        assertThat(record.status).isEqualTo(UsageStatus.INTERRUPTED)
        assertThat(record.completedAt).isNotNull()
    }

    private fun request(model: String, kind: String = UsageKind.CHAT) = UsageRequest(
        providerId = "provider",
        providerName = "Provider",
        modelId = model,
        modelApiName = model,
        modelDisplayName = model,
        protocol = "openai",
        requestKind = kind,
    )
}
