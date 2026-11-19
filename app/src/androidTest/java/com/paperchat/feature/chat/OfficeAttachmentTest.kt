package com.paperchat.feature.chat

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.paperchat.data.AttachmentEntity
import com.paperchat.data.AttachmentKind
import com.paperchat.data.ConversationRepository
import com.paperchat.data.ExpertRepository
import com.paperchat.data.PaperChatDatabase
import com.paperchat.data.ProviderRepository
import com.paperchat.data.SearchMode
import com.paperchat.data.StorageManager
import com.paperchat.data.attachments.AttachmentProcessor
import com.paperchat.data.attachments.AttachmentStore
import com.paperchat.data.attachments.DraftAttachment
import com.paperchat.data.clarify.ClarifyMode
import com.paperchat.data.settings.GenerationParams
import com.paperchat.data.settings.SecretStore
import com.paperchat.data.settings.SettingsStore
import com.paperchat.network.ChatApiMessage
import com.paperchat.network.ChatStreamEvent
import com.paperchat.network.LlmClient
import com.paperchat.network.LlmClientFactory
import com.paperchat.network.NetworkStatus
import com.paperchat.network.ToolDefinition
import com.paperchat.network.map.AmapWebClient
import com.paperchat.network.search.SearchService
import com.paperchat.ui.theme.PaperChatTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * R-10 仪器测试：选择器 MIME、导入成功、附件卡片、预览、截断与失败列表。
 *
 * 与 [DraftPersistenceTest] 同样的装配方式；导入用 `file://` URI 走真实的
 * `AttachmentProcessor` 复制与解析路径。本机没有连接设备时不执行。
 */
@RunWith(AndroidJUnit4::class)
class OfficeAttachmentTest {

    @get:Rule
    val compose = createComposeRule()

    private lateinit var context: Context
    private lateinit var database: PaperChatDatabase
    private lateinit var attachmentStore: AttachmentStore
    private lateinit var repository: ConversationRepository
    private lateinit var viewModelStore: ViewModelStore
    private lateinit var viewModel: ChatViewModel
    private lateinit var workDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("paperchat_settings", Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences("paperchat_secrets", Context.MODE_PRIVATE)
            .edit().clear().commit()
        database = Room.inMemoryDatabaseBuilder(context, PaperChatDatabase::class.java).build()
        attachmentStore = AttachmentStore(context)
        attachmentStore.clearAll()
        workDir = File(context.cacheDir, "r10-office-${System.nanoTime()}").apply { mkdirs() }

        val secrets = SecretStore(context)
        val settings = SettingsStore(context, secrets).apply {
            searchPrivacyAcknowledged = true
            searchDefaultMode = SearchMode.OFF
            clarifyMode = ClarifyMode.OFF
        }
        repository = ConversationRepository(database.chatDao(), database, attachmentStore)
        val expertRepository = ExpertRepository(
            database.expertDao(),
            database.chatDao(),
            database,
            settings,
        )
        val providerRepository = ProviderRepository(
            database.providerDao(),
            database,
            secrets,
            settings,
        )
        val fakeClient = FakeLlmClient()
        viewModelStore = ViewModelStore()
        val factory = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                @Suppress("UNCHECKED_CAST")
                return ChatViewModel(
                    repository = repository,
                    providerRepository = providerRepository,
                    expertRepository = expertRepository,
                    settingsStore = settings,
                    clientFactory = LlmClientFactory(fakeClient, fakeClient, fakeClient),
                    searchService = SearchService(),
                    storageManager = StorageManager(context),
                    attachmentProcessor = AttachmentProcessor(context, attachmentStore),
                    networkStatus = NetworkStatus { true },
                    amapWebClient = AmapWebClient(),
                    draftDao = database.draftDao(),
                ) as T
            }
        }
        viewModel = ViewModelProvider(viewModelStore, factory)[ChatViewModel::class.java]
        runBlocking { awaitState { it.ready && it.conversationId != null } }
    }

    @After
    fun tearDown() {
        viewModelStore.clear()
        runBlocking { withContext(Dispatchers.Default) { delay(100) } }
        database.close()
        attachmentStore.clearAll()
        workDir.deleteRecursively()
    }

    @Test
    fun documentPickerOffersAllOfficeMimeTypes() {
        assertThat(DocumentPickerMimeTypes.values.toList()).containsAtLeast(
            "text/csv",
            "text/comma-separated-values",
            "application/csv",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        )
    }

    @Test
    fun csvIsImportedAsDocumentAttachment() = runBlocking {
        val csv = writeFile("预算.csv", "项目,金额\n房租,3000\n水费,120\n")

        viewModel.attachDocuments(listOf(Uri.fromFile(csv)))
        awaitState { !it.attachmentsBusy && it.draftAttachments.size == 1 }

        val draft = viewModel.state.value.draftAttachments.single()
        assertThat(draft.kind).isEqualTo(AttachmentKind.DOCUMENT)
        assertThat(draft.fileName).isEqualTo("预算.csv")
        assertThat(draft.mimeType).isEqualTo("text/csv")
        assertThat(draft.extractedText).contains("| 项目 | 金额 |")
        assertThat(draft.extractedText).contains("| 房租 | 3000 |")
        assertThat(draft.textTruncated).isFalse()
        assertThat(draft.sendPath).isNull()
        assertThat(draft.width).isNull()
        assertThat(draft.height).isNull()
        assertThat(File(draft.localPath).exists()).isTrue()
        assertThat(viewModel.state.value.error).isNull()
    }

    @Test
    fun xlsxAndPptxAreImportedInOneBatch() = runBlocking {
        val xlsx = writeZip(
            "预算.xlsx",
            linkedMapOf(
                "xl/workbook.xml" to workbookXml(
                    """<sheet name="预算" sheetId="1" r:id="rId1"/>""",
                ),
                "xl/_rels/workbook.xml.rels" to relationshipsXml(
                    "rId1" to "worksheets/sheet1.xml",
                ),
                "xl/worksheets/sheet1.xml" to worksheetXml(
                    """<row r="1"><c r="A1" t="inlineStr"><is><t>项目</t></is></c>""" +
                        """<c r="B1" t="inlineStr"><is><t>金额</t></is></c></row>""" +
                        """<row r="2"><c r="A2" t="inlineStr"><is><t>房租</t></is></c>""" +
                        """<c r="B2"><v>3000</v></c></row>""",
                ),
            ),
        )
        val pptx = writeZip(
            "汇报.pptx",
            mapOf(
                "ppt/slides/slide1.xml" to slideXml(
                    "<a:p><a:r><a:t>季度汇报</a:t></a:r></a:p>",
                    "<a:p><a:r><a:t>要点一</a:t></a:r></a:p>",
                ),
            ),
        )

        viewModel.attachDocuments(listOf(Uri.fromFile(xlsx), Uri.fromFile(pptx)))
        awaitState { !it.attachmentsBusy && it.draftAttachments.size == 2 }

        val drafts = viewModel.state.value.draftAttachments
        assertThat(drafts.map { it.fileName }).containsExactly("预算.xlsx", "汇报.pptx").inOrder()
        assertThat(drafts[0].extractedText).contains("### 工作表：预算")
        assertThat(drafts[1].extractedText).contains("### 第 1 页")
        assertThat(drafts[1].extractedText).contains("季度汇报\n要点一")
    }

    @Test
    fun oversizedCsvSetsTruncationFlagAndNotice() = runBlocking {
        val header = (1..35).joinToString(",") { "c$it" }
        val rows = (1..250).joinToString("\n") { "v" }
        val csv = writeFile("大表.csv", "$header\n$rows")

        viewModel.attachDocuments(listOf(Uri.fromFile(csv)))
        awaitState { !it.attachmentsBusy && it.draftAttachments.size == 1 }

        val draft = viewModel.state.value.draftAttachments.single()
        assertThat(draft.textTruncated).isTrue()
        assertThat(draft.extractedText).contains("[表格较大，仅保留前 200 行、30 列]")
    }

    @Test
    fun brokenFilesGoToFailureListWithoutStoppingTheBatch() = runBlocking {
        val corrupt = writeFile("损坏.xlsx", "这不是 ZIP")
        val encryptedBytes = byteArrayOf(
            0xD0.toByte(), 0xCF.toByte(), 0x11.toByte(), 0xE0.toByte(),
            0xA1.toByte(), 0xB1.toByte(), 0x1A.toByte(), 0xE1.toByte(),
            0, 0, 0, 0,
        )
        val encrypted = writeFile("加密.pptx", encryptedBytes)
        val csv = writeFile("可读.csv", "项目,金额\n房租,3000")

        viewModel.attachDocuments(
            listOf(Uri.fromFile(corrupt), Uri.fromFile(encrypted), Uri.fromFile(csv)),
        )
        awaitState { !it.attachmentsBusy && it.draftAttachments.size == 1 }

        val state = viewModel.state.value
        assertThat(state.draftAttachments.single().fileName).isEqualTo("可读.csv")
        // 逐文件收集失败，只展示第一条；同批其余文件照常导入。
        assertThat(state.error).isEqualTo("文件格式无法解析")

        viewModel.attachDocuments(listOf(Uri.fromFile(encrypted)))
        awaitState { !it.attachmentsBusy && it.error == "文档已加密，无法读取" }
    }

    @Test
    fun truncatedDraftCardShowsHintAndPreviewShowsExtractedText() {
        val draft = DraftAttachment(
            id = "draft",
            kind = AttachmentKind.DOCUMENT,
            fileName = "大表.csv",
            mimeType = "text/csv",
            sizeBytes = 4200,
            localPath = "/tmp/大表.csv",
            extractedText = "| 项目 | 金额 |\n| --- | --- |\n| 房租 | 3000 |",
            textTruncated = true,
        )

        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                DraftAttachmentStrip(
                    drafts = listOf(draft),
                    busy = false,
                    onRemove = {},
                )
            }
        }

        compose.onNodeWithText("大表.csv").assertExists()
        compose.onNodeWithText("内容已截断", substring = true).assertExists()
    }

    @Test
    fun messageAttachmentCardOpensTextPreview() {
        val attachment = AttachmentEntity(
            id = "attachment",
            messageId = "user",
            kind = AttachmentKind.DOCUMENT,
            fileName = "预算.xlsx",
            mimeType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            sizeBytes = 2048,
            localPath = "/tmp/预算.xlsx",
            extractedText = "### 工作表：预算\n\n| 项目 | 金额 |\n| --- | --- |\n| 房租 | 3000 |",
            textTruncated = true,
            createdAt = 1,
        )

        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                var opened by remember { mutableStateOf(false) }
                MessageAttachmentList(
                    attachments = listOf(attachment),
                    onOpen = { opened = true },
                )
                if (opened) {
                    AttachmentViewerDialog(
                        attachment = attachment,
                        onDismiss = { opened = false },
                    )
                }
            }
        }

        compose.onNodeWithText("预算.xlsx").performClick()
        compose.onNodeWithText("### 工作表：预算", substring = true).assertExists()
        // 预览继续用纯文本对话框，Markdown 表格按源码显示。
        compose.onNodeWithText("| 项目 | 金额 |", substring = true).assertExists()
        compose.onNodeWithText("内容已截断，仅保留前 40,000 字", substring = true).assertExists()
    }

    private suspend fun awaitState(
        timeoutMs: Long = 5_000,
        predicate: (ChatUiState) -> Boolean,
    ) {
        withContext(Dispatchers.Default) {
            withTimeout(timeoutMs) {
                while (!predicate(viewModel.state.value)) delay(20)
            }
        }
    }

    private fun writeFile(name: String, content: String): File =
        File(workDir, name).apply { writeText(content) }

    private fun writeFile(name: String, bytes: ByteArray): File =
        File(workDir, name).apply { writeBytes(bytes) }

    private fun writeZip(name: String, entries: Map<String, String>): File {
        val file = File(workDir, name)
        ZipOutputStream(file.outputStream().buffered()).use { zip ->
            entries.forEach { (entryName, content) ->
                zip.putNextEntry(ZipEntry(entryName))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return file
    }

    private fun workbookXml(vararg sheets: String): String =
        """<?xml version="1.0" encoding="UTF-8"?>""" +
            """<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" """ +
            """xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""" +
            "<sheets>" + sheets.joinToString("") + "</sheets></workbook>"

    private fun relationshipsXml(vararg entries: Pair<String, String>): String =
        """<?xml version="1.0" encoding="UTF-8"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            entries.joinToString("") { (id, target) ->
                """<Relationship Id="$id" """ +
                    """Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" """ +
                    """Target="$target"/>"""
            } +
            "</Relationships>"

    private fun worksheetXml(rows: String): String =
        """<?xml version="1.0" encoding="UTF-8"?>""" +
            """<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""" +
            "<sheetData>$rows</sheetData></worksheet>"

    private fun slideXml(vararg paragraphs: String): String =
        """<?xml version="1.0" encoding="UTF-8"?>""" +
            """<p:sld xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" """ +
            """xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">""" +
            "<p:cSld><p:spTree><p:sp><p:txBody>" +
            paragraphs.joinToString("") +
            "</p:txBody></p:sp></p:spTree></p:cSld></p:sld>"

    private class FakeLlmClient : LlmClient {
        override fun streamChat(
            apiKey: String,
            baseUrl: String,
            model: String,
            messages: List<ChatApiMessage>,
            tools: List<ToolDefinition>,
            maxOutputTokens: Int,
            streaming: Boolean,
            generation: GenerationParams?,
        ): Flow<ChatStreamEvent> = flowOf(ChatStreamEvent.Completed("stop"))
    }
}
