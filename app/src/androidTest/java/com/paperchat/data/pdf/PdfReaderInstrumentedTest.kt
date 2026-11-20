package com.paperchat.data.pdf

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.paperchat.data.AttachmentKind
import com.paperchat.data.attachments.AttachmentProcessor
import com.paperchat.data.attachments.AttachmentStore
import com.paperchat.feature.chat.PdfPageTextState
import com.paperchat.feature.chat.PdfReaderStatus
import com.paperchat.data.pdf.PdfSearchScope
import com.paperchat.feature.chat.PdfReaderUiState
import com.paperchat.feature.chat.PdfReaderViewModel
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R-13：PDF 阅读页的设备侧验证。
 *
 * 覆盖：文本 PDF 打开 / 翻页 / 跳页 / 记住页码、本页文字、问这一页（文字 / 图片 / 非视觉）、
 * 扫描版 PDF 保留原始文档、加密 / 损坏 / 文件丢失错误态，以及 `importPdfPage` 生成的草稿图片。
 *
 * 本机没有连接设备，这组测试只保证编译通过，未实际运行。
 */
@RunWith(AndroidJUnit4::class)
class PdfReaderInstrumentedTest {

    private lateinit var context: Context
    private lateinit var workDir: File
    private lateinit var cacheDir: File
    private val conversationIds = mutableListOf<String>()
    private val viewModels = mutableListOf<PdfReaderViewModel>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(context)
        workDir = File(context.cacheDir, "pdf-reader-test/${UUID.randomUUID()}").apply { mkdirs() }
        cacheDir = File(workDir, "imports").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        viewModels.forEach { runCatching { it.close() } }
        conversationIds.forEach { id ->
            File(context.filesDir, "attachments/$id").deleteRecursively()
        }
        workDir.deleteRecursively()
    }

    @Test
    fun opensTextPdfRendersPageAndRemembersPosition() {
        val pdf = writeTextPdf(File(workDir, "paper.pdf"), pages = 3)
        val store = InMemoryPageStore()
        val viewModel = newViewModel(store)

        open(viewModel, pdf, displayName = "paper.pdf")
        val ready = awaitReady(viewModel)
        assertThat(ready.pageCount).isEqualTo(3)
        assertThat(ready.pageIndex).isEqualTo(0)
        assertThat(viewModel.state.value.image).isNotNull()
        assertThat(viewModel.state.value.title).isEqualTo("paper.pdf")

        viewModel.nextPage()
        val second = awaitPage(viewModel, 1)
        assertThat(second.pageIndex).isEqualTo(1)

        assertThat(viewModel.jumpTo("3")).isTrue()
        assertThat(awaitPage(viewModel, 2).pageIndex).isEqualTo(2)
        assertThat(viewModel.jumpTo("9")).isFalse()
        assertThat(viewModel.state.value.notice).isEqualTo("请输入 1–3")

        viewModel.flushPage()
        assertThat(store.readPage("attachment:a1")).isEqualTo(3)
        viewModel.close()

        // 重新打开：定位到上次第 3 页。
        val reopened = newViewModel(store)
        open(reopened, pdf, displayName = "paper.pdf", sourceKey = "attachment:a1")
        assertThat(awaitReady(reopened).pageIndex).isEqualTo(2)
    }

    @Test
    fun showsPageTextAndExtractsTextForAsk() {
        val pdf = writeTextPdf(File(workDir, "paper.pdf"), pages = 2)
        val viewModel = newViewModel()
        open(viewModel, pdf, displayName = "paper.pdf")
        awaitReady(viewModel)

        viewModel.openPageText(0)
        val sheet = awaitSheetText(viewModel)
        assertThat(sheet).contains("Page 1 text")

        val payload = ask(viewModel, pageIndex = 0, supportsVision = false)
        assertThat(payload).isInstanceOf(PdfAskPayload.Text::class.java)
        assertThat((payload as PdfAskPayload.Text).text).contains("Page 1 text")
    }

    @Test
    fun scannedPdfKeepsOriginalDocumentAndNeedsVisionForAsk() {
        val scanned = writeScannedPdf(File(workDir, "scan.pdf"), pages = 2)
        val conversationId = "r13-${UUID.randomUUID()}"
        conversationIds += conversationId
        val processor = AttachmentProcessor(context, AttachmentStore(context))

        val outcome = runBlocking {
            processor.importDocuments(
                conversationId = conversationId,
                uris = listOf(Uri.fromFile(scanned)),
                supportsVision = true,
            )
        }

        assertThat(outcome.failures).isEmpty()
        val images = outcome.drafts.filter { AttachmentKind.isImage(it.kind) }
        val documents = outcome.drafts.filter { !AttachmentKind.isImage(it.kind) }
        assertThat(images).hasSize(2)
        assertThat(documents).hasSize(1)
        val document = documents.single()
        assertThat(document.mimeType).isEqualTo("application/pdf")
        assertThat(document.localPath).isEqualTo(scanned.absolutePath)
        assertThat(document.textTruncated).isFalse()
        assertThat(document.extractedText)
            .isEqualTo("扫描版 PDF，共 2 页。原始文件保留用于阅读。")
        // 原始 PDF 不再被删除。
        assertThat(File(document.localPath).isFile).isTrue()

        val viewModel = newViewModel()
        open(viewModel, scanned, displayName = "scan.pdf")
        awaitReady(viewModel)

        viewModel.openPageText(0)
        assertThat(awaitSheetTextOrEmpty(viewModel)).isTrue()

        val noVision = ask(viewModel, pageIndex = 0, supportsVision = false)
        assertThat(noVision).isInstanceOf(PdfAskPayload.Failed::class.java)
        assertThat((noVision as PdfAskPayload.Failed).reason)
            .isEqualTo("扫描页需要图片能力，请切换支持视觉的模型")

        val withVision = ask(viewModel, pageIndex = 0, supportsVision = true)
        assertThat(withVision).isInstanceOf(PdfAskPayload.Image::class.java)
        val jpeg = (withVision as PdfAskPayload.Image).jpeg
        assertThat(jpeg.size).isAtMost(PdfReaderRules.ASK_IMAGE_MAX_BYTES.toInt())
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, bounds)
        assertThat(maxOf(bounds.outWidth, bounds.outHeight))
            .isAtMost(PdfReaderRules.ASK_IMAGE_MAX_LONG_EDGE)
    }

    @Test
    fun importsRenderedPageAsDraftImage() {
        val conversationId = "r13-${UUID.randomUUID()}"
        conversationIds += conversationId
        val processor = AttachmentProcessor(context, AttachmentStore(context))

        val pdf = writeScannedPdf(File(workDir, "scan.pdf"), pages = 1)
        val viewModel = newViewModel()
        open(viewModel, pdf, displayName = "scan.pdf")
        awaitReady(viewModel)
        val payload = ask(viewModel, pageIndex = 0, supportsVision = true) as PdfAskPayload.Image

        val draft = runBlocking {
            processor.importPdfPage(
                conversationId = conversationId,
                pageBytes = payload.jpeg,
                fileName = PdfReaderRules.pageFileName("scan.pdf", 1),
            )
        }
        assertThat(draft.kind).isEqualTo(AttachmentKind.IMAGE)
        assertThat(draft.fileName).isEqualTo("scan.pdf · 第 1 页")
        assertThat(File(draft.localPath).isFile).isTrue()
        assertThat(draft.sizeBytes).isAtMost(PdfReaderRules.ASK_IMAGE_MAX_BYTES)
    }

    @Test
    fun reportsEncryptedCorruptAndMissingPdf() {
        val encrypted = writeEncryptedPdf(File(workDir, "locked.pdf"))
        val encryptedError = runCatching { PdfPageRenderer.open(encrypted) }.exceptionOrNull()
        assertThat(encryptedError).isInstanceOf(PdfDocumentException::class.java)
        assertThat((encryptedError as PdfDocumentException).reason)
            .isEqualTo(PdfPageRenderer.ERROR_ENCRYPTED)

        val corrupt = File(workDir, "broken.pdf").apply { writeText("not a pdf at all") }
        val corruptError = runCatching { PdfPageRenderer.open(corrupt) }.exceptionOrNull()
        assertThat(corruptError).isInstanceOf(PdfDocumentException::class.java)
        assertThat((corruptError as PdfDocumentException).reason)
            .isEqualTo(PdfPageRenderer.ERROR_CORRUPT)

        val missing = File(workDir, "gone.pdf")
        val missingError = runCatching { PdfPageRenderer.open(missing) }.exceptionOrNull()
        assertThat(missingError).isInstanceOf(PdfDocumentException::class.java)
        assertThat((missingError as PdfDocumentException).reason)
            .isEqualTo(PdfPageRenderer.ERROR_MISSING)

        // 解析不到文件时，阅读页进入「文件丢失」错误态而不是崩溃。
        val viewModel = newViewModel()
        viewModel.open(PdfReaderSource.Attachment("missing")) { null }
        val error = awaitStatus(viewModel) { it.status is PdfReaderStatus.Error }
        val status = error.status as PdfReaderStatus.Error
        assertThat(status.reason).isEqualTo(PdfPageRenderer.ERROR_MISSING)
        assertThat(status.fileMissing).isTrue()
    }

    @Test
    fun readsPdfOutlineIntoFlatEntries() {
        val pdf = writeOutlinePdf(File(workDir, "outline.pdf"))
        val viewModel = newViewModel()
        open(viewModel, pdf, displayName = "outline.pdf")
        awaitReady(viewModel)

        val state = awaitStatus(viewModel) { it.outlineLoaded }
        assertThat(state.outline.map { it.title })
            .containsExactly("1 Introduction", "1.1 Background", "2 Method")
            .inOrder()
        assertThat(state.outline.map { it.pageIndex })
            .containsExactly(0, 1, 2)
            .inOrder()
        assertThat(state.outline.map { it.depth })
            .containsExactly(0, 1, 0)
            .inOrder()
    }

    @Test
    fun searchesTextLayerByDocumentAndCurrentPage() {
        val pdf = writeTextPdf(File(workDir, "search.pdf"), pages = 3)
        val viewModel = newViewModel()
        open(viewModel, pdf, displayName = "search.pdf")
        awaitReady(viewModel)

        viewModel.openSearch()
        viewModel.setSearchQuery("Page 2")
        viewModel.startSearch()
        val documentSearch = awaitStatus(viewModel) {
            it.search?.running == false && it.search?.totalPages == 3
        }
        assertThat(documentSearch.search?.results).hasSize(1)
        assertThat(documentSearch.search?.results?.single()?.pageIndex).isEqualTo(1)
        assertThat(documentSearch.search?.results?.single()?.snippet).contains("Page 2")

        viewModel.setSearchQuery("Page 1")
        viewModel.setSearchScope(PdfSearchScope.CURRENT_PAGE)
        viewModel.startSearch()
        val currentPageSearch = awaitStatus(viewModel) {
            it.search?.running == false && it.search?.totalPages == 1
        }
        assertThat(currentPageSearch.search?.results).hasSize(1)
        assertThat(currentPageSearch.search?.results?.single()?.pageIndex).isEqualTo(0)
    }

    @Test
    fun scannedPdfSearchReportsNoTextLayer() {
        val pdf = writeScannedPdf(File(workDir, "scan-search.pdf"), pages = 2)
        val viewModel = newViewModel()
        open(viewModel, pdf, displayName = "scan-search.pdf")
        awaitReady(viewModel)

        viewModel.openSearch()
        viewModel.setSearchQuery("anything")
        viewModel.startSearch()
        val state = awaitStatus(viewModel) {
            it.search?.running == false && it.search?.totalPages == 2
        }

        assertThat(state.search?.results).isEmpty()
        assertThat(state.search?.note).isEqualTo("这份 PDF 没有可搜索的文字层")
    }

    @Test
    fun trimMemoryKeepsCurrentPageOnly() {
        val pdf = writeTextPdf(File(workDir, "paper.pdf"), pages = 3)
        val viewModel = newViewModel()
        open(viewModel, pdf, displayName = "paper.pdf")
        awaitReady(viewModel)
        viewModel.nextPage()
        awaitPage(viewModel, 1)

        // 不崩溃，当前页仍在。
        viewModel.onTrimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
        assertThat(viewModel.state.value.image).isNotNull()
        assertThat(viewModel.state.value.ready?.pageIndex).isEqualTo(1)
    }

    private fun newViewModel(store: PdfPagePreferenceStore = InMemoryPageStore()): PdfReaderViewModel {
        val viewModel = PdfReaderViewModel(context, PdfPagePreferences(store))
        viewModels += viewModel
        return viewModel
    }

    private fun open(
        viewModel: PdfReaderViewModel,
        file: File,
        displayName: String,
        sourceKey: String = "attachment:a1",
    ) {
        viewModel.open(PdfReaderSource.Attachment("a1")) {
            PdfDocumentSource(sourceKey = sourceKey, file = file, displayName = displayName)
        }
    }

    private fun awaitReady(viewModel: PdfReaderViewModel): PdfReaderStatus.Ready =
        (awaitStatus(viewModel) { it.status is PdfReaderStatus.Ready }.status as PdfReaderStatus.Ready)

    private fun awaitPage(viewModel: PdfReaderViewModel, pageIndex: Int): PdfReaderStatus.Ready =
        (awaitStatus(viewModel) {
            (it.status as? PdfReaderStatus.Ready)?.pageIndex == pageIndex && it.image != null
        }.status as PdfReaderStatus.Ready)

    private fun awaitStatus(
        viewModel: PdfReaderViewModel,
        predicate: (PdfReaderUiState) -> Boolean = { true },
    ): PdfReaderUiState = runBlocking {
        withTimeout(20_000) { viewModel.state.first(predicate) }
    }

    private fun awaitSheetText(viewModel: PdfReaderViewModel): String = runBlocking {
        val state = withTimeout(20_000) {
            viewModel.state.first {
                it.sheet?.state is PdfPageTextState.Content ||
                    it.sheet?.state is PdfPageTextState.Failed ||
                    it.sheet?.state is PdfPageTextState.Empty
            }
        }
        (state.sheet?.state as PdfPageTextState.Content).text
    }

    private fun awaitSheetTextOrEmpty(viewModel: PdfReaderViewModel): Boolean = runBlocking {
        val state = withTimeout(20_000) {
            viewModel.state.first {
                it.sheet?.state is PdfPageTextState.Content ||
                    it.sheet?.state is PdfPageTextState.Failed ||
                    it.sheet?.state is PdfPageTextState.Empty
            }
        }
        state.sheet?.state is PdfPageTextState.Empty
    }

    private fun ask(
        viewModel: PdfReaderViewModel,
        pageIndex: Int,
        supportsVision: Boolean,
        hasConversation: Boolean = true,
    ): PdfAskPayload {
        val deferred = CompletableDeferred<PdfAskPayload>()
        viewModel.requestAsk(pageIndex, hasConversation, supportsVision) { deferred.complete(it) }
        return runBlocking { withTimeout(20_000) { deferred.await() } }
    }

    private fun writeTextPdf(file: File, pages: Int): File {
        PDDocument().use { document ->
            repeat(pages) { index ->
                val page = PDPage()
                document.addPage(page)
                PDPageContentStream(document, page).use { stream ->
                    stream.beginText()
                    stream.setFont(PDType1Font.HELVETICA, 14f)
                    stream.newLineAtOffset(60f, 720f)
                    stream.showText("Page ${index + 1} text for the reader test")
                    stream.endText()
                }
            }
            document.save(file)
        }
        return file
    }

    /** 带两级大纲的文本 PDF，用于验证目录提取。 */
    private fun writeOutlinePdf(file: File): File {
        PDDocument().use { document ->
            repeat(3) { document.addPage(PDPage()) }
            val outline = PDDocumentOutline()
            document.documentCatalog.documentOutline = outline
            val chapter = PDOutlineItem().apply {
                title = "1 Introduction"
                destination = PDPageFitDestination().apply { page = document.getPage(0) }
            }
            outline.addLast(chapter)
            val section = PDOutlineItem().apply {
                title = "1.1 Background"
                destination = PDPageFitDestination().apply { page = document.getPage(1) }
            }
            chapter.addLast(section)
            val method = PDOutlineItem().apply {
                title = "2 Method"
                destination = PDPageFitDestination().apply { page = document.getPage(2) }
            }
            outline.addLast(method)
            document.save(file)
        }
        return file
    }

    /** 没有文本层：页面只有空白内容流。 */
    private fun writeScannedPdf(file: File, pages: Int): File {
        PDDocument().use { document ->
            repeat(pages) {
                document.addPage(PDPage())
            }
            document.save(file)
        }
        return file
    }

    private fun writeEncryptedPdf(file: File): File {
        PDDocument().use { document ->
            document.addPage(PDPage())
            val policy = StandardProtectionPolicy(
                "owner-password",
                "user-password",
                AccessPermission(),
            ).apply { encryptionKeyLength = 128 }
            document.protect(policy)
            document.save(file)
        }
        return file
    }

    private class InMemoryPageStore : PdfPagePreferenceStore {
        private val values = mutableMapOf<String, Int>()

        override fun readPage(sourceKey: String): Int? = values[sourceKey]

        override fun writePage(sourceKey: String, pageNumber: Int) {
            values[sourceKey] = pageNumber
        }
    }
}
