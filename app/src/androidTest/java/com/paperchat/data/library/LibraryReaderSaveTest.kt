package com.paperchat.data.library

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.paperchat.data.PaperChatDatabase
import com.paperchat.data.attachments.AttachmentStore
import com.paperchat.data.attachments.DocumentTextExtractor
import com.paperchat.data.reader.ReaderArticle
import com.paperchat.data.reader.ReaderArticleRules
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R-15B：网页来源保存为资料的文件、截断、去重与 URL 校验。
 *
 * 本机无设备时只保证编译通过；纯 URL / 文件名规则由 `LibraryRulesTest` 覆盖。
 */
@RunWith(AndroidJUnit4::class)
class LibraryReaderSaveTest {

    private lateinit var context: Context
    private lateinit var database: PaperChatDatabase
    private lateinit var store: LibraryStore
    private lateinit var repository: LibraryRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, PaperChatDatabase::class.java).build()
        store = LibraryStore(context)
        store.clearAll()
        repository = LibraryRepository(
            context = context,
            dao = database.libraryDao(),
            store = store,
            extractor = DocumentTextExtractor(context),
            attachmentStore = AttachmentStore(context),
        )
    }

    @After
    fun tearDown() {
        database.close()
        store.clearAll()
    }

    @Test
    fun savesMarkdownReadsBackAndTruncatesModelText() = runBlocking {
        val text = "段落 ".repeat(20_000)
        val article = ReaderArticle(
            url = "https://example.com/post#section",
            title = "一篇  长文章",
            domain = "example.com",
            text = text,
        )

        val result = repository.saveReaderPage(article)

        assertThat(result).isInstanceOf(LibrarySaveResult.Saved::class.java)
        val saved = (result as LibrarySaveResult.Saved).document
        assertThat(saved.displayName).isEqualTo("一篇 长文章")
        assertThat(saved.fileName).isEqualTo("一篇 长文章.md")
        assertThat(saved.format).isEqualTo("md")
        assertThat(saved.mimeType).isEqualTo("text/markdown")
        assertThat(saved.sourceUrl).isEqualTo("https://example.com/post")
        assertThat(saved.extractedText.length).isEqualTo(ReaderArticleRules.MAX_EXTRACTED_CHARS)
        assertThat(saved.textTruncated).isTrue()
        assertThat(File(saved.storedPath).readText()).isEqualTo(text.trim())
        assertThat(database.libraryDao().getBySourceUrl("https://example.com/post")?.id)
            .isEqualTo(saved.id)
    }

    @Test
    fun deduplicatesByUrlThenByContentHash() = runBlocking {
        val first = ReaderArticle(
            url = "https://example.com/a",
            title = "文章",
            domain = "example.com",
            text = "第一版正文",
        )
        val saved = repository.saveReaderPage(first) as LibrarySaveResult.Saved

        // 同一 URL 更新后再次保存：不覆盖旧快照。
        val sameUrl = repository.saveReaderPage(first.copy(text = "第二版正文"))
        assertThat(sameUrl).isInstanceOf(LibrarySaveResult.Duplicate::class.java)
        assertThat((sameUrl as LibrarySaveResult.Duplicate).existing.id).isEqualTo(saved.document.id)

        // 不同 URL、相同正文：按内容哈希复用已有资料。
        val sameText = repository.saveReaderPage(
            first.copy(url = "https://example.com/b", title = "转载"),
        )
        assertThat(sameText).isInstanceOf(LibrarySaveResult.Duplicate::class.java)
        assertThat(database.libraryDao().count()).isEqualTo(1)
    }

    @Test
    fun rejectsInvalidUrlAndEmptyText() = runBlocking {
        val invalid = repository.saveReaderPage(
            ReaderArticle(
                url = "javascript:alert(1)",
                title = "x",
                domain = "",
                text = "正文",
            ),
        )
        assertThat(invalid).isEqualTo(LibrarySaveResult.Failed("链接无效，无法保存"))

        val empty = repository.saveReaderPage(
            ReaderArticle(
                url = "https://example.com/a",
                title = "x",
                domain = "example.com",
                text = "   ",
            ),
        )
        assertThat(empty).isEqualTo(LibrarySaveResult.Failed("正文为空，无法保存"))
        assertThat(database.libraryDao().count()).isEqualTo(0)
    }
}
