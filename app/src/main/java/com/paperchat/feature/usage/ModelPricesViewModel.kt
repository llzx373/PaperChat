package com.paperchat.feature.usage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.paperchat.AppContainer
import com.paperchat.data.ModelWithProvider
import com.paperchat.data.ProviderRepository
import com.paperchat.data.settings.ModelPrice
import com.paperchat.data.settings.ModelPrices
import com.paperchat.data.settings.PriceCurrency
import com.paperchat.data.settings.SettingsStore
import com.paperchat.data.usage.UsageModelKey
import com.paperchat.data.usage.UsageRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 单价编辑页的一行：当前模型（含禁用 / 隐藏 / 不可用）或使用记录里的历史模型。 */
data class ModelPriceRow(
    val providerName: String,
    val modelApiName: String,
    val displayName: String,
    val historical: Boolean,
    val price: ModelPrice?,
) {
    val key: String get() = ModelPrices.keyOf(providerName, modelApiName)
}

data class ModelPricesUiState(
    val ready: Boolean = false,
    val rows: List<ModelPriceRow> = emptyList(),
    val saving: Boolean = false,
    /** 行内提示：保存成功或「单价保存失败」。 */
    val notice: String? = null,
    val noticeIsError: Boolean = false,
)

/**
 * R-08：单价编辑页的状态。
 *
 * 保存防抖 350ms（与设置页一致）；保存失败只提示「单价保存失败」，编辑值由页面保留。
 */
class ModelPricesViewModel(
    private val providerRepository: ProviderRepository,
    usageRepository: UsageRepository,
    private val settingsStore: SettingsStore,
) : ViewModel() {
    private val _state = MutableStateFlow(ModelPricesUiState())
    private val saveJobs = mutableMapOf<String, Job>()

    private val rows: StateFlow<List<ModelPriceRow>?> = combine(
        providerRepository.observeAllModels(),
        usageRepository.observeUsageModelKeys(),
        settingsStore.modelPricesFlow,
    ) { models, history, prices ->
        buildRows(models, history, prices)
    }.catch { error ->
        _state.update {
            it.copy(ready = true, notice = error.message ?: "单价读取失败", noticeIsError = true)
        }
        emit(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val state: StateFlow<ModelPricesUiState> = combine(_state, rows) { state, rows ->
        if (rows == null) state else state.copy(ready = true, rows = rows)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ModelPricesUiState())

    /** 保存单行单价；输入与输出必须同时给出，0 是合法价格。 */
    fun save(
        providerName: String,
        modelApiName: String,
        inputPerMillion: Double?,
        outputPerMillion: Double?,
        currency: String,
    ) {
        if (inputPerMillion == null || outputPerMillion == null) return
        val key = ModelPrices.keyOf(providerName, modelApiName)
        val price = ModelPrice(
            providerName = providerName,
            modelApiName = modelApiName,
            inputPerMillion = inputPerMillion,
            outputPerMillion = outputPerMillion,
            currency = PriceCurrency.normalize(currency),
            updatedAt = System.currentTimeMillis(),
        )
        saveJobs.remove(key)?.cancel()
        _state.update { it.copy(saving = true, notice = null, noticeIsError = false) }
        saveJobs[key] = viewModelScope.launch {
            delay(SAVE_DEBOUNCE_MS)
            runCatching {
                withContext(Dispatchers.IO) { settingsStore.saveModelPrice(price) }
            }.onSuccess {
                _state.update { it.copy(saving = false, notice = "已保存", noticeIsError = false) }
            }.onFailure {
                _state.update { it.copy(saving = false, notice = "单价保存失败", noticeIsError = true) }
            }
        }
    }

    fun clear(providerName: String, modelApiName: String) {
        val key = ModelPrices.keyOf(providerName, modelApiName)
        saveJobs.remove(key)?.cancel()
        runCatching { settingsStore.clearModelPrice(providerName, modelApiName) }
            .onSuccess {
                _state.update { it.copy(saving = false, notice = "已清除", noticeIsError = false) }
            }
            .onFailure {
                _state.update { it.copy(saving = false, notice = "单价保存失败", noticeIsError = true) }
            }
    }

    fun clearNotice() = _state.update { it.copy(notice = null, noticeIsError = false) }

    private fun buildRows(
        models: List<ModelWithProvider>,
        history: List<UsageModelKey>,
        prices: List<ModelPrice>,
    ): List<ModelPriceRow> {
        val priceByKey = CostLookup(prices)
        val rows = LinkedHashMap<String, ModelPriceRow>()
        models.forEach { entry ->
            val key = ModelPrices.keyOf(entry.providerName, entry.model.apiName)
            if (rows.containsKey(key)) return@forEach
            rows[key] = ModelPriceRow(
                providerName = entry.providerName,
                modelApiName = entry.model.apiName,
                displayName = entry.model.displayName,
                historical = false,
                price = priceByKey[entry.providerName, entry.model.apiName],
            )
        }
        history.forEach { entry ->
            val key = ModelPrices.keyOf(entry.providerName, entry.modelApiName)
            if (rows.containsKey(key)) return@forEach
            rows[key] = ModelPriceRow(
                providerName = entry.providerName,
                modelApiName = entry.modelApiName,
                displayName = entry.modelDisplayName,
                historical = true,
                price = priceByKey[entry.providerName, entry.modelApiName],
            )
        }
        return rows.values.sortedWith(
            compareBy({ it.historical }, { it.providerName }, { it.displayName }, { it.modelApiName }),
        )
    }

    companion object {
        const val SAVE_DEBOUNCE_MS = 350L

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                ModelPricesViewModel(
                    providerRepository = container.providerRepository,
                    usageRepository = container.usageRepository,
                    settingsStore = container.settingsStore,
                )
            }
        }
    }
}

private class CostLookup(prices: List<ModelPrice>) {
    private val byKey = prices.associateBy { ModelPrices.keyOf(it.providerName, it.modelApiName) }

    operator fun get(providerName: String, modelApiName: String): ModelPrice? =
        byKey[ModelPrices.keyOf(providerName, modelApiName)]
}
