package com.paperchat.data.usage

import com.google.common.truth.Truth.assertThat
import com.paperchat.data.settings.ModelPrice
import org.junit.Test

class CostCalculatorTest {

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

    private fun row(
        providerName: String = "DeepSeek",
        modelApiName: String = "deepseek-chat",
        inputTokens: Long = 0,
        outputTokens: Long = 0,
        measuredCount: Int = 1,
        unreportedCount: Int = 0,
    ) = UsageCostRow(
        providerName = providerName,
        modelApiName = modelApiName,
        inputTokens = inputTokens,
        outputTokens = outputTokens,
        measuredCount = measuredCount,
        unreportedCount = unreportedCount,
    )

    @Test
    fun costUsesInputAndOutputPricesPerMillion() {
        assertThat(CostCalculator.cost(1_000_000, 0, price())).isEqualTo(2.0)
        assertThat(CostCalculator.cost(0, 1_000_000, price())).isEqualTo(8.0)
        assertThat(CostCalculator.cost(1_500_000, 250_000, price())).isEqualTo(5.0)
        assertThat(CostCalculator.cost(1_200, 0, price())).isWithin(1e-9).of(0.0024)
    }

    @Test
    fun missingTokensAreNotEstimated() {
        assertThat(CostCalculator.cost(null, 100, price())).isNull()
        assertThat(CostCalculator.cost(100, null, price())).isNull()
        assertThat(CostCalculator.cost(null, null, price())).isNull()
        assertThat(CostCalculator.estimate(null, 100, price())).isEqualTo(CostLine.Unreported)
        assertThat(CostCalculator.estimate(100, null, price())).isEqualTo(CostLine.Unreported)
    }

    @Test
    fun missingPriceIsUnpricedNotZero() {
        assertThat(CostCalculator.estimate(100, 100, null)).isEqualTo(CostLine.Unpriced)
        val summary = CostCalculator.estimate(listOf(row(inputTokens = 100, outputTokens = 100)), emptyList())

        assertThat(summary.hasAmount).isFalse()
        assertThat(summary.unpricedRequests).isEqualTo(1)
        assertThat(CostCalculator.summaryText(summary)).isEqualTo("未设置单价")
        assertThat(CostCalculator.needsPriceSetup(summary)).isTrue()
    }

    @Test
    fun zeroPriceIsFreeNotEmptyPrice() {
        val free = price(input = 0.0, output = 0.0)
        assertThat(CostCalculator.estimate(1_000, 1_000, free)).isEqualTo(CostLine.Free)
        val summary = CostCalculator.estimate(
            listOf(row(inputTokens = 1_000, outputTokens = 1_000)),
            listOf(free),
        )

        assertThat(summary.hasAmount).isFalse()
        assertThat(summary.freeRequests).isEqualTo(1)
        assertThat(CostCalculator.summaryText(summary)).isEqualTo("免费")
        assertThat(CostCalculator.needsPriceSetup(summary)).isFalse()
        assertThat(CostCalculator.priceSummary(free)).isEqualTo("免费")
    }

    @Test
    fun mixedCurrenciesAreSummarizedSeparately() {
        val rows = listOf(
            row(providerName = "DeepSeek", modelApiName = "deepseek-chat", inputTokens = 1_000_000),
            row(providerName = "OpenAI", modelApiName = "gpt-4o", outputTokens = 1_000_000),
        )
        val prices = listOf(
            price(input = 2.0, output = 8.0),
            price(providerName = "OpenAI", modelApiName = "gpt-4o", input = 0.0, output = 10.0, currency = "USD"),
        )

        val summary = CostCalculator.estimate(rows, prices)

        assertThat(summary.byCurrency).containsExactly("CNY", 2.0, "USD", 10.0)
        assertThat(CostCalculator.summaryText(summary)).isEqualTo("≈¥2.00 · ≈$10.00")
    }

    @Test
    fun amountFormatCoversFourTiers() {
        assertThat(CostCalculator.format(0.0012, "CNY")).isEqualTo("¥0.0012")
        assertThat(CostCalculator.format(0.0099, "CNY")).isEqualTo("¥0.0099")
        assertThat(CostCalculator.format(0.01, "CNY")).isEqualTo("¥0.01")
        assertThat(CostCalculator.format(3.42, "CNY")).isEqualTo("¥3.42")
        assertThat(CostCalculator.format(1234.56, "CNY")).isEqualTo("¥1,234.56")
        assertThat(CostCalculator.format(0.0, "CNY")).isEqualTo("¥0")
        assertThat(CostCalculator.format(3.42, "USD")).isEqualTo("$3.42")
        assertThat(CostCalculator.format(0.0, "USD")).isEqualTo("$0")
        assertThat(CostCalculator.format(99.999, "CNY")).isEqualTo("¥100.00")
        assertThat(CostCalculator.approx(3.42, "CNY")).isEqualTo("≈¥3.42")
    }

    @Test
    fun summaryAppendsUnpricedCountWhenPartiallyConfigured() {
        val rows = listOf(
            row(inputTokens = 1_000_000),
            row(modelApiName = "unknown-model", inputTokens = 1_000, outputTokens = 1_000),
        )

        val summary = CostCalculator.estimate(rows, listOf(price()))

        assertThat(summary.pricedRequests).isEqualTo(1)
        assertThat(summary.unpricedRequests).isEqualTo(1)
        assertThat(CostCalculator.summaryText(summary)).isEqualTo("≈¥2.00 · 1 次未设置单价")
        assertThat(CostCalculator.needsPriceSetup(summary)).isFalse()
    }

    @Test
    fun allUnreportedShowsUnreportedState() {
        val rows = listOf(row(inputTokens = 0, outputTokens = 0, measuredCount = 0, unreportedCount = 3))

        val summary = CostCalculator.estimate(rows, listOf(price()))

        assertThat(summary.unreportedRequests).isEqualTo(3)
        assertThat(summary.unpricedRequests).isEqualTo(0)
        assertThat(CostCalculator.summaryText(summary)).isEqualTo("用量未回报")
        assertThat(CostCalculator.modelLine(rows.single(), price())).isEqualTo(CostLine.Unreported)
    }

    @Test
    fun historicalModelMatchesByProviderAndApiName() {
        val historicalPrice = price(providerName = "旧供应商", modelApiName = "legacy-model")
        val row = row(providerName = "旧供应商", modelApiName = "legacy-model", inputTokens = 1_000_000)

        val summary = CostCalculator.estimate(listOf(row), listOf(historicalPrice))

        assertThat(summary.byCurrency).containsExactly("CNY", 2.0)
        assertThat(CostCalculator.modelLine(row, historicalPrice)).isEqualTo(CostLine.Priced("CNY", 2.0))
    }

    @Test
    fun renamedProviderDoesNotInheritOldPrice() {
        val oldPrice = price(providerName = "旧供应商", modelApiName = "legacy-model")
        val renamed = row(providerName = "新供应商", modelApiName = "legacy-model", inputTokens = 1_000_000)

        assertThat(CostCalculator.modelLine(renamed, null)).isEqualTo(CostLine.Unpriced)
        val summary = CostCalculator.estimate(listOf(renamed), listOf(oldPrice))
        assertThat(summary.byCurrency).isEmpty()
        assertThat(summary.unpricedRequests).isEqualTo(1)
    }

    @Test
    fun sameModelNameUnderDifferentProvidersIsNotMerged() {
        val rows = listOf(
            row(providerName = "A", modelApiName = "same", inputTokens = 1_000_000),
            row(providerName = "B", modelApiName = "same", inputTokens = 1_000_000),
        )
        val prices = listOf(price(providerName = "A", modelApiName = "same", input = 1.0, output = 0.0))

        val summary = CostCalculator.estimate(rows, prices)

        assertThat(summary.byCurrency).containsExactly("CNY", 1.0)
        assertThat(summary.unpricedRequests).isEqualTo(1)
    }

    @Test
    fun inlineCostOnlyAppearsWhenPriceAndTokensExist() {
        val priced = CostCalculator.estimate(1_200, 0, price())
        assertThat(CostCalculator.inlineText(priced)).isEqualTo("≈¥0.0024")
        assertThat(CostCalculator.inlineText(CostLine.Unpriced)).isNull()
        assertThat(CostCalculator.inlineText(CostLine.Unreported)).isNull()
        assertThat(CostCalculator.inlineText(null)).isNull()
        assertThat(CostCalculator.inlineText(CostLine.Free)).isEqualTo("免费")
    }

    @Test
    fun spokenTextReadsCurrency() {
        assertThat(CostCalculator.spoken(CostLine.Priced("CNY", 3.42))).isEqualTo("约人民币 3.42 元")
        assertThat(CostCalculator.spoken(CostLine.Priced("USD", 0.48))).isEqualTo("约美元 0.48 美元")
        assertThat(CostCalculator.spoken(CostLine.Unpriced)).isEqualTo("未设置单价")
        assertThat(CostCalculator.spoken(null)).isNull()
    }

    @Test
    fun priceSummaryShowsBothPrices() {
        assertThat(CostCalculator.priceSummary(price(input = 2.0, output = 8.0)))
            .isEqualTo("输入 ¥2 / 输出 ¥8 / 百万 Token")
        assertThat(CostCalculator.priceSummary(price(input = 0.15, output = 0.6, currency = "USD")))
            .isEqualTo("输入 $0.15 / 输出 $0.6 / 百万 Token")
        assertThat(CostCalculator.priceSummary(null)).isEqualTo("未设置")
    }

    @Test
    fun priceNumberKeepsUpToSixDecimals() {
        assertThat(CostCalculator.priceNumber(2.0)).isEqualTo("2")
        assertThat(CostCalculator.priceNumber(0.5)).isEqualTo("0.5")
        assertThat(CostCalculator.priceNumber(0.123456)).isEqualTo("0.123456")
        assertThat(CostCalculator.priceNumber(0.1234567)).isEqualTo("0.123457")
        assertThat(CostCalculator.priceNumber(-1.0)).isEqualTo("0")
        assertThat(CostCalculator.priceNumber(Double.NaN)).isEqualTo("0")
    }
}
