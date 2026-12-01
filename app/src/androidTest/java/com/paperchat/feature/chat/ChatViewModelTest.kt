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
import com.paperchat.data.ClarificationEntity
import com.paperchat.data.ConversationRepository
import com.paperchat.data.ExpertDraft
import com.paperchat.data.ExpertRepository
import com.paperchat.data.ExpertResult
import com.paperchat.data.ExpertRule
import com.paperchat.data.MessageStatus
import com.paperchat.data.MessageRole
import com.paperchat.data.ModelEntity
import com.paperchat.data.PaperChatDatabase
import com.paperchat.data.ProviderRepository
import com.paperchat.data.SearchMode
import com.paperchat.data.StorageManager
import com.paperchat.data.attachments.AttachmentProcessor
import com.paperchat.data.attachments.AttachmentStore
import com.paperchat.data.clarify.ClarifyAnswer
import com.paperchat.data.clarify.ClarifyMode
import com.paperchat.data.clarify.ClarifyProtocol
import com.paperchat.data.clarify.ClarifyStatus
import com.paperchat.data.reader.ReaderArticle
import com.paperchat.data.reader.ReaderArticleAttachResult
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
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Collections

@RunWith(AndroidJUnit4::class)
class ChatViewModelTest {
    private lateinit var context: Context
    private lateinit var database: PaperChatDatabase
    private lateinit var attachmentStore: AttachmentStore
    private lateinit var providerRepository: ProviderRepository
    private lateinit var expertRepository: ExpertRepository
    private lateinit var repository: ConversationRepository
    private lateinit var fakeClient: FakeLlmClient
    private lateinit var viewModelStore: ViewModelStore
    private lateinit var viewModel: ChatViewModel
    private var online = true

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
        expertRepository = ExpertRepository(
            database.expertDao(),
            database.chatDao(),
            database,
            settings,
        )
        providerRepository = ProviderRepository(
            database.providerDao(),
            database,
            secrets,
            settings,
        )
        fakeClient = FakeLlmClient()
        online = true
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
                    networkStatus = NetworkStatus { online },
                    amapWebClient = AmapWebClient(),
                ) as T
            }
        }
        viewModel = ViewModelProvider(viewModelStore, factory)[ChatViewModel::class.java]
        runBlocking { awaitState { it.ready && it.conversationId != null && it.activeModel != null } }
    }

    @After
    fun tearDown() {
        viewModelStore.clear()
        // clear() 只负责取消 viewModelScope；等到所有子协程真正结束后再关库，
        // 否则仍在执行的查询会撞上已关闭的连接池，直接拖垮测试进程。
        runBlocking { viewModel.viewModelScope.coroutineContext[Job]?.join() }
        database.close()
        attachmentStore.clearAll()
    }

    @Test
    fun clearAllCreatesUsableConversationWithoutStateRace() = runBlocking {
        fakeClient.respond("first answer")
        viewModel.updateInput("first")
        viewModel.send()
        awaitState { state ->
            state.messages.lastOrNull()?.content == "first answer" && !state.isStreaming
        }

        viewModel.clearAllConversations()
        awaitState {
            it.conversationId != null && it.conversations.size == 1 && it.messages.isEmpty()
        }

        fakeClient.respond("after clear")
        viewModel.updateInput("next")
        viewModel.send()
        awaitState { state ->
            state.messages.lastOrNull()?.content == "after clear" && !state.isStreaming
        }
        assertThat(viewModel.state.value.conversationId).isNotNull()
    }

    @Test
    fun switchingConversationStopsOldStreamAndAllowsNewSend() = runBlocking {
        fakeClient.handler = {
            flow {
                emit(ChatStreamEvent.Delta("old"))
                awaitCancellation()
            }
        }
        viewModel.updateInput("first")
        viewModel.send()
        awaitState { it.streamingContent == "old" }

        viewModel.newConversation()
        awaitState { !it.isStreaming && it.messages.isEmpty() }
        val newConversationId = viewModel.state.value.conversationId

        fakeClient.respond("new answer")
        viewModel.updateInput("second")
        viewModel.send()
        awaitState { state ->
            state.conversationId == newConversationId &&
                state.messages.lastOrNull()?.content == "new answer" &&
                !state.isStreaming
        }

        val conversations = repository.observeConversations().first()
        val oldMessages = conversations.firstOrNull { it.id != newConversationId }
            ?.let { repository.getMessages(it.id) }
            .orEmpty()
        assertThat(oldMessages.lastOrNull()?.status).isEqualTo(MessageStatus.STOPPED)
        assertThat(oldMessages.lastOrNull()?.content).isEqualTo("old")
    }

    @Test
    fun switchingConversationWhileStreamingShowsTransientStopNotice() = runBlocking {
        fakeClient.handler = {
            flow {
                emit(ChatStreamEvent.Delta("old"))
                awaitCancellation()
            }
        }
        viewModel.updateInput("first")
        viewModel.send()
        awaitState { it.streamingContent == "old" }
        val other = repository.createConversation()
        awaitState { state -> state.conversations.any { it.id == other.id } }

        viewModel.selectConversation(other.id)

        // 切换后仍保留「停止生成」语义，但状态里带上一条专门的提示，用户不会误以为只是翻页。
        assertThat(viewModel.state.value.conversationId).isEqualTo(other.id)
        assertThat(viewModel.state.value.conversationNotice).isEqualTo("已停止上一会话的回答")

        // 提示是瞬态的：约 3 秒后自动清除，不需要用户手动关。
        awaitState(timeoutMs = 8_000) { it.conversationNotice == null }
    }

    @Test
    fun switchingConversationWithoutStreamingShowsNoNotice() = runBlocking {
        fakeClient.respond("answer")
        viewModel.updateInput("question")
        viewModel.send()
        awaitState { it.messages.lastOrNull()?.content == "answer" && !it.isStreaming }
        val other = repository.createConversation()
        awaitState { state -> state.conversations.any { it.id == other.id } }

        viewModel.selectConversation(other.id)

        assertThat(viewModel.state.value.conversationId).isEqualTo(other.id)
        assertThat(viewModel.state.value.conversationNotice).isNull()
    }

    @Test
    fun failedPartialResponseCanContinueWithoutLosingReasoning() = runBlocking {
        fakeClient.handler = {
            flowOf(
                ChatStreamEvent.Reasoning("before"),
                ChatStreamEvent.Delta("partial"),
                ChatStreamEvent.Failed("network"),
            )
        }
        viewModel.updateInput("question")
        viewModel.send()
        awaitState { state ->
            state.messages.lastOrNull()?.status == MessageStatus.FAILED && !state.isStreaming
        }
        val assistant = viewModel.state.value.messages.last()

        fakeClient.respond(" continued")
        viewModel.continueGeneration(assistant.id)
        awaitState { state ->
            state.messages.lastOrNull()?.status == MessageStatus.COMPLETED && !state.isStreaming
        }

        val continued = viewModel.state.value.messages.last()
        assertThat(continued.id).isEqualTo(assistant.id)
        assertThat(continued.content).isEqualTo("partial continued")
        assertThat(continued.reasoning).isEqualTo("before")
        assertThat(repository.getAllMessages(viewModel.state.value.conversationId!!)).hasSize(2)
    }

    @Test
    fun streamingContentIsPersistedBeforeCompletion() = runBlocking {
        fakeClient.handler = {
            flow {
                emit(ChatStreamEvent.Delta("checkpoint"))
                delay(5_300)
                emit(ChatStreamEvent.Delta(" done"))
                emit(ChatStreamEvent.Completed("stop"))
            }
        }
        viewModel.updateInput("question")
        viewModel.send()
        awaitState(8_000) { it.streamingContent == "checkpoint" }
        val conversationId = viewModel.state.value.conversationId!!

        withTimeout(8_000) {
            while (repository.getMessages(conversationId).lastOrNull()?.content != "checkpoint") {
                delay(20)
            }
        }
        awaitState(8_000) { state ->
            state.messages.lastOrNull()?.status == MessageStatus.COMPLETED && !state.isStreaming
        }
        assertThat(repository.getMessages(conversationId).last().content)
            .isEqualTo("checkpoint done")
    }

    @Test
    fun offlineSendPreservesInputAndDoesNotWriteMessage() = runBlocking {
        online = false
        viewModel.refreshNetworkStatus()
        viewModel.updateInput("keep me")
        viewModel.send()

        assertThat(viewModel.state.value.input).isEqualTo("keep me")
        assertThat(viewModel.state.value.error).contains("无网络")
        assertThat(viewModel.state.value.messages).isEmpty()
        assertThat(viewModel.state.value.isStreaming).isFalse()

        online = true
        fakeClient.respond("online")
        viewModel.send()
        awaitState { it.messages.lastOrNull()?.content == "online" }
    }

    @Test
    fun modelOutputAndStreamingCapabilitiesReachClient() = runBlocking {
        val model = viewModel.state.value.activeModel!!
        providerRepository.updateModel(
            model.copy(maxOutputTokens = 12_345, supportsStreaming = false),
        )
        awaitState { it.activeModel?.maxOutputTokens == 12_345 }
        fakeClient.respond("answer")

        viewModel.updateInput("question")
        viewModel.send()
        awaitState { it.messages.lastOrNull()?.content == "answer" && !it.isStreaming }

        assertThat(fakeClient.requests.single().maxOutputTokens).isEqualTo(12_345)
        assertThat(fakeClient.requests.single().streaming).isFalse()
    }

    @Test
    fun overflowRetryDropsMoreThanTheMinimumInitialHistory() = runBlocking {
        viewModel.saveSettings(viewModel.state.value.settings.copy(autoCompactEnabled = false))
        awaitState { !it.settings.autoCompactEnabled }
        val model = viewModel.state.value.activeModel!!
        providerRepository.updateModel(model.copy(contextWindow = 600, maxOutputTokens = 1))
        awaitState { it.activeModel?.contextWindow == 600 }
        val conversationId = viewModel.state.value.conversationId!!
        repeat(3) { index ->
            repository.addUserMessage(conversationId, "user-$index " + "long ".repeat(40))
            val assistant = repository.addAssistantPlaceholder(conversationId)
            repository.updateAssistant(
                assistant.id,
                "assistant-$index " + "answer ".repeat(40),
                "",
                MessageStatus.COMPLETED,
            )
        }
        awaitState { it.messages.size == 6 }
        fakeClient.handler = {
            if (fakeClient.requests.size == 1) {
                flowOf(ChatStreamEvent.Failed("context_length_exceeded"))
            } else {
                flowOf(ChatStreamEvent.Delta("ok"), ChatStreamEvent.Completed("stop"))
            }
        }

        viewModel.updateInput("latest " + "question ".repeat(40))
        viewModel.send()
        awaitState { state ->
            state.messages.lastOrNull()?.content == "ok" && !state.isStreaming
        }

        assertThat(fakeClient.requests).hasSize(2)
        assertThat(fakeClient.requests[0].messageCount).isEqualTo(5)
        assertThat(fakeClient.requests[1].messageCount).isEqualTo(2)
        assertThat(viewModel.state.value.omittedMessages).isGreaterThan(0)
    }

    @Test
    fun expertPromptReplacesBaseRulesAndDisablesSearchTools() = runBlocking {
        val created = expertRepository.create(
            ExpertDraft(
                name = "翻译测试",
                description = "",
                prompt = "只输出译文。",
                rules = "",
            ),
        )
        val expertId = (created as ExpertResult.Success).expert.id
        awaitState { state -> state.experts.any { it.id == expertId } }

        viewModel.selectExpert(expertId)
        awaitState { it.activeExpert?.id == expertId }

        val conversationId = viewModel.state.value.conversationId!!
        repository.updateSearchMode(conversationId, SearchMode.AUTO)
        awaitState { it.searchMode == SearchMode.AUTO }

        fakeClient.respond("bonjour")
        viewModel.updateInput("hello")
        viewModel.send()
        awaitState { state ->
            state.messages.lastOrNull()?.content == "bonjour" && !state.isStreaming
        }

        val request = fakeClient.requests.single()
        assertThat(request.systemPrompt).isEqualTo("只输出译文。")
        assertThat(request.tools).isEmpty()
    }

    @Test
    fun defaultExpertIsAppliedToNewConversation() = runBlocking {
        val created = expertRepository.create(
            ExpertDraft(
                name = "默认测试",
                description = "",
                prompt = "你是默认专家。",
                rules = ExpertRule.FORMAT,
            ),
        )
        val expertId = (created as ExpertResult.Success).expert.id
        awaitState { state -> state.experts.any { it.id == expertId } }
        viewModel.setDefaultExpert(expertId)
        awaitState { it.settings.defaultExpertId == expertId }

        fakeClient.respond("first")
        viewModel.updateInput("first")
        viewModel.send()
        awaitState { state ->
            state.messages.lastOrNull()?.content == "first" && !state.isStreaming
        }
        val previousId = viewModel.state.value.conversationId

        viewModel.newConversation()
        awaitState { state ->
            state.conversationId != null &&
                state.conversationId != previousId &&
                state.messages.isEmpty() &&
                state.activeExpert?.id == expertId
        }
        val newId = viewModel.state.value.conversationId!!
        assertThat(repository.getConversation(newId)?.expertId).isEqualTo(expertId)
    }

    @Test
    fun regenerateKeepsSiblingsAndNextRequestUsesOnlyActiveBranch() = runBlocking {
        val conversationId = viewModel.state.value.conversationId!!
        fakeClient.respond("first answer")
        viewModel.updateInput("question")
        viewModel.send()
        awaitState { it.messages.lastOrNull()?.content == "first answer" && !it.isStreaming }
        val first = viewModel.state.value.messages.last()

        fakeClient.respond("second answer")
        viewModel.regenerate(first.id)
        awaitState { it.messages.lastOrNull()?.content == "second answer" && !it.isStreaming }
        val second = viewModel.state.value.messages.last()
        assertThat(second.id).isNotEqualTo(first.id)

        viewModel.switchBranch(first.id)
        awaitState { it.messages.lastOrNull()?.id == first.id }
        fakeClient.respond("follow up answer")
        viewModel.updateInput("follow up")
        viewModel.send()
        awaitState { it.messages.lastOrNull()?.content == "follow up answer" && !it.isStreaming }

        val request = fakeClient.requests.last()
        assertThat(request.messageContents).contains("first answer")
        assertThat(request.messageContents).contains("follow up")
        assertThat(request.messageContents).doesNotContain("second answer")
        assertThat(repository.getAllMessages(conversationId).map { it.id })
            .containsAtLeast(first.id, second.id)
        Unit
    }

    @Test
    fun editingUserCreatesNewBranchWithoutDeletingOriginalQuestionOrAnswer() = runBlocking {
        val conversationId = viewModel.state.value.conversationId!!
        fakeClient.respond("original answer")
        viewModel.updateInput("original question")
        viewModel.send()
        awaitState { it.messages.lastOrNull()?.content == "original answer" && !it.isStreaming }
        val originalUser = viewModel.state.value.messages.first()

        fakeClient.respond("edited answer")
        viewModel.startEdit(originalUser.id)
        viewModel.updateInput("edited question")
        viewModel.send()
        awaitState { it.messages.lastOrNull()?.content == "edited answer" && !it.isStreaming }

        assertThat(viewModel.state.value.messages.map { it.content })
            .containsExactly("edited question", "edited answer")
            .inOrder()
        assertThat(repository.getAllMessages(conversationId).map { it.content })
            .containsAtLeast("original question", "original answer", "edited question", "edited answer")
        assertThat(viewModel.state.value.branchInfos.values.single().count).isEqualTo(2)
    }

    @Test
    fun automaticCompactStoresSummaryWithoutDeletingMessages() = runBlocking {
        val model = viewModel.state.value.activeModel!!
        providerRepository.updateModel(model.copy(contextWindow = 600, maxOutputTokens = 1))
        awaitState { it.activeModel?.contextWindow == 600 }
        val conversationId = viewModel.state.value.conversationId!!
        repeat(3) { index ->
            repository.addUserMessage(conversationId, "user-$index " + "long ".repeat(40))
            val assistant = repository.addAssistantPlaceholder(conversationId)
            repository.updateAssistant(
                assistant.id,
                "assistant-$index " + "answer ".repeat(40),
                "",
                MessageStatus.COMPLETED,
            )
        }
        awaitState { it.messages.size == 6 }
        fakeClient.handler = {
            val compact = fakeClient.requests.last().systemPrompt.contains("总结")
            if (compact) {
                flowOf(ChatStreamEvent.Delta("compressed summary"), ChatStreamEvent.Completed("stop"))
            } else {
                flowOf(ChatStreamEvent.Delta("ok"), ChatStreamEvent.Completed("stop"))
            }
        }

        viewModel.updateInput("latest " + "question ".repeat(40))
        viewModel.send()
        awaitState { it.messages.lastOrNull()?.content == "ok" && !it.isStreaming }

        val capsules = repository.getContextCapsules(conversationId)
        assertThat(capsules).hasSize(1)
        assertThat(capsules.single().summary).isEqualTo("compressed summary")
        assertThat(repository.getAllMessages(conversationId)).hasSize(8)
        assertThat(viewModel.state.value.compactedMessages).isEqualTo(6)
        assertThat(fakeClient.requests.last().messageContents.any { it.contains("compressed summary") })
            .isTrue()
        assertThat(fakeClient.requests.last().tools).isEmpty()
        assertThat(viewModel.state.value.isCompacting).isFalse()
    }

    @Test
    fun manualCompactRecompactAndDeleteKeepOriginalMessages() = runBlocking {
        val conversationId = viewModel.state.value.conversationId!!
        fakeClient.respond("answer")
        viewModel.updateInput("question")
        viewModel.send()
        awaitState { it.messages.lastOrNull()?.content == "answer" && !it.isStreaming }
        val messageCount = repository.getAllMessages(conversationId).size

        fakeClient.respond("manual summary")
        viewModel.compactNow()
        awaitState { it.contextCapsules.isNotEmpty() && !it.isCompacting }

        val capsule = repository.getContextCapsules(conversationId).single()
        assertThat(capsule.summary).isEqualTo("manual summary")
        assertThat(repository.getAllMessages(conversationId)).hasSize(messageCount)

        fakeClient.respond("revised summary")
        viewModel.recompactCapsule(capsule.id)
        awaitState {
            it.contextCapsules.singleOrNull()?.summary == "revised summary" && !it.isCompacting
        }
        val revised = repository.getContextCapsules(conversationId).single()
        viewModel.deleteContextCapsule(revised.id)
        awaitState { it.contextCapsules.isEmpty() }

        assertThat(repository.getContextCapsules(conversationId)).isEmpty()
        assertThat(repository.getAllMessages(conversationId)).hasSize(messageCount)
    }

    @Test
    fun compactInputDoesNotIncludeSiblingBranchSummary() = runBlocking {
        fakeClient.respond("first answer")
        viewModel.updateInput("question")
        viewModel.send()
        awaitState { it.messages.lastOrNull()?.content == "first answer" && !it.isStreaming }
        val first = viewModel.state.value.messages.last()
        fakeClient.respond("second answer")
        viewModel.regenerate(first.id)
        awaitState { it.messages.lastOrNull()?.content == "second answer" && !it.isStreaming }

        fakeClient.respond("second summary")
        viewModel.compactNow()
        awaitState { it.contextCapsules.isNotEmpty() && !it.isCompacting }
        viewModel.switchBranch(first.id)
        awaitState { it.messages.lastOrNull()?.id == first.id }

        fakeClient.respond("first summary")
        viewModel.compactNow()
        awaitState {
            it.contextCapsules.any { capsule -> capsule.summary == "first summary" } && !it.isCompacting
        }

        val compactSource = fakeClient.requests.last().messageContents[1]
        assertThat(compactSource).contains("first answer")
        assertThat(compactSource).doesNotContain("second answer")
        assertThat(compactSource).doesNotContain("second summary")
    }

    @Test
    fun compactFailureFallsBackToNormalHistoryTrimming() = runBlocking {
        val model = viewModel.state.value.activeModel!!
        providerRepository.updateModel(model.copy(contextWindow = 600, maxOutputTokens = 1))
        awaitState { it.activeModel?.contextWindow == 600 }
        val conversationId = viewModel.state.value.conversationId!!
        repeat(3) { index ->
            repository.addUserMessage(conversationId, "user-$index " + "long ".repeat(40))
            val assistant = repository.addAssistantPlaceholder(conversationId)
            repository.updateAssistant(assistant.id, "assistant-$index " + "answer ".repeat(40), "", MessageStatus.COMPLETED)
        }
        awaitState { it.messages.size == 6 }
        fakeClient.handler = {
            val compact = fakeClient.requests.last().systemPrompt.contains("总结")
            if (compact) {
                flowOf(ChatStreamEvent.Failed("compact failed"))
            } else {
                flowOf(ChatStreamEvent.Delta("fallback"), ChatStreamEvent.Completed("stop"))
            }
        }

        viewModel.updateInput("latest " + "question ".repeat(40))
        viewModel.send()
        awaitState { it.messages.lastOrNull()?.content == "fallback" && !it.isStreaming }

        assertThat(repository.getContextCapsules(conversationId)).isEmpty()
        assertThat(viewModel.state.value.compactNotice).contains("普通裁剪")
        assertThat(viewModel.state.value.omittedMessages).isGreaterThan(0)
    }

    @Test
    fun stoppingManualCompactDoesNotWriteCapsuleOrMessages() = runBlocking {
        val conversationId = viewModel.state.value.conversationId!!
        fakeClient.respond("answer")
        viewModel.updateInput("question")
        viewModel.send()
        awaitState { it.messages.lastOrNull()?.content == "answer" && !it.isStreaming }
        val messageCount = repository.getAllMessages(conversationId).size
        fakeClient.handler = {
            flow {
                emit(ChatStreamEvent.Delta("partial"))
                awaitCancellation()
            }
        }

        viewModel.compactNow()
        awaitState { it.isCompacting }
        viewModel.stop()
        awaitState { !it.isCompacting }

        assertThat(repository.getContextCapsules(conversationId)).isEmpty()
        assertThat(repository.getAllMessages(conversationId)).hasSize(messageCount)
    }

    @Test
    fun generationOverridesReachClientAndCanResetToGlobal() = runBlocking {
        val conversationId = viewModel.state.value.conversationId!!
        viewModel.saveSettings(
            viewModel.state.value.settings.copy(
                generation = com.paperchat.data.settings.GenerationOverrides(
                    temperature = 0.2f,
                    topP = 0.4f,
                    maxOutputTokens = 3000,
                    frequencyPenalty = 0.1f,
                    reasoningEffort = "low",
                ),
            ),
        )
        awaitState { it.settings.generation.temperature == 0.2f }
        viewModel.saveConversationGeneration(
            com.paperchat.data.settings.GenerationOverrides(
                temperature = 1.1f,
                maxOutputTokens = 5000,
                thinkingBudget = 2048,
            ),
        )
        awaitState { it.generationOverrides?.maxOutputTokens == 5000 }
        fakeClient.respond("answer")
        viewModel.updateInput("question")
        viewModel.send()
        awaitState { it.messages.lastOrNull()?.content == "answer" && !it.isStreaming }

        val generation = fakeClient.requests.single().generation!!
        assertThat(generation.temperature).isEqualTo(1.1f)
        assertThat(generation.topP).isEqualTo(0.4f)
        assertThat(generation.maxOutputTokens).isEqualTo(5000)
        assertThat(generation.frequencyPenalty).isEqualTo(0.1f)
        assertThat(generation.reasoningEffort).isEqualTo("low")
        assertThat(generation.thinkingBudget).isEqualTo(2048)
        assertThat(repository.getGenerationOverrides(conversationId)?.temperature).isEqualTo(1.1f)

        viewModel.saveConversationGeneration(com.paperchat.data.settings.GenerationOverrides())
        awaitState { it.generationOverrides == null }
        fakeClient.respond("global")
        viewModel.updateInput("again")
        viewModel.send()
        awaitState { it.messages.lastOrNull()?.content == "global" && !it.isStreaming }

        val global = fakeClient.requests.last().generation!!
        assertThat(global.temperature).isEqualTo(0.2f)
        assertThat(global.maxOutputTokens).isEqualTo(3000)
    }

    @Test
    fun historyPaginationKeepsFullContextForSending() = runBlocking {
        val conversationId = viewModel.state.value.conversationId!!
        repeat(20) { index ->
            repository.addUserMessage(conversationId, "user-$index")
            val assistant = repository.addAssistantPlaceholder(conversationId)
            repository.updateAssistant(assistant.id, "assistant-$index", "", MessageStatus.COMPLETED)
        }
        awaitState { it.messages.size == 30 && it.historyOmittedMessages == 10 }

        viewModel.loadEarlierMessages()
        awaitState { it.messages.size == 40 && it.historyOmittedMessages == 0 }

        fakeClient.respond("answer")
        viewModel.updateInput("latest")
        viewModel.send()
        awaitState { it.messages.lastOrNull()?.content == "answer" && !it.isStreaming }

        val request = fakeClient.requests.single()
        assertThat(request.messageContents).contains("user-0")
        assertThat(request.messageContents).contains("assistant-0")
        assertThat(request.messageContents.last()).isEqualTo("latest")
    }

    @Test
    fun clarificationSubmissionInjectsBlockAndBindsMessage() = runBlocking {
        enableClarification()
        fakeClient.handler = {
            if (fakeClient.requests.last().systemPrompt.contains("提问澄清助手")) {
                flowOf(
                    ChatStreamEvent.Delta(CLARIFY_JSON),
                    ChatStreamEvent.Completed("stop"),
                )
            } else {
                flowOf(
                    ChatStreamEvent.Delta("answer"),
                    ChatStreamEvent.Completed("stop"),
                )
            }
        }

        viewModel.updateInput("帮我做个训练计划")
        viewModel.send()
        awaitState { it.clarifyPhase == ClarifyPhase.AWAITING }
        val analyzeRequest = fakeClient.requests.first()
        assertThat(analyzeRequest.tools).isEmpty()
        assertThat(analyzeRequest.generation!!.temperature).isEqualTo(0.2f)
        assertThat(analyzeRequest.maxOutputTokens).isAtMost(1_200)
        assertThat(analyzeRequest.messageCount).isEqualTo(2)
        assertThat(viewModel.state.value.input).isEmpty()

        viewModel.updateClarifyAnswer("q1", ClarifyAnswer(selected = listOf("o1")))
        viewModel.submitClarification()
        awaitState { it.messages.lastOrNull()?.content == "answer" && !it.isStreaming }

        val finalRequest = fakeClient.requests.last()
        assertThat(finalRequest.messageContents.any { content ->
            content.contains("<clarification>") && content.contains("答：增肌")
        }).isTrue()
        assertThat(finalRequest.systemPrompt).contains(ClarifyProtocol.ECHO_RULE)
        assertThat(viewModel.state.value.messages.first().content).isEqualTo("帮我做个训练计划")
        val conversationId = viewModel.state.value.conversationId!!
        val record = repository.getClarifications(conversationId).single()
        assertThat(record.status).isEqualTo(ClarifyStatus.ANSWERED)
        assertThat(record.messageId).isEqualTo(viewModel.state.value.messages.first().id)
        assertThat(viewModel.state.value.clarifyPhase).isEqualTo(ClarifyPhase.IDLE)
    }

    @Test
    fun skipClarificationSendsOriginalWithoutBlock() = runBlocking {
        enableClarification()
        fakeClient.handler = {
            if (fakeClient.requests.last().systemPrompt.contains("提问澄清助手")) {
                flowOf(
                    ChatStreamEvent.Delta(CLARIFY_JSON),
                    ChatStreamEvent.Completed("stop"),
                )
            } else {
                flowOf(
                    ChatStreamEvent.Delta("answer"),
                    ChatStreamEvent.Completed("stop"),
                )
            }
        }

        viewModel.updateInput("帮我做个训练计划")
        viewModel.send()
        awaitState { it.clarifyPhase == ClarifyPhase.AWAITING }
        viewModel.skipClarification()
        awaitState { it.messages.lastOrNull()?.content == "answer" && !it.isStreaming }

        val finalRequest = fakeClient.requests.last()
        assertThat(finalRequest.messageContents.none { it.contains("<clarification>") }).isTrue()
        assertThat(finalRequest.systemPrompt).doesNotContain(ClarifyProtocol.ECHO_RULE)
        val record = repository.getClarifications(viewModel.state.value.conversationId!!).single()
        assertThat(record.status).isEqualTo(ClarifyStatus.SKIPPED)
        assertThat(viewModel.state.value.messages.first().content).isEqualTo("帮我做个训练计划")
    }

    @Test
    fun cancellingAnalysisRestoresInputAndWritesNoRecord() = runBlocking {
        enableClarification()
        fakeClient.handler = {
            flow {
                delay(10_000)
                emit(ChatStreamEvent.Completed("stop"))
            }
        }

        viewModel.updateInput("帮我看看这段代码")
        viewModel.send()
        awaitState { it.clarifyPhase == ClarifyPhase.ANALYZING }
        viewModel.cancelClarification()

        awaitState { it.clarifyPhase == ClarifyPhase.IDLE }
        assertThat(viewModel.state.value.input).isEqualTo("帮我看看这段代码")
        assertThat(viewModel.state.value.messages).isEmpty()
        assertThat(repository.getClarifications(viewModel.state.value.conversationId!!)).isEmpty()
    }

    @Test
    fun analysisFailureDegradesToDirectAnswer() = runBlocking {
        enableClarification()
        fakeClient.handler = {
            if (fakeClient.requests.last().systemPrompt.contains("提问澄清助手")) {
                flowOf(ChatStreamEvent.Failed("network"))
            } else {
                flowOf(
                    ChatStreamEvent.Delta("direct"),
                    ChatStreamEvent.Completed("stop"),
                )
            }
        }

        viewModel.updateInput("帮我做个计划")
        viewModel.send()
        awaitState { it.messages.lastOrNull()?.content == "direct" && !it.isStreaming }

        assertThat(viewModel.state.value.clarifyNotice).isEqualTo("已跳过澄清")
        assertThat(fakeClient.requests).hasSize(2)
        assertThat(repository.getClarifications(viewModel.state.value.conversationId!!)).isEmpty()
    }

    @Test
    fun clarifyPromptAndLimitReachAnalyzeRequest() = runBlocking {
        enableClarification(maxQuestions = 9)
        viewModel.saveSettings(
            viewModel.state.value.settings.copy(clarifyPrompt = "最多 __MAX__ 个问题"),
        )
        awaitState { it.settings.clarifyPrompt == "最多 __MAX__ 个问题" }
        fakeClient.handler = {
            flowOf(
                ChatStreamEvent.Delta("""{"needClarification":false}"""),
                ChatStreamEvent.Completed("stop"),
            )
        }

        viewModel.updateInput("问题")
        viewModel.send()
        awaitState { it.messages.isNotEmpty() && !it.isStreaming }

        val analyzeRequest = fakeClient.requests.first()
        assertThat(analyzeRequest.systemPrompt).isEqualTo("最多 9 个问题")
        assertThat(analyzeRequest.tools).isEmpty()
        assertThat(analyzeRequest.generation!!.temperature).isEqualTo(0.2f)
    }

    @Test
    fun expertWithoutClarifyRuleNeverAnalyzesEvenInAlwaysMode() = runBlocking {
        val created = expertRepository.create(
            ExpertDraft(
                name = "无澄清专家",
                description = "",
                prompt = "直接回答。",
                rules = "FORMAT,ACCURACY,ATTACHMENTS,SEARCH",
            ),
        )
        val expertId = (created as ExpertResult.Success).expert.id
        awaitState { state -> state.experts.any { it.id == expertId } }
        viewModel.selectExpert(expertId)
        awaitState { it.activeExpert?.id == expertId }
        viewModel.saveSettings(
            viewModel.state.value.settings.copy(clarifyMode = ClarifyMode.ALWAYS),
        )
        awaitState { it.settings.clarifyMode == ClarifyMode.ALWAYS }
        fakeClient.respond("answer")

        viewModel.updateInput("帮我做个计划")
        viewModel.send()
        awaitState { it.messages.lastOrNull()?.content == "answer" && !it.isStreaming }

        assertThat(fakeClient.requests).hasSize(1)
        assertThat(viewModel.state.value.clarifyPhase).isEqualTo(ClarifyPhase.IDLE)
    }

    @Test
    fun awaitingClarificationBlocksConversationSwitchAndNewConversation() = runBlocking {
        enableClarification()
        fakeClient.handler = {
            if (fakeClient.requests.last().systemPrompt.contains("提问澄清助手")) {
                flowOf(
                    ChatStreamEvent.Delta(CLARIFY_JSON),
                    ChatStreamEvent.Completed("stop"),
                )
            } else {
                flowOf(ChatStreamEvent.Completed("stop"))
            }
        }
        viewModel.updateInput("帮我做个计划")
        viewModel.send()
        awaitState { it.clarifyPhase == ClarifyPhase.AWAITING }
        val conversationId = viewModel.state.value.conversationId!!
        val other = repository.createConversation()
        awaitState { state -> state.conversations.any { it.id == other.id } }

        viewModel.selectConversation(other.id)
        viewModel.newConversation()

        assertThat(viewModel.state.value.conversationId).isEqualTo(conversationId)
        assertThat(viewModel.state.value.clarifyPhase).isEqualTo(ClarifyPhase.AWAITING)
    }

    @Test
    fun quoteIgnoredWhileClarificationIsPending() = runBlocking {
        fakeClient.respond("previous answer")
        viewModel.updateInput("previous question")
        viewModel.send()
        awaitState { state ->
            state.messages.lastOrNull()?.content == "previous answer" && !state.isStreaming
        }
        val quotedId = viewModel.state.value.messages.last().id

        enableClarification()
        fakeClient.handler = {
            if (fakeClient.requests.last().systemPrompt.contains("提问澄清助手")) {
                flowOf(
                    ChatStreamEvent.Delta(CLARIFY_JSON),
                    ChatStreamEvent.Completed("stop"),
                )
            } else {
                flowOf(ChatStreamEvent.Completed("stop"))
            }
        }
        viewModel.updateInput("帮我做个计划")
        viewModel.send()
        awaitState { it.clarifyPhase == ClarifyPhase.AWAITING }

        viewModel.quoteMessage(quotedId)

        assertThat(viewModel.state.value.input).isEmpty()
        assertThat(viewModel.state.value.clarifyPhase).isEqualTo(ClarifyPhase.AWAITING)
    }

    @Test
    fun restoresPendingClarificationWhenConversationIsOpened() = runBlocking {
        val other = repository.createConversation()
        awaitState { state -> state.conversations.any { it.id == other.id } }
        val questions = ClarifyProtocol.parse(CLARIFY_JSON, 6).questions
        val older = ClarificationEntity(
            id = "older-pending",
            conversationId = other.id,
            sourceText = "旧问题",
            reason = "旧",
            questionsJson = ClarifyProtocol.encodeQuestions(questions),
            status = ClarifyStatus.AWAITING,
            createdAt = 1,
            updatedAt = 1,
        )
        val latest = older.copy(
            id = "latest-pending",
            sourceText = "恢复的问题",
            reason = "缺少约束",
            createdAt = 2,
            updatedAt = 2,
        )
        assertThat(repository.insertClarification(older)).isTrue()
        assertThat(repository.insertClarification(latest)).isTrue()

        viewModel.selectConversation(other.id)
        awaitState { it.conversationId == other.id && it.clarifyPhase == ClarifyPhase.AWAITING }

        val pending = viewModel.state.value.pendingClarification
        assertThat(pending?.id).isEqualTo("latest-pending")
        assertThat(pending?.sourceText).isEqualTo("恢复的问题")
        assertThat(pending?.reason).isEqualTo("缺少约束")
        assertThat(pending?.questions).hasSize(questions.size)
        assertThat(viewModel.state.value.input).isEmpty()

        val records = repository.getClarifications(other.id).associateBy { it.id }
        assertThat(records.getValue("older-pending").status).isEqualTo(ClarifyStatus.DISMISSED)
        assertThat(records.getValue("latest-pending").status).isEqualTo(ClarifyStatus.AWAITING)
    }

    @Test
    fun cancellingAwaitingClarificationRestoresInputAndDismissesRecord() = runBlocking {
        enableClarification()
        fakeClient.handler = {
            if (fakeClient.requests.last().systemPrompt.contains("提问澄清助手")) {
                flowOf(
                    ChatStreamEvent.Delta(CLARIFY_JSON),
                    ChatStreamEvent.Completed("stop"),
                )
            } else {
                flowOf(ChatStreamEvent.Completed("stop"))
            }
        }
        viewModel.updateInput("帮我做个计划")
        viewModel.send()
        awaitState { it.clarifyPhase == ClarifyPhase.AWAITING }
        val conversationId = viewModel.state.value.conversationId!!

        viewModel.cancelClarification()
        awaitState { it.clarifyPhase == ClarifyPhase.IDLE }

        assertThat(viewModel.state.value.input).isEqualTo("帮我做个计划")
        assertThat(viewModel.state.value.pendingClarification).isNull()
        withContext(Dispatchers.Default) {
            withTimeout(5_000) {
                while (
                    repository.getClarifications(conversationId).single().status !=
                    ClarifyStatus.DISMISSED
                ) {
                    delay(20)
                }
            }
        }
    }

    @Test
    fun failedSendAfterClarificationRestoresCardAndAnswers() = runBlocking {
        enableClarification()
        fakeClient.handler = {
            if (fakeClient.requests.last().systemPrompt.contains("提问澄清助手")) {
                flowOf(
                    ChatStreamEvent.Delta(CLARIFY_JSON),
                    ChatStreamEvent.Completed("stop"),
                )
            } else {
                flowOf(ChatStreamEvent.Completed("stop"))
            }
        }
        viewModel.updateInput("帮我做个计划")
        viewModel.send()
        awaitState { it.clarifyPhase == ClarifyPhase.AWAITING }

        viewModel.updateClarifyAnswer("q1", ClarifyAnswer(selected = listOf("o1")))
        database.providerDao().getProviders().forEach { provider ->
            database.providerDao().getModels(provider.id).forEach { model ->
                providerRepository.setModelEnabled(model.id, false)
            }
        }

        viewModel.submitClarification()
        awaitState {
            it.clarifyPhase == ClarifyPhase.AWAITING && it.error != null && !it.isStreaming
        }

        assertThat(viewModel.state.value.pendingClarification).isNotNull()
        assertThat(viewModel.state.value.clarifyAnswers.getValue("q1").selected)
            .containsExactly("o1")
        assertThat(viewModel.state.value.error).contains("模型")
    }

    // ---------- R-12：显式换模型重答 ----------

    @Test
    fun switchModelCreatesSiblingBranchAndKeepsOriginal() = runBlocking {
        val conversationId = viewModel.state.value.conversationId!!
        fakeClient.respond("first answer")
        viewModel.updateInput("question")
        viewModel.send()
        awaitState { it.messages.lastOrNull()?.content == "first answer" && !it.isStreaming }
        val first = viewModel.state.value.messages.last()
        val second = addSecondModel()

        fakeClient.respond("second answer")
        viewModel.openModelSwitch(first.id)
        awaitState { it.modelSwitchFor == first.id }
        viewModel.confirmModelSwitch(second.providerId, second.id)
        awaitState { it.messages.lastOrNull()?.content == "second answer" && !it.isStreaming }

        // 顶栏立即更新，会话模型持久化，对话框关闭。
        assertThat(viewModel.state.value.activeModel?.id).isEqualTo(second.id)
        assertThat(viewModel.state.value.modelSwitchFor).isNull()
        assertThat(repository.getConversation(conversationId)?.modelId).isEqualTo(second.id)
        // 新请求使用新模型。
        assertThat(fakeClient.requests.last().model).isEqualTo(second.apiName)

        // 同级分支：parentId 相同，原回答完整保留。
        val stored = repository.getAllMessages(conversationId)
        val original = stored.first { it.id == first.id }
        val replacement = stored.first { it.content == "second answer" }
        assertThat(original.content).isEqualTo("first answer")
        assertThat(replacement.parentId).isEqualTo(original.parentId)

        val info = viewModel.state.value.branchInfos.values.single()
        assertThat(info.count).isEqualTo(2)
        assertThat(info.index).isEqualTo(1)

        // 切回原分支不改变会话模型。
        viewModel.switchBranch(first.id)
        awaitState { it.messages.lastOrNull()?.id == first.id }
        assertThat(viewModel.state.value.activeModel?.id).isEqualTo(second.id)
        assertThat(repository.getConversation(conversationId)?.modelId).isEqualTo(second.id)
    }

    @Test
    fun failedSwitchRequestKeepsNewModelAndOriginalBranch() = runBlocking {
        val conversationId = viewModel.state.value.conversationId!!
        fakeClient.respond("first answer")
        viewModel.updateInput("question")
        viewModel.send()
        awaitState { it.messages.lastOrNull()?.content == "first answer" && !it.isStreaming }
        val first = viewModel.state.value.messages.last()
        val second = addSecondModel()

        fakeClient.handler = { flowOf(ChatStreamEvent.Failed("请求过于频繁，请稍后再试")) }
        viewModel.openModelSwitch(first.id)
        awaitState { it.modelSwitchFor == first.id }
        viewModel.confirmModelSwitch(second.providerId, second.id)
        awaitState { !it.isStreaming && it.error != null }

        // 失败不回滚已切换的会话模型；原分支仍可查看（count = 2）。
        assertThat(viewModel.state.value.activeModel?.id).isEqualTo(second.id)
        assertThat(repository.getConversation(conversationId)?.modelId).isEqualTo(second.id)
        assertThat(repository.getAllMessages(conversationId).map { it.content })
            .contains("first answer")
        assertThat(viewModel.state.value.branchInfos.values.single().count).isEqualTo(2)
        viewModel.switchBranch(first.id)
        awaitState { it.messages.lastOrNull()?.id == first.id }
        assertThat(viewModel.state.value.messages.last().content).isEqualTo("first answer")
    }

    @Test
    fun confirmWithUnavailableModelShowsInlineErrorWithoutNewBranch() = runBlocking {
        val conversationId = viewModel.state.value.conversationId!!
        fakeClient.respond("first answer")
        viewModel.updateInput("question")
        viewModel.send()
        awaitState { it.messages.lastOrNull()?.content == "first answer" && !it.isStreaming }
        val first = viewModel.state.value.messages.last()
        val second = addSecondModel()
        val currentModelId = viewModel.state.value.activeModel?.id
        val originalModelId = repository.getConversation(conversationId)?.modelId

        // 对话框打开期间模型被禁用：执行前再次校验，只做行内提示。
        providerRepository.setModelEnabled(second.id, false)
        awaitState { state -> state.enabledModels.none { it.model.id == second.id } }
        val requestsBefore = fakeClient.requests.size

        viewModel.openModelSwitch(first.id)
        awaitState { it.modelSwitchFor == first.id }
        viewModel.confirmModelSwitch(second.providerId, second.id)
        awaitState { it.modelSwitchError != null }

        assertThat(viewModel.state.value.modelSwitchError).isEqualTo("模型不可用，请重新选择")
        assertThat(viewModel.state.value.modelSwitchFor).isEqualTo(first.id)
        assertThat(viewModel.state.value.activeModel?.id).isEqualTo(currentModelId)
        assertThat(repository.getConversation(conversationId)?.modelId).isEqualTo(originalModelId)
        assertThat(repository.getAllMessages(conversationId).count { it.role == MessageRole.ASSISTANT })
            .isEqualTo(1)
        assertThat(fakeClient.requests).hasSize(requestsBefore)
    }

    @Test
    fun rapidDoubleConfirmCreatesOnlyOneBranch() = runBlocking {
        val conversationId = viewModel.state.value.conversationId!!
        fakeClient.respond("first answer")
        viewModel.updateInput("question")
        viewModel.send()
        awaitState { it.messages.lastOrNull()?.content == "first answer" && !it.isStreaming }
        val first = viewModel.state.value.messages.last()
        val second = addSecondModel()

        fakeClient.handler = {
            flowOf(ChatStreamEvent.Delta("second answer"), ChatStreamEvent.Completed("stop"))
        }
        viewModel.openModelSwitch(first.id)
        awaitState { it.modelSwitchFor == first.id }
        // 快速连点：以第一次为准，第二次被忽略。
        viewModel.confirmModelSwitch(second.providerId, second.id)
        viewModel.confirmModelSwitch(second.providerId, second.id)
        awaitState { !it.isStreaming && it.messages.lastOrNull()?.content == "second answer" }
        withContext(Dispatchers.Default) { delay(200) }

        assertThat(repository.getAllMessages(conversationId).count { it.role == MessageRole.ASSISTANT })
            .isEqualTo(2)
        assertThat(viewModel.state.value.branchInfos.values.single().count).isEqualTo(2)
    }

    @Test
    fun attachReaderArticleAddsTruncatedDocumentDraftWithoutSending() = runBlocking {
        val text = "body paragraph ".repeat(4_000)
        val article = ReaderArticle(
            url = "https://example.com/post",
            title = "Long Read",
            domain = "example.com",
            text = text,
        )
        var result: ReaderArticleAttachResult? = null

        viewModel.attachReaderArticle(article) { result = it }
        awaitState { result != null && !it.attachmentsBusy }

        assertThat(result).isEqualTo(ReaderArticleAttachResult.Added)
        val draft = viewModel.state.value.draftAttachments.single()
        assertThat(draft.kind).isEqualTo("document")
        assertThat(draft.fileName).isEqualTo("Long Read.md")
        assertThat(draft.extractedText?.length).isEqualTo(40_000)
        assertThat(draft.textTruncated).isTrue()
        assertThat(File(draft.localPath).isFile).isTrue()
        assertThat(File(draft.localPath).readText()).isEqualTo(text)
        assertThat(viewModel.state.value.input).isEmpty()
        assertThat(viewModel.state.value.messages).isEmpty()
    }

    @Test
    fun attachReaderArticleRejectsEmptyText() = runBlocking {
        var result: ReaderArticleAttachResult? = null

        viewModel.attachReaderArticle(
            ReaderArticle(
                url = "https://example.com/empty",
                title = "Empty",
                domain = "example.com",
                text = "   ",
            ),
        ) { result = it }

        assertThat(result)
            .isEqualTo(ReaderArticleAttachResult.Unavailable("正文为空，无法加入"))
        assertThat(viewModel.state.value.draftAttachments).isEmpty()
        assertThat(viewModel.state.value.attachmentNotice).isEqualTo("正文为空，无法加入")
    }

    private suspend fun addSecondModel(): ModelEntity {
        val active = viewModel.state.value.activeModel!!
        val model = providerRepository.addCustomModel(
            providerId = active.providerId,
            apiName = "paperchat-test-second-model",
            displayName = "第二模型",
        )
        assertThat(model).isNotNull()
        awaitState { state -> state.enabledModels.any { it.model.id == model!!.id } }
        return model!!
    }

    private suspend fun enableClarification(maxQuestions: Int = 6) {
        viewModel.saveSettings(
            viewModel.state.value.settings.copy(
                clarifyMode = ClarifyMode.SMART,
                clarifyMaxQuestions = maxQuestions,
            ),
        )
        awaitState {
            it.settings.clarifyMode == ClarifyMode.SMART &&
                it.settings.clarifyMaxQuestions == maxQuestions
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

    private class FakeLlmClient : LlmClient {
        val requests = Collections.synchronizedList(mutableListOf<Request>())
        var handler: () -> Flow<ChatStreamEvent> = { flowOf(ChatStreamEvent.Completed("stop")) }

        fun respond(text: String) {
            handler = {
                flowOf(ChatStreamEvent.Delta(text), ChatStreamEvent.Completed("stop"))
            }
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
        ): Flow<ChatStreamEvent> {
            requests += Request(
                maxOutputTokens = maxOutputTokens,
                streaming = streaming,
                generation = generation,
                model = model,
                messageCount = messages.size,
                messageContents = messages.map { message ->
                    when (message) {
                        is ChatApiMessage.Text -> message.content
                        is ChatApiMessage.User -> message.text
                        is ChatApiMessage.Assistant -> message.content.orEmpty()
                        is ChatApiMessage.Tool -> message.content
                    }
                },
                systemPrompt = (messages.firstOrNull() as? ChatApiMessage.Text)?.content.orEmpty(),
                tools = tools.map { it.name },
            )
            return handler()
        }
    }

    private data class Request(
        val maxOutputTokens: Int,
        val streaming: Boolean,
        val generation: GenerationParams?,
        val model: String,
        val messageCount: Int,
        val messageContents: List<String>,
        val systemPrompt: String,
        val tools: List<String>,
    )

    private companion object {
        const val CLARIFY_JSON =
            """{"needClarification":true,"reason":"缺少约束","questions":[""" +
                """{"id":"q1","question":"训练目标？","allowCustom":true,"options":[""" +
                """{"id":"o1","label":"增肌"},{"id":"o2","label":"减脂"}]}]}"""
    }
}
