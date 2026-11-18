package com.paperchat.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.util.zip.ZipInputStream

class ConversationBundleTest {

    private val conversation = ConversationEntity(
        id = "conversation",
        title = "论文精读",
        createdAt = 1_000,
        updatedAt = 2_000,
    )

    @Test
    fun linksAttachmentsInActiveMessageOrderAndSkipsMissingFiles() {
        val messages = listOf(
            MessageEntity(
                id = "user",
                conversationId = conversation.id,
                role = MessageRole.USER,
                content = "看图",
                createdAt = 1_000,
            ),
            MessageEntity(
                id = "assistant",
                conversationId = conversation.id,
                role = MessageRole.ASSISTANT,
                content = "收到",
                createdAt = 2_000,
            ),
        )
        val attachments = listOf(
            AttachmentEntity(
                id = "document",
                messageId = "assistant",
                kind = AttachmentKind.DOCUMENT,
                fileName = "论文 最终.pdf",
                mimeType = "application/pdf",
                sizeBytes = 20,
                localPath = "/tmp/paper.pdf",
                sortOrder = 1,
                createdAt = 2_000,
            ),
            AttachmentEntity(
                id = "image",
                messageId = "user",
                kind = AttachmentKind.IMAGE,
                fileName = "照片.jpg",
                mimeType = "image/jpeg",
                sizeBytes = 10,
                localPath = "/tmp/photo.jpg",
                sortOrder = 0,
                createdAt = 1_000,
            ),
            AttachmentEntity(
                id = "other-branch",
                messageId = "not-in-path",
                kind = AttachmentKind.IMAGE,
                fileName = "旧分支.jpg",
                mimeType = "image/jpeg",
                sizeBytes = 10,
                localPath = "/tmp/old.jpg",
                createdAt = 1_000,
            ),
        )

        val bundle = ConversationBundleBuilder.build(
            conversation = conversation,
            messages = messages,
            citations = emptyList(),
            attachments = attachments,
            exportedAt = 0,
        )

        assertEquals("论文精读.zip", bundle.fileName)
        assertEquals(
            listOf("attachments/001-照片.jpg", "attachments/002-论文_最终.pdf"),
            bundle.files.map { it.entryName },
        )
        assertTrue(bundle.markdown.contains("![照片.jpg](attachments/001-照片.jpg)"))
        assertTrue(bundle.markdown.contains("- [论文 最终.pdf](attachments/002-论文_最终.pdf)"))
        assertFalse(bundle.markdown.contains("旧分支"))
    }

    @Test
    fun addsExtensionWhenAttachmentNameHasNone() {
        val attachment = AttachmentEntity(
            id = "scan",
            messageId = "user",
            kind = AttachmentKind.DOCUMENT,
            fileName = "扫描件",
            mimeType = "application/pdf",
            sizeBytes = 10,
            localPath = "/tmp/scan.pdf",
            createdAt = 1_000,
        )

        val entries = ConversationBundleBuilder.linkEntries(listOf(attachment))

        assertEquals("attachments/001-扫描件.pdf", entries["scan"])
    }

    @Test
    fun sanitizesMarkdownHostileAttachmentNames() {
        val message = MessageEntity(
            id = "user",
            conversationId = conversation.id,
            role = MessageRole.USER,
            content = "看图",
            createdAt = 1_000,
        )
        val attachment = AttachmentEntity(
            id = "weird",
            messageId = "user",
            kind = AttachmentKind.IMAGE,
            fileName = "图(1)[终].jpg",
            mimeType = "image/jpeg",
            sizeBytes = 10,
            localPath = "/tmp/weird.jpg",
            createdAt = 1_000,
        )

        val bundle = ConversationBundleBuilder.build(
            conversation = conversation,
            messages = listOf(message),
            citations = emptyList(),
            attachments = listOf(attachment),
            exportedAt = 0,
        )

        assertEquals("attachments/001-图_1__终_.jpg", bundle.files.single().entryName)
        assertTrue(
            bundle.markdown.contains(
                "![图(1)［终］.jpg](attachments/001-图_1__终_.jpg)",
            ),
        )
    }

    @Test
    fun writerPacksMarkdownAndAttachmentFiles() {
        val directory = Files.createTempDirectory("paperchat-bundle").toFile()
        try {
            val photo = directory.resolve("photo.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            val bundle = ConversationBundle(
                fileName = "论文精读.zip",
                markdown = "# 论文精读\n",
                files = listOf(
                    ConversationBundleFile("attachments/001-photo.jpg", photo.absolutePath),
                    ConversationBundleFile("attachments/002-missing.jpg", "/does/not/exist.jpg"),
                ),
            )
            val output = ByteArrayOutputStream()

            ConversationBundleWriter.write(output, bundle)

            val entries = readEntries(output.toByteArray())
            assertEquals("# 论文精读\n", entries[ConversationBundleWriter.MARKDOWN_ENTRY]?.toString(Charsets.UTF_8))
            assertArrayEquals(byteArrayOf(1, 2, 3), entries["attachments/001-photo.jpg"])
            assertFalse(entries.containsKey("attachments/002-missing.jpg"))
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun writerPacksExtraMapImageEntries() {
        val bundle = ConversationBundle(
            fileName = "论文精读.zip",
            markdown = "# 论文精读\n",
            files = emptyList(),
            extraFiles = listOf(
                ConversationBundleFileBytes(
                    entryName = "maps/001-西湖.jpg",
                    bytes = byteArrayOf(9, 8, 7),
                ),
            ),
        )
        val output = ByteArrayOutputStream()

        ConversationBundleWriter.write(output, bundle)

        val entries = readEntries(output.toByteArray())
        assertArrayEquals(byteArrayOf(9, 8, 7), entries["maps/001-西湖.jpg"])
        assertEquals("# 论文精读\n", entries[ConversationBundleWriter.MARKDOWN_ENTRY]?.toString(Charsets.UTF_8))
    }

    @Test
    fun builderLinksMapImagesIntoMarkdownAndExtraFiles() {
        val message = MessageEntity(
            id = "assistant",
            conversationId = conversation.id,
            role = MessageRole.ASSISTANT,
            content = "推荐西湖。",
            createdAt = 1_000,
        )
        val citation = CitationEntity(
            id = "place",
            messageId = "assistant",
            idx = 1,
            title = "西湖",
            url = "https://uri.amap.com/marker?position=120.14,30.25",
            domain = null,
            snippet = null,
            provider = "amap",
            kind = CitationKind.PLACE,
            latitude = 30.25,
            longitude = 120.14,
        )

        val bundle = ConversationBundleBuilder.build(
            conversation = conversation,
            messages = listOf(message),
            citations = listOf(citation),
            mapImages = listOf(
                MapExportImage(
                    citationId = "place",
                    entryName = "maps/001-西湖.jpg",
                    bytes = byteArrayOf(1, 2),
                ),
            ),
            exportedAt = 0,
        )

        assertTrue(bundle.markdown.contains("![西湖](maps/001-西湖.jpg)"))
        assertEquals(
            listOf("maps/001-西湖.jpg"),
            bundle.extraFiles.map { it.entryName },
        )
        assertArrayEquals(byteArrayOf(1, 2), bundle.extraFiles.single().bytes)
        // 附件条目与地图图片互不影响
        assertTrue(bundle.files.isEmpty())
    }

    @Test
    fun keepsCitationsTextOnlyWhenMapImagesMissing() {
        val message = MessageEntity(
            id = "assistant",
            conversationId = conversation.id,
            role = MessageRole.ASSISTANT,
            content = "推荐西湖。",
            createdAt = 1_000,
        )
        val citation = CitationEntity(
            id = "place",
            messageId = "assistant",
            idx = 1,
            title = "西湖",
            url = "https://uri.amap.com/marker?position=120.14,30.25",
            domain = null,
            snippet = null,
            provider = "amap",
            kind = CitationKind.PLACE,
            latitude = 30.25,
            longitude = 120.14,
        )

        val bundle = ConversationBundleBuilder.build(
            conversation = conversation,
            messages = listOf(message),
            citations = listOf(citation),
            exportedAt = 0,
        )

        assertTrue(bundle.markdown.contains("[西湖](https://uri.amap.com/marker?position=120.14,30.25)"))
        assertFalse(bundle.markdown.contains("!["))
        assertTrue(bundle.extraFiles.isEmpty())
    }

    private fun readEntries(bytes: ByteArray): Map<String, ByteArray> {
        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entries[entry.name] = zip.readBytes()
            }
        }
        return entries
    }
}
