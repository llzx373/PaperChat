package com.paperchat.feature.chat

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.paperchat.data.AttachmentKind
import com.paperchat.data.ConversationEntity
import com.paperchat.data.ConversationRepository
import com.paperchat.data.DraftAttachmentEntity
import com.paperchat.data.ExpertRepository
import com.paperchat.data.PaperChatDatabase
import com.paperchat.data.ProviderRepository
import com.paperchat.data.SearchMode
import com.paperchat.data.StorageManager
import com.paperchat.data.attachments.AttachmentProcessor
import com.paperchat.data.attachments.AttachmentStore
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/**
 * R-04：聊天层草稿持久化——切会话恢复、附件增删、发送成功清空记录、发送失败保留。
 *
 * 与 [ChatViewModelTest] 同样的装配方式，但注入真实 `DraftDao`；本机无设备时不执行。
 */
@RunWith(AndroidJUnit4::class)
class DraftPersistenceTest {
    private lateinit var context: Context
    private lateinit var database: PaperChatDatabase
    private lateinit var attachmentStore: AttachmentStore
    private lateinit var repository: ConversationRepository
    private lateinit var fakeClient: FakeLlmClient
    private lateinit var viewModelStore: ViewModelStore
    private lateinit var viewModel: ChatViewModel

    private val draftDao get() = database.draftDao()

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
        fakeClient = FakeLlmClient()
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
        runBlocking { awaitState { it.ready && it.conversationId != null && it.activeModel != null } }
    }

    @After
    fun tearDown() {
        viewModelStore.clear()
        // 等 viewModelScope 的子协程全部结束再关库，避免在途查询撞上已关闭的连接池。
        runBlocking { viewModel.viewModelScope.coroutineContext[Job]?.join() }
        database.close()
        attachmentStore.clearAll()
    }

    @Test
    fun switchingAwayAndBackRestoresDraftText() = runBlocking {
        val first = viewModel.state.value.conversationId!!
        viewModel.updateInput("切走前写了一半的问题")
        viewModel.flushDraft()
        awaitDraftText(first, "切走前写了一半的问题")

        val other = repository.createConversation()
        viewModel.selectConversation(other.id)
        awaitState { it.conversationId == other.id && it.input.isEmpty() }

        viewModel.selectConversation(first)
        awaitState { it.conversationId == first && it.input == "切走前写了一半的问题" }
        assertThat(viewModel.state.value.editingMessageId).isNull()
    }

    @Test
    fun draftAttachmentsRestoreInOrderAndRemoveDeletesRecordAndFile(): Unit = runBlocking {
        val conversationId = viewModel.state.value.conversationId!!
        val dir = attachmentStore.conversationDir(conversationId)
        val first = File(dir, "first.txt").apply { writeText("first") }
        val second = File(dir, "second.txt").apply { writeText("second") }
        draftDao.insertAttachments(
            listOf(
                attachmentRow("a", conversationId, 0, first.absolutePath),
                attachmentRow("b", conversationId, 1, second.absolutePath),
            ),
        )

        switchAwayAndBack(conversationId)
        awaitState { it.conversationId == conversationId && it.draftAttachments.size == 2 }
        assertThat(viewModel.state.value.draftAttachments.map { it.id })
            .containsExactly("a", "b")
            .inOrder()

        viewModel.removeDraftAttachment("a")
        awaitAttachmentIds(conversationId, listOf("b"))
        awaitFileGone(first)
        assertThat(first.exists()).isFalse()
        assertThat(second.exists()).isTrue()
        assertThat(viewModel.state.value.draftAttachments.map { it.id }).containsExactly("b")
    }

    @Test
    fun missingDraftAttachmentIsDroppedWithNotice(): Unit = runBlocking {
        val conversationId = viewModel.state.value.conversationId!!
        // 先切走，取消首次草稿恢复，避免它抢先读到下面插入的两行并消费掉“丢失”提示。
        val other = repository.createConversation()
        viewModel.selectConversation(other.id)
        awaitState { it.conversationId == other.id }

        val dir = attachmentStore.conversationDir(conversationId)
        val present = File(dir, "present.txt").apply { writeText("present") }
        draftDao.insertAttachments(
            listOf(
                attachmentRow("present", conversationId, 0, present.absolutePath),
                attachmentRow("gone", conversationId, 1, File(dir, "gone.txt").absolutePath),
            ),
        )

        // 丢失提示只有 3 秒，切回后立即等待。
        viewModel.selectConversation(conversationId)
        awaitState {
            it.conversationId == conversationId &&
                it.draftAttachments.size == 1 &&
                it.attachmentNotice == "1 个草稿附件已丢失"
        }
        assertThat(viewModel.state.value.draftAttachments.single().id).isEqualTo("present")
        assertThat(draftDao.getAttachments(conversationId).map { it.id }).containsExactly("present")
    }

    @Test
    fun successfulSendClearsDraftRecordsButKeepsFiles() = runBlocking {
        val conversationId = viewModel.state.value.conversationId!!
        val dir = attachmentStore.conversationDir(conversationId)
        val file = File(dir, "keep.txt").apply { writeText("keep") }
        draftDao.insertAttachment(attachmentRow("keep", conversationId, 0, file.absolutePath))
        viewModel.updateInput("发送这句")
        switchAwayAndBack(conversationId)
        awaitState {
            it.conversationId == conversationId &&
                it.input == "发送这句" &&
                it.draftAttachments.isNotEmpty()
        }

        fakeClient.respond("回答")
        viewModel.send()
        awaitState { it.messages.isNotEmpty() && !it.isStreaming }

        awaitDraftCleared(conversationId)
        assertThat(draftDao.getAttachments(conversationId)).isEmpty()
        // 文件由消息附件接管，不能删。
        assertThat(file.exists()).isTrue()
        assertThat(viewModel.state.value.input).isEmpty()
        assertThat(viewModel.state.value.draftAttachments).isEmpty()
    }

    @Test
    fun failedSendKeepsDraftRecordsAndFiles(): Unit = runBlocking {
        val conversationId = viewModel.state.value.conversationId!!
        val dir = attachmentStore.conversationDir(conversationId)
        val file = File(dir, "keep.txt").apply { writeText("keep") }
        draftDao.insertAttachment(attachmentRow("keep", conversationId, 0, file.absolutePath))
        viewModel.updateInput("发送失败的草稿")
        switchAwayAndBack(conversationId)
        awaitState {
            it.conversationId == conversationId &&
                it.input == "发送失败的草稿" &&
                it.draftAttachments.isNotEmpty()
        }
        // 删掉所有模型，resolveForSend 返回 null，走 restoreFailedSend 分支。
        database.providerDao().getProviders().forEach { provider ->
            database.providerDao().deleteModelsForProvider(provider.id)
        }

        viewModel.send()
        awaitState { it.error != null && !it.isStreaming }

        awaitDraftText(conversationId, "发送失败的草稿")
        assertThat(draftDao.getAttachments(conversationId).map { it.id }).containsExactly("keep")
        assertThat(file.exists()).isTrue()
        assertThat(viewModel.state.value.input).isEqualTo("发送失败的草稿")
        assertThat(viewModel.state.value.draftAttachments.map { it.id }).containsExactly("keep")
    }

    @Test
    fun deletingCurrentConversationDoesNotRestoreItsDraft() = runBlocking {
        val conversationId = viewModel.state.value.conversationId!!
        viewModel.updateInput("要被删掉的草稿")
        viewModel.flushDraft()
        awaitDraftText(conversationId, "要被删掉的草稿")

        viewModel.deleteConversation(conversationId)
        awaitState { it.conversationId != null && it.conversationId != conversationId }
        awaitState { it.input.isEmpty() }

        assertThat(draftDao.getDraft(conversationId)).isNull()
        assertThat(draftDao.getAttachments(conversationId)).isEmpty()
    }

    private suspend fun switchAwayAndBack(conversationId: String) {
        val other = repository.createConversation()
        viewModel.selectConversation(other.id)
        awaitState { it.conversationId == other.id }
        viewModel.selectConversation(conversationId)
        awaitState { it.conversationId == conversationId }
    }

    private suspend fun awaitDraftText(conversationId: String, expected: String) {
        withContext(Dispatchers.Default) {
            withTimeout(5_000) {
                while (draftDao.getDraft(conversationId)?.text != expected) delay(20)
            }
        }
    }

    private suspend fun awaitDraftCleared(conversationId: String) {
        withContext(Dispatchers.Default) {
            withTimeout(5_000) {
                while (draftDao.getDraft(conversationId) != null) delay(20)
            }
        }
    }

    private suspend fun awaitAttachmentIds(conversationId: String, expected: List<String>) {
        withContext(Dispatchers.Default) {
            withTimeout(5_000) {
                while (draftDao.getAttachments(conversationId).map { it.id } != expected) delay(20)
            }
        }
    }

    private suspend fun awaitFileGone(file: File) {
        withContext(Dispatchers.Default) {
            withTimeout(5_000) {
                while (file.exists()) delay(20)
            }
        }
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

    private fun attachmentRow(
        id: String,
        conversationId: String,
        sortOrder: Int,
        localPath: String,
    ) = DraftAttachmentEntity(
        id = id,
        conversationId = conversationId,
        kind = AttachmentKind.DOCUMENT,
        fileName = "$id.txt",
        mimeType = "text/plain",
        sizeBytes = 4,
        localPath = localPath,
        sendPath = localPath,
        sortOrder = sortOrder,
        createdAt = 1,
    )

    @Suppress("unused")
    private fun conversation(id: String = UUID.randomUUID().toString()) = ConversationEntity(
        id = id,
        title = "测试会话",
        createdAt = 1,
        updatedAt = 1,
    )

    private class FakeLlmClient : LlmClient {
        var handler: () -> Flow<ChatStreamEvent> = { flowOf(ChatStreamEvent.Completed("stop")) }

        fun respond(text: String) {
            handler = { flowOf(ChatStreamEvent.Delta(text), ChatStreamEvent.Completed("stop")) }
        }

        override fun streamChat(
            apiKey: String,
            baseUrl: String,
            model: String,
            messages: List<ChatApiMessage>,
            tools: List<ToolDefinition>,
            maxOutputTokens: Int,
            streaming: Boolean,
            generation: GenerationParams?,
        ): Flow<ChatStreamEvent> = handler()
    }
}
