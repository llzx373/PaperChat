package com.paperchat.data.backup

import com.google.common.truth.Truth.assertThat
import com.paperchat.data.settings.ModelPrice
import com.paperchat.data.settings.ModelPrices
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class ModelPricesBackupTest {

    private fun price(
        providerName: String = "DeepSeek",
        modelApiName: String = "deepseek-chat",
        input: Double = 2.0,
        output: Double = 8.0,
        currency: String = "CNY",
    ) = ModelPrice(
        providerName = providerName,
        modelApiName = modelApiName,
        inputPerMillion = input,
        outputPerMillion = output,
        currency = currency,
    )

    @Test
    fun v7RoundTripKeepsModelPrices() {
        val prices = listOf(
            price(),
            price(providerName = "OpenAI", modelApiName = "gpt-4o", input = 2.5, output = 10.0, currency = "USD"),
        )
        val output = ByteArrayOutputStream()

        BackupCodec.write(
            output = output,
            data = BackupData(settings = BackupSettings(modelPricesJson = ModelPrices.encode(prices))),
            files = emptyMap(),
            appVersion = "test",
            databaseVersion = 20,
            exportedAt = 1,
        )
        val restored = BackupCodec.read(ByteArrayInputStream(output.toByteArray()))

        assertThat(restored.manifest.formatVersion).isEqualTo(8)
        assertThat(ModelPrices.decode(restored.data.settings.modelPricesJson)).isEqualTo(prices)
    }

    @Test
    fun v5BackupWithoutModelPricesDefaultsToEmptyList() {
        val archive = transformZip(validArchive()) { name, bytes ->
            when (name) {
                "manifest.json" -> bytes.toString(Charsets.UTF_8)
                    .replace("\"formatVersion\":${BackupCodec.FORMAT_VERSION}", "\"formatVersion\":5")
                    .toByteArray(Charsets.UTF_8)

                "data.json" -> bytes.toString(Charsets.UTF_8)
                    .replace(",\"modelPricesJson\":\"[]\"", "")
                    .replace(",\"memoryEnabled\":false", "")
                    .replace(",\"memoryText\":\"\"", "")
                    .toByteArray(Charsets.UTF_8)

                else -> bytes
            }
        }

        val restored = BackupCodec.read(ByteArrayInputStream(archive))

        assertThat(restored.manifest.formatVersion).isEqualTo(5)
        assertThat(restored.data.settings.modelPricesJson).isEqualTo("[]")
        assertThat(ModelPrices.decode(restored.data.settings.modelPricesJson)).isEmpty()
    }

    @Test
    fun replaceUsesBackupPrices() {
        val local = listOf(price(input = 1.0, output = 1.0))
        val restored = BackupCodec.read(ByteArrayInputStream(archiveWithPrices()))

        val result = ModelPrices.restore(
            local = local,
            incomingJson = restored.data.settings.modelPricesJson,
            replace = true,
        )

        assertThat(result).hasSize(2)
        assertThat(result.first { it.modelApiName == "deepseek-chat" }.inputPerMillion).isEqualTo(99.0)
        assertThat(result.first { it.providerName == "OpenAI" }.currency).isEqualTo("USD")
    }

    @Test
    fun mergeKeepsLocalPriceAndAddsBackupOnlyKeys() {
        val local = listOf(price(input = 1.0, output = 1.0))
        val restored = BackupCodec.read(ByteArrayInputStream(archiveWithPrices()))

        val result = ModelPrices.restore(
            local = local,
            incomingJson = restored.data.settings.modelPricesJson,
            replace = false,
        )

        assertThat(result).hasSize(2)
        assertThat(result.first { it.modelApiName == "deepseek-chat" }.inputPerMillion).isEqualTo(1.0)
        assertThat(result.first { it.providerName == "OpenAI" }.currency).isEqualTo("USD")
    }

    @Test
    fun invalidPricesJsonInsideBackupDoesNotBreakRestore() {
        val output = ByteArrayOutputStream()
        BackupCodec.write(
            output = output,
            data = BackupData(settings = BackupSettings(modelPricesJson = "{broken")),
            files = emptyMap(),
            appVersion = "test",
            databaseVersion = 20,
            exportedAt = 1,
        )
        val restored = BackupCodec.read(ByteArrayInputStream(output.toByteArray()))

        assertThat(restored.data.settings.modelPricesJson).isEqualTo("{broken")
        assertThat(ModelPrices.restore(emptyList(), restored.data.settings.modelPricesJson, true)).isEmpty()
    }

    @Test
    fun emptyPricesStayEmpty() {
        val output = ByteArrayOutputStream()
        BackupCodec.write(
            output = output,
            data = BackupData(),
            files = emptyMap(),
            appVersion = "test",
            databaseVersion = 20,
            exportedAt = 1,
        )
        val restored = BackupCodec.read(ByteArrayInputStream(output.toByteArray()))

        assertThat(restored.data.settings.modelPricesJson).isEqualTo("[]")
        assertThat(ModelPrices.restore(emptyList(), restored.data.settings.modelPricesJson, false)).isEmpty()
        assertThat(ModelPrices.restore(emptyList(), restored.data.settings.modelPricesJson, true)).isEmpty()
    }

    private fun archiveWithPrices(): ByteArray {
        val prices = listOf(
            price(input = 99.0, output = 99.0),
            price(providerName = "OpenAI", modelApiName = "gpt-4o", input = 2.5, output = 10.0, currency = "USD"),
        )
        return ByteArrayOutputStream().also { output ->
            BackupCodec.write(
                output = output,
                data = BackupData(settings = BackupSettings(modelPricesJson = ModelPrices.encode(prices))),
                files = emptyMap(),
                appVersion = "test",
                databaseVersion = 20,
                exportedAt = 1,
            )
        }.toByteArray()
    }

    private fun validArchive(): ByteArray = ByteArrayOutputStream().also { output ->
        BackupCodec.write(
            output = output,
            data = BackupData(),
            files = emptyMap(),
            appVersion = "test",
            databaseVersion = 20,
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
