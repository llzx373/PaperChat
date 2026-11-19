package com.paperchat.feature.usage

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.paperchat.data.usage.CostCalculator
import com.paperchat.data.usage.CostLine
import com.paperchat.data.usage.CostSummary
import com.paperchat.data.usage.UsageDayStat
import com.paperchat.data.usage.UsageKind
import com.paperchat.data.usage.UsageSummary
import com.paperchat.feature.chat.PaperIcon
import com.paperchat.feature.chat.PaperTextButton
import com.paperchat.feature.chat.PaperTopBar
import com.paperchat.ui.component.PaperChoiceChip
import com.paperchat.ui.component.PaperFieldLabel
import com.paperchat.ui.component.PaperSectionTitle
import com.paperchat.ui.component.TokenFormat
import com.paperchat.ui.theme.PaperTheme
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun UsageStatsPage(
    state: UsageStatsUiState,
    onBack: () -> Unit,
    onSelectPeriod: (UsagePeriod) -> Unit,
    onSelectKind: (String?) -> Unit,
    onSelectMetric: (UsageMetric) -> Unit,
    onSelectDate: (LocalDate) -> Unit,
    onClear: () -> Unit,
    onOpenPrices: () -> Unit = {},
) {
    var confirmClear by remember { mutableStateOf(false) }
    val colors = PaperTheme.colors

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
                Text(
                    text = "使用统计",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                )
            },
            end = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "仅本机",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.inkTertiary,
                        modifier = Modifier.padding(end = 2.dp),
                    )
                    PaperTextButton(
                        text = "单价",
                        onClick = onOpenPrices,
                        color = colors.inkSecondary,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            },
        )

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .navigationBarsPadding()
                .testTag("usage-stats-list"),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 24.dp,
                end = 24.dp,
                top = 12.dp,
                bottom = 32.dp,
            ),
        ) {
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    UsagePeriod.entries.forEach { period ->
                        PaperChoiceChip(
                            label = period.label,
                            selected = state.period == period,
                            onClick = { onSelectPeriod(period) },
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        null to "全部用途",
                        UsageKind.CHAT to "对话",
                        UsageKind.COMPACT to "压缩",
                        UsageKind.CLARIFY to "澄清",
                        UsageKind.CONNECTION_TEST to "连接测试",
                    ).forEach { (kind, label) ->
                        PaperChoiceChip(
                            label = label,
                            selected = state.kind == kind,
                            onClick = { onSelectKind(kind) },
                        )
                    }
                }
                Spacer(Modifier.height(26.dp))
                UsageSummaryGrid(state.summary)
                UsageCostSummaryRow(summary = state.cost, onOpenPrices = onOpenPrices)
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "成功 ${state.summary.completedCount} · 失败 ${state.summary.failedCount} · " +
                        "停止/中断 ${state.summary.stoppedCount}" +
                        if (state.summary.unreportedCount > 0) {
                            " · ${state.summary.unreportedCount} 次未回报用量"
                        } else {
                            ""
                        },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkSecondary,
                )
                val clarificationTotal =
                    state.clarificationAnswered + state.clarificationSkipped
                if (clarificationTotal > 0) {
                    Spacer(Modifier.height(8.dp))
                    val skipRate = state.clarificationSkipped * 100 / clarificationTotal
                    Text(
                        text = "澄清：作答 ${state.clarificationAnswered} · " +
                            "跳过 ${state.clarificationSkipped}（${skipRate}%）",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkTertiary,
                    )
                }
                Spacer(Modifier.height(32.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PaperSectionTitle("近一年")
                    Spacer(Modifier.weight(1f))
                    UsageMetric.entries.forEach { metric ->
                        PaperChoiceChip(
                            label = metric.label,
                            selected = state.metric == metric,
                            onClick = { onSelectMetric(metric) },
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                }
                UsageYearHeatmap(
                    stats = state.days,
                    metric = state.metric,
                    selectedDate = state.selectedDate,
                    onSelectDate = onSelectDate,
                )
                Spacer(Modifier.height(12.dp))
                HeatmapLegend(state.metric)
                Spacer(Modifier.height(18.dp))
                SelectedDayDetails(
                    date = state.selectedDate,
                    stat = state.days.firstOrNull { it.day == state.selectedDate.toString() },
                )
                Spacer(Modifier.height(32.dp))
                PaperSectionTitle("供应商与模型")
            }

            if (state.models.isEmpty()) {
                item {
                    Text(
                        text = if (state.ready) "当前时间范围内还没有模型请求" else "正在读取使用记录…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.inkSecondary,
                    )
                }
            } else {
                items(state.models, key = {
                    listOf(it.providerId, it.modelId, it.providerName, it.modelApiName).joinToString(":")
                }) { model ->
                    val costText = CostCalculator.lineText(
                        state.modelCosts[CostCalculator.keyOf(model.providerName, model.modelApiName)]
                            ?: CostLine.Empty,
                    )
                    Column(Modifier.padding(bottom = 18.dp)) {
                        Text(
                            text = model.modelDisplayName,
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.ink,
                        )
                        Text(
                            text = model.providerName,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.inkSecondary,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = buildString {
                                append("${TokenFormat.exact(model.requestCount.toLong())} 次请求 · ")
                                append("${TokenFormat.compact(model.totalTokens)} Token")
                                if (model.unreportedCount > 0) {
                                    append(" · ${model.unreportedCount} 次未回报")
                                }
                                if (costText.isNotEmpty()) append(" · $costText")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.inkTertiary,
                        )
                        Spacer(Modifier.height(10.dp))
                        HorizontalDivider(color = colors.rule.copy(alpha = 0.65f))
                    }
                }
            }

            item {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "统计自功能启用后开始，旧消息不会估算回填。删除会话不会删除用量历史；统计只保存请求元数据，不上传。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkTertiary,
                )
                state.notice?.let { notice ->
                    Spacer(Modifier.height(12.dp))
                    Text(notice, style = MaterialTheme.typography.bodySmall, color = colors.danger)
                }
                Spacer(Modifier.height(22.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button) { confirmClear = true }
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    androidx.compose.material3.Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        tint = colors.danger,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "清除统计数据",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.danger,
                    )
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("清除全部使用统计？") },
            text = { Text("只删除请求与 Token 统计，不影响会话、供应商或设置。之后的请求会重新计入。") },
            confirmButton = {
                PaperTextButton(
                    text = "清除",
                    color = colors.danger,
                    onClick = {
                        confirmClear = false
                        onClear()
                    },
                )
            },
            dismissButton = {
                PaperTextButton(text = "取消", onClick = { confirmClear = false })
            },
        )
    }
}

@Composable
private fun UsageSummaryGrid(summary: UsageSummary) {
    val items = listOf(
        "模型请求" to TokenFormat.exact(summary.requestCount.toLong()),
        "输入 Token" to TokenFormat.compact(summary.inputTokens),
        "输出 Token" to TokenFormat.compact(summary.outputTokens),
        "总 Token" to TokenFormat.compact(summary.totalTokens),
    )
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        items.chunked(2).forEach { rowItems ->
            Row(Modifier.fillMaxWidth()) {
                rowItems.forEach { (label, value) ->
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = value,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Medium,
                            color = PaperTheme.colors.ink,
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodySmall,
                            color = PaperTheme.colors.inkSecondary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UsageCostSummaryRow(summary: CostSummary, onOpenPrices: () -> Unit) {
    val colors = PaperTheme.colors
    val text = CostCalculator.summaryText(summary)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 18.dp)
            .testTag("usage-cost-summary"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .semantics {
                    liveRegion = LiveRegionMode.Polite
                    contentDescription = "估算成本，${CostCalculator.spokenSummary(summary)}"
                },
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Medium,
                color = colors.ink,
            )
            Text(
                text = "估算成本",
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkSecondary,
            )
        }
        if (CostCalculator.needsPriceSetup(summary)) {
            PaperTextButton(
                text = "去设置",
                onClick = onOpenPrices,
                color = colors.inkSecondary,
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

@Composable
private fun UsageYearHeatmap(
    stats: List<UsageDayStat>,
    metric: UsageMetric,
    selectedDate: LocalDate,
    onSelectDate: (LocalDate) -> Unit,
) {
    val heatmap = remember(stats) { buildUsageHeatmap(stats) }
    val scroll = rememberScrollState()
    val colors = PaperTheme.colors
    val maxValue = stats.maxOfOrNull { it.metricValue(metric) }?.coerceAtLeast(1L) ?: 1L
    val cellSize = 48.dp

    LaunchedEffect(heatmap.weeks.size, scroll.maxValue) {
        scroll.scrollTo(scroll.maxValue)
    }

    Row {
        Column(Modifier.width(28.dp)) {
            Spacer(Modifier.height(22.dp))
            (0..6).forEach { day ->
                Box(Modifier.height(cellSize), contentAlignment = Alignment.CenterStart) {
                    if (day in listOf(0, 2, 4)) {
                        Text(
                            text = listOf("一", "三", "五")[day / 2],
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.inkTertiary,
                        )
                    }
                }
            }
        }
        Column(
            Modifier
                .weight(1f)
                .horizontalScroll(scroll),
        ) {
            Box(
                Modifier
                    .width(cellSize * heatmap.weeks.size)
                    .height(22.dp),
            ) {
                heatmap.monthMarkers.forEach { marker ->
                    Text(
                        text = marker.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.inkTertiary,
                        modifier = Modifier.offset(x = cellSize * marker.weekIndex),
                    )
                }
            }
            Row {
                heatmap.weeks.forEach { week ->
                    Column {
                        week.forEach { cell ->
                            Box(Modifier.size(cellSize), contentAlignment = Alignment.Center) {
                                val date = cell.date
                                if (date != null) {
                                    val value = cell.stat?.metricValue(metric) ?: 0L
                                    val unreported = metric == UsageMetric.TOKENS &&
                                        (cell.stat?.unreportedCount ?: 0) > 0 && value == 0L
                                    val level = if (value == 0L) 0 else ((value * 4 - 1) / maxValue + 1).toInt()
                                    val cellColor = when {
                                        unreported -> colors.accentWarm.copy(alpha = 0.35f)
                                        level == 0 -> colors.washSubtle
                                        else -> colors.accent.copy(alpha = 0.25f + level * 0.17f)
                                    }
                                    val borderColor = when {
                                        date == selectedDate -> colors.accent
                                        unreported -> colors.accentWarm
                                        date == LocalDate.now() -> colors.gold
                                        else -> colors.rule.copy(alpha = 0.55f)
                                    }
                                    val description = dayDescription(date, cell.stat, metric)
                                    Box(
                                        Modifier
                                            .size(cellSize)
                                            .testTag("usage-day-$date")
                                            .clickable { onSelectDate(date) }
                                            .semantics {
                                                contentDescription = description
                                                role = Role.Button
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Box(
                                            Modifier
                                                .size(18.dp)
                                                .clip(RoundedCornerShape(3.dp))
                                                .background(cellColor)
                                                .border(
                                                    width = if (date == selectedDate) 2.dp else 1.dp,
                                                    color = borderColor,
                                                    shape = RoundedCornerShape(3.dp),
                                                ),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeatmapLegend(metric: UsageMetric) {
    val colors = PaperTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = if (metric == UsageMetric.TOKENS) "颜色按当日总 Token 深浅变化" else "颜色按当日请求次数深浅变化",
            style = MaterialTheme.typography.labelSmall,
            color = colors.inkTertiary,
        )
        Spacer(Modifier.weight(1f))
        Text("少", style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary)
        Spacer(Modifier.width(4.dp))
        (0..4).forEach { level ->
            Box(
                Modifier
                    .padding(2.dp)
                    .size(10.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(
                        if (level == 0) colors.washSubtle else colors.accent.copy(alpha = 0.25f + level * 0.17f),
                    ),
            )
        }
        Text("多", style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary)
    }
}

@Composable
private fun SelectedDayDetails(date: LocalDate, stat: UsageDayStat?) {
    val colors = PaperTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .background(colors.washSubtle)
            .padding(14.dp),
    ) {
        Text(
            text = date.format(DateTimeFormatter.ofPattern("yyyy 年 M 月 d 日", Locale.CHINA)),
            style = MaterialTheme.typography.titleSmall,
            color = colors.ink,
        )
        Spacer(Modifier.height(6.dp))
        if (stat == null) {
            Text("这一天没有模型请求", style = MaterialTheme.typography.bodySmall, color = colors.inkSecondary)
        } else {
            Text(
                text = "${stat.requestCount} 次请求 · 输入 ${TokenFormat.compact(stat.inputTokens)} · " +
                    "输出 ${TokenFormat.compact(stat.outputTokens)} · 共 ${TokenFormat.compact(stat.totalTokens)} Token",
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkSecondary,
            )
            if (stat.unreportedCount > 0) {
                Text(
                    text = "${stat.unreportedCount} 次请求未返回 Token 用量",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.accentWarm,
                )
            }
        }
    }
}

private fun UsageDayStat.metricValue(metric: UsageMetric): Long = when (metric) {
    UsageMetric.TOKENS -> totalTokens
    UsageMetric.REQUESTS -> requestCount.toLong()
}

private fun dayDescription(date: LocalDate, stat: UsageDayStat?, metric: UsageMetric): String {
    if (stat == null) return "$date，没有模型请求"
    val value = if (metric == UsageMetric.TOKENS) "${stat.totalTokens} Token" else "${stat.requestCount} 次请求"
    val missing = if (stat.unreportedCount > 0) "，${stat.unreportedCount} 次未回报用量" else ""
    return "$date，$value$missing"
}
