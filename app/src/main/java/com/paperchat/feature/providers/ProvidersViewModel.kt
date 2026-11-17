package com.paperchat.feature.providers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.paperchat.AppContainer
import com.paperchat.data.ModelEntity
import com.paperchat.data.ProviderEntity
import com.paperchat.data.ProviderRepository
import com.paperchat.data.model.ModelDefaults2026
import com.paperchat.data.usage.UsageKind
import com.paperchat.data.usage.UsageRequest
import com.paperchat.network.ConnectionTester
import com.paperchat.network.ConnectionTestResult
import com.paperchat.network.ProviderProtocol
import com.paperchat.network.models.ModelListClient
import com.paperchat.network.models.ModelListOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ProviderCard(
    val provider: ProviderEntity,
    val totalModels: Int,
    val enabledModels: Int,
)

sealed interface ConnectionTestState {
    data object Idle : ConnectionTestState
    data object Testing : ConnectionTestState
    data class Finished(val result: ConnectionTestResult) : ConnectionTestState
}

data class ProvidersUiState(
    val cards: List<ProviderCard> = emptyList(),
    val selectedProviderId: String? = null,
    val selectedProvider: ProviderEntity? = null,
    val selectedKey: String = "",
    val models: List<ModelEntity> = emptyList(),
    val loadingModels: Boolean = false,
    val modelError: String? = null,
    val connectionTest: ConnectionTestState = ConnectionTestState.Idle,
    val saving: Boolean = false,
    val error: String? = null,
)

class ProvidersViewModel(
    private val providerRepository: ProviderRepository,
    private val modelListClient: ModelListClient,
    private val connectionTester: ConnectionTester,
) : ViewModel() {

    private val _state = MutableStateFlow(ProvidersUiState())
    private val cards = combine(
        providerRepository.observeProviders(),
        providerRepository.observeModelCounts(),
    ) { providers, counts ->
        val countMap = counts.associateBy { it.providerId }
        providers.map { provider ->
            val count = countMap[provider.id]
            ProviderCard(
                provider = provider,
                totalModels = count?.total ?: 0,
                enabledModels = count?.enabled ?: 0,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val state = combine(_state, cards) { state, cards ->
        state.copy(cards = cards)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProvidersUiState())

    private var modelsJob: Job? = null
    private var selectionGeneration = 0L

    fun openProvider(providerId: String) =
        openProviderInternal(providerId, forceRefreshModels = false)

    private fun openProviderInternal(providerId: String, forceRefreshModels: Boolean) {
        val generation = ++selectionGeneration
        modelsJob?.cancel()
        _state.update {
            it.copy(
                selectedProviderId = providerId,
                selectedProvider = null,
                selectedKey = "",
                models = emptyList(),
                loadingModels = false,
                modelError = null,
                connectionTest = ConnectionTestState.Idle,
                error = null,
            )
        }

        modelsJob = viewModelScope.launch {
            providerRepository.observeModels(providerId).collect { models ->
                if (generation == selectionGeneration) {
                    _state.update { it.copy(models = models) }
                }
            }
        }

        viewModelScope.launch {
            val provider = withContext(Dispatchers.IO) {
                providerRepository.getProvider(providerId)
            } ?: return@launch
            val key = withContext(Dispatchers.IO) { providerRepository.getKey(providerId) }
            val models = withContext(Dispatchers.IO) { providerRepository.getModels(providerId) }
            if (generation != selectionGeneration) return@launch
            _state.update {
                it.copy(
                    selectedProvider = provider,
                    selectedKey = key,
                    models = models,
                )
            }
            if (models.isEmpty() || forceRefreshModels) {
                refreshModels(providerId)
            }
        }
    }

    fun closeProvider() {
        selectionGeneration++
        modelsJob?.cancel()
        _state.update {
            it.copy(
                selectedProviderId = null,
                selectedProvider = null,
                selectedKey = "",
                models = emptyList(),
                loadingModels = false,
                modelError = null,
                connectionTest = ConnectionTestState.Idle,
            )
        }
    }

    fun createProvider(
        name: String,
        protocol: ProviderProtocol,
        baseUrl: String,
        apiKey: String,
        allowCleartext: Boolean,
        allowInsecureTls: Boolean,
        onCreated: (String) -> Unit,
    ) {
        viewModelScope.launch {
            _state.update { it.copy(saving = true, error = null) }
            try {
                when (
                    val result = providerRepository.createProvider(
                        name = name,
                        protocol = protocol,
                        baseUrl = baseUrl,
                        apiKey = apiKey,
                        allowCleartext = allowCleartext,
                        allowInsecureTls = allowInsecureTls,
                    )
                ) {
                    is com.paperchat.data.CreateProviderResult.Success -> {
                        _state.update { it.copy(saving = false, error = null) }
                        onCreated(result.provider.id)
                    }

                    is com.paperchat.data.CreateProviderResult.Error -> {
                        _state.update { it.copy(saving = false, error = result.message) }
                    }
                }
            } catch (error: Exception) {
                _state.update {
                    it.copy(
                        saving = false,
                        error = error.message ?: "供应商保存失败",
                    )
                }
            }
        }
    }

    fun updateProvider(provider: ProviderEntity, key: String) {
        viewModelScope.launch {
            _state.update { it.copy(saving = true, error = null) }
            try {
                val error = withContext(Dispatchers.IO) {
                    providerRepository.updateProvider(provider, key)
                }
                _state.update { it.copy(saving = false, error = error) }
                if (error == null) openProviderInternal(provider.id, forceRefreshModels = true)
            } catch (error: Exception) {
                _state.update {
                    it.copy(
                        saving = false,
                        error = error.message ?: "供应商保存失败",
                    )
                }
            }
        }
    }

    fun deleteProvider(providerId: String, onDeleted: () -> Unit) {
        viewModelScope.launch {
            val deleted = withContext(Dispatchers.IO) {
                providerRepository.deleteProvider(providerId)
            }
            if (deleted) {
                closeProvider()
                onDeleted()
            } else {
                _state.update { it.copy(error = "该供应商不可删除") }
            }
        }
    }

    fun setDefaultProvider(providerId: String) {
        viewModelScope.launch {
            providerRepository.setDefaultProvider(providerId)
            _state.update { it.copy(error = null) }
        }
    }

    fun refreshModels(
        providerId: String? = _state.value.selectedProviderId,
        protocol: ProviderProtocol? = null,
        baseUrl: String? = null,
        apiKey: String? = null,
        allowCleartext: Boolean? = null,
        allowInsecureTls: Boolean? = null,
    ) {
        val provider = _state.value.selectedProvider
        if (provider == null || providerId == null || provider.id != providerId) return
        val generation = selectionGeneration
        viewModelScope.launch {
            _state.update { it.copy(loadingModels = true, modelError = null) }
            try {
                val key = apiKey ?: withContext(Dispatchers.IO) {
                    providerRepository.getKey(provider.id)
                }
                val result = modelListClient.fetch(
                    protocol = protocol ?: ProviderProtocol.fromId(provider.protocol),
                    baseUrl = baseUrl ?: provider.baseUrl,
                    apiKey = key,
                    allowCleartext = allowCleartext ?: provider.allowCleartext,
                    allowInsecureTls = allowInsecureTls ?: provider.allowInsecureTls,
                )
                if (generation != selectionGeneration) return@launch
                when (result) {
                    is ModelListOutcome.Success -> {
                        val chatModels = result.models.filter {
                            ModelDefaults2026.isChatModel(it.apiName)
                        }
                        if (chatModels.isEmpty()) {
                            _state.update {
                                it.copy(
                                    loadingModels = false,
                                    modelError = "API 返回的模型中没有可用的对话模型",
                                )
                            }
                        } else {
                            withContext(Dispatchers.IO) {
                                providerRepository.upsertFetchedModels(provider.id, result.models)
                            }
                            if (generation == selectionGeneration) {
                                _state.update {
                                    it.copy(loadingModels = false, modelError = null)
                                }
                            }
                        }
                    }

                    is ModelListOutcome.Failed -> _state.update {
                        it.copy(loadingModels = false, modelError = result.message)
                    }
                }
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (error: Exception) {
                if (generation == selectionGeneration) {
                    _state.update {
                        it.copy(
                            loadingModels = false,
                            modelError = error.message ?: "模型列表读取失败",
                        )
                    }
                }
            }
        }
    }

    fun addCustomModel(apiName: String, displayName: String) {
        val provider = _state.value.selectedProvider ?: return
        viewModelScope.launch {
            val model = withContext(Dispatchers.IO) {
                providerRepository.addCustomModel(provider.id, apiName, displayName)
            }
            if (model == null) {
                _state.update { it.copy(modelError = "模型名为空或已存在") }
            } else {
                _state.update { it.copy(modelError = null) }
            }
        }
    }

    fun setProviderEnabled(providerId: String, enabled: Boolean) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                providerRepository.setProviderEnabled(providerId, enabled)
            }
            val provider = withContext(Dispatchers.IO) {
                providerRepository.getProvider(providerId)
            }
            _state.update { it.copy(selectedProvider = provider) }
        }
    }

    fun setModelEnabled(modelId: String, enabled: Boolean) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                providerRepository.setModelEnabled(modelId, enabled)
            }
        }
    }

    fun setModelDefault(providerId: String, modelId: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                providerRepository.setModelDefault(providerId, modelId)
            }
        }
    }

    fun updateModel(model: ModelEntity) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                providerRepository.updateModel(
                    model.copy(capabilitiesOverridden = true),
                )
            }
        }
    }

    fun deleteModel(modelId: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                providerRepository.deleteModel(modelId)
            }
        }
    }

    fun restoreModel(modelId: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                providerRepository.restoreModel(modelId)
            }
        }
    }

    fun testConnection(provider: ProviderEntity, key: String) {
        val model = _state.value.models.firstOrNull {
            it.isDefault && it.enabled && !it.hidden && it.available
        } ?: _state.value.models.firstOrNull { it.enabled && !it.hidden && it.available }
        if (model == null) {
            _state.update {
                it.copy(
                    connectionTest = ConnectionTestState.Finished(
                        ConnectionTestResult(false, 0, "请先添加并启用一个可用模型"),
                    ),
                )
            }
            return
        }

        val generation = selectionGeneration
        _state.update { it.copy(connectionTest = ConnectionTestState.Testing) }
        viewModelScope.launch {
            try {
                val result = connectionTester.test(
                    protocol = ProviderProtocol.fromId(provider.protocol),
                    apiKey = key,
                    baseUrl = provider.baseUrl,
                    model = model.apiName,
                    allowCleartext = provider.allowCleartext,
                    allowInsecureTls = provider.allowInsecureTls,
                    streaming = model.supportsStreaming,
                    usageRequest = UsageRequest(
                        providerId = provider.id,
                        providerName = provider.name,
                        modelId = model.id,
                        modelApiName = model.apiName,
                        modelDisplayName = model.displayName,
                        protocol = provider.protocol,
                        requestKind = UsageKind.CONNECTION_TEST,
                    ),
                )
                withContext(Dispatchers.IO) {
                    providerRepository.updateProviderTest(provider.id, result.ok, result.message)
                }
                if (generation == selectionGeneration) {
                    _state.update { it.copy(connectionTest = ConnectionTestState.Finished(result)) }
                }
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (error: Exception) {
                if (generation == selectionGeneration) {
                    _state.update {
                        it.copy(
                            connectionTest = ConnectionTestState.Finished(
                                ConnectionTestResult(
                                    ok = false,
                                    latencyMs = 0,
                                    message = error.message ?: "连接测试失败",
                                ),
                            ),
                        )
                    }
                }
            }
        }
    }

    fun clearConnectionTest() {
        _state.update { it.copy(connectionTest = ConnectionTestState.Idle) }
    }

    fun clearError() {
        _state.update { it.copy(error = null) }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                ProvidersViewModel(
                    providerRepository = container.providerRepository,
                    modelListClient = container.modelListClient,
                    connectionTester = container.connectionTester,
                )
            }
        }
    }
}
