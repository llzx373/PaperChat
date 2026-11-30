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
    fun archivedConversationsAreSeparatedFromMainList() {
        runBlocking {
            dao.insertConversation(conversation("active").copy(updatedAt = 2))
            dao.insertConversation(conversation("archived").copy(updatedAt = 3))
            dao.insertConversation(conversation("archived-pinned").copy(updatedAt = 1, pinned = true))

            dao.setArchived("archived", true)
            dao.setArchived("archived-pinned", true)

            assertThat(dao.observeConversations().first().map { it.id })
                .containsExactly("active")
            assertThat(dao.observeArchivedConversations().first().map { it.id })
                .containsExactly("archived-pinned", "archived")
                .inOrder()

            dao.setArchived("archived", false)

            assertThat(dao.observeConversations().first().map { it.id })
                .containsExactly("active", "archived")
            assertThat(dao.observeArchivedConversations().first().map { it.id })
                .containsExactly("archived-pinned")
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

            val titleHit = dao.searchConversations("论文", "论文").first().single()
            assertThat(titleHit.conversation.id).isEqualTo("c1")
            assertThat(titleHit.snippet).isNull()

            val messageHit = dao.searchConversations("量子", "量子").first().single()
            assertThat(messageHit.conversation.id).isEqualTo("c2")
            assertThat(messageHit.snippet).isEqualTo("关于量子计算的笔记")

            val previewHit = dao.searchConversations("天气", "天气").first().single()
            assertThat(previewHit.conversation.id).isEqualTo("c2")
            assertThat(previewHit.snippet).isNull()
        }
    }

    @Test
    fun searchMatchesAnsweredClarificationAnswersAndFindsBranch() {
        runBlocking {
            dao.insertConversation(conversation("c1").copy(title = "训练计划"))
            dao.insertConversation(conversation("c2").copy(title = "随手记"))
            dao.insertMessage(message("m1", "c1").copy(content = "帮我做个计划"))
            database.clarificationDao().upsert(
                clarification(
                    id = "answered",
                    conversationId = "c1",
                    messageId = "m1",
                    answersText = "膝盖状态？ —— 医生建议避免深蹲\n目标？ —— 增肌",
                    status = "ANSWERED",
                    createdAt = 5,
                ),
            )
            database.clarificationDao().upsert(
                clarification(
                    id = "skipped",
                    conversationId = "c2",
                    messageId = null,
                    answersText = "膝盖状态？ —— 医生建议避免深蹲",
                    status = "SKIPPED",
                    createdAt = 6,
                ),
            )

            val hit = dao.searchConversations("膝盖", "膝盖").first().single()
            assertThat(hit.conversation.id).isEqualTo("c1")
            assertThat(hit.snippet).startsWith("澄清 · ")
            assertThat(hit.snippet).contains("膝盖状态")
            assertThat(dao.findBranchTargets("膝盖"))
                .containsExactly(ConversationBranchTarget("c1", "m1"))
            assertThat(dao.findBranchTargets("增肌").single().conversationId).isEqualTo("c1")
        }
    }

    @Test
    fun clarificationSearchIgnoresDismissedNullTextAndWildcardLiterals() {
        runBlocking {
            dao.insertConversation(conversation("c1"))
            dao.insertConversation(conversation("c2"))
            dao.insertMessage(message("m1", "c1"))
            dao.insertMessage(message("m2", "c2"))
            database.clarificationDao().upsert(
                clarification(
                    id = "percent",
                    conversationId = "c1",
                    messageId = "m1",
                    answersText = "完成度？ —— 100% 完成",
                    status = "ANSWERED",
                    createdAt = 5,
                ),
            )
            database.clarificationDao().upsert(
                clarification(
                    id = "dismissed",
                    conversationId = "c2",
                    messageId = "m2",
                    answersText = "完成度？ —— 100% 完成",
                    status = "DISMISSED",
                    createdAt = 6,
                ),
            )
            database.clarificationDao().upsert(
                clarification(
                    id = "null-text",
                    conversationId = "c2",
                    messageId = "m2",
                    answersText = null,
                    status = "ANSWERED",
                    createdAt = 7,
                ),
            )

            assertThat(dao.searchConversations("\\%", "%").first().map { it.conversation.id })
                .containsExactly("c1")
            assertThat(dao.findBranchTargets("\\%").map { it.conversationId })
                .containsExactly("c1")
            assertThat(dao.searchConversations("100%", "100%").first().map { it.conversation.id })
                .containsExactly("c1")
            assertThat(dao.findBranchTargets("完成度")).hasSize(1)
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
    fun messageLinksMirrorMessageOrderWithSameTimestampSiblings() {
        runBlocking {
            dao.insertConversation(conversation("c1"))
            dao.insertMessage(message("root", "c1").copy(createdAt = 5))
            dao.insertMessage(message("left", "c1").copy(parentId = "root", createdAt = 5))
            dao.insertMessage(message("right", "c1").copy(parentId = "root", createdAt = 5))
            dao.insertMessage(message("off-branch", "c1").copy(parentId = "left", createdAt = 4))

            val links = dao.getMessageLinks("c1")

            assertThat(links.map { it.id }).isEqualTo(dao.getMessages("c1").map { it.id })
            assertThat(links.map { it.id })
                .containsExactly("off-branch", "root", "left", "right")
                .inOrder()
            assertThat(links.map { it.parentId })
                .containsExactly("left", null, "root", "root")
                .inOrder()
        }
    }

    @Test
    fun activePreviewMessageSkipsBlankContentAndPrefersLeafAttachments() {
        runBlocking {
            dao.insertConversation(conversation("c1"))
            dao.insertMessage(message("m1", "c1").copy(parentId = null, content = "第一问"))
            dao.insertMessage(message("m2", "c1").copy(parentId = "m1", content = ""))
            dao.insertMessage(message("m3", "c1").copy(parentId = "m2", content = " \n\t "))
            // 不在活动分支上的消息不能影响预览。
            dao.insertMessage(message("sibling", "c1").copy(parentId = "m1", content = "另一分支"))
            dao.updateActiveLeaf("c1", "m3")

            assertThat(dao.getActivePreviewMessage("c1")?.id).isEqualTo("m1")

            dao.insertMessage(message("m4", "c1").copy(parentId = "m3", content = ""))
            dao.insertAttachments(listOf(attachment("a1", "m4")))
            dao.updateActiveLeaf("c1", "m4")

            val attached = dao.getActivePreviewMessage("c1")
            assertThat(attached?.id).isEqualTo("m4")
            assertThat(attached?.content).isEmpty()

            dao.deleteAttachments("m4")
            assertThat(dao.getActivePreviewMessage("c1")?.id).isEqualTo("m1")

            dao.updateActiveLeaf("c1", null)
            assertThat(dao.getActivePreviewMessage("c1")).isNull()
        }
    }

    @Test
    fun escapedLikeWildcardsSearchLiterally() {
        runBlocking {
            dao.insertConversation(conversation("percent").copy(title = "100% 完成"))
            dao.insertConversation(conversation("plain").copy(title = "100 完成"))

            assertThat(dao.searchConversations("\\%", "%").first().map { it.conversation.id })
                .containsExactly("percent")
            assertThat(dao.searchConversations("\\_", "_").first()).isEmpty()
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

    private fun clarification(
        id: String,
        conversationId: String,
        messageId: String?,
        answersText: String?,
        status: String,
        createdAt: Long,
    ) = ClarificationEntity(
        id = id,
        conversationId = conversationId,
        messageId = messageId,
        sourceText = "问题",
        questionsJson = "[]",
        answersText = answersText,
        status = status,
        createdAt = createdAt,
        updatedAt = createdAt,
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
