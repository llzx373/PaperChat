package com.paperchat.feature.usage

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.paperchat.data.settings.PriceCurrency
import com.paperchat.data.settings.PriceInput
import com.paperchat.data.usage.CostCalculator
import com.paperchat.feature.chat.PaperIcon
import com.paperchat.feature.chat.PaperTextButton
import com.paperchat.feature.chat.PaperTopBar
import com.paperchat.ui.component.PaperChoiceChip
import com.paperchat.ui.component.PaperFieldLabel
import com.paperchat.ui.component.PaperTextField
import com.paperchat.ui.theme.PaperTheme

/** 单价编辑页的编辑草稿：输入为空表示未设置。 */
private data class PriceDraft(
    val input: String = "",
    val output: String = "",
    val currency: String = PriceCurrency.CNY,
)

/**
 * R-08：单价编辑页。
 *
 * 列出来自当前全部供应商的模型（含禁用 / 隐藏 / 不可用）与使用记录里的历史模型；
 * 点击一行展开输入 / 输出单价与币种，保存与清除都交给上层（失败时保留编辑值）。
 */
@Composable
fun ModelPricesPage(
    rows: List<ModelPriceRow>,
    onBack: () -> Unit,
    onSave: (
        providerName: String,
        modelApiName: String,
        inputPerMillion: Double?,
        outputPerMillion: Double?,
        currency: String,
    ) -> Unit,
    onClear: (providerName: String, modelApiName: String) -> Unit,
    ready: Boolean = true,
    saving: Boolean = false,
    notice: String? = null,
    noticeIsError: Boolean = false,
) {
    val colors = PaperTheme.colors
    var query by remember { mutableStateOf("") }
    var expandedKey by remember { mutableStateOf<String?>(null) }
    var drafts by remember { mutableStateOf<Map<String, PriceDraft>>(emptyMap()) }
    val filtered = remember(rows, query) {
        val term = query.trim()
        if (term.isEmpty()) {
            rows
        } else {
            rows.filter {
                it.providerName.contains(term, ignoreCase = true) ||
                    it.modelApiName.contains(term, ignoreCase = true) ||
                    it.displayName.contains(term, ignoreCase = true)
            }
        }
    }

    fun draftFor(row: ModelPriceRow): PriceDraft = drafts[row.key] ?: PriceDraft(
        input = row.price?.let { CostCalculator.priceNumber(it.inputPerMillion) }.orEmpty(),
        output = row.price?.let { CostCalculator.priceNumber(it.outputPerMillion) }.orEmpty(),
        currency = PriceCurrency.normalize(row.price?.currency),
    )

    fun updateDraft(row: ModelPriceRow, draft: PriceDraft) {
        drafts = drafts + (row.key to draft)
    }

    Column(Modifier.fillMaxSize()) {
        PaperTopBar(
            start = {
                PaperIcon(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回",
                    onClick = onBack,
                )
            },
            center = {
                Column {
                    Text(
                        text = "单价",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.ink,
                    )
                    Text(
                        text = "本地估算，不作为账单依据",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.inkTertiary,
                    )
                }
            },
            end = {
                if (saving) {
                    Text(
                        text = "保存中…",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.inkTertiary,
                        modifier = Modifier.padding(end = 16.dp),
                    )
                }
            },
        )

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .navigationBarsPadding()
                .testTag("model-prices-list"),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 32.dp),
        ) {
            item {
                Text(
                    text = "单价只保存在本机；修改后会重新计算全部历史估算，不改变真实账单。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkSecondary,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "按「供应商 + 模型名」匹配；供应商或模型改名后历史记录仍按旧名称计价，" +
                        "新记录需要另设一行。0 表示免费，留空表示未设置。",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.inkTertiary,
                )
                Spacer(Modifier.height(14.dp))
                PaperTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "搜索供应商或模型",
                    trailing = {
                        if (query.isNotEmpty()) {
                            PaperTextButton(
                                text = "清空",
                                onClick = { query = "" },
                                color = colors.inkTertiary,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    modifier = Modifier.testTag("model-prices-search"),
                )
                if (!notice.isNullOrBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = notice,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (noticeIsError) colors.danger else colors.inkTertiary,
                    )
                }
                Spacer(Modifier.height(18.dp))
            }

            if (filtered.isEmpty()) {
                item {
                    Text(
                        text = if (!ready) "正在读取模型…" else "还没有可设置单价的模型",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.inkSecondary,
                    )
                }
            } else {
                items(filtered, key = { it.key }) { row ->
                    val expanded = expandedKey == row.key
                    ModelPriceRowItem(
                        row = row,
                        expanded = expanded,
                        draft = draftFor(row),
                        onToggle = { expandedKey = if (expanded) null else row.key },
                        onDraftChange = { updateDraft(row, it) },
                        onSave = { draft ->
                            onSave(
                                row.providerName,
                                row.modelApiName,
                                PriceInput.parse(draft.input),
                                PriceInput.parse(draft.output),
                                draft.currency,
                            )
                        },
                        onClear = {
                            drafts = drafts - row.key
                            onClear(row.providerName, row.modelApiName)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ModelPriceRowItem(
    row: ModelPriceRow,
    expanded: Boolean,
    draft: PriceDraft,
    onToggle: () -> Unit,
    onDraftChange: (PriceDraft) -> Unit,
    onSave: (PriceDraft) -> Unit,
    onClear: () -> Unit,
) {
    val colors = PaperTheme.colors
    val summary = CostCalculator.priceSummary(row.price)
    val sourceLabel = if (row.historical) {
        "${row.providerName} · 历史模型"
    } else {
        row.providerName
    }
    val rowTag = "price-row-${row.providerName}-${row.modelApiName}"
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testTag(rowTag)
                .clickable(role = Role.Button, onClick = onToggle)
                .semantics {
                    role = Role.Button
                    contentDescription = "${row.displayName}，$sourceLabel，单价$summary，" +
                        if (expanded) "已展开" else "点击编辑"
                }
                .padding(vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = row.displayName,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.ink,
                )
                Text(
                    text = sourceLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkSecondary,
                )
            }
            Spacer(Modifier.width(12.dp))
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = if (row.price == null) colors.inkTertiary else colors.inkSecondary,
            )
        }
        if (expanded) {
            PriceEditor(
                row = row,
                draft = draft,
                onDraftChange = onDraftChange,
                onSave = onSave,
                onClear = onClear,
            )
        }
        HorizontalDivider(color = colors.rule.copy(alpha = 0.65f))
    }
}

@Composable
private fun PriceEditor(
    row: ModelPriceRow,
    draft: PriceDraft,
    onDraftChange: (PriceDraft) -> Unit,
    onSave: (PriceDraft) -> Unit,
    onClear: () -> Unit,
) {
    val colors = PaperTheme.colors
    val inputValue = PriceInput.parse(draft.input)
    val outputValue = PriceInput.parse(draft.output)
    val bothBlank = draft.input.isBlank() && draft.output.isBlank()
    val canSave = inputValue != null && outputValue != null
    val hint = when {
        canSave -> null
        bothBlank -> "输入与输出单价都留空表示未设置；要移除该行单价请点「清除」。"
        else -> "输入与输出单价需同时填写，缺一项不计入估算。"
    }
    val numberKeyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp, top = 2.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(Modifier.weight(1f)) {
                PaperFieldLabel("输入单价（每百万 Token）")
                PaperTextField(
                    value = draft.input,
                    onValueChange = { onDraftChange(draft.copy(input = PriceInput.sanitize(it))) },
                    placeholder = "未设置",
                    keyboardOptions = numberKeyboard,
                    modifier = Modifier.testTag("price-input-${row.modelApiName}"),
                )
            }
            Column(Modifier.weight(1f)) {
                PaperFieldLabel("输出单价（每百万 Token）")
                PaperTextField(
                    value = draft.output,
                    onValueChange = { onDraftChange(draft.copy(output = PriceInput.sanitize(it))) },
                    placeholder = "未设置",
                    keyboardOptions = numberKeyboard,
                    modifier = Modifier.testTag("price-output-${row.modelApiName}"),
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            PriceCurrency.all.forEach { currency ->
                PaperChoiceChip(
                    label = currency,
                    selected = PriceCurrency.normalize(draft.currency) == currency,
                    onClick = { onDraftChange(draft.copy(currency = currency)) },
                )
                Spacer(Modifier.width(8.dp))
            }
            Spacer(Modifier.weight(1f))
            PaperTextButton(
                text = "清除",
                onClick = onClear,
                color = colors.inkTertiary,
                style = MaterialTheme.typography.labelLarge,
                enabled = row.price != null,
            )
            PaperTextButton(
                text = "保存",
                onClick = { onSave(draft) },
                color = colors.inkSecondary,
                style = MaterialTheme.typography.labelLarge,
                enabled = canSave,
            )
        }
        Text(
            text = hint ?: "小数最多 6 位；0 是合法价格（免费）。保存后立即重算全部历史估算。",
            style = MaterialTheme.typography.labelSmall,
            color = if (hint == null) colors.inkTertiary else colors.inkSecondary,
        )
    }
}
