package com.paperchat.data.backup

import com.google.common.truth.Truth.assertThat
import com.paperchat.data.CitationEntity
import com.paperchat.data.ClarificationEntity
import com.paperchat.data.ConversationEntity
import com.paperchat.data.ExpertEntity
import com.paperchat.data.MessageEntity
import com.paperchat.data.MessageRole
import com.paperchat.data.ModelEntity
import com.paperchat.data.ProviderEntity
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class BackupCodecTest {
    @Test
    fun roundTripPreservesEntitiesAndAttachmentBytes() {
        val directory = Files.createTempDirectory("paperchat-backup-test").toFile()
        val attachment = File(directory, "photo.jpg").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val data = sampleData()
        val output = ByteArrayOutputStream()

        BackupCodec.write(
            output = output,
            data = data,
            files = mapOf("attachments/a1/local" to attachment),
            appVersion = "1.2.3",
            databaseVersion = 7,
            exportedAt = 1234,
        )
        val restoredFiles = mutableMapOf<String, ByteArray>()
        val restored = BackupCodec.read(ByteArrayInputStream(output.toByteArray())) { entry, input ->
            restoredFiles[entry] = input.readBytes()
        }

        assertThat(restored.manifest.appVersion).isEqualTo("1.2.3")
        assertThat(restored.manifest.conversationCount).isEqualTo(1)
        assertThat(restored.data.conversations.single().title).isEqualTo("论文")
        assertThat(restored.data.messages).hasSize(2)
        assertThat(restored.data.citations.single().url).isEqualTo("https://example.com")
        assertThat(restoredFiles["attachments/a1/local"]).isEqualTo(byteArrayOf(1, 2, 3, 4))
        assertThat(restored.data.settings.searchCount).isEqualTo(7)
        val entries = unzip(output.toByteArray())
        assertThat(entries.getValue("data.json").toString(Charsets.UTF_8)).doesNotContain("/tmp/")
    }

    @Test
    fun roundTripPreservesClarificationRecords() {
        val clarification = ClarificationEntity(
            id = "cl1",
            conversationId = "c1",
            messageId = "u1",
            sourceText = "帮我做个训练计划",
            reason = "缺少约束",
            questionsJson = "[]",
            answersJson = "{}",
            answersText = "训练目标？ —— 增肌",
            status = "ANSWERED",
            providerId = "p1",
            modelId = "model1",
            createdAt = 3,
            updatedAt = 4,
        )
        val output = ByteArrayOutputStream()

        BackupCodec.write(
            output = output,
            data = sampleData().copy(
                clarifications = listOf(clarification),
                attachments = emptyList(),
            ),
            files = emptyMap(),
            appVersion = "1.2.3",
            databaseVersion = 12,
            exportedAt = 1234,
        )
        val restored = BackupCodec.read(ByteArrayInputStream(output.toByteArray()))

        assertThat(restored.manifest.formatVersion).isEqualTo(8)
        assertThat(restored.manifest.clarificationCount).isEqualTo(1)
        assertThat(restored.data.clarifications.single().answersText)
            .isEqualTo("训练目标？ —— 增肌")
    }

    @Test
    fun roundTripPreservesExcerpts() {
        val excerpt = com.paperchat.data.ExcerptEntity(
            id = "ex1",
            text = "注意力是稀缺资源",
            note = "关于写作",
            dedupeKey = com.paperchat.data.ExcerptRules.dedupeKey("u1", "注意力是稀缺资源"),
            conversationId = "c1",
            messageId = "u1",
            sourceTitle = "论文",
            sourceRole = MessageRole.USER,
            createdAt = 5,
            updatedAt = 6,
        )
        val output = ByteArrayOutputStream()

        BackupCodec.write(
            output = output,
            data = sampleData().copy(excerpts = listOf(excerpt), attachments = emptyList()),
            files = emptyMap(),
            appVersion = "1.2.3",
            databaseVersion = 18,
            exportedAt = 1234,
        )
        val restored = BackupCodec.read(ByteArrayInputStream(output.toByteArray()))

        assertThat(restored.manifest.excerptCount).isEqualTo(1)
        assertThat(restored.data.excerpts).containsExactly(excerpt)
    }

    @Test
    fun rejectsExcerptWithInvalidFieldsOrDuplicateKeys() {
        val valid = com.paperchat.data.ExcerptEntity(
            id = "ex1",
            text = "注意力是稀缺资源",
            dedupeKey = com.paperchat.data.ExcerptRules.dedupeKey("u1", "注意力是稀缺资源"),
            conversationId = "c1",
            messageId = "u1",
            sourceTitle = "论文",
            createdAt = 5,
            updatedAt = 5,
        )
        val invalid = listOf(
            valid.copy(text = " "),
            valid.copy(text = "字".repeat(com.paperchat.data.ExcerptRules.MAX_TEXT_LENGTH + 1)),
            valid.copy(note = "字".repeat(com.paperchat.data.ExcerptRules.MAX_NOTE_LENGTH + 1)),
            valid.copy(sourceTitle = ""),
            valid.copy(sourceTitle = "字".repeat(com.paperchat.data.ExcerptRules.MAX_SOURCE_TITLE_LENGTH + 1)),
            valid.copy(createdAt = 0),
            valid.copy(dedupeKey = " "),
            valid.copy(id = "ex2"),
        )
        invalid.forEach { excerpt ->
            val data = sampleData().copy(excerpts = listOf(excerpt))
            assertThrows(BackupException::class.java) {
                BackupCodec.write(ByteArrayOutputStream(), data, emptyMap(), "1", 18, 1)
            }
        }
    }

    @Test
    fun rejectsExcerptCountMismatch() {
        val excerpt = com.paperchat.data.ExcerptEntity(
            id = "ex1",
            text = "注意力是稀缺资源",
            dedupeKey = com.paperchat.data.ExcerptRules.dedupeKey("u1", "注意力是稀缺资源"),
            conversationId = "c1",
            messageId = "u1",
            sourceTitle = "论文",
            createdAt = 5,
            updatedAt = 5,
        )
        val archive = ByteArrayOutputStream().also { output ->
            BackupCodec.write(
                output,
                sampleData().copy(excerpts = listOf(excerpt), attachments = emptyList()),
                emptyMap(),
                "1",
                18,
                1,
            )
        }.toByteArray()
        val tampered = transformZip(archive) { name, bytes ->
            if (name == "manifest.json") {
                bytes.toString(Charsets.UTF_8)
                    .replace("\"excerptCount\":1", "\"excerptCount\":0")
                    .toByteArray(Charsets.UTF_8)
            } else {
                bytes
            }
        }

        val error = assertThrows(BackupException::class.java) {
            BackupCodec.read(ByteArrayInputStream(tampered))
        }
        assertThat(error.message).contains("计数不一致")
    }

    @Test
    fun acceptsVersion2BackupWithoutExcerpts() {
        val archive = transformZip(validArchive()) { name, bytes ->
            when (name) {
                "manifest.json" -> bytes.toString(Charsets.UTF_8)
                    .replace("\"formatVersion\":${BackupCodec.FORMAT_VERSION}", "\"formatVersion\":2")
                    .replace(",\"excerptCount\":0", "")
                    .replace(",\"libraryCount\":0", "")
                    .toByteArray(Charsets.UTF_8)

                "data.json" -> bytes.toString(Charsets.UTF_8)
                    .replace("\"excerpts\":[],", "")
                    .replace("\"libraryDocuments\":[],", "")
                    .toByteArray(Charsets.UTF_8)

                else -> bytes
            }
        }

        val restored = BackupCodec.read(ByteArrayInputStream(archive))

        assertThat(restored.manifest.formatVersion).isEqualTo(2)
        assertThat(restored.data.excerpts).isEmpty()
        assertThat(restored.data.libraryDocuments).isEmpty()
    }

    @Test
    fun acceptsVersion3BackupWithoutLibraryDocuments() {
        val archive = transformZip(validArchive()) { name, bytes ->
            when (name) {
                "manifest.json" -> bytes.toString(Charsets.UTF_8)
                    .replace("\"formatVersion\":${BackupCodec.FORMAT_VERSION}", "\"formatVersion\":3")
                    .replace(",\"libraryCount\":0", "")
                    .toByteArray(Charsets.UTF_8)

                "data.json" -> bytes.toString(Charsets.UTF_8)
                    .replace("\"libraryDocuments\":[],", "")
                    .toByteArray(Charsets.UTF_8)

                else -> bytes
            }
        }

        val restored = BackupCodec.read(ByteArrayInputStream(archive))

        assertThat(restored.manifest.formatVersion).isEqualTo(3)
        assertThat(restored.data.libraryDocuments).isEmpty()
        assertThat(restored.data.attachments).hasSize(1)
    }

    @Test
    fun acceptsVersion1BackupWithoutClarifications() {
        val archive = transformZip(validArchive()) { name, bytes ->
            if (name == "manifest.json") {
                bytes.toString(Charsets.UTF_8)
                    .replace("\"formatVersion\":${BackupCodec.FORMAT_VERSION}", "\"formatVersion\":1")
                    .replace(",\"clarificationCount\":0", "")
                    .replace(",\"excerptCount\":0", "")
                    .replace(",\"libraryCount\":0", "")
                    .toByteArray(Charsets.UTF_8)
            } else {
                bytes
            }
        }

        val restored = BackupCodec.read(ByteArrayInputStream(archive))

        assertThat(restored.manifest.formatVersion).isEqualTo(1)
        assertThat(restored.data.clarifications).isEmpty()
        assertThat(restored.data.excerpts).isEmpty()
        assertThat(restored.data.libraryDocuments).isEmpty()
    }

    @Test
    fun rejectsChecksumMismatch() {
        val archive = validArchive()
        val corrupted = transformZip(archive) { name, bytes ->
            if (name == "attachments/a1/local") byteArrayOf(9, 9, 9) else bytes
        }

        assertThrows(BackupException::class.java) {
            BackupCodec.read(ByteArrayInputStream(corrupted))
        }
    }

    @Test
    fun rejectsUnsupportedFormatVersion() {
        val archive = transformZip(validArchive()) { name, bytes ->
            if (name == "manifest.json") {
                bytes.toString(Charsets.UTF_8).replace("\"formatVersion\":${BackupCodec.FORMAT_VERSION}", "\"formatVersion\":99")
                    .toByteArray(Charsets.UTF_8)
            } else {
                bytes
            }
        }

        val error = assertThrows(BackupException::class.java) {
            BackupCodec.read(ByteArrayInputStream(archive))
        }
        assertThat(error.message).contains("不支持的备份格式版本")
    }

    @Test
    fun rejectsDuplicateAndUnsafeEntries() {
        val duplicate = ByteArrayOutputStream()
        ZipOutputStream(duplicate).use { zip ->
            zip.putNextEntry(ZipEntry("attachments/a1/local"))
            zip.write(1)
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("attachments/a1/other"))
            zip.write(2)
            zip.closeEntry()
        }
        val duplicatedName = duplicate.toByteArray().toString(Charsets.ISO_8859_1)
            .replace("attachments/a1/other", "attachments/a1/local")
            .toByteArray(Charsets.ISO_8859_1)
        assertThrows(BackupException::class.java) {
            BackupCodec.read(ByteArrayInputStream(duplicatedName))
        }

        val unsafe = ByteArrayOutputStream()
        ZipOutputStream(unsafe).use { zip ->
            zip.putNextEntry(ZipEntry("../outside"))
            zip.write(1)
            zip.closeEntry()
        }
        assertThrows(BackupException::class.java) {
            BackupCodec.read(ByteArrayInputStream(unsafe.toByteArray()))
        }
    }

    @Test
    fun rejectsBrokenEntityAndFileReferences() {
        val broken = sampleData().copy(
            messages = sampleData().messages.map { it.copy(conversationId = "missing") },
        )
        assertThrows(BackupException::class.java) {
            BackupCodec.write(
                ByteArrayOutputStream(),
                broken,
                emptyMap(),
                "1",
                7,
                1,
            )
        }
        assertThrows(BackupException::class.java) {
            BackupCodec.write(
                ByteArrayOutputStream(),
                sampleData(),
                emptyMap(),
                "1",
                7,
                1,
            )
        }
    }

    @Test
    fun legacyLinearBackupBuildsParentChainAndRejectsCycles() {
        val legacy = sampleData().copy(
            conversations = sampleData().conversations.map { it.copy(activeLeafMessageId = null) },
            messages = sampleData().messages.map { it.copy(parentId = null) },
        )

        val normalized = legacy.withLinearBranchFallback()

        assertThat(normalized.messages[0].parentId).isNull()
        assertThat(normalized.messages[1].parentId).isEqualTo("u1")
        assertThat(normalized.conversations.single().activeLeafMessageId).isEqualTo("m1")

        val cyclic = normalized.copy(
            messages = normalized.messages.map { it.copy(parentId = "m1") },
        )
        assertThrows(BackupException::class.java) {
            BackupCodec.write(ByteArrayOutputStream(), cyclic, emptyMap(), "1", 8, 1)
        }
    }

    @Test
    fun validatesLongLinearMessageChain() {
        val messages = (0 until 2_000).map { index ->
            MessageEntity(
                id = "m$index",
                conversationId = "c1",
                role = if (index % 2 == 0) MessageRole.USER else MessageRole.ASSISTANT,
                content = "message-$index",
                createdAt = index.toLong(),
                parentId = if (index == 0) null else "m${index - 1}",
            )
        }
        val data = sampleData().copy(
            conversations = sampleData().conversations.map {
                it.copy(activeLeafMessageId = messages.last().id)
            },
            messages = messages,
            citations = emptyList(),
            attachments = emptyList(),
        )
        val output = ByteArrayOutputStream()

        BackupCodec.write(output, data, emptyMap(), "1", 11, 1)
        val restored = BackupCodec.read(ByteArrayInputStream(output.toByteArray()))

        assertThat(restored.data.messages).hasSize(2_000)
        assertThat(restored.data.messages.last().parentId).isEqualTo("m1998")
    }

    @Test
    fun roundTripPreservesLibraryDocuments() {
        val directory = Files.createTempDirectory("paperchat-backup-library").toFile()
        val attachment = File(directory, "document.txt").apply { writeText("attachment") }
        val libraryFile = File(directory, "paper.pdf").apply { writeBytes(byteArrayOf(5, 6, 7)) }
        val document = sampleLibraryDocument()
        val output = ByteArrayOutputStream()

        BackupCodec.write(
            output = output,
            data = sampleData().copy(libraryDocuments = listOf(document)),
            files = mapOf(
                "attachments/a1/local" to attachment,
                "library/doc1/original.pdf" to libraryFile,
            ),
            appVersion = "1.2.3",
            databaseVersion = 20,
            exportedAt = 1234,
        )
        val restoredFiles = mutableMapOf<String, ByteArray>()
        val restored = BackupCodec.read(ByteArrayInputStream(output.toByteArray())) { entry, input ->
            restoredFiles[entry] = input.readBytes()
        }

        assertThat(restored.manifest.formatVersion).isEqualTo(8)
        assertThat(restored.manifest.libraryCount).isEqualTo(1)
        assertThat(restored.data.libraryDocuments.single()).isEqualTo(document)
        assertThat(restoredFiles["library/doc1/original.pdf"]).isEqualTo(byteArrayOf(5, 6, 7))
        assertThat(unzip(output.toByteArray())).containsKey("library/doc1/original.pdf")
    }

    @Test
    fun rejectsLibraryDocumentWithInvalidHash() {
        listOf(
            sampleLibraryDocument().copy(contentHash = "not-a-hash"),
            sampleLibraryDocument().copy(contentHash = "a".repeat(63)),
            sampleLibraryDocument().copy(displayName = " "),
            sampleLibraryDocument().copy(fileName = " "),
            sampleLibraryDocument().copy(format = "png"),
            sampleLibraryDocument().copy(sizeBytes = 0),
            sampleLibraryDocument().copy(createdAt = 0),
            sampleLibraryDocument().copy(useCount = -1),
            sampleLibraryDocument().copy(extractedText = " "),
            sampleLibraryDocument().copy(
                extractedText = "字".repeat(
                    com.paperchat.data.library.LibraryRules.MAX_TEXT_CHARS + 1,
                ),
            ),
            sampleLibraryDocument().copy(entry = "attachments/doc1/original.pdf"),
            sampleLibraryDocument().copy(entry = "../library/doc1/original.pdf"),
            sampleLibraryDocument().copy(id = " "),
        ).forEach { document ->
            val directory = Files.createTempDirectory("paperchat-backup-bad-library").toFile()
            val attachment = File(directory, "document.txt").apply { writeText("attachment") }
            val libraryFile = File(directory, "paper.pdf").apply { writeBytes(byteArrayOf(5)) }
            assertThrows(BackupException::class.java) {
                BackupCodec.write(
                    ByteArrayOutputStream(),
                    sampleData().copy(libraryDocuments = listOf(document)),
                    mapOf(
                        "attachments/a1/local" to attachment,
                        document.entry to libraryFile,
                    ),
                    "1",
                    20,
                    1,
                )
            }
        }
    }

    @Test
    fun rejectsDuplicateLibraryHashOrEntry() {
        val first = sampleLibraryDocument()
        val duplicateHash = sampleLibraryDocument()
            .copy(id = "doc2", entry = "library/doc2/original.pdf")
        val duplicateEntry = sampleLibraryDocument()
            .copy(id = "doc3", contentHash = "b".repeat(64))
        listOf(
            listOf(first, duplicateHash),
            listOf(first, duplicateEntry),
        ).forEach { documents ->
            val directory = Files.createTempDirectory("paperchat-backup-dup-library").toFile()
            val attachment = File(directory, "document.txt").apply { writeText("attachment") }
            assertThrows(BackupException::class.java) {
                BackupCodec.write(
                    ByteArrayOutputStream(),
                    sampleData().copy(libraryDocuments = documents),
                    mapOf(
                        "attachments/a1/local" to attachment,
                        "library/doc1/original.pdf" to File(directory, "a.pdf").apply { writeBytes(byteArrayOf(1)) },
                        "library/doc2/original.pdf" to File(directory, "b.pdf").apply { writeBytes(byteArrayOf(2)) },
                    ),
                    "1",
                    20,
                    1,
                )
            }
        }
    }

    @Test
    fun rejectsLibraryCountMismatchAndChecksumMismatch() {
        val directory = Files.createTempDirectory("paperchat-backup-library-tamper").toFile()
        val attachment = File(directory, "document.txt").apply { writeText("attachment") }
        val libraryFile = File(directory, "paper.pdf").apply { writeBytes(byteArrayOf(5, 6, 7)) }
        val archive = ByteArrayOutputStream().also { output ->
            BackupCodec.write(
                output,
                sampleData().copy(libraryDocuments = listOf(sampleLibraryDocument())),
                mapOf(
                    "attachments/a1/local" to attachment,
                    "library/doc1/original.pdf" to libraryFile,
                ),
                "1",
                20,
                1,
            )
        }.toByteArray()

        val countMismatch = transformZip(archive) { name, bytes ->
            if (name == "manifest.json") {
                bytes.toString(Charsets.UTF_8)
                    .replace("\"libraryCount\":1", "\"libraryCount\":0")
                    .toByteArray(Charsets.UTF_8)
            } else {
                bytes
            }
        }
        val countError = assertThrows(BackupException::class.java) {
            BackupCodec.read(ByteArrayInputStream(countMismatch))
        }
        assertThat(countError.message).contains("计数不一致")

        val checksumMismatch = transformZip(archive) { name, bytes ->
            if (name == "library/doc1/original.pdf") byteArrayOf(9, 9, 9) else bytes
        }
        val checksumError = assertThrows(BackupException::class.java) {
            BackupCodec.read(ByteArrayInputStream(checksumMismatch))
        }
        assertThat(checksumError.message).contains("附件校验失败")
    }

    @Test
    fun rejectsLibraryFileThatIsNotListedInManifest() {
        val directory = Files.createTempDirectory("paperchat-backup-library-missing").toFile()
        val attachment = File(directory, "document.txt").apply { writeText("attachment") }
        // 数据引用了资料文件，但 files 里没有它：清单与数据引用不一致。
        assertThrows(BackupException::class.java) {
            BackupCodec.write(
                ByteArrayOutputStream(),
                sampleData().copy(libraryDocuments = listOf(sampleLibraryDocument())),
                mapOf("attachments/a1/local" to attachment),
                "1",
                20,
                1,
            )
        }
    }

    private fun sampleLibraryDocument() = BackupLibraryDocument(
        id = "doc1",
        displayName = "论文甲",
        fileName = "论文甲.pdf",
        mimeType = "application/pdf",
        format = "pdf",
        sizeBytes = 3,
        contentHash = "a".repeat(64),
        entry = "library/doc1/original.pdf",
        extractedText = "正文内容",
        textTruncated = false,
        pageCount = 3,
        createdAt = 10,
        lastUsedAt = 20,
        useCount = 2,
        sourceUrl = "https://example.com/paper",
    )

    private fun validArchive(): ByteArray {
        val directory = Files.createTempDirectory("paperchat-backup-valid").toFile()
        val attachment = File(directory, "document.txt").apply { writeText("attachment") }
        return ByteArrayOutputStream().also { output ->
            BackupCodec.write(output, sampleData(), mapOf("attachments/a1/local" to attachment), "1", 7, 1)
        }.toByteArray()
    }

    private fun sampleData(): BackupData {
        val provider = ProviderEntity(
            id = "p1",
            name = "Provider",
            protocol = "openai",
            baseUrl = "https://example.com/v1",
            isDefault = true,
            createdAt = 1,
            updatedAt = 1,
        )
        val model = ModelEntity(
            id = "model1",
            providerId = provider.id,
            apiName = "model",
            displayName = "Model",
            enabled = true,
            isDefault = true,
            createdAt = 1,
            updatedAt = 1,
        )
        val expert = ExpertEntity(
            id = "expert1",
            name = "Expert",
            prompt = "Prompt",
            createdAt = 1,
            updatedAt = 1,
        )
        return BackupData(
            conversations = listOf(
                ConversationEntity(
                    id = "c1",
                    title = "论文",
                    createdAt = 1,
                    updatedAt = 2,
                    providerId = provider.id,
                    modelId = model.id,
                    expertId = expert.id,
                    activeLeafMessageId = "m1",
                ),
            ),
            messages = listOf(
                MessageEntity("u1", "c1", MessageRole.USER, "Question", createdAt = 1),
                MessageEntity("m1", "c1", MessageRole.ASSISTANT, "Answer", createdAt = 2, parentId = "u1"),
            ),
            citations = listOf(
                CitationEntity("cit1", "m1", 1, "Source", "https://example.com", null, null, "deepseek"),
            ),
            attachments = listOf(
                BackupAttachment(
                    id = "a1",
                    messageId = "u1",
                    kind = "document",
                    fileName = "document.txt",
                    mimeType = "text/plain",
                    sizeBytes = 10,
                    localEntry = "attachments/a1/local",
                    createdAt = 1,
                ),
            ),
            providers = listOf(provider),
            models = listOf(model),
            experts = listOf(expert),
            settings = BackupSettings(searchCount = 7),
        )
    }

    private fun unzip(archive: ByteArray): Map<String, ByteArray> {
        val result = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(archive)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                result[entry.name] = zip.readBytes()
            }
        }
        return result
    }

    private fun transformZip(
        archive: ByteArray,
        transform: (name: String, bytes: ByteArray) -> ByteArray,
    ): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            unzip(archive).forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(transform(name, bytes))
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }
}
