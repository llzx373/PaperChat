package com.paperchat.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.paperchat.data.attachments.AttachmentStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class ConversationBranchTest {
    private lateinit var context: Context
    private lateinit var database: PaperChatDatabase
    private lateinit var attachmentStore: AttachmentStore
    private lateinit var repository: ConversationRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, PaperChatDatabase::class.java).build()
        attachmentStore = AttachmentStore(context)
        repository = ConversationRepository(database.chatDao(), database, attachmentStore)
    }

    @After
    fun tearDown() {
        database.close()
        attachmentStore.clearAll()
    }

    @Test
    fun regenerationKeepsSiblingsAndSwitchRestoresCompleteDescendantPath() = runBlocking {
        val conversation = repository.createConversation()
        val user = repository.addUserMessage(conversation.id, "question")
        val first = repository.addAssistantPlaceholder(conversation.id)
        repository.updateAssistant(first.id, "first answer", "", MessageStatus.COMPLETED)
        val followUp = repository.addUserMessage(conversation.id, "follow up")
        val second = repository.addAssistantPlaceholder(conversation.id)
        repository.updateAssistant(second.id, "second answer", "", MessageStatus.COMPLETED)

        val alternative = repository.addAssistantPlaceholder(conversation.id, parentId = first.parentId)
        repository.updateAssistant(alternative.id, "alternative answer", "", MessageStatus.COMPLETED)

        assertThat(repository.getMessages(conversation.id).map { it.id })
            .containsExactly(user.id, alternative.id)
            .inOrder()
        assertThat(repository.getAllMessages(conversation.id)).hasSize(5)
        assertThat(alternative.parentId).isEqualTo(first.parentId)
        val info = repository.getBranchInfos(conversation.id, repository.getMessages(conversation.id))
            .getValue(alternative.id)
        assertThat(info.index).isEqualTo(1)
        assertThat(info.count).isEqualTo(2)
        assertThat(info.previousId).isEqualTo(first.id)

        repository.activateBranch(conversation.id, first.id)

        assertThat(repository.getMessages(conversation.id).map { it.id })
            .containsExactly(user.id, first.id, followUp.id, second.id)
            .inOrder()
        assertThat(repository.getConversation(conversation.id)?.activeLeafMessageId).isEqualTo(second.id)
        assertThat(repository.getConversation(conversation.id)?.preview).isEqualTo("second answer")
        assertThat(repository.observeMessages(conversation.id).first().map { it.id })
            .containsExactly(user.id, first.id, followUp.id, second.id)
            .inOrder()

        repository.activateBranch(conversation.id, alternative.id)
        val markdown = repository.buildConversationMarkdown(conversation.id)!!.markdown
        assertThat(markdown).contains("alternative answer")
        assertThat(markdown).doesNotContain("second answer")
        assertThat(repository.getBranchTargets("follow up")[conversation.id]).isEqualTo(followUp.id)
    }

    @Test
    fun editingUserCreatesBranchAndClonesAttachmentReferenceWithoutDeletingHistory() = runBlocking {
        val conversation = repository.createConversation()
        val source = repository.addUserMessage(conversation.id, "original")
        val file = attachmentStore.newFile(conversation.id, "txt").apply { writeText("document") }
        database.chatDao().insertAttachments(
            listOf(
                AttachmentEntity(
                    id = "source-attachment",
                    messageId = source.id,
                    kind = AttachmentKind.DOCUMENT,
                    fileName = "document.txt",
                    mimeType = "text/plain",
                    sizeBytes = 8,
                    localPath = file.absolutePath,
                    createdAt = 1,
                ),
            ),
        )
        val oldAnswer = repository.addAssistantPlaceholder(conversation.id)
        repository.updateAssistant(oldAnswer.id, "old answer", "", MessageStatus.COMPLETED)
        val oldFollowUp = repository.addUserMessage(conversation.id, "old follow up")

        val edited = repository.addUserBranch(source, "edited")
        val newAnswer = repository.addAssistantPlaceholder(conversation.id)
        repository.updateAssistant(newAnswer.id, "new answer", "", MessageStatus.COMPLETED)

        assertThat(repository.getMessages(conversation.id).map { it.id })
            .containsExactly(edited.id, newAnswer.id)
            .inOrder()
        assertThat(repository.getAllMessages(conversation.id)).hasSize(5)
        assertThat(File(database.chatDao().getAttachments(source.id).single().localPath).readText())
            .isEqualTo("document")
        val editedAttachment = database.chatDao().getAttachments(edited.id).single()
        assertThat(editedAttachment.id).isNotEqualTo("source-attachment")
        assertThat(editedAttachment.localPath).isEqualTo(file.absolutePath)
        assertThat(repository.getAttachments(conversation.id)).hasSize(2)

        repository.activateBranch(conversation.id, oldAnswer.id)
        assertThat(repository.getMessages(conversation.id).map { it.id })
            .containsExactly(source.id, oldAnswer.id, oldFollowUp.id)
            .inOrder()
        assertThat(repository.getMessages(conversation.id).map { it.content })
            .doesNotContain("edited")
    }

    @Test
    fun failedAndStoppedNodesRemainValidBranches() = runBlocking {
        val conversation = repository.createConversation()
        repository.addUserMessage(conversation.id, "question")
        val failed = repository.addAssistantPlaceholder(conversation.id)
        repository.updateAssistant(failed.id, "partial", "", MessageStatus.FAILED, "network")
        val stopped = repository.addAssistantPlaceholder(conversation.id, parentId = failed.parentId)
        repository.updateAssistant(stopped.id, "stopped", "", MessageStatus.STOPPED)

        assertThat(repository.getMessages(conversation.id).map { it.content })
            .containsExactly("question", "stopped")
            .inOrder()
        assertThat(repository.getAllMessages(conversation.id).map { it.status })
            .contains(MessageStatus.FAILED)
        repository.activateBranch(conversation.id, failed.id)
        assertThat(repository.getMessages(conversation.id).last().status)
            .isEqualTo(MessageStatus.FAILED)
    }
}
