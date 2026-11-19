package com.paperchat.data.settings

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ModelPricesTest {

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
    fun normalizeDropsBlankKeys() {
        val normalized = ModelPrices.normalize(
            listOf(
                price(providerName = " "),
                price(modelApiName = ""),
                price(providerName = " DeepSeek ", modelApiName = " deepseek-chat "),
            ),
        )

        assertThat(normalized).hasSize(1)
        assertThat(normalized.single().providerName).isEqualTo("DeepSeek")
        assertThat(normalized.single().modelApiName).isEqualTo("deepseek-chat")
    }

    @Test
    fun normalizeClampsNegativeAndIllegalValues() {
        val normalized = ModelPrices.normalize(
            listOf(
                price(input = -3.0, output = -0.5, currency = "EURO"),
                price(modelApiName = "nan", input = Double.NaN, output = Double.POSITIVE_INFINITY),
            ),
        )

        assertThat(normalized[0].inputPerMillion).isEqualTo(0.0)
        assertThat(normalized[0].outputPerMillion).isEqualTo(0.0)
        assertThat(normalized[0].currency).isEqualTo(PriceCurrency.CNY)
        assertThat(normalized[1].inputPerMillion).isEqualTo(0.0)
        assertThat(normalized[1].outputPerMillion).isEqualTo(0.0)
    }

    @Test
    fun normalizeKeepsZeroPriceAndNormalizesCurrencyCase() {
        val normalized = ModelPrices.normalize(
            listOf(price(input = 0.0, output = 0.0, currency = "usd")),
        ).single()

        assertThat(normalized.inputPerMillion).isEqualTo(0.0)
        assertThat(normalized.outputPerMillion).isEqualTo(0.0)
        assertThat(normalized.currency).isEqualTo(PriceCurrency.USD)
        assertThat(normalized.isFree).isTrue()
    }

    @Test
    fun normalizeDeduplicatesByProviderAndModel() {
        val normalized = ModelPrices.normalize(
            listOf(
                price(input = 1.0, output = 1.0),
                price(input = 2.0, output = 8.0),
            ),
        )

        assertThat(normalized).hasSize(1)
        assertThat(normalized.single().inputPerMillion).isEqualTo(2.0)
    }

    @Test
    fun decodeRoundTrip() {
        val prices = listOf(
            price(),
            price(providerName = "OpenAI", modelApiName = "gpt-4o", input = 2.5, output = 10.0, currency = "USD"),
        )

        val decoded = ModelPrices.decode(ModelPrices.encode(prices))

        assertThat(decoded).isEqualTo(prices)
    }

    @Test
    fun decodeDropsInvalidEntriesButKeepsTheRest() {
        val raw = """
            [
              {"providerName":"DeepSeek","modelApiName":"deepseek-chat","inputPerMillion":2,
               "outputPerMillion":8,"currency":"CNY","updatedAt":1,"unknownField":true},
              {"providerName":"","modelApiName":"blank"},
              {"providerName":["A"],"modelApiName":"array-key"},
              42,
              {"providerName":"旧供应商","modelApiName":"legacy","inputPerMillion":-1,
               "outputPerMillion":3,"currency":"EURO"}
            ]
        """.trimIndent()

        val decoded = ModelPrices.decode(raw)

        assertThat(decoded).hasSize(2)
        assertThat(decoded[0].modelApiName).isEqualTo("deepseek-chat")
        assertThat(decoded[1].providerName).isEqualTo("旧供应商")
        assertThat(decoded[1].inputPerMillion).isEqualTo(0.0)
        assertThat(decoded[1].currency).isEqualTo(PriceCurrency.CNY)
    }

    @Test
    fun decodeTreatsBrokenJsonAsEmptyList() {
        assertThat(ModelPrices.decode(null)).isEmpty()
        assertThat(ModelPrices.decode("")).isEmpty()
        assertThat(ModelPrices.decode("not json")).isEmpty()
        assertThat(ModelPrices.decode("{\"providerName\":\"A\"}")).isEmpty()
        assertThat(ModelPrices.decode("[]")).isEmpty()
    }

    @Test
    fun mergeKeepsLocalPricesAndOnlyAddsMissingKeys() {
        val local = listOf(price(input = 1.0, output = 1.0))
        val incoming = listOf(
            price(input = 99.0, output = 99.0),
            price(providerName = "OpenAI", modelApiName = "gpt-4o", input = 5.0, output = 15.0, currency = "USD"),
        )

        val merged = ModelPrices.merge(local, incoming)

        assertThat(merged).hasSize(2)
        assertThat(merged.first { it.modelApiName == "deepseek-chat" }.inputPerMillion).isEqualTo(1.0)
        assertThat(merged.first { it.providerName == "OpenAI" }.currency).isEqualTo(PriceCurrency.USD)
    }

    @Test
    fun restoreReplacesWithBackupForReplaceMode() {
        val local = listOf(price(input = 1.0, output = 1.0))
        val backup = ModelPrices.encode(
            listOf(price(providerName = "OpenAI", modelApiName = "gpt-4o", input = 2.0, output = 8.0)),
        )

        val restored = ModelPrices.restore(local, backup, replace = true)

        assertThat(restored).hasSize(1)
        assertThat(restored.single().providerName).isEqualTo("OpenAI")
    }

    @Test
    fun restoreMergesWithLocalPriorityForMergeMode() {
        val local = listOf(price(input = 1.0, output = 1.0))
        val backup = ModelPrices.encode(
            listOf(
                price(input = 99.0, output = 99.0),
                price(providerName = "OpenAI", modelApiName = "gpt-4o", input = 2.0, output = 8.0),
            ),
        )

        val restored = ModelPrices.restore(local, backup, replace = false)

        assertThat(restored).hasSize(2)
        assertThat(restored.first { it.modelApiName == "deepseek-chat" }.inputPerMillion).isEqualTo(1.0)
    }

    @Test
    fun restoreToleratesInvalidJsonWithoutBlocking() {
        val local = listOf(price())

        assertThat(ModelPrices.restore(local, "not json", replace = true)).isEmpty()
        assertThat(ModelPrices.restore(local, null, replace = true)).isEmpty()
        assertThat(ModelPrices.restore(local, "not json", replace = false)).isEqualTo(local)
    }

    @Test
    fun priceInputSanitizesAndParses() {
        assertThat(PriceInput.sanitize("12.3456789")).isEqualTo("12.345678")
        assertThat(PriceInput.sanitize("1a2.3.4")).isEqualTo("12.34")
        assertThat(PriceInput.sanitize("-5")).isEqualTo("5")

        assertThat(PriceInput.parse("")).isNull()
        assertThat(PriceInput.parse(".")).isNull()
        assertThat(PriceInput.parse("0")).isEqualTo(0.0)
        assertThat(PriceInput.parse("0.004")).isEqualTo(0.004)
        assertThat(PriceInput.parse("abc")).isNull()
    }
}
