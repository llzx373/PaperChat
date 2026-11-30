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

    /**
     * 投影查询（只读 id / parentId）必须和「整会话读出来再分组」给出完全一致的分支索引、
     * 兄弟数与上一个 / 下一个，切换分支后落到的叶子也要一致。
     */
    @Test
    fun branchInfosAndActivationMatchFullConversationScan() = runBlocking {
        val conversation = repository.createConversation()
        val dao = database.chatDao()
        // a2 / a3 时间戳相同，先后只能靠 rowid：兄弟顺序、索引和叶子选择都依赖它。
        dao.insertMessage(message("q", conversation.id, null, "question", 1))
        dao.insertMessage(message("a1", conversation.id, "q", "first answer", 2))
        dao.insertMessage(message("u2", conversation.id, "a1", "follow up", 3))
        dao.insertMessage(message("a2", conversation.id, "u2", "second answer", 4))
        dao.insertMessage(message("a3", conversation.id, "u2", "alternative answer", 4))
        dao.updateActiveLeaf(conversation.id, "a3")

        val all = repository.getAllMessages(conversation.id)
        val active = repository.getMessages(conversation.id)

        assertThat(active.map { it.id }).containsExactly("q", "a1", "u2", "a3").inOrder()
        assertThat(repository.getBranchInfos(conversation.id, active))
            .isEqualTo(expectedBranchInfos(all, active))
        assertThat(repository.getBranchInfos(conversation.id, active).getValue("a3"))
            .isEqualTo(MessageBranchInfo(index = 1, count = 2, previousId = "a2", nextId = null))
        assertThat(repository.getBranchInfos(conversation.id, active).getValue("a2"))
            .isEqualTo(MessageBranchInfo(index = 0, count = 2, previousId = null, nextId = "a3"))
        // 消息窗口只加载了一部分时结果同样只取决于父子关系。
        val window = active.takeLast(2)
        assertThat(repository.getBranchInfos(conversation.id, window))
            .isEqualTo(expectedBranchInfos(all, window))

        all.forEach { message ->
            assertThat(repository.activateBranch(conversation.id, message.id)).isTrue()
            assertThat(repository.getConversation(conversation.id)?.activeLeafMessageId)
                .isEqualTo(expectedLeafId(all, message.id))
        }
        assertThat(repository.activateBranch(conversation.id, "missing")).isFalse()
    }

    /**
     * 预览锚点必须仍是「活动分支上最深的、正文非空白或带附件的消息」：空正文 / 纯空白正文
     * 跳过，附件文案优先，命中后只取一次附件，预览文案格式不变。
     */
    @Test
    fun previewFollowsDeepestMessageWithContentOrAttachment() = runBlocking {
        val conversation = repository.createConversation()
        val dao = database.chatDao()
        val question = repository.addUserMessage(conversation.id, "question")
        val placeholder = repository.addAssistantPlaceholder(conversation.id)

        // 空正文占位：跳过，回落到上一条有内容的消息。
        dao.updatePreview(conversation.id, STALE_PREVIEW, 0)
        repository.activateBranch(conversation.id, question.id)
        assertThat(dao.getConversation(conversation.id)?.preview).isEqualTo("question")

        // 只有空白字符同样算空，与 String.isNotBlank() 一致。
        repository.updateAssistant(placeholder.id, " \n\t ", "", MessageStatus.COMPLETED)
        dao.updatePreview(conversation.id, STALE_PREVIEW, 0)
        repository.activateBranch(conversation.id, question.id)
        assertThat(dao.getConversation(conversation.id)?.preview).isEqualTo("question")

        // 正文为空但有附件：用附件文案，且能看到全部附件（图片 + 第一个文档名）。
        dao.insertAttachments(
            listOf(attachment("a1", placeholder.id, AttachmentKind.IMAGE, "shot.png", 0)),
        )
        dao.updatePreview(conversation.id, STALE_PREVIEW, 0)
        repository.activateBranch(conversation.id, question.id)
        assertThat(dao.getConversation(conversation.id)?.preview).isEqualTo("图片 ×1")

        dao.insertAttachments(
            listOf(attachment("a2", placeholder.id, AttachmentKind.DOCUMENT, "paper.pdf", 1)),
        )
        dao.updatePreview(conversation.id, STALE_PREVIEW, 0)
        repository.activateBranch(conversation.id, question.id)
        assertThat(dao.getConversation(conversation.id)?.preview).isEqualTo("图片 ×1 · paper.pdf")

        // 预览文案格式不变：代码块与标题标记仍然被替换 / 折叠。
        repository.updateAssistant(
            placeholder.id,
            "## 标题\n\n```kotlin\nval a = 1\n```",
            "",
            MessageStatus.COMPLETED,
        )
        dao.updatePreview(conversation.id, STALE_PREVIEW, 0)
        repository.activateBranch(conversation.id, question.id)
        assertThat(dao.getConversation(conversation.id)?.preview).isEqualTo("标题 代码")
    }

    @Test
    fun previewIsClearedWhenActiveBranchHasNoContentOrAttachment() = runBlocking {
        val conversation = repository.createConversation()
        val dao = database.chatDao()
        val placeholder = repository.addAssistantPlaceholder(conversation.id)
        dao.updatePreview(conversation.id, STALE_PREVIEW, 0)

        assertThat(repository.activateBranch(conversation.id, placeholder.id)).isTrue()
        assertThat(dao.getConversation(conversation.id)?.preview).isNull()
    }

    /** 旧实现：整会话读出来按 parentId 分组；分组顺序即 createdAt ASC, rowid ASC。 */
    private fun expectedBranchInfos(
        allMessages: List<MessageEntity>,
        activeMessages: List<MessageEntity>,
    ): Map<String, MessageBranchInfo> {
        val siblingsByParent = allMessages.groupBy { it.parentId }
        return activeMessages.mapNotNull { message ->
            val siblings = siblingsByParent[message.parentId].orEmpty()
            if (siblings.size < 2) return@mapNotNull null
            val index = siblings.indexOfFirst { it.id == message.id }
            if (index < 0) return@mapNotNull null
            message.id to MessageBranchInfo(
                index = index,
                count = siblings.size,
                previousId = siblings.getOrNull(index - 1)?.id,
                nextId = siblings.getOrNull(index + 1)?.id,
            )
        }.toMap()
    }

    /** 旧实现：逐层取「最后一个子节点」走到叶。 */
    private fun expectedLeafId(allMessages: List<MessageEntity>, messageId: String): String? {
        var leaf = allMessages.firstOrNull { it.id == messageId } ?: return null
        while (true) {
            leaf = allMessages.lastOrNull { it.parentId == leaf.id } ?: break
        }
        return leaf.id
    }

    private fun message(
        id: String,
        conversationId: String,
        parentId: String?,
        content: String,
        createdAt: Long,
    ) = MessageEntity(
        id = id,
        conversationId = conversationId,
        role = MessageRole.ASSISTANT,
        content = content,
        status = MessageStatus.COMPLETED,
        createdAt = createdAt,
        parentId = parentId,
    )

    private fun attachment(
        id: String,
        messageId: String,
        kind: String,
        fileName: String,
        sortOrder: Int,
    ) = AttachmentEntity(
        id = id,
        messageId = messageId,
        kind = kind,
        fileName = fileName,
        mimeType = if (kind == AttachmentKind.IMAGE) "image/png" else "application/pdf",
        sizeBytes = 1024,
        localPath = attachmentStore.newFile(
            messageId,
            if (kind == AttachmentKind.IMAGE) "png" else "pdf",
        ).absolutePath,
        sortOrder = sortOrder,
        createdAt = 1,
    )

    private companion object {
        const val STALE_PREVIEW = "过期预览"
    }
}
