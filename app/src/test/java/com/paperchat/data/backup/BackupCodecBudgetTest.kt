package com.paperchat.data.backup

import com.google.common.truth.Truth.assertThat
import com.paperchat.data.ConversationEntity
import com.paperchat.data.MessageEntity
import com.paperchat.data.MessageRole
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files

/**
 * 恢复前会按设备剩余空间收紧 [BackupCodec.read] 的解压总量预算：超限必须在解压阶段直接拒绝，
 * 不能先把数据写到磁盘再失败。
 */
class BackupCodecBudgetTest {
    @Test
    fun rejectsArchiveWhoseDecompressedBytesExceedBudget() {
        val archive = minimalArchive()

        val error = assertThrows(BackupException::class.java) {
            BackupCodec.read(ByteArrayInputStream(archive), maxTotalBytes = 16)
        }

        assertThat(error.message).isEqualTo(BACKUP_TOO_LARGE_MESSAGE)
    }

    @Test
    fun rejectsAttachmentBytesThatExceedBudget() {
        val directory = Files.createTempDirectory("paperchat-backup-budget").toFile()
        val payloadBytes = 64 * 1024
        val attachment = File(directory, "payload.bin").apply { writeBytes(ByteArray(payloadBytes)) }
        val archive = ByteArrayOutputStream().also { output ->
            BackupCodec.write(
                output = output,
                data = BackupData(
                    conversations = listOf(
                        ConversationEntity(id = "c1", title = "论文", createdAt = 1, updatedAt = 1),
                    ),
                    messages = listOf(
                        MessageEntity("m1", "c1", MessageRole.USER, "问题", createdAt = 1),
                    ),
                    attachments = listOf(
                        BackupAttachment(
                            id = "a1",
                            messageId = "m1",
                            kind = "document",
                            fileName = "payload.bin",
                            mimeType = "application/octet-stream",
                            sizeBytes = payloadBytes.toLong(),
                            localEntry = "attachments/a1/local",
                            createdAt = 1,
                        ),
                    ),
                ),
                files = mapOf("attachments/a1/local" to attachment),
                appVersion = "test",
                databaseVersion = 23,
                exportedAt = 1,
            )
        }.toByteArray()

        // 16KB 足够装下元数据，但装不下 64KB 附件：超限点必须落在附件字节上。
        val error = assertThrows(BackupException::class.java) {
            BackupCodec.read(ByteArrayInputStream(archive), maxTotalBytes = 16 * 1024L)
        }

        assertThat(error.message).isEqualTo(BACKUP_TOO_LARGE_MESSAGE)
    }

    @Test
    fun acceptsArchiveWithinExplicitBudget() {
        val archive = minimalArchive()

        // 预算小于默认 2GB 但足够装下这份备份时仍然要能读出内容。
        val restored = BackupCodec.read(ByteArrayInputStream(archive), maxTotalBytes = 1_000_000L)

        assertThat(restored.manifest.formatVersion).isEqualTo(BackupCodec.FORMAT_VERSION)
        assertThat(restored.data.conversations).isEmpty()
    }

    private fun minimalArchive(): ByteArray = ByteArrayOutputStream().also { output ->
        BackupCodec.write(
            output = output,
            data = BackupData(),
            files = emptyMap(),
            appVersion = "test",
            databaseVersion = 23,
            exportedAt = 1,
        )
    }.toByteArray()
}
