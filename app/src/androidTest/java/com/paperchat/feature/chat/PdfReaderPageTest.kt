package com.paperchat.feature.chat

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.paperchat.data.AttachmentEntity
import com.paperchat.data.AttachmentKind
import com.paperchat.data.pdf.PdfOutlineEntry
import com.paperchat.data.pdf.PdfSearchResult
import com.paperchat.ui.theme.PaperChatTheme
import java.io.File
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R-13：PDF 阅读页的界面状态、跳页校验、本页文字弹层与入口按钮。
 *
 * 只验证纯状态视图 [PdfReaderScreen] 与 [AttachmentViewerDialog]，渲染与文件路径由
 * `PdfReaderInstrumentedTest` 覆盖。本机没有连接设备，这组测试只保证编译通过。
 */
@RunWith(AndroidJUnit4::class)
class PdfReaderPageTest {

    @get:Rule
    val compose = createComposeRule()

    private val bitmap: Bitmap = Bitmap.createBitmap(90, 120, Bitmap.Config.ARGB_8888).apply {
        eraseColor(Color.WHITE)
    }

    @After
    fun tearDown() {
        bitmap.recycle()
    }

    private fun readyState(
        pageIndex: Int = 0,
        pageCount: Int = 3,
        title: String = "paper.pdf",
        sheet: PdfPageTextSheet? = null,
        outline: List<PdfOutlineEntry> = emptyList(),
        search: PdfSearchUiState? = null,
    ) = PdfReaderUiState(
        sourceKey = "attachment:a1",
        title = title,
        status = PdfReaderStatus.Ready(pageIndex = pageIndex, pageCount = pageCount),
        image = bitmap,
        imagePageIndex = pageIndex,
        sheet = sheet,
        outline = outline,
        outlineLoaded = true,
        search = search,
    )

    private fun screen(
        state: PdfReaderUiState,
        hasConversation: Boolean = true,
        onNext: () -> Unit = {},
        onPrevious: () -> Unit = {},
        onJump: (String) -> Boolean = { true },
        onOpenText: (Int) -> Unit = {},
        onAsk: () -> Unit = {},
        onNotice: (String) -> Unit = {},
        onOpenSearch: () -> Unit = {},
        onCloseSearch: () -> Unit = {},
        onSearchQueryChange: (String) -> Unit = {},
        onSearchScopeChange: (com.paperchat.data.pdf.PdfSearchScope) -> Unit = {},
        onStartSearch: () -> Unit = {},
        onCancelSearch: () -> Unit = {},
    ) {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                PdfReaderScreen(
                    state = state,
                    hasConversation = hasConversation,
                    onBack = {},
                    onViewportWidth = {},
                    onPrevious = onPrevious,
                    onNext = onNext,
                    onJump = onJump,
                    onOpenText = onOpenText,
                    onRetryText = {},
                    onCloseText = {},
                    onQuoteText = {},
                    onNotice = onNotice,
                    onDismissNotice = {},
                    onOpenInSystem = {},
                    onAsk = onAsk,
                    onOpenSearch = onOpenSearch,
                    onCloseSearch = onCloseSearch,
                    onSearchQueryChange = onSearchQueryChange,
                    onSearchScopeChange = onSearchScopeChange,
                    onStartSearch = onStartSearch,
                    onCancelSearch = onCancelSearch,
                )
            }
        }
    }

    @Test
    fun openingStateShowsFileNameAndPlaceholder() {
        screen(PdfReaderUiState(title = "paper.pdf", status = PdfReaderStatus.Opening))

        compose.onNodeWithText("paper.pdf").assertIsDisplayed()
        compose.onNodeWithText("正在打开 PDF…").assertIsDisplayed()
        compose.onNodeWithText("正在打开…").assertIsDisplayed()
    }

    @Test
    fun errorStateWithoutFileShowsReasonAndBackOnly() {
        screen(
            PdfReaderUiState(
                title = "paper.pdf",
                status = PdfReaderStatus.Error("文件不存在或已被删除", fileMissing = true),
            ),
        )
        compose.onNodeWithText("无法打开这个 PDF").assertIsDisplayed()
        compose.onNodeWithText("文件不存在或已被删除").assertIsDisplayed()
        compose.onNodeWithText("返回").assertIsDisplayed()
        compose.onNodeWithText("在系统中打开").assertDoesNotExist()
    }

    @Test
    fun errorStateWithReadableFileOffersSystemOpen() {
        val file = File(
            ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir,
            "r13-error-${System.nanoTime()}.pdf",
        ).apply { writeText("%PDF-1.4") }
        try {
            screen(
                PdfReaderUiState(
                    title = "paper.pdf",
                    status = PdfReaderStatus.Error("PDF 格式损坏，无法打开", fileMissing = false),
                    filePath = file.absolutePath,
                ),
            )
            compose.onNodeWithText("PDF 格式损坏，无法打开").assertIsDisplayed()
            compose.onNodeWithText("在系统中打开").assertIsDisplayed()
        } finally {
            file.delete()
        }
    }

    @Test
    fun readyStateShowsPageSubtitleAndPagingButtons() {
        var nextClicks = 0
        screen(
            readyState(pageIndex = 0, pageCount = 3),
            onNext = { nextClicks++ },
        )

        compose.onNodeWithText("第 1 / 共 3 页").assertIsDisplayed()
        compose.onNodeWithText("1 / 3").assertIsDisplayed()
        compose.onNodeWithContentDescription("第 1 页，共 3 页").assertIsDisplayed()

        compose.onNodeWithContentDescription("下一页").performClick()
        compose.runOnIdle { assertThat(nextClicks).isEqualTo(1) }
        // 第一页时「上一页」禁用。
        compose.onNodeWithContentDescription("上一页").assertIsNotEnabled()
    }

    @Test
    fun jumpDialogRejectsOutOfRangeInputAndAcceptsValidPage() {
        val jumps = mutableListOf<String>()
        screen(readyState(pageIndex = 0, pageCount = 3), onJump = { jumps += it; true })

        compose.onNodeWithText("1 / 3").performClick()
        compose.onNodeWithText("跳页").assertIsDisplayed()

        compose.onNode(hasSetTextAction()).performTextInput("9")
        compose.onNodeWithText("跳转").performClick()
        compose.onNodeWithText("请输入 1–3").assertIsDisplayed()
        compose.runOnIdle { assertThat(jumps).isEmpty() }

        compose.onNode(hasSetTextAction()).performTextClearance()
        compose.onNode(hasSetTextAction()).performTextInput("2")
        compose.onNodeWithText("跳转").performClick()
        compose.runOnIdle { assertThat(jumps).containsExactly("2") }
    }

    @Test
    fun outlineButtonIsHiddenWhenNoOutline() {
        screen(readyState())

        compose.onNodeWithText("目录").assertDoesNotExist()
    }

    @Test
    fun outlineSheetJumpsToSelectedPage() {
        val jumps = mutableListOf<String>()
        screen(
            readyState(
                outline = listOf(
                    PdfOutlineEntry("1 Introduction", pageIndex = 0, depth = 0),
                    PdfOutlineEntry("2 Method", pageIndex = 1, depth = 0),
                ),
            ),
            onJump = { jumps += it; true },
        )

        compose.onNodeWithText("目录").performClick()
        compose.onNodeWithText("1 Introduction").assertIsDisplayed()
        compose.onNodeWithText("2 Method").assertIsDisplayed()
        compose.onNodeWithText("第 2 页").assertIsDisplayed()

        compose.onNodeWithText("2 Method").performClick()

        compose.runOnIdle { assertThat(jumps).containsExactly("2") }
        compose.onNodeWithText("共 2 项").assertDoesNotExist()
    }

    @Test
    fun searchButtonOpensSearchSheet() {
        var opened = 0
        screen(readyState(), onOpenSearch = { opened++ })

        compose.onNodeWithText("查找").performClick()

        compose.runOnIdle { assertThat(opened).isEqualTo(1) }
    }

    @Test
    fun searchSheetShowsResultsAndSelectsPage() {
        var closed = 0
        val jumps = mutableListOf<String>()
        val result = PdfSearchResult(1, 3, "…ablation study…")
        screen(
            readyState(
                search = PdfSearchUiState(
                    query = "ablation",
                    scannedPages = 3,
                    totalPages = 3,
                    results = listOf(result),
                ),
            ),
            onCloseSearch = { closed++ },
            onJump = { jumps += it; true },
        )

        compose.onNodeWithTag("pdf-search-sheet").assertExists()
        compose.onNodeWithText("第 2 页").assertIsDisplayed()
        compose.onNodeWithText("3 处").assertIsDisplayed()
        compose.onNodeWithTag("pdf-search-result-1").performClick()

        compose.runOnIdle {
            assertThat(closed).isEqualTo(1)
            assertThat(jumps).containsExactly("2")
        }
    }

    @Test
    fun searchSheetShowsProgressAndCancels() {
        var cancelled = 0
        screen(
            readyState(
                search = PdfSearchUiState(
                    running = true,
                    scannedPages = 3,
                    totalPages = 10,
                ),
            ),
            onCancelSearch = { cancelled++ },
        )

        compose.onNodeWithText("正在搜索 3 / 10 页").assertIsDisplayed()
        compose.onNodeWithText("取消").performClick()

        compose.runOnIdle { assertThat(cancelled).isEqualTo(1) }
    }

    @Test
    fun searchSheetShowsNoTextLayerNote() {
        screen(
            readyState(
                search = PdfSearchUiState(
                    scannedPages = 3,
                    totalPages = 3,
                    note = "这份 PDF 没有可搜索的文字层",
                ),
            ),
        )

        compose.onNodeWithText("这份 PDF 没有可搜索的文字层").assertIsDisplayed()
    }

    @Test
    fun askIsDisabledWithoutActiveConversation() {
        screen(readyState(), hasConversation = false)

        compose.onNodeWithText("请先打开一个会话").assertIsDisplayed()
        compose.onNodeWithText("问这一页").assertIsNotEnabled()
    }

    @Test
    fun pageTextSheetExplainsMissingTextLayer() {
        screen(
            readyState(
                sheet = PdfPageTextSheet(pageIndex = 0, state = PdfPageTextState.Empty),
            ),
        )

        compose.onNodeWithText("第 1 页文字").assertIsDisplayed()
        compose.onNodeWithText("本页没有可提取的文字，可用「问这一页」发送图片。")
            .assertIsDisplayed()
        compose.onNodeWithText("复制本页文字").assertIsNotEnabled()
        compose.onNodeWithText("引用到输入框").assertIsNotEnabled()
    }

    @Test
    fun pageTextSheetShowsTruncationNotice() {
        screen(
            readyState(
                sheet = PdfPageTextSheet(
                    pageIndex = 1,
                    state = PdfPageTextState.Content(text = "第一段\n第二段", truncated = true),
                ),
            ),
        )

        compose.onNodeWithText("第 2 页文字").assertIsDisplayed()
        compose.onNodeWithText("第一段\n第二段").assertIsDisplayed()
        compose.onNodeWithText("本页文字较长，已截取前 20000 字").assertIsDisplayed()
        compose.onNodeWithText("复制本页文字").assertIsDisplayed()
    }

    @Test
    fun pdfAttachmentShowsReadEntry() {
        val pdf = File(
            ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir,
            "r13-entry-${System.nanoTime()}.pdf",
        ).apply { writeText("%PDF-1.4") }
        try {
            var opened = false
            compose.setContent {
                PaperChatTheme(motionScale = 0f) {
                    AttachmentViewerDialog(
                        attachment = attachment(
                            mimeType = "application/pdf",
                            localPath = pdf.absolutePath,
                        ),
                        onDismiss = {},
                        onReadPdf = { opened = true },
                    )
                }
            }
            compose.onNodeWithText("阅读原文").assertIsDisplayed()
            compose.onNodeWithText("阅读原文").performClick()
            compose.runOnIdle { assertThat(opened).isTrue() }
        } finally {
            pdf.delete()
        }
    }

    @Test
    fun nonPdfAttachmentHasNoReadEntry() {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                AttachmentViewerDialog(
                    attachment = attachment(
                        mimeType = "text/plain",
                        localPath = "/data/local/tmp/notes.txt",
                    ),
                    onDismiss = {},
                    onReadPdf = {},
                )
            }
        }
        compose.onNodeWithText("阅读原文").assertDoesNotExist()
    }

    private fun attachment(mimeType: String, localPath: String) = AttachmentEntity(
        id = "attachment-1",
        messageId = "message-1",
        kind = AttachmentKind.DOCUMENT,
        fileName = "paper.pdf",
        mimeType = mimeType,
        sizeBytes = 1024,
        localPath = localPath,
        extractedText = "已提取的文字",
        createdAt = 1L,
    )
}
