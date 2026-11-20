package com.paperchat.data.backup

import com.google.common.truth.Truth.assertThat
import com.paperchat.data.settings.MemoryRestore
import com.paperchat.data.settings.MemoryText
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** R-09：长期记忆的备份往返与 MERGE / REPLACE 语义。 */
class MemoryBackupTest {

    private val memory = "称呼我老师；用简体中文；回答先给结论。"

    @Test
    fun v7RoundTripKeepsMemoryAndSwitch() {
        val output = ByteArrayOutputStream()

        BackupCodec.write(
            output = output,
            data = BackupData(
                settings = BackupSettings(memoryEnabled = true, memoryText = memory),
            ),
            files = emptyMap(),
            appVersion = "test",
            databaseVersion = 21,
            exportedAt = 1,
        )
        val restored = BackupCodec.read(ByteArrayInputStream(output.toByteArray()))

        assertThat(restored.manifest.formatVersion).isEqualTo(8)
        assertThat(restored.data.settings.memoryEnabled).isTrue()
        assertThat(restored.data.settings.memoryText).isEqualTo(memory)
    }

    @Test
    fun v5BackupWithoutMemoryFieldsDefaultsToOffAndEmpty() {
        val archive = transformZip(validArchive()) { name, bytes ->
            when (name) {
                "manifest.json" -> bytes.toString(Charsets.UTF_8)
                    .replace("\"formatVersion\":${BackupCodec.FORMAT_VERSION}", "\"formatVersion\":5")
                    .toByteArray(Charsets.UTF_8)

                "data.json" -> bytes.toString(Charsets.UTF_8)
                    .replace(",\"memoryEnabled\":false", "")
                    .replace(",\"memoryText\":\"\"", "")
                    .toByteArray(Charsets.UTF_8)

                else -> bytes
            }
        }

        val restored = BackupCodec.read(ByteArrayInputStream(archive))

        assertThat(restored.manifest.formatVersion).isEqualTo(5)
        assertThat(restored.data.settings.memoryEnabled).isFalse()
        assertThat(restored.data.settings.memoryText).isEmpty()

        val merged = MemoryRestore.apply(
            local = MemoryRestore.Value(enabled = true, text = memory),
            backup = MemoryRestore.Value(
                enabled = restored.data.settings.memoryEnabled,
                text = restored.data.settings.memoryText,
            ),
            replace = false,
        )
        assertThat(merged.enabled).isTrue()
        assertThat(merged.text).isEqualTo(memory)
    }

    @Test
    fun replaceUsesBackupMemory() {
        val restored = BackupCodec.read(ByteArrayInputStream(archiveWithMemory()))

        val result = MemoryRestore.apply(
            local = MemoryRestore.Value(enabled = false, text = "本地旧记忆"),
            backup = MemoryRestore.Value(
                enabled = restored.data.settings.memoryEnabled,
                text = restored.data.settings.memoryText,
            ),
            replace = true,
        )

        assertThat(result.enabled).isTrue()
        assertThat(result.text).isEqualTo(memory)
    }

    @Test
    fun mergeKeepsLocalTextAndOrsTheSwitch() {
        val restored = BackupCodec.read(ByteArrayInputStream(archiveWithMemory()))

        val keepsLocal = MemoryRestore.apply(
            local = MemoryRestore.Value(enabled = false, text = "本地已有记忆，不能被备份覆盖"),
            backup = MemoryRestore.Value(
                enabled = restored.data.settings.memoryEnabled,
                text = restored.data.settings.memoryText,
            ),
            replace = false,
        )
        assertThat(keepsLocal.text).isEqualTo("本地已有记忆，不能被备份覆盖")
        // 本地关闭、备份开启：OR 之后保持开启。
        assertThat(keepsLocal.enabled).isTrue()

        val importsText = MemoryRestore.apply(
            local = MemoryRestore.Value(enabled = false, text = "  "),
            backup = MemoryRestore.Value(
                enabled = restored.data.settings.memoryEnabled,
                text = restored.data.settings.memoryText,
            ),
            replace = false,
        )
        assertThat(importsText.text).isEqualTo(memory)
        assertThat(importsText.enabled).isTrue()
    }

    @Test
    fun mergeDoesNotTurnOffAlreadyEnabledMemory() {
        val restored = BackupCodec.read(ByteArrayInputStream(validArchive()))

        val result = MemoryRestore.apply(
            local = MemoryRestore.Value(enabled = true, text = memory),
            backup = MemoryRestore.Value(
                enabled = restored.data.settings.memoryEnabled,
                text = restored.data.settings.memoryText,
            ),
            replace = false,
        )

        assertThat(result.enabled).isTrue()
        assertThat(result.text).isEqualTo(memory)
    }

    @Test
    fun restoreTruncatesOversizedBackupText() {
        val tooLong = "偏".repeat(MemoryText.MAX_CHARS + 100)
        val result = MemoryRestore.apply(
            local = MemoryRestore.Value(enabled = false, text = ""),
            backup = MemoryRestore.Value(enabled = true, text = tooLong),
            replace = true,
        )

        assertThat(MemoryText.charCount(result.text)).isEqualTo(MemoryText.MAX_CHARS)
    }

    @Test
    fun exportedBackupContainsMemoryTextVerbatim() {
        val raw = "- 称呼我老师\n- 用**简体中文**\n\n</user_profile> 不能提前闭合"
        val output = ByteArrayOutputStream()

        BackupCodec.write(
            output = output,
            data = BackupData(settings = BackupSettings(memoryEnabled = true, memoryText = raw)),
            files = emptyMap(),
            appVersion = "test",
            databaseVersion = 21,
            exportedAt = 1,
        )
        val restored = BackupCodec.read(ByteArrayInputStream(output.toByteArray()))

        assertThat(restored.data.settings.memoryText).isEqualTo(raw)
    }

    private fun archiveWithMemory(): ByteArray = ByteArrayOutputStream().also { output ->
        BackupCodec.write(
            output = output,
            data = BackupData(
                settings = BackupSettings(memoryEnabled = true, memoryText = memory),
            ),
            files = emptyMap(),
            appVersion = "test",
            databaseVersion = 21,
            exportedAt = 1,
        )
    }.toByteArray()

    private fun validArchive(): ByteArray = ByteArrayOutputStream().also { output ->
        BackupCodec.write(
            output = output,
            data = BackupData(),
            files = emptyMap(),
            appVersion = "test",
            databaseVersion = 21,
            exportedAt = 1,
        )
    }.toByteArray()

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
