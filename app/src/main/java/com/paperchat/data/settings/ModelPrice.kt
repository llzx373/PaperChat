package com.paperchat.data.settings

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.decodeFromJsonElement

/**
 * R-08：模型的本地单价（每百万 Token）。
 *
 * 匹配键是 `(providerName, modelApiName)` —— 与 [com.paperchat.data.usage.UsageRecordEntity]
 * 里的冗余快照一致，因此删除模型、恢复备份换 ID、甚至供应商改名都不会让历史价格错配到别的模型：
 * 改名后历史记录仍用旧名称匹配，新记录需要另设一行。价格只存在本机与备份，不发送给供应商。
 */
@Serializable
data class ModelPrice(
    val providerName: String = "",
    val modelApiName: String = "",
    val inputPerMillion: Double = 0.0,
    val outputPerMillion: Double = 0.0,
    val currency: String = PriceCurrency.CNY,
    val updatedAt: Long = 0L,
) {
    /** 0 / 0 表示免费，展示为「免费」，与「未设置」区分。 */
    val isFree: Boolean
        get() = inputPerMillion == 0.0 && outputPerMillion == 0.0

    /** 归一化：空白键返回 null（丢弃），负数 / NaN / 无穷归 0，非法币种回退 CNY。 */
    fun normalized(): ModelPrice? {
        val provider = providerName.trim()
        val model = modelApiName.trim()
        if (provider.isEmpty() || model.isEmpty()) return null
        return copy(
            providerName = provider,
            modelApiName = model,
            inputPerMillion = sanitizePrice(inputPerMillion),
            outputPerMillion = sanitizePrice(outputPerMillion),
            currency = PriceCurrency.normalize(currency),
        )
    }

    fun matches(provider: String, model: String): Boolean =
        providerName == provider && modelApiName == model
}

/** 单价币种。只支持 CNY / USD，非法值回退 CNY；不提供汇率换算。 */
object PriceCurrency {
    const val CNY = "CNY"
    const val USD = "USD"

    val all: List<String> = listOf(CNY, USD)

    fun normalize(value: String?): String = when (value?.trim()?.uppercase()) {
        USD -> USD
        else -> CNY
    }

    fun symbol(value: String?): String = if (normalize(value) == USD) "$" else "¥"

    fun label(value: String?): String = if (normalize(value) == USD) "USD" else "CNY"
}

/** 单价输入框的清洗与解析：只允许数字与一个小数点，小数最多 6 位。 */
object PriceInput {
    const val MAX_DECIMALS = 6

    fun sanitize(text: String): String {
        val filtered = text.filter { it.isDigit() || it == '.' }
        val firstDot = filtered.indexOf('.')
        val singleDot = if (firstDot < 0) {
            filtered
        } else {
            filtered.substring(0, firstDot + 1) +
                filtered.substring(firstDot + 1).replace(".", "")
        }
        val dot = singleDot.indexOf('.')
        if (dot < 0) return singleDot
        return singleDot.substring(0, dot + 1) +
            singleDot.substring(dot + 1).take(MAX_DECIMALS)
    }

    /** 空文本表示「未设置」，返回 null；非法或负数也返回 null。0 是合法价格。 */
    fun parse(text: String): Double? {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || trimmed == ".") return null
        val value = trimmed.toDoubleOrNull() ?: return null
        if (!value.isFinite() || value < 0.0) return null
        return value
    }
}

/**
 * `model_prices` 设置项的编解码与合并。
 *
 * 全部是纯函数，便于 JVM 单测：读取按条容错（单条非法丢弃，整体非法视为空列表），
 * 写入前统一归一化并按匹配键去重。
 */
object ModelPrices {
    const val STORAGE_KEY = "model_prices"
    const val EMPTY_JSON = "[]"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    fun keyOf(providerName: String, modelApiName: String): String =
        providerName + KEY_SEPARATOR + modelApiName

    fun encode(prices: List<ModelPrice>): String = json.encodeToString(normalize(prices))

    /** 整体不是 JSON 数组时返回空列表；数组内单条解析失败只丢弃该条。 */
    fun decode(raw: String?): List<ModelPrice> {
        if (raw.isNullOrBlank()) return emptyList()
        val element = runCatching { json.parseToJsonElement(raw) }.getOrNull() ?: return emptyList()
        val array = element as? JsonArray ?: return emptyList()
        return normalize(
            array.mapNotNull { entry ->
                runCatching { json.decodeFromJsonElement<ModelPrice>(entry) }.getOrNull()
            },
        )
    }

    /** 丢弃空白键，负数与非法数值归 0，币种回退 CNY；同一键保留后出现的一条。 */
    fun normalize(prices: List<ModelPrice>): List<ModelPrice> {
        val result = LinkedHashMap<String, ModelPrice>()
        prices.forEach { price ->
            val normalized = price.normalized() ?: return@forEach
            result[keyOf(normalized.providerName, normalized.modelApiName)] = normalized
        }
        return result.values.toList()
    }

    /** MERGE：本地优先，只补充本地不存在的键，绝不覆盖用户已设置的单价。 */
    fun merge(local: List<ModelPrice>, incoming: List<ModelPrice>): List<ModelPrice> {
        val merged = LinkedHashMap<String, ModelPrice>()
        normalize(local).forEach { merged[keyOf(it.providerName, it.modelApiName)] = it }
        normalize(incoming).forEach { price ->
            merged.putIfAbsent(keyOf(price.providerName, price.modelApiName), price)
        }
        return merged.values.toList()
    }

    /**
     * 恢复备份时的价格合并。REPLACE 用备份值替换本地；MERGE 本地优先。
     * 备份里的 JSON 非法时按空列表处理，不阻断恢复。
     */
    fun restore(local: List<ModelPrice>, incomingJson: String?, replace: Boolean): List<ModelPrice> {
        val incoming = decode(incomingJson)
        return if (replace) incoming else merge(local, incoming)
    }

    private const val KEY_SEPARATOR = "\u0000"
}

/** 负数、NaN、无穷一律归 0；0 是合法价格（免费）。 */
private fun sanitizePrice(value: Double): Double = if (value.isFinite() && value > 0.0) value else 0.0
