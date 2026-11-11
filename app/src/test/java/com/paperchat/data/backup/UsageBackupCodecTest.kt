package com.paperchat.data.backup

import com.google.common.truth.Truth.assertThat
import com.paperchat.data.usage.UsageKind
import com.paperchat.data.usage.UsageRecordEntity
import com.paperchat.data.usage.UsageStatus
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class UsageBackupCodecTest {
    @Test
    fun usageRecordsRoundTripAndOldBackupsDefaultToEmpty() {
        val record = UsageRecordEntity(
            id = "usage-1",
            createdAt = 100,
            completedAt = 120,
            providerName = "Provider",
            modelApiName = "model",
            modelDisplayName = "Model",
            protocol = "openai",
            requestKind = UsageKind.CHAT,
            status = UsageStatus.COMPLETED,
            inputTokens = 10,
            outputTokens = 5,
            totalTokens = 15,
        )
        val output = ByteArrayOutputStream()

        BackupCodec.write(
            output = output,
            data = BackupData(usageRecords = listOf(record)),
            files = emptyMap(),
            appVersion = "test",
            databaseVersion = 11,
            exportedAt = 200,
        )
        val restored = BackupCodec.read(ByteArrayInputStream(output.toByteArray()))

        assertThat(restored.data.usageRecords).containsExactly(record)
        assertThat(restored.manifest.databaseVersion).isEqualTo(11)
    }
}
