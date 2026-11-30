package com.paperchat.data.backup

import com.paperchat.data.ConversationEntity
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayOutputStream

class BackupCodecPathTest {
    @Test
    fun rejectsConversationIdThatEscapesAttachmentDirectory() {
        val data = BackupData(
            conversations = listOf(
                ConversationEntity(
                    id = "../../shared_prefs/payload",
                    title = "x",
                    createdAt = 1,
                    updatedAt = 1,
                ),
            ),
        )
        assertThrows(BackupException::class.java) {
            BackupCodec.write(
                output = ByteArrayOutputStream(),
                data = data,
                files = emptyMap(),
                appVersion = "test",
                databaseVersion = 23,
                exportedAt = 1,
            )
        }
    }

    @Test
    fun rejectsLibraryIdThatEscapesLibraryDirectory() {
        val data = BackupData(
            libraryDocuments = listOf(
                BackupLibraryDocument(
                    id = "../../files/evil",
                    displayName = "x",
                    fileName = "x.pdf",
                    mimeType = "application/pdf",
                    format = "pdf",
                    sizeBytes = 1,
                    contentHash = "a".repeat(64),
                    entry = "library/aaa/original.pdf",
                    extractedText = "x",
                    createdAt = 1,
                ),
            ),
        )
        assertThrows(BackupException::class.java) {
            BackupCodec.write(
                output = ByteArrayOutputStream(),
                data = data,
                files = emptyMap(),
                appVersion = "test",
                databaseVersion = 23,
                exportedAt = 1,
            )
        }
    }
}
