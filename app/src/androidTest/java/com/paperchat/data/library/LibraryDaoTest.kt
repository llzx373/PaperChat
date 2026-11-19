package com.paperchat.data.library

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.paperchat.data.ConversationEntity
import com.paperchat.data.PaperChatDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R-06：资料架表的 DAO 行为——唯一哈希索引、重命名、markUsed、搜索、排序、与删除会话无关。
 */
@RunWith(AndroidJUnit4::class)
class LibraryDaoTest {

    private lateinit var database: PaperChatDatabase
    private lateinit var dao: LibraryDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, PaperChatDatabase::class.java).build()
        dao = database.libraryDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun contentHashIsUnique() = runBlocking {
        dao.insert(document("d1", hash = "a".repeat(64), createdAt = 10))
        val duplicate = runCatching {
            dao.insert(document("d2", hash = "a".repeat(64), createdAt = 20))
        }

        assertThat(duplicate.isFailure).isTrue()
        assertThat(dao.getAll()).hasSize(1)
        assertThat(dao.getByHash("a".repeat(64))?.id).isEqualTo("d1")
        assertThat(dao.getByHash("b".repeat(64))).isNull()
    }

    @Test
    fun renameOnlyChangesDisplayName() = runBlocking {
        val original = document("d1", hash = "a".repeat(64), createdAt = 10)
        dao.insert(original)

        dao.rename("d1", "新的显示名")

        val renamed = dao.get("d1")
        assertThat(renamed?.displayName).isEqualTo("新的显示名")
        assertThat(renamed?.fileName).isEqualTo(original.fileName)
        assertThat(renamed?.contentHash).isEqualTo(original.contentHash)
        assertThat(renamed?.storedPath).isEqualTo(original.storedPath)
    }

    @Test
    fun markUsedUpdatesTimestampAndIncrementsCount() = runBlocking {
        dao.insert(document("d1", hash = "a".repeat(64), createdAt = 10))
        assertThat(dao.get("d1")?.useCount).isEqualTo(0)
        assertThat(dao.get("d1")?.lastUsedAt).isNull()

        dao.markUsed("d1", 500)
        dao.markUsed("d1", 900)

        val used = dao.get("d1")
        assertThat(used?.lastUsedAt).isEqualTo(900)
        assertThat(used?.useCount).isEqualTo(2)
    }

    @Test
    fun listOrdersByLastUsedThenCreatedAt() = runBlocking {
        dao.insert(document("never-old", hash = "a".repeat(64), createdAt = 10))
        dao.insert(document("never-new", hash = "b".repeat(64), createdAt = 30))
        dao.insert(document("used", hash = "c".repeat(64), createdAt = 5))
        dao.markUsed("used", 100)

        assertThat(dao.observeAll().first().map { it.id })
            .containsExactly("used", "never-new", "never-old")
            .inOrder()
    }

    @Test
    fun searchMatchesDisplayNameAndFileNameOnly() = runBlocking {
        dao.insert(
            document("d1", hash = "a".repeat(64), createdAt = 10)
                .copy(displayName = "注意力论文", fileName = "attention.pdf"),
        )
        dao.insert(
            document("d2", hash = "b".repeat(64), createdAt = 20)
                .copy(displayName = "无关资料", fileName = "other.pdf", extractedText = "注意力正文"),
        )

        assertThat(dao.searchByName(LibraryRules.likePattern("注意力")).first().map { it.id })
            .containsExactly("d1")
        assertThat(dao.searchByName(LibraryRules.likePattern("attention")).first().map { it.id })
            .containsExactly("d1")
        // 正文里的词不参与搜索
        assertThat(dao.searchByName(LibraryRules.likePattern("正文")).first()).isEmpty()
    }

    @Test
    fun countAndTotalBytesTrackInsertsAndDeletes() = runBlocking {
        assertThat(dao.count()).isEqualTo(0)
        assertThat(dao.totalBytes()).isEqualTo(0)

        dao.insert(document("d1", hash = "a".repeat(64), createdAt = 10, size = 100))
        dao.insert(document("d2", hash = "b".repeat(64), createdAt = 20, size = 250))

        assertThat(dao.observeCount().first()).isEqualTo(2)
        assertThat(dao.observeTotalBytes().first()).isEqualTo(350)
        assertThat(dao.count()).isEqualTo(2)
        assertThat(dao.totalBytes()).isEqualTo(350)

        dao.delete("d1")
        assertThat(dao.count()).isEqualTo(1)
        assertThat(dao.totalBytes()).isEqualTo(250)
    }

    @Test
    fun deletingConversationKeepsLibraryDocuments() = runBlocking {
        val chatDao = database.chatDao()
        chatDao.insertConversation(
            ConversationEntity(id = "c1", title = "会话", createdAt = 1, updatedAt = 1),
        )
        dao.insert(document("d1", hash = "a".repeat(64), createdAt = 10))

        chatDao.deleteConversation("c1")

        assertThat(chatDao.getConversation("c1")).isNull()
        assertThat(dao.get("d1")).isNotNull()
        assertThat(dao.getAll()).hasSize(1)
    }

    @Test
    fun deleteAllClearsTable() = runBlocking {
        dao.insert(document("d1", hash = "a".repeat(64), createdAt = 10))
        dao.insert(document("d2", hash = "b".repeat(64), createdAt = 20))

        dao.deleteAll()

        assertThat(dao.getAll()).isEmpty()
        assertThat(dao.observeAll().first()).isEmpty()
    }

    private fun document(
        id: String,
        hash: String,
        createdAt: Long,
        size: Long = 1024,
    ) = LibraryDocumentEntity(
        id = id,
        displayName = "资料 $id",
        fileName = "$id.pdf",
        mimeType = "application/pdf",
        format = "pdf",
        sizeBytes = size,
        contentHash = hash,
        storedPath = "/data/files/library/$id.pdf",
        extractedText = "正文",
        pageCount = 3,
        createdAt = createdAt,
    )
}
