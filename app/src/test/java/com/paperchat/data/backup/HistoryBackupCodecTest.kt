package com.paperchat.data.backup

import com.google.common.truth.Truth.assertThat
import com.paperchat.data.CitationEntity
import com.paperchat.data.CitationKind
import com.paperchat.data.ConversationEntity
import com.paperchat.data.MessageEntity
import com.paperchat.data.MessageRole
import com.paperchat.data.MessageStatus
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class HistoryBackupCodecTest {

    @Test
    fun v7RoundTripKeepsHistoryCitationsAndSettings() {
        val data = sampleData(
            settings = BackupSettings(
                historySearchEnabled = true,
                historySearchAcknowledged = true,
            ),
        )
        val output = ByteArrayOutputStream()

        BackupCodec.write(
            output = output,
            data = data,
            files = emptyMap(),
            appVersion = "test",
            databaseVersion = 21,
            exportedAt = 1,
        )
        val restored = BackupCodec.read(ByteArrayInputStream(output.toByteArray()))

        assertThat(restored.manifest.formatVersion).isEqualTo(8)
        assertThat(restored.data.settings.historySearchEnabled).isTrue()
        assertThat(restored.data.settings.historySearchAcknowledged).isTrue()

        val history = restored.data.citations.single { it.isHistory }
        assertThat(history.url).isEmpty()
        assertThat(history.domain).isNull()
        assertThat(history.provider).isEqualTo("history")
        assertThat(history.title).isEqualTo("Room 迁移")
        assertThat(history.sourceConversationId).isEqualTo("c1")
        assertThat(history.sourceMessageId).isEqualTo("a1")
        assertThat(history.kind).isEqualTo(CitationKind.HISTORY)
    }

    @Test
    fun v6BackupWithoutHistoryFieldsReadsWithDefaults() {
        val output = ByteArrayOutputStream()
        BackupCodec.write(
            output = output,
            data = sampleData(
                citations = listOf(
                    citation(
                        id = "web",
                        kind = CitationKind.WEB,
                        url = "https://example.com",
                        sourceConversationId = null,
                        sourceMessageId = null,
                    ),
                ),
                settings = BackupSettings(),
            ),
            files = emptyMap(),
            appVersion = "test",
            databaseVersion = 20,
            exportedAt = 1,
        )
        // 去掉 v7 才有的字段，模拟 v6 备份。
        val legacy = transformZip(output.toByteArray()) { name, bytes ->
            when (name) {
                "manifest.json" -> bytes.toString(Charsets.UTF_8)
                    .replace("\"formatVersion\":${BackupCodec.FORMAT_VERSION}", "\"formatVersion\":6")
                    .toByteArray(Charsets.UTF_8)

                "data.json" -> bytes.toString(Charsets.UTF_8)
                    .replace(",\"historySearchEnabled\":false", "")
                    .replace(",\"historySearchAcknowledged\":false", "")
                    .replace(",\"sourceConversationId\":null", "")
                    .replace(",\"sourceMessageId\":null", "")
                    .toByteArray(Charsets.UTF_8)

                else -> bytes
            }
        }

        val restored = BackupCodec.read(ByteArrayInputStream(legacy))

        assertThat(restored.manifest.formatVersion).isEqualTo(6)
        assertThat(restored.data.settings.historySearchEnabled).isFalse()
        assertThat(restored.data.settings.historySearchAcknowledged).isFalse()
        assertThat(restored.data.citations.single().isHistory).isFalse()
        assertThat(restored.data.citations.single().sourceConversationId).isNull()
        assertThat(restored.data.citations.single().sourceMessageId).isNull()
    }

    @Test
    fun historyCitationAllowsEmptyUrlAndMissingSourceIds() {
        val output = ByteArrayOutputStream()
        BackupCodec.write(
            output = output,
            data = sampleData(
                citations = listOf(
                    citation(
                        id = "history",
                        kind = CitationKind.HISTORY,
                        url = "",
                        sourceConversationId = null,
                        sourceMessageId = null,
                    ),
                ),
            ),
            files = emptyMap(),
            appVersion = "test",
            databaseVersion = 21,
            exportedAt = 1,
        )

        val restored = BackupCodec.read(ByteArrayInputStream(output.toByteArray()))

        assertThat(restored.data.citations.single().isHistory).isTrue()
        assertThat(restored.data.citations.single().url).isEmpty()
    }

    @Test
    fun webCitationWithoutUrlIsRejected() {
        val error = assertThrows(BackupException::class.java) {
            BackupCodec.write(
                output = ByteArrayOutputStream(),
                data = sampleData(
                    citations = listOf(
                        citation(id = "web", kind = CitationKind.WEB, url = ""),
                    ),
                ),
                files = emptyMap(),
                appVersion = "test",
                databaseVersion = 21,
                exportedAt = 1,
            )
        }

        assertThat(error.message).contains("备份来源缺少链接")
    }

    private fun sampleData(
        citations: List<CitationEntity> = listOf(citation(id = "history-1")),
        settings: BackupSettings = BackupSettings(),
    ) = BackupData(
        conversations = listOf(
            ConversationEntity(
                id = "c2",
                title = "新会话",
                createdAt = 10,
                updatedAt = 20,
                activeLeafMessageId = "a-new",
            ),
            ConversationEntity(
                id = "c1",
                title = "Room 迁移",
                createdAt = 1,
                updatedAt = 2,
                activeLeafMessageId = "a1",
            ),
        ),
        messages = listOf(
            MessageEntity(
                id = "u-new",
                conversationId = "c2",
                role = MessageRole.USER,
                content = "上次的结论？",
                createdAt = 30,
            ),
            MessageEntity(
                id = "a-new",
                conversationId = "c2",
                role = MessageRole.ASSISTANT,
                content = "见 [h1]。",
                createdAt = 31,
                parentId = "u-new",
            ),
            MessageEntity(
                id = "u1",
                conversationId = "c1",
                role = MessageRole.USER,
                content = "Room 迁移怎么做",
                createdAt = 3,
            ),
            MessageEntity(
                id = "a1",
                conversationId = "c1",
                role = MessageRole.ASSISTANT,
                content = "用自动迁移",
                createdAt = 4,
                parentId = "u1",
                status = MessageStatus.COMPLETED,
            ),
        ),
        citations = citations.map { it.copy(messageId = "a-new") },
        settings = settings,
    )

    private fun citation(
        id: String,
        kind: String = CitationKind.HISTORY,
        url: String = "",
        sourceConversationId: String? = "c1",
        sourceMessageId: String? = "a1",
    ) = CitationEntity(
        id = id,
        messageId = "a-new",
        idx = 1,
        title = "Room 迁移",
        url = url,
        domain = null,
        snippet = "助手 · 2026-11-08 09:12\n…片段…",
        provider = if (kind == CitationKind.HISTORY) "history" else "deepseek",
        kind = kind,
        sourceConversationId = sourceConversationId,
        sourceMessageId = sourceMessageId,
    )

    private fun transformZip(
        archive: ByteArray,
        transform: (name: String, bytes: ByteArray) -> ByteArray,
    ): ByteArray {
        val output = ByteArrayOutputStream()
        ZipInputStream(ByteArrayInputStream(archive)).use { input ->
            ZipOutputStream(output).use { zip ->
                while (true) {
                    val entry = input.nextEntry ?: break
                    val bytes = input.readBytes()
                    zip.putNextEntry(ZipEntry(entry.name))
                    zip.write(transform(entry.name, bytes))
                    zip.closeEntry()
                }
            }
        }
        return output.toByteArray()
    }
}
