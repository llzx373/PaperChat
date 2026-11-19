package com.paperchat.data.usage

import com.paperchat.data.settings.ModelPrice
import com.paperchat.data.settings.ModelPrices
import com.paperchat.data.settings.PriceCurrency
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale
import kotlin.math.abs

/**
 * 单条记录 / 单个模型的估算状态。
 *
 * 「未设置单价」「用量未回报」与 0 元是三种不同状态：前两者都不能显示成 `≈ ¥0`。
 */
sealed interface CostLine {
    /** 有单价且有 Token。 */
    data class Priced(val currency: String, val amount: Double) : CostLine

    /** 单价 0 / 0，显示「免费」。 */
    data object Free : CostLine

    /** 没有该模型键的单价。 */
    data object Unpriced : CostLine

    /** Token 缺失，按文档不估算、不用 0 补齐。 */
    data object Unreported : CostLine

    /** 没有可估算的记录。 */
    data object Empty : CostLine
}

/** 一段用量范围的成本汇总。不同币种分别累加，绝不混加。 */
data class CostSummary(
    val byCurrency: Map<String, Double> = emptyMap(),
    val pricedRequests: Int = 0,
    val freeRequests: Int = 0,
    val unpricedRequests: Int = 0,
    val unreportedRequests: Int = 0,
) {
    val hasAmount: Boolean get() = byCurrency.isNotEmpty()

    val requestCount: Int
        get() = pricedRequests + freeRequests + unpricedRequests + unreportedRequests
}

/**
 * R-08：成本估算的纯函数集合。
 *
 * ```text
 * cost = inputTokens / 1_000_000 * inputPerMillion
 *      + outputTokens / 1_000_000 * outputPerMillion
 * ```
 *
 * 只做输入 / 输出的线性估算：不参与 `totalTokens`（缓存 / 推理 Token 口径不同），
 * 不联网、不缓存结果 —— 每次展示都按当前单价重算，因此改价后全部历史立即变化。
 */
object CostCalculator {
    const val TOKENS_PER_MILLION = 1_000_000.0

    /** 单条计算；Token 不完整返回 null（不估算，也不用 0 补齐）。 */
    fun cost(inputTokens: Long?, outputTokens: Long?, price: ModelPrice): Double? {
        if (inputTokens == null || outputTokens == null) return null
        return inputTokens / TOKENS_PER_MILLION * price.inputPerMillion +
            outputTokens / TOKENS_PER_MILLION * price.outputPerMillion
    }

    /** 单条记录 / 单条回答的估算状态。Token 缺失优先于「未设置单价」。 */
    fun estimate(inputTokens: Long?, outputTokens: Long?, price: ModelPrice?): CostLine {
        if (inputTokens == null || outputTokens == null) return CostLine.Unreported
        if (price == null) return CostLine.Unpriced
        if (price.isFree) return CostLine.Free
        val amount = cost(inputTokens, outputTokens, price) ?: return CostLine.Unreported
        return CostLine.Priced(PriceCurrency.normalize(price.currency), amount)
    }

    /** 单个模型行的估算状态：有可估算记录时给出金额 / 未设置，全部缺 Token 时算未回报。 */
    fun modelLine(row: UsageCostRow, price: ModelPrice?): CostLine {
        if (row.measuredCount <= 0) {
            return if (row.unreportedCount > 0) CostLine.Unreported else CostLine.Empty
        }
        return estimate(row.inputTokens, row.outputTokens, price)
    }

    /** 汇总一段用量：按币种分别累加，并统计未设置单价 / 未回报的请求数。 */
    fun estimate(rows: List<UsageCostRow>, prices: List<ModelPrice>): CostSummary {
        val lookup = lookup(prices)
        val totals = LinkedHashMap<String, Double>()
        var priced = 0
        var free = 0
        var unpriced = 0
        var unreported = 0
        rows.forEach { row ->
            unreported += row.unreportedCount
            if (row.measuredCount <= 0) return@forEach
            when (val line = estimate(
                row.inputTokens,
                row.outputTokens,
                lookup[keyOf(row.providerName, row.modelApiName)],
            )) {
                is CostLine.Priced -> {
                    totals[line.currency] = (totals[line.currency] ?: 0.0) + line.amount
                    priced += row.measuredCount
                }

                CostLine.Free -> free += row.measuredCount
                CostLine.Unpriced -> unpriced += row.measuredCount
                CostLine.Unreported -> unreported += row.measuredCount
                CostLine.Empty -> Unit
            }
        }
        return CostSummary(
            byCurrency = totals,
            pricedRequests = priced,
            freeRequests = free,
            unpricedRequests = unpriced,
            unreportedRequests = unreported,
        )
    }

    fun lookup(prices: List<ModelPrice>): Map<String, ModelPrice> =
        prices.associateBy { ModelPrices.keyOf(it.providerName, it.modelApiName) }

    fun keyOf(providerName: String, modelApiName: String): String =
        ModelPrices.keyOf(providerName, modelApiName)

    /** 金额：< 0.01 四位小数；0.01–100 两位；≥ 100 两位加千分位；0 显示符号 + 0。 */
    fun format(amount: Double, currency: String): String =
        PriceCurrency.symbol(currency) + amountBody(amount)

    /** 所有金额展示都必须带「≈」，避免被当成账单。 */
    fun approx(amount: Double, currency: String): String = "≈" + format(amount, currency)

    fun lineText(line: CostLine): String = when (line) {
        is CostLine.Priced -> approx(line.amount, line.currency)
        CostLine.Free -> "免费"
        CostLine.Unpriced -> "未设置单价"
        CostLine.Unreported -> "用量未回报"
        CostLine.Empty -> ""
    }

    /**
     * 单条回答用量行追加的片段：只有价格与 Token 都存在时才有文字；
     * 未设置单价 / 未回报返回 null，避免每行都出现噪声。
     */
    fun inlineText(line: CostLine?): String? = when (line) {
        is CostLine.Priced -> approx(line.amount, line.currency)
        CostLine.Free -> "免费"
        else -> null
    }

    /** 汇总区 / 上下文弹窗的一行文字。 */
    fun summaryText(summary: CostSummary): String {
        val amounts = summary.byCurrency.entries
            .sortedWith(compareBy({ currencyOrder(it.key) }, { it.key }))
            .joinToString(" · ") { approx(it.value, it.key) }
        val unpricedSuffix = if (summary.unpricedRequests > 0) {
            "${summary.unpricedRequests} 次未设置单价"
        } else {
            null
        }
        return when {
            amounts.isNotEmpty() && unpricedSuffix != null -> "$amounts · $unpricedSuffix"
            amounts.isNotEmpty() -> amounts
            summary.freeRequests > 0 && unpricedSuffix != null -> "免费 · $unpricedSuffix"
            summary.freeRequests > 0 -> "免费"
            summary.unpricedRequests > 0 -> "未设置单价"
            summary.unreportedRequests > 0 -> "用量未回报"
            else -> "暂无用量"
        }
    }

    /** 「全部未设置单价」时统计页给出「去设置」入口；部分设置过的只追加次数。 */
    fun needsPriceSetup(summary: CostSummary): Boolean =
        !summary.hasAmount && summary.freeRequests == 0 && summary.unpricedRequests > 0

    /** TalkBack：金额读成「约人民币 3.42 元」/「约美元 0.48 美元」。 */
    fun spoken(line: CostLine?): String? = when (line) {
        is CostLine.Priced -> spokenAmount(line.amount, line.currency)
        CostLine.Free -> "免费"
        CostLine.Unpriced -> "未设置单价"
        CostLine.Unreported -> "用量未回报"
        CostLine.Empty, null -> null
    }

    fun spokenSummary(summary: CostSummary): String {
        val amounts = summary.byCurrency.entries
            .sortedWith(compareBy({ currencyOrder(it.key) }, { it.key }))
            .joinToString("，") { spokenAmount(it.value, it.key) }
        val unpriced = if (summary.unpricedRequests > 0) {
            "${summary.unpricedRequests} 次未设置单价"
        } else {
            null
        }
        return when {
            amounts.isNotEmpty() && unpriced != null -> "$amounts，$unpriced"
            amounts.isNotEmpty() -> amounts
            summary.freeRequests > 0 -> "免费"
            summary.unpricedRequests > 0 -> "未设置单价"
            summary.unreportedRequests > 0 -> "用量未回报"
            else -> "暂无用量"
        }
    }

    /** 单价编辑页每行的摘要，如「输入 ¥2 / 输出 ¥8 / 百万 Token」；0 / 0 显示「免费」。 */
    fun priceSummary(price: ModelPrice?): String {
        if (price == null) return "未设置"
        if (price.isFree) return "免费"
        val symbol = PriceCurrency.symbol(price.currency)
        return "输入 $symbol${priceNumber(price.inputPerMillion)} / " +
            "输出 $symbol${priceNumber(price.outputPerMillion)} / 百万 Token"
    }

    /** 单价数字：最多 6 位小数，去掉多余的 0，便于回填输入框。 */
    fun priceNumber(value: Double): String {
        if (!value.isFinite() || value <= 0.0) return "0"
        val rounded = BigDecimal.valueOf(value).setScale(PRICE_SCALE, RoundingMode.HALF_UP)
        if (rounded.signum() == 0) return "0"
        return rounded.stripTrailingZeros().toPlainString()
    }

    private fun spokenAmount(amount: Double, currency: String): String {
        val usd = PriceCurrency.normalize(currency) == PriceCurrency.USD
        val name = if (usd) "美元" else "人民币"
        val unit = if (usd) "美元" else "元"
        return "约$name ${amountBody(amount)} $unit"
    }

    private fun amountBody(amount: Double): String {
        val value = if (amount.isFinite()) amount else 0.0
        return when {
            value == 0.0 -> "0"
            abs(value) < 0.01 -> String.format(Locale.CHINA, "%.4f", value)
            abs(value) < 100 -> String.format(Locale.CHINA, "%.2f", value)
            else -> String.format(Locale.CHINA, "%,.2f", value)
        }
    }

    private fun currencyOrder(currency: String): Int = when (PriceCurrency.normalize(currency)) {
        PriceCurrency.CNY -> 0
        else -> 1
    }

    private const val PRICE_SCALE = 6
}
