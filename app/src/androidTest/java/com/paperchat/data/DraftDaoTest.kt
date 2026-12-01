package com.paperchat.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R-04：草稿表的 DAO 行为——upsert、附件顺序、级联删除、`getAllAttachmentPaths` 与 `clearAll`。
 */
@RunWith(AndroidJUnit4::class)
class DraftDaoTest {

    private lateinit var database: PaperChatDatabase
    private lateinit var dao: DraftDao
    private lateinit var chatDao: ChatDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, PaperChatDatabase::class.java).build()
        dao = database.draftDao()
        chatDao = database.chatDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun upsertTextKeepsOneRowPerConversation() = runBlocking {
        chatDao.insertConversation(conversation("c1"))

        assertThat(dao.getDraft("c1")).isNull()
        dao.upsertText("c1", "第一版", 10)
        dao.upsertText("c1", "第二版", 20)

        val draft = dao.getDraft("c1")
        assertThat(draft).isNotNull()
        assertThat(draft!!.conversationId).isEqualTo("c1")
        assertThat(draft.text).isEqualTo("第二版")
        assertThat(draft.updatedAt).isEqualTo(20)
    }

    @Test
    fun defaultTextIsEmpty() = runBlocking {
        chatDao.insertConversation(conversation("c1"))
        dao.upsertText("c1", "", 1)
        assertThat(dao.getDraft("c1")?.text).isEmpty()
    }

    @Test
    fun attachmentsAreOrderedBySortOrder() = runBlocking {
        chatDao.insertConversation(conversation("c1"))
        dao.insertAttachments(
            listOf(
                attachment("b", "c1", sortOrder = 1),
                attachment("a", "c1", sortOrder = 0),
                attachment("c", "c1", sortOrder = 2),
            ),
        )

        assertThat(dao.getAttachments("c1").map { it.id })
            .containsExactly("a", "b", "c")
            .inOrder()
    }

    @Test
    fun deleteAttachmentKeepsOtherRows(): Unit = runBlocking {
        chatDao.insertConversation(conversation("c1"))
        dao.insertAttachments(
            listOf(
                attachment("a", "c1", sortOrder = 0),
                attachment("b", "c1", sortOrder = 1),
            ),
        )

        dao.deleteAttachment("a")

        assertThat(dao.getAttachments("c1").map { it.id }).containsExactly("b")
    }

    @Test
    fun deleteDraftRemovesTextAndAttachments() = runBlocking {
        chatDao.insertConversation(conversation("c1"))
        dao.upsertText("c1", "草稿", 1)
        dao.insertAttachment(attachment("a", "c1", sortOrder = 0))

        dao.deleteDraft("c1")

        assertThat(dao.getDraft("c1")).isNull()
        assertThat(dao.getAttachments("c1")).isEmpty()
    }

    @Test
    fun deletingConversationCascadesDraftRows() = runBlocking {
        chatDao.insertConversation(conversation("c1"))
        chatDao.insertConversation(conversation("c2"))
        dao.upsertText("c1", "草稿一", 1)
        dao.upsertText("c2", "草稿二", 1)
        dao.insertAttachment(attachment("a", "c1", sortOrder = 0))

        chatDao.deleteConversation("c1")

        assertThat(dao.getDraft("c1")).isNull()
        assertThat(dao.getAttachments("c1")).isEmpty()
        assertThat(dao.getDraft("c2")?.text).isEqualTo("草稿二")
    }

    @Test
    fun getAllAttachmentPathsCoversLocalAndSendPaths(): Unit = runBlocking {
        chatDao.insertConversation(conversation("c1"))
        dao.insertAttachments(
            listOf(
                attachment("a", "c1", sortOrder = 0, localPath = "/a.bin", sendPath = "/a-send.jpg"),
                attachment("b", "c1", sortOrder = 1, localPath = "/b.bin", sendPath = null),
            ),
        )

        assertThat(dao.getAllAttachmentPaths())
            .containsExactly("/a.bin", "/a-send.jpg", "/b.bin")
    }

    @Test
    fun clearAllRemovesDraftsAcrossConversations() = runBlocking {
        chatDao.insertConversation(conversation("c1"))
        chatDao.insertConversation(conversation("c2"))
        dao.upsertText("c1", "草稿一", 1)
        dao.upsertText("c2", "草稿二", 1)
        dao.insertAttachment(attachment("a", "c1", sortOrder = 0))
        dao.insertAttachment(attachment("b", "c2", sortOrder = 0))

        dao.clearAll()

        assertThat(dao.getDraft("c1")).isNull()
        assertThat(dao.getDraft("c2")).isNull()
        assertThat(dao.getAllAttachments()).isEmpty()
        assertThat(dao.getAllAttachmentPaths()).isEmpty()
        // 会话本身不受影响（REPLACE 恢复时由备份数据重建）。
        assertThat(chatDao.getConversation("c1")).isNotNull()
    }

    private fun conversation(id: String) = ConversationEntity(
        id = id,
        title = "会话 $id",
        createdAt = 1,
        updatedAt = 1,
    )

    private fun attachment(
        id: String,
        conversationId: String,
        sortOrder: Int,
        localPath: String = "/tmp/$id.bin",
        sendPath: String? = null,
    ) = DraftAttachmentEntity(
        id = id,
        conversationId = conversationId,
        kind = AttachmentKind.DOCUMENT,
        fileName = "$id.txt",
        mimeType = "text/plain",
        sizeBytes = 3,
        localPath = localPath,
        sendPath = sendPath,
        sortOrder = sortOrder,
        createdAt = 1,
    )
}
