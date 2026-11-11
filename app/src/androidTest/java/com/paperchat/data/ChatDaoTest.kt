package com.paperchat.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChatDaoTest {

    private lateinit var database: PaperChatDatabase
    private lateinit var dao: ChatDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, PaperChatDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = database.chatDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun deletingConversationCascadesMessagesCitationsAndAttachments() {
        runBlocking {
            dao.insertConversation(conversation("c1"))
            dao.insertMessage(message("m1", "c1"))
            dao.insertCitations(listOf(citation("cit1", "m1")))
            dao.insertAttachments(listOf(attachment("a1", "m1")))

            dao.deleteConversation("c1")

            assertThat(dao.getMessages("c1")).isEmpty()
            assertThat(dao.getCitations("c1")).isEmpty()
            assertThat(dao.getAttachmentsForConversation("c1")).isEmpty()
        }
    }

    @Test
    fun deletingMessageCascadesItsAttachments() {
        runBlocking {
            dao.insertConversation(conversation("c1"))
            dao.insertMessage(message("m1", "c1"))
            dao.insertMessage(message("m2", "c1"))
            dao.insertAttachments(
                listOf(
                    attachment("a1", "m1"),
                    attachment("a2", "m2"),
                ),
            )

            dao.deleteMessages(listOf("m1"))

            assertThat(dao.getAttachments("m1")).isEmpty()
            assertThat(dao.getAttachments("m2")).hasSize(1)
        }
    }

    @Test
    fun recentActiveMessagesAreLimitedAndCounted() {
        runBlocking {
            dao.insertConversation(conversation("c1"))
            var parentId: String? = null
            repeat(40) { index ->
                val id = "m${index + 1}"
                dao.insertMessage(
                    message(id, "c1").copy(parentId = parentId, createdAt = index.toLong()),
                )
                parentId = id
            }
            dao.updateActiveLeaf("c1", parentId)

            val recent = dao.observeRecentActiveMessages("c1", 30).first()

            assertThat(recent.map { it.id }).isEqualTo((11..40).map { "m$it" })
            assertThat(dao.observeActiveMessageCount("c1").first()).isEqualTo(40)
            assertThat(dao.observeRecentActiveMessages("c1", 60).first()).hasSize(40)
        }
    }

    @Test
    fun searchMatchesTitlePreviewAndMessageContent() {
        runBlocking {
            dao.insertConversation(
                conversation("c1").copy(title = "论文精读", preview = "检索增强"),
            )
            dao.insertConversation(
                conversation("c2").copy(title = "随手记", preview = "今天的天气"),
            )
            dao.insertMessage(
                message("m1", "c2").copy(content = "关于量子计算的笔记"),
            )

            assertThat(dao.searchConversations("论文").first().map { it.id }).containsExactly("c1")
            assertThat(dao.searchConversations("量子").first().map { it.id }).containsExactly("c2")
            assertThat(dao.searchConversations("天气").first().map { it.id }).containsExactly("c2")
        }
    }

    @Test
    fun attachmentsKeepInsertionOrderAndAreObservable() {
        runBlocking {
            dao.insertConversation(conversation("c1"))
            dao.insertMessage(message("m1", "c1"))
            dao.insertAttachments(
                listOf(
                    attachment("a2", "m1").copy(sortOrder = 1, fileName = "second"),
                    attachment("a1", "m1").copy(
                        sortOrder = 0,
                        fileName = "first",
                        extractedText = "完整正文",
                    ),
                ),
            )

            val stored = dao.getAttachments("m1")
            assertThat(stored.map { it.fileName }).containsExactly("first", "second").inOrder()

            val observed = dao.observeAttachments("c1").first()
            assertThat(observed.map { it.id }).containsExactly("a1", "a2").inOrder()
            assertThat(observed.first().extractedText).isNull()
            assertThat(dao.getAttachment("a1")?.extractedText).isEqualTo("完整正文")
        }
    }

    @Test
    fun messagesWithSameTimestampKeepInsertionOrder() {
        runBlocking {
            dao.insertConversation(conversation("c1"))
            dao.insertMessage(message("first", "c1"))
            dao.insertMessage(message("second", "c1"))

            assertThat(dao.getMessages("c1").map { it.id })
                .containsExactly("first", "second")
                .inOrder()
        }
    }

    @Test
    fun escapedLikeWildcardsSearchLiterally() {
        runBlocking {
            dao.insertConversation(conversation("percent").copy(title = "100% 完成"))
            dao.insertConversation(conversation("plain").copy(title = "100 完成"))

            assertThat(dao.searchConversations("\\%").first().map { it.id })
                .containsExactly("percent")
            assertThat(dao.searchConversations("\\_").first()).isEmpty()
        }
    }

    private fun conversation(id: String) = ConversationEntity(
        id = id,
        title = "会话",
        createdAt = 1,
        updatedAt = 2,
    )

    private fun message(id: String, conversationId: String) = MessageEntity(
        id = id,
        conversationId = conversationId,
        role = MessageRole.USER,
        content = "内容",
        createdAt = 3,
    )

    private fun citation(id: String, messageId: String) = CitationEntity(
        id = id,
        messageId = messageId,
        idx = 1,
        title = "来源",
        url = "https://example.com",
        domain = "example.com",
        snippet = "摘要",
        provider = "deepseek",
    )

    private fun attachment(id: String, messageId: String) = AttachmentEntity(
        id = id,
        messageId = messageId,
        kind = AttachmentKind.IMAGE,
        fileName = "$id.png",
        mimeType = "image/jpeg",
        sizeBytes = 1024,
        localPath = "/tmp/$id.png",
        sendPath = "/tmp/$id.jpg",
        sortOrder = 0,
        createdAt = 4,
    )
}
