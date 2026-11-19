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
class ExcerptDaoTest {

    private lateinit var database: PaperChatDatabase
    private lateinit var dao: ExcerptDao
    private lateinit var chatDao: ChatDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, PaperChatDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = database.excerptDao()
        chatDao = database.chatDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun insertUpdateDeleteAndFlowCount() {
        runBlocking {
            dao.insert(excerpt("e1", messageId = "m1", createdAt = 3))
            dao.insert(excerpt("e2", messageId = "m2", createdAt = 4))

            assertThat(dao.observeCount().first()).isEqualTo(2)
            assertThat(dao.getAll().map { it.id }).containsExactly("e2", "e1").inOrder()

            dao.updateNote("e1", "批注", 9)

            val updated = dao.getAll().single { it.id == "e1" }
            assertThat(updated.note).isEqualTo("批注")
            assertThat(updated.updatedAt).isEqualTo(9)
            assertThat(updated.createdAt).isEqualTo(3)

            dao.delete("e1")

            assertThat(dao.observeCount().first()).isEqualTo(1)
            assertThat(dao.getAll().map { it.id }).containsExactly("e2")

            dao.deleteAll()

            assertThat(dao.observeCount().first()).isEqualTo(0)
            assertThat(dao.getAll()).isEmpty()
        }
    }

    @Test
    fun duplicateDedupeKeyIsRejected() {
        runBlocking {
            val first = excerpt("e1", messageId = "m1", createdAt = 3)
            dao.insert(first)

            val rejected = runCatching { dao.insert(first.copy(id = "e2")) }.isFailure

            assertThat(rejected).isTrue()
            assertThat(dao.getAll()).hasSize(1)
            assertThat(dao.existsByDedupeKey(first.dedupeKey)).isTrue()
            assertThat(dao.existsByDedupeKey(ExcerptRules.dedupeKey("m2", "摘抄原文"))).isFalse()
        }
    }

    @Test
    fun searchMatchesTextNoteAndSourceTitleWithEscapedWildcards() {
        runBlocking {
            dao.insert(excerpt("text", messageId = "m1", createdAt = 3))
            dao.insert(
                excerpt("note", messageId = "m2", createdAt = 4).copy(
                    text = "另一段原文",
                    note = "100% 的批注",
                ),
            )
            dao.insert(
                excerpt("title", messageId = "m3", createdAt = 5).copy(
                    text = "第三段",
                    sourceTitle = "关于写作的会话",
                ),
            )

            assertThat(dao.search(ExcerptRules.likeQuery("摘抄原文")).map { it.id })
                .containsExactly("text")
            assertThat(dao.search(ExcerptRules.likeQuery("批注")).map { it.id })
                .containsExactly("note")
            assertThat(dao.search(ExcerptRules.likeQuery("写作")).map { it.id })
                .containsExactly("title")
            // `%` 与 `_` 按字面量匹配，不做通配。
            assertThat(dao.search(ExcerptRules.likeQuery("100%")).map { it.id })
                .containsExactly("note")
            assertThat(dao.search(ExcerptRules.likeQuery("100_")).map { it.id })
                .isEmpty()
            assertThat(dao.searchWithSource(ExcerptRules.likeQuery("摘抄原文")).single().sourceValid)
                .isFalse()
        }
    }

    @Test
    fun sourceValidityFollowsConversationAndMessageExistence() {
        runBlocking {
            chatDao.insertConversation(
                ConversationEntity(id = "c1", title = "论文", createdAt = 1, updatedAt = 2),
            )
            chatDao.insertMessage(
                MessageEntity(
                    id = "m1",
                    conversationId = "c1",
                    role = MessageRole.ASSISTANT,
                    content = "回答",
                    createdAt = 3,
                ),
            )
            dao.insert(excerpt("valid", messageId = "m1", conversationId = "c1", createdAt = 4))
            dao.insert(excerpt("missing-message", messageId = "m9", conversationId = "c1", createdAt = 5))
            dao.insert(excerpt("missing-conversation", messageId = "m1", conversationId = "c9", createdAt = 6))
            dao.insert(excerpt("no-source", messageId = null, conversationId = null, createdAt = 7))

            val byId = dao.observeAllWithSource().first().associateBy { it.excerpt.id }
            assertThat(byId.getValue("valid").sourceValid).isTrue()
            assertThat(byId.getValue("missing-message").sourceValid).isFalse()
            assertThat(byId.getValue("missing-conversation").sourceValid).isFalse()
            assertThat(byId.getValue("no-source").sourceValid).isFalse()

            // 删除会话不级联删除摘抄，只让来源失效。
            chatDao.deleteConversation("c1")

            assertThat(dao.observeCount().first()).isEqualTo(4)
            val afterDelete = dao.observeAllWithSource().first().associateBy { it.excerpt.id }
            assertThat(afterDelete.getValue("valid").sourceValid).isFalse()
            assertThat(afterDelete.getValue("valid").excerpt.sourceTitle).isEqualTo("论文")
        }
    }

    private fun excerpt(
        id: String,
        messageId: String?,
        conversationId: String? = "c1",
        createdAt: Long,
    ) = ExcerptEntity(
        id = id,
        text = "摘抄原文",
        dedupeKey = ExcerptRules.dedupeKey(messageId, "摘抄原文-$id"),
        conversationId = conversationId,
        messageId = messageId,
        sourceTitle = "论文",
        sourceRole = MessageRole.ASSISTANT,
        createdAt = createdAt,
        updatedAt = createdAt,
    )
}
