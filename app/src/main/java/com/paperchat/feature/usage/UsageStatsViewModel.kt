package com.paperchat.feature.usage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.paperchat.AppContainer
import com.paperchat.data.settings.SettingsStore
import com.paperchat.data.usage.CostCalculator
import com.paperchat.data.usage.CostLine
import com.paperchat.data.usage.CostSummary
import com.paperchat.data.usage.UsageCostRow
import com.paperchat.data.usage.UsageDayStat
import com.paperchat.data.usage.UsageKind
import com.paperchat.data.usage.UsageModelStat
import com.paperchat.data.usage.UsageRepository
import com.paperchat.data.usage.UsageSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

enum class UsagePeriod(val label: String) {
    TODAY("今天"),
    SEVEN_DAYS("近 7 天"),
    THIRTY_DAYS("近 30 天"),
    YEAR("近一年"),
}

enum class UsageMetric(val label: String) {
    TOKENS("Token"),
    REQUESTS("请求次数"),
}

data class UsageStatsUiState(
    val ready: Boolean = false,
    val period: UsagePeriod = UsagePeriod.YEAR,
    val kind: String? = null,
    val metric: UsageMetric = UsageMetric.TOKENS,
    val summary: UsageSummary = UsageSummary(),
    val days: List<UsageDayStat> = emptyList(),
    val models: List<UsageModelStat> = emptyList(),
    val clarificationAnswered: Int = 0,
    val clarificationSkipped: Int = 0,
    val selectedDate: LocalDate = LocalDate.now(),
    /** R-08：当前时间范围 / 用途下的估算成本，按币种分别汇总。 */
    val cost: CostSummary = CostSummary(),
    /** R-08：模型分布每行的估算状态，键为 `providerName + modelApiName`。 */
    val modelCosts: Map<String, CostLine> = emptyMap(),
    val notice: String? = null,
)

private data class UsageContent(
    val ready: Boolean = false,
    val summary: UsageSummary = UsageSummary(),
    val days: List<UsageDayStat> = emptyList(),
    val models: List<UsageModelStat> = emptyList(),
    val clarificationAnswered: Int = 0,
    val clarificationSkipped: Int = 0,
    val cost: CostSummary = CostSummary(),
    val modelCosts: Map<String, CostLine> = emptyMap(),
)

@OptIn(ExperimentalCoroutinesApi::class)
class UsageStatsViewModel(
    private val repository: UsageRepository,
    private val settingsStore: SettingsStore,
) : ViewModel() {
    private val _state = MutableStateFlow(UsageStatsUiState())
    private val query = MutableStateFlow(UsagePeriod.YEAR to null as String?)
    private val content = query.flatMapLatest { (period, kind) ->
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val end = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val yearStart = today.minusDays(364).atStartOfDay(zone).toInstant().toEpochMilli()
        val periodStart = when (period) {
            UsagePeriod.TODAY -> today
            UsagePeriod.SEVEN_DAYS -> today.minusDays(6)
            UsagePeriod.THIRTY_DAYS -> today.minusDays(29)
            UsagePeriod.YEAR -> today.minusDays(364)
        }
        val periodStartMs = periodStart.atStartOfDay(zone).toInstant().toEpochMilli()
        combine(
            repository.observeDays(yearStart, end, kind),
            repository.observeModels(periodStartMs, end, kind),
            repository.observeClarificationCounts(periodStartMs, end),
            repository.observeCostRows(periodStartMs, end, kind),
            settingsStore.modelPricesFlow,
        ) { days, models, clarifications, costRows, prices ->
            // R-08：每次价格或用量变化都整体重算，不缓存历史结果。
            val pricesByKey = CostCalculator.lookup(prices)
            val costRowsByKey = costRows.associateBy {
                CostCalculator.keyOf(it.providerName, it.modelApiName)
            }
            UsageContent(
                ready = true,
                summary = UsageSummary.from(
                    days.filter { LocalDate.parse(it.day) >= periodStart },
                ),
                days = days,
                models = models,
                clarificationAnswered = clarifications.first,
                clarificationSkipped = clarifications.second,
                cost = CostCalculator.estimate(costRows, prices),
                modelCosts = models.associate { model ->
                    val key = CostCalculator.keyOf(model.providerName, model.modelApiName)
                    // 成本聚合与模型分布用同一段 WHERE，键一一对应；缺失时不猜，按空处理。
                    key to CostCalculator.modelLine(
                        costRowsByKey[key] ?: UsageCostRow(
                            providerName = model.providerName,
                            modelApiName = model.modelApiName,
                            inputTokens = 0,
                            outputTokens = 0,
                            measuredCount = 0,
                            unreportedCount = model.unreportedCount,
                        ),
                        pricesByKey[key],
                    )
                },
            )
        }
    }.flowOn(Dispatchers.Default)
        .catch { error ->
            _state.update {
                it.copy(ready = true, notice = error.message ?: "使用统计读取失败")
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UsageContent())

    val state = combine(_state, content) { state, content ->
        if (!content.ready) {
            state
        } else {
            state.copy(
                ready = true,
                summary = content.summary,
                days = content.days,
                models = content.models,
                clarificationAnswered = content.clarificationAnswered,
                clarificationSkipped = content.clarificationSkipped,
                cost = content.cost,
                modelCosts = content.modelCosts,
                notice = null,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UsageStatsUiState())

    fun selectPeriod(period: UsagePeriod) {
        _state.update { it.copy(period = period) }
        query.value = period to query.value.second
    }

    fun selectKind(kind: String?) {
        _state.update { it.copy(kind = kind) }
        query.value = query.value.first to kind
    }

    fun selectMetric(metric: UsageMetric) = _state.update { it.copy(metric = metric) }

    fun selectDate(date: LocalDate) = _state.update { it.copy(selectedDate = date) }

    fun clearStats() {
        viewModelScope.launch {
            runCatching { repository.clearAll() }
                .onFailure { error ->
                    _state.update { it.copy(notice = error.message ?: "统计数据清除失败") }
                }
        }
    }

    fun clearNotice() = _state.update { it.copy(notice = null) }

    companion object {
        fun kindLabel(kind: String?): String = when (kind) {
            UsageKind.CHAT -> "对话"
            UsageKind.COMPACT -> "上下文压缩"
            UsageKind.CLARIFY -> "澄清判定"
            UsageKind.CONNECTION_TEST -> "连接测试"
            else -> "全部用途"
        }

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                UsageStatsViewModel(container.usageRepository, container.settingsStore)
            }
        }
    }
}
