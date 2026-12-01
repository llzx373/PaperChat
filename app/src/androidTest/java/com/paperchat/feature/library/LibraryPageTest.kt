package com.paperchat.feature.library

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.paperchat.data.library.LibraryDocumentEntity
import com.paperchat.ui.theme.PaperChatTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/**
 * R-06：资料架页面的 Compose 行为——空状态、搜索、预览、重命名、删除确认、
 * 行点击与挂载入口的分离（行点击只预览，插入只走显式入口）、缺失文件。
 */
@RunWith(AndroidJUnit4::class)
class LibraryPageTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun emptyStateExplainsHowToImport() {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                LibraryPage(
                    state = LibraryUiState(),
                    onBack = {},
                    onQueryChange = {},
                    onClearQuery = {},
                    onImport = {},
                    onCancelImport = {},
                    onDismissReport = {},
                    onClearNotice = {},
                    onRename = { _, _ -> },
                    onDelete = {},
                    onMount = {},
                )
            }
        }

        compose.onNodeWithText("资料架还是空的。导入文档，之后可在任意会话里重复使用。")
            .assertExists()
        compose.onNodeWithText("0 份 · 0 B").assertExists()
    }

    @Test
    fun searchShowsMatchingDocumentsAndClearsQuery() {
        var cleared = false
        val document = document("d1", displayName = "注意力论文")
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                LibraryPage(
                    state = LibraryUiState(
                        documents = listOf(document),
                        results = listOf(document),
                        query = "注意力",
                        totalCount = 1,
                        totalBytes = document.sizeBytes,
                    ),
                    onBack = {},
                    onQueryChange = {},
                    onClearQuery = { cleared = true },
                    onImport = {},
                    onCancelImport = {},
                    onDismissReport = {},
                    onClearNotice = {},
                    onRename = { _, _ -> },
                    onDelete = {},
                    onMount = {},
                )
            }
        }

        compose.onNodeWithText("注意力论文").assertExists()
        compose.onNodeWithText("清除").performClick()

        assertThat(cleared).isTrue()
    }

    @Test
    fun searchWithoutMatchesOffersClearingTheQuery() {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                LibraryPage(
                    state = LibraryUiState(query = "没有的", totalCount = 2),
                    onBack = {},
                    onQueryChange = {},
                    onClearQuery = {},
                    onImport = {},
                    onCancelImport = {},
                    onDismissReport = {},
                    onClearNotice = {},
                    onRename = { _, _ -> },
                    onDelete = {},
                    onMount = {},
                )
            }
        }

        compose.onNodeWithText("没有匹配的资料").assertExists()
        compose.onNodeWithText("清除搜索").assertExists()
    }

    @Test
    fun rowClickPreviewsDocumentTextDialog() {
        val document = document("d1", displayName = "注意力论文", text = "论文正文内容")
        compose.setContent {
            var preview by remember { mutableStateOf<LibraryDocumentEntity?>(null) }
            PaperChatTheme(motionScale = 0f) {
                LibraryPage(
                    state = LibraryUiState(
                        documents = listOf(document),
                        preview = preview,
                        totalCount = 1,
                        totalBytes = document.sizeBytes,
                    ),
                    onBack = {},
                    onQueryChange = {},
                    onClearQuery = {},
                    onImport = {},
                    onCancelImport = {},
                    onDismissReport = {},
                    onClearNotice = {},
                    onRename = { _, _ -> },
                    onDelete = {},
                    onMount = {},
                    onPreview = { preview = document },
                    onDismissPreview = { preview = null },
                )
            }
        }

        // 整行点击就是预览；入口不同不会换成别的动作。
        compose.onNodeWithText("注意力论文").performClick()

        compose.onNodeWithText("论文正文内容").assertExists()
        compose.onNodeWithContentDescription("关闭").performClick()
        compose.onNodeWithText("论文正文内容").assertDoesNotExist()
    }

    @Test
    fun renameDialogSavesNewDisplayName() {
        var renamedId: String? = null
        var renamedTo: String? = null
        val document = document("d1", displayName = "旧名字")
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                LibraryPage(
                    state = LibraryUiState(
                        documents = listOf(document),
                        totalCount = 1,
                        totalBytes = document.sizeBytes,
                    ),
                    onBack = {},
                    onQueryChange = {},
                    onClearQuery = {},
                    onImport = {},
                    onCancelImport = {},
                    onDismissReport = {},
                    onClearNotice = {},
                    onRename = { id, name ->
                        renamedId = id
                        renamedTo = name
                    },
                    onDelete = {},
                    onMount = {},
                )
            }
        }

        compose.onNodeWithContentDescription("更多操作").performClick()
        compose.onNodeWithText("重命名").performClick()
        compose.onNodeWithTag("library-rename-input").performTextReplacement("新名字")
        compose.onNodeWithText("保存").performClick()

        assertThat(renamedId).isEqualTo("d1")
        assertThat(renamedTo).isEqualTo("新名字")
    }

    @Test
    fun deleteRequiresConfirmation() {
        var deletedId: String? = null
        val document = document("d1", displayName = "注意力论文")
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                LibraryPage(
                    state = LibraryUiState(
                        documents = listOf(document),
                        totalCount = 1,
                        totalBytes = document.sizeBytes,
                    ),
                    onBack = {},
                    onQueryChange = {},
                    onClearQuery = {},
                    onImport = {},
                    onCancelImport = {},
                    onDismissReport = {},
                    onClearNotice = {},
                    onRename = { _, _ -> },
                    onDelete = { deletedId = it },
                    onMount = {},
                )
            }
        }

        compose.onNodeWithContentDescription("更多操作").performClick()
        compose.onNodeWithText("删除").performClick()

        compose.onNodeWithText("删除资料？").assertExists()
        compose.onNodeWithText("已发送消息里的附件不受影响", substring = true).assertExists()
        assertThat(deletedId).isNull()

        // 中间的「删除」是菜单项（已关闭），确认框里的按钮是最后一个同名节点。
        compose.onAllNodesWithText("删除").onLast().performClick()

        assertThat(deletedId).isEqualTo("d1")
    }

    @Test
    fun chatModeRowClickPreviewsInsteadOfMounting() {
        var previewedId: String? = null
        var mountedId: String? = null
        val document = document("d1", displayName = "注意力论文")
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                LibraryPage(
                    state = LibraryUiState(
                        documents = listOf(document),
                        totalCount = 1,
                        totalBytes = document.sizeBytes,
                    ),
                    fromChat = true,
                    mountEnabled = true,
                    onBack = {},
                    onQueryChange = {},
                    onClearQuery = {},
                    onImport = {},
                    onCancelImport = {},
                    onDismissReport = {},
                    onClearNotice = {},
                    onRename = { _, _ -> },
                    onDelete = {},
                    onMount = { mountedId = it },
                    onPreview = { previewedId = it },
                )
            }
        }

        compose.onNodeWithText("注意力论文").performClick()

        compose.runOnIdle { assertThat(previewedId).isEqualTo("d1") }
        assertThat(mountedId).isNull()
    }

    @Test
    fun insertEntryMountsFromRowButtonAndMenu() {
        var mountedId: String? = null
        val document = document("d1", displayName = "注意力论文")
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                LibraryPage(
                    state = LibraryUiState(
                        documents = listOf(document),
                        totalCount = 1,
                        totalBytes = document.sizeBytes,
                    ),
                    fromChat = true,
                    mountEnabled = true,
                    onBack = {},
                    onQueryChange = {},
                    onClearQuery = {},
                    onImport = {},
                    onCancelImport = {},
                    onDismissReport = {},
                    onClearNotice = {},
                    onRename = { _, _ -> },
                    onDelete = {},
                    onMount = { mountedId = it },
                )
            }
        }

        // 挂载只由行尾「插入」这类显式入口触发。
        compose.onNodeWithText("插入").performClick()
        compose.runOnIdle { assertThat(mountedId).isEqualTo("d1") }

        compose.onNodeWithContentDescription("更多操作").performClick()
        compose.onNodeWithText("插入到当前会话").assertExists()
    }

    @Test
    fun managementEntryHasNoInsertEntry() {
        val document = document("d1", displayName = "注意力论文")
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                LibraryPage(
                    state = LibraryUiState(
                        documents = listOf(document),
                        totalCount = 1,
                        totalBytes = document.sizeBytes,
                    ),
                    fromChat = false,
                    onBack = {},
                    onQueryChange = {},
                    onClearQuery = {},
                    onImport = {},
                    onCancelImport = {},
                    onDismissReport = {},
                    onClearNotice = {},
                    onRename = { _, _ -> },
                    onDelete = {},
                    onMount = {},
                )
            }
        }

        compose.onNodeWithText("注意力论文").assertExists()
        compose.onNodeWithText("插入").assertDoesNotExist()

        compose.onNodeWithContentDescription("更多操作").performClick()
        compose.onNodeWithText("插入到当前会话").assertDoesNotExist()
    }

    @Test
    fun disabledMountKeepsInsertEntryInert() {
        var mountedId: String? = null
        val document = document("d1", displayName = "注意力论文")
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                LibraryPage(
                    state = LibraryUiState(
                        documents = listOf(document),
                        totalCount = 1,
                        totalBytes = document.sizeBytes,
                    ),
                    fromChat = true,
                    mountEnabled = false,
                    onBack = {},
                    onQueryChange = {},
                    onClearQuery = {},
                    onImport = {},
                    onCancelImport = {},
                    onDismissReport = {},
                    onClearNotice = {},
                    onRename = { _, _ -> },
                    onDelete = {},
                    onMount = { mountedId = it },
                )
            }
        }

        compose.onNodeWithText("插入").assertIsNotEnabled()
        assertThat(mountedId).isNull()
    }

    @Test
    fun readPdfEntryOpensReader() {
        var readId: String? = null
        val document = document("d1", displayName = "可读论文")
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                LibraryPage(
                    state = LibraryUiState(
                        documents = listOf(document),
                        totalCount = 1,
                        totalBytes = document.sizeBytes,
                    ),
                    onBack = {},
                    onQueryChange = {},
                    onClearQuery = {},
                    onImport = {},
                    onCancelImport = {},
                    onDismissReport = {},
                    onClearNotice = {},
                    onRename = { _, _ -> },
                    onDelete = {},
                    onMount = {},
                    onReadPdf = { readId = it },
                )
            }
        }

        compose.onNodeWithText("阅读").performClick()

        compose.runOnIdle { assertThat(readId).isEqualTo("d1") }
    }

    @Test
    fun missingFileIsMarkedAndCannotBeClickedOrMounted() {
        var previewedId: String? = null
        var mountedId: String? = null
        val document = document("d1", displayName = "丢失的资料", existing = false)
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                LibraryPage(
                    state = LibraryUiState(
                        documents = listOf(document),
                        totalCount = 1,
                        totalBytes = document.sizeBytes,
                    ),
                    fromChat = true,
                    mountEnabled = true,
                    onBack = {},
                    onQueryChange = {},
                    onClearQuery = {},
                    onImport = {},
                    onCancelImport = {},
                    onDismissReport = {},
                    onClearNotice = {},
                    onRename = { _, _ -> },
                    onDelete = {},
                    onMount = { mountedId = it },
                    onPreview = { previewedId = it },
                )
            }
        }

        compose.onNodeWithText("文件丢失").assertExists()
        // 整行与行尾「插入」都停用：缺失文件既不能预览，也不能挂载。
        compose.onNodeWithText("丢失的资料").assertIsNotEnabled()
        compose.onNodeWithText("插入").assertIsNotEnabled()
        assertThat(previewedId).isNull()
        assertThat(mountedId).isNull()
    }

    @Test
    fun webSourceShowsDomainInRow() {
        val document = document(
            "d1",
            displayName = "网页文章",
            sourceUrl = "https://example.com/a",
        )
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                LibraryPage(
                    state = LibraryUiState(
                        documents = listOf(document),
                        totalCount = 1,
                        totalBytes = document.sizeBytes,
                    ),
                    onBack = {},
                    onQueryChange = {},
                    onClearQuery = {},
                    onImport = {},
                    onCancelImport = {},
                    onDismissReport = {},
                    onClearNotice = {},
                    onRename = { _, _ -> },
                    onDelete = {},
                    onMount = {},
                )
            }
        }

        compose.onNodeWithText("网页文章").assertExists()
        compose.onNodeWithText("example.com", substring = true).assertExists()
    }

    private fun document(
        id: String,
        displayName: String,
        text: String = "正文",
        existing: Boolean = true,
        sourceUrl: String? = null,
    ): LibraryDocumentEntity {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val file = File(context.cacheDir, "library-test-${UUID.randomUUID()}.pdf")
        if (existing) file.writeText(text)
        return LibraryDocumentEntity(
            id = id,
            displayName = displayName,
            fileName = "$displayName.pdf",
            mimeType = "application/pdf",
            format = "pdf",
            sizeBytes = text.length.toLong(),
            contentHash = "a".repeat(64),
            storedPath = file.absolutePath,
            extractedText = text,
            pageCount = 1,
            createdAt = 1_700_000_000_000,
            sourceUrl = sourceUrl,
        )
    }
}
