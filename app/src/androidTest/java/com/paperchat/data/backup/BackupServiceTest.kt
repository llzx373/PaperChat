package com.paperchat.data.backup

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.paperchat.data.AttachmentEntity
import com.paperchat.data.AttachmentKind
import com.paperchat.data.CitationEntity
import com.paperchat.data.ClarificationEntity
import com.paperchat.data.ConversationEntity
import com.paperchat.data.ExpertEntity
import com.paperchat.data.MessageEntity
import com.paperchat.data.MessageRole
import com.paperchat.data.ModelEntity
import com.paperchat.data.PaperChatDatabase
import com.paperchat.data.ProviderEntity
import com.paperchat.data.attachments.AttachmentStore
import com.paperchat.data.settings.SecretStore
import com.paperchat.data.settings.SettingsStore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
class BackupServiceTest {
    private lateinit var context: Context
    private lateinit var database: PaperChatDatabase
    private lateinit var attachmentStore: AttachmentStore
    private lateinit var libraryStore: com.paperchat.data.library.LibraryStore
    private lateinit var settingsStore: SettingsStore
    private lateinit var secretStore: SecretStore
    private lateinit var service: BackupService

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, PaperChatDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        attachmentStore = AttachmentStore(context)
        attachmentStore.clearAll()
        libraryStore = com.paperchat.data.library.LibraryStore(context)
        libraryStore.clearAll()
        secretStore = SecretStore(context)
        secretStore.clearAll()
        context.getSharedPreferences("paperchat_settings", Context.MODE_PRIVATE)
            .edit().clear().commit()
        settingsStore = SettingsStore(context, secretStore)
        service = BackupService(
            context = context,
            database = database,
            attachmentStore = attachmentStore,
            libraryStore = libraryStore,
            settingsStore = settingsStore,
            secretStore = secretStore,
            appVersion = "test",
        )
    }

    @After
    fun tearDown() {
        database.close()
        attachmentStore.clearAll()
        libraryStore.clearAll()
        secretStore.clearAll()
        context.getSharedPreferences("paperchat_settings", Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @Test
    fun mergeRestoreCopiesConversationsAndDeduplicatesConfiguration() = runBlocking {
        seedConversation()
        settingsStore.searchCount = 9
        settingsStore.expertDefaultId = "expert1"
        settingsStore.autoCompactEnabled = false
        settingsStore.compactRecentMessages = 12
        settingsStore.compactPrompt = "Custom compact prompt"
        settingsStore.compactProviderId = "p1"
        settingsStore.compactModelId = "m1"
        settingsStore.generationOverrides = com.paperchat.data.settings.GenerationOverrides(
            temperature = 0.2f,
            topP = 0.4f,
            maxOutputTokens = 3000,
        )
        settingsStore.bochaApiKey = "search-secret"
        secretStore.put("provider_key_p1", "provider-secret")
        val archive = export()

        val first = service.restore(archive.inputStream(), BackupRestoreMode.MERGE)
        val second = service.restore(archive.inputStream(), BackupRestoreMode.MERGE)

        assertThat(first.conversationCount).isEqualTo(1)
        assertThat(second.conversationCount).isEqualTo(1)
        assertThat(database.backupDao().getConversations()).hasSize(3)
        assertThat(database.backupDao().getMessages()).hasSize(6)
        assertThat(database.backupDao().getProviders().map { it.id }).containsExactly("p1")
        assertThat(database.backupDao().getModels().map { it.id }).containsExactly("m1")
        assertThat(database.backupDao().getExperts().map { it.id }).containsExactly("expert1")
        val restored = database.backupDao().getConversations().filter { it.id != "c1" }
        assertThat(restored.map { it.providerId }).containsExactly("p1", "p1")
        assertThat(restored.map { it.modelId }).containsExactly("m1", "m1")
        assertThat(restored.map { it.expertId }).containsExactly("expert1", "expert1")
        database.backupDao().getAttachments().forEach { attachment ->
            assertThat(File(attachment.localPath).readText()).isEqualTo("original")
            assertThat(File(attachment.sendPath!!).readText()).isEqualTo("compressed")
        }
        assertThat(settingsStore.searchCount).isEqualTo(9)
        assertThat(settingsStore.expertDefaultId).isEqualTo("expert1")
        assertThat(settingsStore.autoCompactEnabled).isFalse()
        assertThat(settingsStore.compactRecentMessages).isEqualTo(12)
        assertThat(settingsStore.compactPrompt).isEqualTo("Custom compact prompt")
        assertThat(settingsStore.compactProviderId).isEqualTo("p1")
        assertThat(settingsStore.compactModelId).isEqualTo("m1")
        assertThat(settingsStore.generationOverrides.temperature).isEqualTo(0.2f)
        assertThat(settingsStore.generationOverrides.maxOutputTokens).isEqualTo(3000)
        assertThat(restored.all { it.generationOverridesJson?.contains("1.2") == true }).isTrue()
        assertThat(restored.all { it.generationOverridesJson?.contains("4321") == true }).isTrue()
        assertThat(secretStore.get("provider_key_p1")).isEqualTo("provider-secret")
        assertThat(settingsStore.bochaApiKey).isEqualTo("search-secret")
    }

    @Test
    fun replaceRestoreRemovesCurrentDataAttachmentsAndSecrets() = runBlocking {
        seedConversation()
        settingsStore.bochaApiKey = "search-secret"
        secretStore.put("provider_key_p1", "provider-secret")
        val archive = export()
        val oldFile = attachmentStore.newFile("old", "txt").apply { writeText("old") }
        database.chatDao().insertConversation(
            ConversationEntity("old", "Old", createdAt = 1, updatedAt = 1),
        )
        database.chatDao().insertMessage(
            MessageEntity("old-message", "old", MessageRole.USER, "old", createdAt = 1),
        )
        database.chatDao().insertAttachments(
            listOf(
                AttachmentEntity(
                    id = "old-attachment",
                    messageId = "old-message",
                    kind = AttachmentKind.DOCUMENT,
                    fileName = "old.txt",
                    mimeType = "text/plain",
                    sizeBytes = 3,
                    localPath = oldFile.absolutePath,
                    createdAt = 1,
                ),
            ),
        )

        service.restore(archive.inputStream(), BackupRestoreMode.REPLACE)

        assertThat(database.backupDao().getConversations().map { it.id }).containsExactly("c1")
        assertThat(database.backupDao().getMessages()).hasSize(2)
        assertThat(oldFile.exists()).isFalse()
        assertThat(database.backupDao().getAttachments().single().localPath).isNotEqualTo(oldFile.absolutePath)
        assertThat(secretStore.get("provider_key_p1")).isNull()
        assertThat(settingsStore.bochaApiKey).isEmpty()
    }

    @Test
    fun invalidBackupDoesNotChangeCurrentData() = runBlocking {
        seedConversation()
        val before = database.backupDao().getConversations()
        val attachment = database.backupDao().getAttachments().single()
        val invalid = byteArrayOf(1, 2, 3, 4, 5)

        assertThrows(BackupException::class.java) {
            runBlocking {
                service.restore(ByteArrayInputStream(invalid), BackupRestoreMode.REPLACE)
            }
        }

        assertThat(database.backupDao().getConversations()).isEqualTo(before)
        assertThat(File(attachment.localPath).readText()).isEqualTo("original")
    }

    @Test
    fun exportAndInspectContainExpectedCountsButNoSecrets() = runBlocking {
        seedConversation()
        settingsStore.bochaApiKey = "search-secret"
        secretStore.put("provider_key_p1", "provider-secret")
        val archive = export()

        val preview = service.inspect(archive.inputStream())

        assertThat(preview.conversationCount).isEqualTo(1)
        assertThat(preview.messageCount).isEqualTo(2)
        assertThat(preview.attachmentCount).isEqualTo(1)
        assertThat(preview.attachmentBytes).isEqualTo(18)
        val dataJson = ZipInputStream(archive.inputStream()).use { zip ->
            generateSequence { zip.nextEntry }
                .first { it.name == "data.json" }
                .let { zip.readBytes().toString(Charsets.UTF_8) }
        }
        assertThat(dataJson).doesNotContain("search-secret")
        assertThat(dataJson).doesNotContain("provider-secret")
        assertThat(dataJson).doesNotContain("ApiKey")
        assertThat(dataJson).doesNotContain("localPath")
    }

    @Test
    fun chatBackgroundAndButtonOpacitySurviveBackupRestore() = runBlocking {
        val source = File(context.cacheDir, "background-source.jpg")
        val bytes = byteArrayOf(1, 3, 5, 7, 9)
        source.writeBytes(bytes)
        settingsStore.chatBackgroundUri = Uri.fromFile(source).toString()
        settingsStore.chatBackgroundBlur = 18f
        settingsStore.chatButtonOpacity = 0.35f
        val archive = export()

        settingsStore.chatBackgroundUri = ""
        settingsStore.chatBackgroundBlur = 0f
        settingsStore.chatButtonOpacity = 1f
        service.restore(archive.inputStream(), BackupRestoreMode.REPLACE)

        assertThat(settingsStore.chatButtonOpacity).isEqualTo(0.35f)
        assertThat(settingsStore.chatBackgroundBlur).isEqualTo(18f)
        val restoredUri = Uri.parse(settingsStore.chatBackgroundUri)
        assertThat(context.contentResolver.openInputStream(restoredUri).use { it?.readBytes() })
            .isEqualTo(bytes)
        source.delete()
        Unit
    }

    @Test
    fun backupRestoresEveryBranchAndMappedActiveLeaf() = runBlocking {
        seedConversation()
        database.chatDao().insertMessage(
            MessageEntity(
                id = "alternative",
                conversationId = "c1",
                role = MessageRole.ASSISTANT,
                content = "Alternative",
                createdAt = 3,
                parentId = "u1",
            ),
        )
        database.chatDao().updateActiveLeaf("c1", "alternative")
        database.contextCapsuleDao().insert(
            com.paperchat.data.ContextCapsuleEntity(
                id = "capsule1",
                conversationId = "c1",
                startMessageId = "u1",
                anchorMessageId = "alternative",
                summary = "Summary",
                sourceMessageCount = 2,
                createdAt = 4,
            ),
        )
        val archive = export()

        service.restore(archive.inputStream(), BackupRestoreMode.REPLACE)

        assertThat(database.chatDao().getMessages("c1")).hasSize(3)
        assertThat(database.chatDao().getActiveMessages("c1").map { it.id })
            .containsExactly("u1", "alternative")
            .inOrder()
        assertThat(database.chatDao().getConversation("c1")?.activeLeafMessageId)
            .isEqualTo("alternative")
        assertThat(database.contextCapsuleDao().get("capsule1")?.summary).isEqualTo("Summary")

        service.restore(archive.inputStream(), BackupRestoreMode.MERGE)

        val merged = database.backupDao().getConversations().single { it.id != "c1" }
        val mergedMessages = database.chatDao().getActiveMessages(merged.id)
        assertThat(mergedMessages.map { it.content }).containsExactly("Question", "Alternative").inOrder()
        assertThat(mergedMessages[1].parentId).isEqualTo(mergedMessages[0].id)
        assertThat(merged.activeLeafMessageId).isEqualTo(mergedMessages[1].id)
        assertThat(database.chatDao().getMessages(merged.id)).hasSize(3)
        val mergedCapsule = database.contextCapsuleDao().getForConversation(merged.id).single()
        assertThat(mergedCapsule.startMessageId).isEqualTo(mergedMessages[0].id)
        assertThat(mergedCapsule.anchorMessageId).isEqualTo(mergedMessages[1].id)
        assertThat(mergedCapsule.summary).isEqualTo("Summary")
    }

    @Test
    fun restoreAddsClarifyRuleToLegacyExperts() = runBlocking {
        database.backupDao().insertExperts(
            listOf(
                ExpertEntity(
                    id = "legacy",
                    name = "Legacy",
                    prompt = "Prompt",
                    rules = "FORMAT",
                    createdAt = 1,
                    updatedAt = 1,
                ),
            ),
        )
        val archive = export()

        service.restore(archive.inputStream(), BackupRestoreMode.REPLACE)

        val restored = database.backupDao().getExperts().single { it.id == "legacy" }
        assertThat(restored.rules).isEqualTo("FORMAT,CLARIFY")
        assertThat(com.paperchat.data.ExpertRule.isEnabled(restored.rules, com.paperchat.data.ExpertRule.CLARIFY))
            .isTrue()
    }

    @Test
    fun backupRestoresClarificationsAndMapsMessageIds() = runBlocking {
        seedConversation()
        database.backupDao().insertClarifications(
            listOf(
                ClarificationEntity(
                    id = "cl1",
                    conversationId = "c1",
                    messageId = "u1",
                    sourceText = "Question",
                    reason = "缺少约束",
                    questionsJson = "[]",
                    answersJson = "{\"q1\":{\"selected\":[\"o1\"],\"custom\":\"\"}}",
                    answersText = "训练目标？ —— 增肌",
                    status = "ANSWERED",
                    providerId = "p1",
                    modelId = "m1",
                    createdAt = 4,
                    updatedAt = 4,
                ),
            ),
        )
        val archive = export()

        service.restore(archive.inputStream(), BackupRestoreMode.REPLACE)

        val replaced = database.backupDao().getClarifications().single()
        assertThat(replaced.id).isEqualTo("cl1")
        assertThat(replaced.conversationId).isEqualTo("c1")
        assertThat(replaced.messageId).isEqualTo("u1")
        assertThat(replaced.answersText).isEqualTo("训练目标？ —— 增肌")

        service.restore(archive.inputStream(), BackupRestoreMode.MERGE)

        val mergedConversation = database.backupDao().getConversations().single { it.id != "c1" }
        val mergedMessages = database.chatDao().getActiveMessages(mergedConversation.id)
        val mergedClarification = database.backupDao().getClarifications()
            .single { it.conversationId == mergedConversation.id }
        assertThat(mergedClarification.id).isNotEqualTo("cl1")
        assertThat(mergedClarification.messageId).isEqualTo(mergedMessages.first().id)
        assertThat(mergedClarification.answersText).isEqualTo("训练目标？ —— 增肌")
        assertThat(mergedClarification.providerId).isEqualTo("p1")
        assertThat(mergedClarification.modelId).isEqualTo("m1")
    }

    @Test
    fun backupRestoresExcerptsWithRemappedSourcesAndMergeDedupe() = runBlocking {
        seedConversation()
        database.backupDao().insertExcerpts(
            listOf(
                com.paperchat.data.ExcerptEntity(
                    id = "ex1",
                    text = "注意力是稀缺资源",
                    note = "关于写作",
                    dedupeKey = com.paperchat.data.ExcerptRules.dedupeKey("u1", "注意力是稀缺资源"),
                    conversationId = "c1",
                    messageId = "u1",
                    sourceTitle = "Conversation",
                    sourceRole = MessageRole.USER,
                    createdAt = 5,
                    updatedAt = 5,
                ),
            ),
        )
        val archive = export()

        assertThat(service.inspect(archive.inputStream()).conversationCount).isEqualTo(1)
        service.restore(archive.inputStream(), BackupRestoreMode.MERGE)

        val mergedConversation = database.backupDao().getConversations().single { it.id != "c1" }
        val mergedMessages = database.chatDao().getActiveMessages(mergedConversation.id)
        val mergedExcerpt = database.backupDao().getExcerpts().single { it.id != "ex1" }
        assertThat(mergedExcerpt.conversationId).isEqualTo(mergedConversation.id)
        assertThat(mergedExcerpt.messageId).isEqualTo(mergedMessages.first().id)
        assertThat(mergedExcerpt.dedupeKey).isEqualTo(
            com.paperchat.data.ExcerptRules.dedupeKey(mergedMessages.first().id, "注意力是稀缺资源"),
        )
        assertThat(mergedExcerpt.note).isEqualTo("关于写作")
        assertThat(mergedExcerpt.sourceTitle).isEqualTo("Conversation")
        assertThat(database.backupDao().getExcerpts()).hasSize(2)
    }

    @Test
    fun replaceRestoreKeepsExcerptIdsAndDropsOthers() = runBlocking {
        seedConversation()
        database.backupDao().insertExcerpts(
            listOf(
                com.paperchat.data.ExcerptEntity(
                    id = "ex1",
                    text = "注意力是稀缺资源",
                    dedupeKey = com.paperchat.data.ExcerptRules.dedupeKey("u1", "注意力是稀缺资源"),
                    conversationId = "c1",
                    messageId = "u1",
                    sourceTitle = "Conversation",
                    sourceRole = MessageRole.USER,
                    createdAt = 5,
                    updatedAt = 5,
                ),
            ),
        )
        val archive = export()
        database.backupDao().insertExcerpts(
            listOf(
                com.paperchat.data.ExcerptEntity(
                    id = "local-only",
                    text = "本机后来补的",
                    dedupeKey = com.paperchat.data.ExcerptRules.dedupeKey("a1", "本机后来补的"),
                    conversationId = "c1",
                    messageId = "a1",
                    sourceTitle = "Conversation",
                    createdAt = 6,
                    updatedAt = 6,
                ),
            ),
        )

        service.restore(archive.inputStream(), BackupRestoreMode.REPLACE)

        val restored = database.backupDao().getExcerpts().single()
        assertThat(restored.id).isEqualTo("ex1")
        assertThat(restored.conversationId).isEqualTo("c1")
        assertThat(restored.messageId).isEqualTo("u1")
        assertThat(restored.dedupeKey)
            .isEqualTo(com.paperchat.data.ExcerptRules.dedupeKey("u1", "注意力是稀缺资源"))
    }

    @Test
    fun mergeRestoreNullsMissingExcerptSourceButKeepsSnapshot() = runBlocking {
        val excerpt = com.paperchat.data.ExcerptEntity(
            id = "dangling",
            text = "来自已删除会话的摘抄",
            dedupeKey = com.paperchat.data.ExcerptRules.dedupeKey("gone", "来自已删除会话的摘抄"),
            conversationId = "gone-conversation",
            messageId = "gone-message",
            sourceTitle = "旧会话",
            sourceRole = MessageRole.ASSISTANT,
            createdAt = 7,
            updatedAt = 7,
        )
        database.backupDao().insertExcerpts(listOf(excerpt))
        val archive = export()
        // 只把备份带走的那条摘抄留下，导入时的来源映射全部落空。
        database.backupDao().deleteAllExcerpts()

        service.restore(archive.inputStream(), BackupRestoreMode.MERGE)

        val restored = database.backupDao().getExcerpts().single()
        assertThat(restored.id).isNotEqualTo("dangling")
        assertThat(restored.conversationId).isNull()
        assertThat(restored.messageId).isNull()
        assertThat(restored.sourceTitle).isEqualTo("旧会话")
        assertThat(restored.dedupeKey).isEqualTo(
            com.paperchat.data.ExcerptRules.dedupeKey(null, "来自已删除会话的摘抄"),
        )

        // 同一份备份再合并一次：映射结果相同、去重键相同，跳过不重复写入。
        service.restore(archive.inputStream(), BackupRestoreMode.MERGE)

        assertThat(database.backupDao().getExcerpts()).hasSize(1)
    }

    @Test
    fun version2BackupImportsWithoutTouchingExcerpts() = runBlocking {
        seedConversation()
        val archive = export()
        database.backupDao().insertExcerpts(
            listOf(
                com.paperchat.data.ExcerptEntity(
                    id = "existing",
                    text = "本机摘抄",
                    dedupeKey = com.paperchat.data.ExcerptRules.dedupeKey("u1", "本机摘抄"),
                    conversationId = "c1",
                    messageId = "u1",
                    sourceTitle = "Conversation",
                    createdAt = 8,
                    updatedAt = 8,
                ),
            ),
        )

        service.restore(asVersion2(archive).inputStream(), BackupRestoreMode.MERGE)

        assertThat(database.backupDao().getExcerpts().map { it.id }).containsExactly("existing")
        assertThat(database.backupDao().getConversations()).hasSize(2)
    }

    /** 把当前格式的备份改写成 v2：格式版本降级，并去掉后来新增的摘抄计数与资料架字段。 */
    private fun asVersion2(archive: ByteArray): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            ZipInputStream(archive.inputStream()).use { input ->
                while (true) {
                    val entry = input.nextEntry ?: break
                    val bytes = input.readBytes()
                    val rewritten = when (entry.name) {
                        "manifest.json" -> bytes.toString(Charsets.UTF_8)
                            .replace(
                                "\"formatVersion\":${BackupCodec.FORMAT_VERSION}",
                                "\"formatVersion\":2",
                            )
                            .replace(",\"excerptCount\":0", "")
                            .replace(",\"libraryCount\":0", "")
                            .toByteArray(Charsets.UTF_8)

                        "data.json" -> bytes.toString(Charsets.UTF_8)
                            .replace("\"libraryDocuments\":[],", "")
                            .toByteArray(Charsets.UTF_8)

                        else -> bytes
                    }
                    zip.putNextEntry(ZipEntry(entry.name))
                    zip.write(rewritten)
                    zip.closeEntry()
                }
            }
        }
        return output.toByteArray()
    }

    @Test
    fun libraryRoundTripAndMergeDeduplicatesByHash() = runBlocking {
        seedConversation()
        val document = seedLibraryDocument("doc1", "pdf", content = "资料正文")
        val archive = export()

        val preview = service.inspect(archive.inputStream())
        assertThat(preview.libraryCount).isEqualTo(1)

        // 同一份资料已在库里：MERGE 按 contentHash 跳过文件与记录。
        val duplicate = service.restore(archive.inputStream(), BackupRestoreMode.MERGE)
        assertThat(duplicate.libraryCount).isEqualTo(0)
        assertThat(database.libraryDao().getAll()).hasSize(1)

        // 清空本地资料后再 MERGE：生成新 ID，写入新路径，内容与提取文本一致。
        database.libraryDao().deleteAll()
        val restored = service.restore(archive.inputStream(), BackupRestoreMode.MERGE)

        assertThat(restored.libraryCount).isEqualTo(1)
        val merged = database.libraryDao().getAll().single()
        assertThat(merged.id).isNotEqualTo(document.id)
        assertThat(merged.contentHash)
            .isEqualTo(com.paperchat.data.library.LibraryRules.sha256("资料正文".toByteArray()))
        assertThat(relocatedText(merged.storedPath)).isEqualTo("资料正文")
        assertThat(merged.storedPath).isNotEqualTo(document.storedPath)
        assertThat(merged.extractedText).isEqualTo("提取的正文")
        assertThat(merged.useCount).isEqualTo(3)
        assertThat(merged.lastUsedAt).isEqualTo(20)
    }

    @Test
    fun librarySourceUrlRoundTripsAndMergeDeduplicatesByUrl() = runBlocking {
        val document = seedLibraryDocument(
            id = "doc1",
            format = "md",
            content = "网页正文",
            sourceUrl = "https://example.com/a",
        )
        val archive = export()

        // REPLACE：sourceUrl 原样恢复。
        database.libraryDao().deleteAll()
        libraryStore.clearAll()
        val replaced = service.restore(archive.inputStream(), BackupRestoreMode.REPLACE)
        assertThat(replaced.libraryCount).isEqualTo(1)
        assertThat(database.libraryDao().getAll().single().sourceUrl)
            .isEqualTo("https://example.com/a")

        // MERGE：同一 URL、不同正文哈希，仍按 URL 跳过，不产生第二条。
        database.libraryDao().deleteAll()
        libraryStore.clearAll()
        seedLibraryDocument(
            id = "local",
            format = "md",
            content = "不同正文",
            sourceUrl = "https://example.com/a",
        )
        val merged = service.restore(archive.inputStream(), BackupRestoreMode.MERGE)
        assertThat(merged.libraryCount).isEqualTo(0)
        assertThat(database.libraryDao().getAll()).hasSize(1)
        assertThat(File(document.storedPath).exists()).isFalse()
    }

    @Test
    fun replaceRestoreClearsLibraryAndKeepsOriginalIds() = runBlocking {
        seedConversation()
        val document = seedLibraryDocument("doc1", "pdf", content = "资料正文")
        val archive = export()

        database.libraryDao().deleteAll()
        libraryStore.clearAll()
        val other = seedLibraryDocument("other", "txt", content = "另一份")

        val result = service.restore(archive.inputStream(), BackupRestoreMode.REPLACE)

        assertThat(result.libraryCount).isEqualTo(1)
        val restored = database.libraryDao().getAll().single()
        assertThat(restored.id).isEqualTo(document.id)
        assertThat(relocatedText(restored.storedPath)).isEqualTo("资料正文")
        assertThat(restored.storedPath).isNotEqualTo(other.storedPath)
        // 旧资料文件在提交后被孤儿清理删除。
        assertThat(File(other.storedPath).exists()).isFalse()
    }

    @Test
    fun libraryFilesMissingOnDiskAreSkippedButMetadataKept() = runBlocking {
        seedConversation()
        val document = seedLibraryDocument("doc1", "pdf", content = "资料正文")
        File(document.storedPath).delete()

        val archive = export()
        val preview = service.inspect(archive.inputStream())

        assertThat(preview.libraryCount).isEqualTo(0)
        // 缺失的文件不自动删除记录：页面仍显示「文件丢失」，用户可手动删除。
        assertThat(database.libraryDao().getAll()).hasSize(1)
    }

    private fun relocatedText(path: String): String = File(path).readText()

    private fun seedLibraryDocument(
        id: String,
        format: String,
        content: String,
        sourceUrl: String? = null,
    ): com.paperchat.data.library.LibraryDocumentEntity = runBlocking {
        val file = libraryStore.newFile(id, format).apply { writeText(content) }
        val document = com.paperchat.data.library.LibraryDocumentEntity(
            id = id,
            displayName = "资料 $id",
            fileName = "$id.$format",
            mimeType = com.paperchat.data.library.LibraryRules.mimeTypeOf(format),
            format = format,
            sizeBytes = file.length(),
            contentHash = com.paperchat.data.library.LibraryRules.sha256(content.toByteArray()),
            storedPath = file.absolutePath,
            extractedText = "提取的正文",
            createdAt = 10,
            lastUsedAt = 20,
            useCount = 3,
            sourceUrl = sourceUrl,
        )
        database.libraryDao().insert(document)
        document
    }

    private suspend fun seedConversation() {
        val local = attachmentStore.newFile("c1", "txt").apply { writeText("original") }
        val send = attachmentStore.newFile("c1", "txt").apply { writeText("compressed") }
        database.withTransaction {
            database.backupDao().insertProviders(
                listOf(
                    ProviderEntity(
                        id = "p1",
                        name = "Provider",
                        protocol = "openai",
                        baseUrl = "https://example.com/v1",
                        isDefault = true,
                        createdAt = 1,
                        updatedAt = 1,
                    ),
                ),
            )
            database.backupDao().insertModels(
                listOf(
                    ModelEntity(
                        id = "m1",
                        providerId = "p1",
                        apiName = "model",
                        displayName = "Model",
                        enabled = true,
                        isDefault = true,
                        createdAt = 1,
                        updatedAt = 1,
                    ),
                ),
            )
            database.backupDao().insertExperts(
                listOf(ExpertEntity("expert1", "Expert", prompt = "Prompt", createdAt = 1, updatedAt = 1)),
            )
            database.backupDao().insertConversations(
                listOf(
                    ConversationEntity(
                        id = "c1",
                        title = "Conversation",
                        createdAt = 1,
                        updatedAt = 2,
                        providerId = "p1",
                        modelId = "m1",
                        expertId = "expert1",
                        activeLeafMessageId = "a1",
                        generationOverridesJson = "{\"temperature\":1.2,\"maxOutputTokens\":4321}",
                    ),
                ),
            )
            database.backupDao().insertMessages(
                listOf(
                    MessageEntity("u1", "c1", MessageRole.USER, "Question", createdAt = 1),
                    MessageEntity("a1", "c1", MessageRole.ASSISTANT, "Answer", createdAt = 2, parentId = "u1"),
                ),
            )
            database.backupDao().insertCitations(
                listOf(
                    CitationEntity(
                        id = "cit1",
                        messageId = "a1",
                        idx = 1,
                        title = "Source",
                        url = "https://example.com",
                        domain = null,
                        snippet = null,
                        provider = "deepseek",
                    ),
                ),
            )
            database.backupDao().insertAttachments(
                listOf(
                    AttachmentEntity(
                        id = "attachment1",
                        messageId = "u1",
                        kind = AttachmentKind.DOCUMENT,
                        fileName = "document.txt",
                        mimeType = "text/plain",
                        sizeBytes = 8,
                        localPath = local.absolutePath,
                        sendPath = send.absolutePath,
                        extractedText = "original",
                        createdAt = 1,
                    ),
                ),
            )
        }
    }

    private suspend fun export(): ByteArray = ByteArrayOutputStream().also { output ->
        service.exportTo(output)
    }.toByteArray()
}
