package com.paperchat.data

import androidx.room.withTransaction
import com.paperchat.data.model.ModelDefaults2026
import com.paperchat.data.model.ModelFallback
import com.paperchat.data.settings.SecretStore
import com.paperchat.data.settings.SettingsStore
import com.paperchat.network.NetworkSecurity
import com.paperchat.network.ProviderProtocol
import com.paperchat.network.models.FetchedModel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

data class ActiveProvider(
    val provider: ProviderEntity,
    val model: ModelEntity,
    val apiKey: String,
)

data class SearchCredentials(
    val apiKey: String,
    val baseUrl: String,
)

sealed interface CreateProviderResult {
    data class Success(val provider: ProviderEntity) : CreateProviderResult
    data class Error(val message: String) : CreateProviderResult
}

class ProviderRepository(
    private val dao: ProviderDao,
    private val database: PaperChatDatabase,
    private val secrets: SecretStore,
    private val settingsStore: SettingsStore,
) {
    private val seedMutex = Mutex()

    fun observeProviders() = dao.observeProviders()
    fun observeModels(providerId: String) = dao.observeModels(providerId)
    fun observeEnabledModels() = dao.observeEnabledModels()
    fun observeModelCounts() = dao.observeModelCounts()

    /** R-08：全部模型（含禁用、隐藏、不可用），单价编辑页使用。 */
    fun observeAllModels() = dao.observeAllModels()

    suspend fun getProviders() = dao.getProviders()
    suspend fun getProvider(id: String) = dao.getProvider(id)
    suspend fun getModel(id: String) = dao.getModel(id)
    suspend fun getModels(providerId: String) = dao.getModels(providerId)

    suspend fun getKey(providerId: String): String =
        secrets.get(keyAlias(providerId)) ?: ""

    suspend fun hasKey(providerId: String): Boolean = getKey(providerId).isNotBlank()

    suspend fun saveKey(providerId: String, key: String) {
        if (key.isBlank()) {
            secrets.remove(keyAlias(providerId))
        } else {
            secrets.put(keyAlias(providerId), key)
        }
    }

    suspend fun seedIfNeeded(deepSeekKey: String, siliconFlowKey: String) {
        seedMutex.withLock {
            database.withTransaction {
                val existing = dao.getProviders()
                var locked = existing.firstOrNull { it.isLocked }
                if (locked == null) {
                    locked = createProviderInternal(
                        name = "DeepSeek",
                        protocol = ProviderProtocol.OPENAI_RESPONSES,
                        baseUrl = "https://api.deepseek.com",
                        key = deepSeekKey.ifBlank { settingsStore.legacyDeepSeekKey() },
                        locked = true,
                        isDefault = existing.none { it.isDefault },
                    )
                }
                if (dao.getModels(locked.id).isEmpty()) {
                    seedDeepSeekModels(locked.id)
                }

                if (!settingsStore.presetsSeeded) {
                    if (
                        siliconFlowKey.isNotBlank() &&
                        dao.getProviderByName("SiliconFlow") == null
                    ) {
                        createProviderInternal(
                            name = "SiliconFlow",
                            protocol = ProviderProtocol.OPENAI,
                            baseUrl = "https://api.siliconflow.cn/v1",
                            key = siliconFlowKey,
                            locked = false,
                            isDefault = false,
                        )
                    }

                    settingsStore.loadLegacyProviders()
                        .filter { it.id == "openai" || it.id == "anthropic" }
                        .filter { it.apiKey.isNotBlank() }
                        .forEach { legacy ->
                            val name = if (legacy.id == "anthropic") "Anthropic" else "OpenAI"
                            if (dao.getProviderByName(name) == null) {
                                val provider = createProviderInternal(
                                    name = name,
                                    protocol = if (legacy.id == "anthropic") {
                                        ProviderProtocol.ANTHROPIC
                                    } else {
                                        ProviderProtocol.OPENAI
                                    },
                                    baseUrl = legacy.baseUrl,
                                    key = legacy.apiKey,
                                    locked = false,
                                    isDefault = false,
                                )
                                if (legacy.model.isNotBlank()) {
                                    insertModelInternal(
                                        providerId = provider.id,
                                        apiName = legacy.model,
                                        source = ModelSource.CUSTOM,
                                        enabled = true,
                                        isDefault = true,
                                        sortOrder = 0,
                                    )
                                }
                            }
                        }

                    settingsStore.presetsSeeded = true
                }

                if (dao.getDefaultProvider() == null) {
                    val fallback = dao.getLockedProvider() ?: dao.getFirstEnabledProvider()
                    fallback?.let { dao.setDefaultProvider(it.id) }
                }
            }
        }
    }

    suspend fun createProvider(
        name: String,
        protocol: ProviderProtocol,
        baseUrl: String,
        apiKey: String,
        allowCleartext: Boolean = false,
        allowInsecureTls: Boolean = false,
    ): CreateProviderResult = database.withTransaction {
        val cleanName = name.trim()
        val cleanBase = normalizeBaseUrl(baseUrl)
        if (cleanName.isBlank()) {
            return@withTransaction CreateProviderResult.Error("请填写供应商名称")
        }
        if (cleanBase.isBlank()) {
            return@withTransaction CreateProviderResult.Error("请填写接入端点")
        }
        NetworkSecurity.validateEndpoint(cleanBase, allowCleartext)?.let { message ->
            return@withTransaction CreateProviderResult.Error(message)
        }
        if (dao.getProviderByName(cleanName) != null) {
            return@withTransaction CreateProviderResult.Error("已存在同名供应商")
        }

        val provider = createProviderInternal(
            name = cleanName,
            protocol = protocol,
            baseUrl = cleanBase,
            key = apiKey.trim(),
            locked = false,
            isDefault = dao.getDefaultProvider() == null,
            allowCleartext = allowCleartext,
            allowInsecureTls = allowInsecureTls,
        )
        CreateProviderResult.Success(provider)
    }

    suspend fun updateProvider(
        provider: ProviderEntity,
        apiKey: String? = null,
    ): String? {
        val cleanName = provider.name.trim()
        if (cleanName.isBlank()) return "请填写供应商名称"
        val duplicate = dao.getProviderByName(cleanName)
        if (duplicate != null && duplicate.id != provider.id) return "已存在同名供应商"
        if (
            provider.isLocked &&
            ProviderProtocol.fromId(provider.protocol) != ProviderProtocol.OPENAI_RESPONSES
        ) {
            return "DeepSeek 固定使用 Responses API"
        }
        val cleanBase = normalizeBaseUrl(provider.baseUrl)
        NetworkSecurity.validateEndpoint(cleanBase, provider.allowCleartext)
            ?.let { return it }
        dao.updateProvider(
            provider.copy(
                name = cleanName,
                baseUrl = cleanBase,
                updatedAt = System.currentTimeMillis(),
            ),
        )
        if (apiKey != null) saveKey(provider.id, apiKey.trim())
        return null
    }

    suspend fun deleteProvider(providerId: String): Boolean = database.withTransaction {
        val provider = dao.getProvider(providerId) ?: return@withTransaction false
        if (provider.isLocked) return@withTransaction false

        dao.clearConversationProvider(providerId)
        dao.deleteProvider(provider)
        secrets.remove(keyAlias(providerId))

        if (provider.isDefault) {
            val fallback = dao.getLockedProvider() ?: dao.getFirstEnabledProvider()
            fallback?.let { dao.setDefaultProvider(it.id) }
        }
        true
    }

    suspend fun setDefaultProvider(providerId: String) {
        val provider = dao.getProvider(providerId) ?: return
        dao.setDefaultProvider(providerId)
        if (!provider.enabled) {
            dao.updateProvider(provider.copy(enabled = true, updatedAt = System.currentTimeMillis()))
        }
    }

    suspend fun setProviderEnabled(providerId: String, enabled: Boolean) = database.withTransaction {
        val provider = dao.getProvider(providerId) ?: return@withTransaction
        if (provider.isLocked && !enabled) return@withTransaction

        dao.updateProvider(
            provider.copy(
                enabled = enabled,
                updatedAt = System.currentTimeMillis(),
            ),
        )

        if (!enabled && provider.isDefault) {
            val fallback = dao.getProviders()
                .filter { it.id != providerId && it.enabled }
                .sortedWith(
                    compareByDescending<ProviderEntity> { it.isDefault }
                        .thenBy { it.sortOrder },
                )
                .firstOrNull()
            if (fallback != null) {
                dao.setDefaultProvider(fallback.id)
            } else {
                dao.clearDefaultProviders()
            }
        }

        if (enabled && dao.getDefaultProvider() == null) {
            dao.setDefaultProvider(providerId)
        }
    }

    suspend fun updateProviderTest(providerId: String, ok: Boolean, message: String?) {
        dao.updateProviderTest(providerId, System.currentTimeMillis(), ok, message)
    }

    suspend fun upsertFetchedModels(
        providerId: String,
        fetched: List<FetchedModel>,
    ): List<ModelEntity> = database.withTransaction {
        val now = System.currentTimeMillis()
        val existing = dao.getModels(providerId).associateBy { it.apiName }
        val seen = mutableListOf<String>()

        fetched
            .filter { ModelDefaults2026.isChatModel(it.apiName) }
            .distinctBy { it.apiName.trim() }
            .forEachIndexed { index, item ->
                val apiName = item.apiName.trim()
                if (apiName.isBlank()) return@forEachIndexed
                seen += apiName
                val defaults = ModelDefaults2026.resolve(apiName)
                val current = existing[apiName]

                if (current != null) {
                    val updated = current.copy(
                        available = true,
                        lastSeenAt = now,
                        updatedAt = now,
                        curated = if (current.capabilitiesOverridden) current.curated else defaults.curated,
                        contextWindow = if (current.capabilitiesOverridden) {
                            current.contextWindow
                        } else {
                            defaults.contextWindow
                        },
                        maxOutputTokens = if (current.capabilitiesOverridden) {
                            current.maxOutputTokens
                        } else {
                            defaults.maxOutputTokens
                        },
                        supportsVision = if (current.capabilitiesOverridden) {
                            current.supportsVision
                        } else {
                            defaults.supportsVision
                        },
                        supportsTools = if (current.capabilitiesOverridden) {
                            current.supportsTools
                        } else {
                            defaults.supportsTools
                        },
                        supportsStreaming = if (current.capabilitiesOverridden) {
                            current.supportsStreaming
                        } else {
                            defaults.supportsStreaming
                        },
                        supportsReasoning = if (current.capabilitiesOverridden) {
                            current.supportsReasoning
                        } else {
                            defaults.supportsReasoning
                        },
                        sortOrder = if (current.isDefault) current.sortOrder else index,
                    )
                    dao.updateModel(updated)
                } else {
                    val displayName = item.displayName?.takeIf { it.isNotBlank() }
                        ?: defaults.displayName
                        ?: apiName.substringAfterLast('/')
                    dao.insertModel(
                        ModelEntity(
                            id = UUID.randomUUID().toString(),
                            providerId = providerId,
                            apiName = apiName,
                            displayName = displayName,
                            enabled = false,
                            available = true,
                            hidden = false,
                            isDefault = false,
                            source = ModelSource.FETCHED,
                            curated = defaults.curated,
                            contextWindow = defaults.contextWindow,
                            maxOutputTokens = defaults.maxOutputTokens,
                            supportsVision = defaults.supportsVision,
                            supportsTools = defaults.supportsTools,
                            supportsStreaming = defaults.supportsStreaming,
                            supportsReasoning = defaults.supportsReasoning,
                            capabilitiesOverridden = false,
                            sortOrder = index,
                            lastSeenAt = now,
                            createdAt = now,
                            updatedAt = now,
                        ),
                    )
                }
            }

        if (seen.isEmpty()) {
            dao.markAllFetchedUnavailable(providerId)
        } else {
            dao.markFetchedUnavailable(providerId, seen)
        }

        val models = dao.getModels(providerId)
        val hasDefault = models.any { it.isDefault && it.available && !it.hidden }
        if (!hasDefault) {
            val candidate = models
                .filter { it.available && !it.hidden && it.source == ModelSource.FETCHED }
                .sortedWith(compareByDescending<ModelEntity> { it.curated }.thenBy { it.sortOrder })
                .firstOrNull()
            if (candidate != null) {
                dao.clearDefaultModels(providerId)
                dao.updateModel(
                    candidate.copy(
                        enabled = true,
                        isDefault = true,
                        hidden = false,
                        updatedAt = now,
                    ),
                )
            }
        }

        dao.getModels(providerId)
    }

    suspend fun addCustomModel(
        providerId: String,
        apiName: String,
        displayName: String,
    ): ModelEntity? = database.withTransaction {
        val clean = apiName.trim()
        if (clean.isBlank()) return@withTransaction null
        if (dao.getModelByApiName(providerId, clean) != null) return@withTransaction null

        val models = dao.getModels(providerId)
        val defaults = ModelDefaults2026.resolve(clean)
        val now = System.currentTimeMillis()
        val isDefault = models.none { it.isDefault }
        val model = ModelEntity(
            id = UUID.randomUUID().toString(),
            providerId = providerId,
            apiName = clean,
            displayName = displayName.trim().ifBlank {
                defaults.displayName ?: clean.substringAfterLast('/')
            },
            enabled = true,
            available = true,
            hidden = false,
            isDefault = isDefault,
            source = ModelSource.CUSTOM,
            curated = defaults.curated,
            contextWindow = defaults.contextWindow,
            maxOutputTokens = defaults.maxOutputTokens,
            supportsVision = defaults.supportsVision,
            supportsTools = defaults.supportsTools,
            supportsStreaming = defaults.supportsStreaming,
            supportsReasoning = defaults.supportsReasoning,
            capabilitiesOverridden = false,
            sortOrder = models.size,
            lastSeenAt = null,
            createdAt = now,
            updatedAt = now,
        )
        if (isDefault) dao.clearDefaultModels(providerId)
        dao.insertModel(model)
        model
    }

    suspend fun updateModel(model: ModelEntity) {
        dao.updateModel(model.copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun setModelDefault(providerId: String, modelId: String) {
        val model = dao.getModel(modelId) ?: return
        if (model.providerId != providerId || !model.available || model.hidden) return
        dao.setDefaultModel(providerId, modelId)
        dao.updateModel(
            model.copy(
                enabled = true,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun setModelEnabled(modelId: String, enabled: Boolean) {
        val model = dao.getModel(modelId) ?: return
        val now = System.currentTimeMillis()
        dao.updateModel(model.copy(enabled = enabled, updatedAt = now))
        if (!enabled && model.isDefault) {
            val candidate = ModelFallback.nextDefault(
                models = dao.getModels(model.providerId),
                excludingId = model.id,
            )
            if (candidate != null) {
                dao.setDefaultModel(model.providerId, candidate.id)
            } else {
                dao.clearDefaultModels(model.providerId)
            }
        }
    }

    suspend fun deleteModel(modelId: String) {
        val model = dao.getModel(modelId) ?: return
        val now = System.currentTimeMillis()
        if (model.source == ModelSource.FETCHED) {
            dao.updateModel(
                model.copy(
                    hidden = true,
                    enabled = false,
                    isDefault = false,
                    updatedAt = now,
                ),
            )
        } else {
            dao.deleteModel(model)
        }

        dao.clearConversationModel(modelId)

        if (model.isDefault) {
            val candidate = ModelFallback.nextDefault(
                models = dao.getModels(model.providerId),
                excludingId = model.id,
            )
            if (candidate != null) {
                dao.setDefaultModel(model.providerId, candidate.id)
            } else {
                dao.clearDefaultModels(model.providerId)
            }
        }
    }

    suspend fun restoreModel(modelId: String) {
        val model = dao.getModel(modelId) ?: return
        dao.updateModel(
            model.copy(
                hidden = false,
                available = true,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun resolveActive(providerId: String?, modelId: String?): ActiveProvider? {
        val provider = providerId?.let { dao.getProvider(it) }?.takeIf { it.enabled }
        val model = modelId?.let { dao.getModel(it) }?.takeIf {
            provider != null &&
                it.providerId == provider.id &&
                it.enabled &&
                !it.hidden &&
                it.available
        }
        if (provider != null && model != null) {
            return ActiveProvider(provider, model, getKey(provider.id))
        }
        return defaultActive()
    }

    suspend fun resolveForSend(conversationId: String): ActiveProvider? {
        val conversation = dao.getConversation(conversationId)
        val active = resolveActive(conversation?.providerId, conversation?.modelId) ?: return null
        if (conversation != null && (
                conversation.providerId != active.provider.id ||
                    conversation.modelId != active.model.id
                )
        ) {
            dao.updateConversationModel(conversationId, active.provider.id, active.model.id)
        }
        return active
    }

    suspend fun defaultActive(): ActiveProvider? {
        val providers = dao.getProviders()
            .filter { it.enabled }
            .sortedWith(
                compareByDescending<ProviderEntity> { it.isDefault }
                    .thenBy { it.sortOrder },
            )
        providers.forEach { provider ->
            val model = dao.getDefaultModel(provider.id)
                ?.takeIf { it.enabled && it.available && !it.hidden }
                ?: dao.getUsableModel(provider.id)
            if (model != null) {
                return ActiveProvider(provider, model, getKey(provider.id))
            }
        }
        return null
    }

    suspend fun defaultProviderAndModel(): Pair<ProviderEntity, ModelEntity>? {
        val active = defaultActive() ?: return null
        return active.provider to active.model
    }

    suspend fun deepSeekSearchCredentials(): SearchCredentials {
        val provider = dao.getLockedProvider() ?: dao.getProviderByName("DeepSeek")
        return SearchCredentials(
            apiKey = provider?.let { getKey(it.id) }.orEmpty(),
            baseUrl = provider?.baseUrl ?: "https://api.deepseek.com",
        )
    }

    private suspend fun createProviderInternal(
        name: String,
        protocol: ProviderProtocol,
        baseUrl: String,
        key: String,
        locked: Boolean,
        isDefault: Boolean,
        allowCleartext: Boolean = false,
        allowInsecureTls: Boolean = false,
    ): ProviderEntity {
        val providers = dao.getProviders()
        val now = System.currentTimeMillis()
        val provider = ProviderEntity(
            id = UUID.randomUUID().toString(),
            name = name.trim(),
            protocol = protocol.id,
            baseUrl = normalizeBaseUrl(baseUrl),
            allowCleartext = allowCleartext,
            allowInsecureTls = allowInsecureTls,
            enabled = true,
            isDefault = isDefault || providers.none { it.isDefault },
            isLocked = locked,
            sortOrder = providers.size,
            createdAt = now,
            updatedAt = now,
        )
        dao.insertProvider(provider)
        if (key.isNotBlank()) secrets.put(keyAlias(provider.id), key)
        if (provider.isDefault) dao.setDefaultProvider(provider.id)
        return provider
    }

    private suspend fun seedDeepSeekModels(providerId: String) {
        insertModelInternal(
            providerId = providerId,
            apiName = "deepseek-flash",
            source = ModelSource.FETCHED,
            enabled = true,
            isDefault = true,
            sortOrder = 0,
        )
        insertModelInternal(
            providerId = providerId,
            apiName = "deepseek-v4-pro",
            source = ModelSource.FETCHED,
            enabled = false,
            isDefault = false,
            sortOrder = 1,
        )
    }

    private suspend fun insertModelInternal(
        providerId: String,
        apiName: String,
        source: String,
        enabled: Boolean,
        isDefault: Boolean,
        sortOrder: Int,
    ): ModelEntity {
        val defaults = ModelDefaults2026.resolve(apiName)
        val now = System.currentTimeMillis()
        val model = ModelEntity(
            id = UUID.randomUUID().toString(),
            providerId = providerId,
            apiName = apiName,
            displayName = defaults.displayName ?: apiName.substringAfterLast('/'),
            enabled = enabled,
            available = true,
            hidden = false,
            isDefault = isDefault,
            source = source,
            curated = defaults.curated,
            contextWindow = defaults.contextWindow,
            maxOutputTokens = defaults.maxOutputTokens,
            supportsVision = defaults.supportsVision,
            supportsTools = defaults.supportsTools,
            supportsStreaming = defaults.supportsStreaming,
            supportsReasoning = defaults.supportsReasoning,
            capabilitiesOverridden = false,
            sortOrder = sortOrder,
            lastSeenAt = now,
            createdAt = now,
            updatedAt = now,
        )
        if (isDefault) dao.clearDefaultModels(providerId)
        dao.insertModel(model)
        return model
    }

    private fun normalizeBaseUrl(baseUrl: String): String =
        baseUrl.trim().trimEnd('/')

    private fun keyAlias(providerId: String) = "provider_key_$providerId"
}
