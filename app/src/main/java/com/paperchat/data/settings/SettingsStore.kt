package com.paperchat.data.settings

import android.content.Context
import com.paperchat.data.SearchMode
import com.paperchat.network.ProviderConfig
import com.paperchat.network.ProviderKind
import com.paperchat.network.search.SearchKind

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("paperchat_settings", Context.MODE_PRIVATE)
    private val secrets = SecretStore(context)

    fun loadProviders(): Map<String, ProviderConfig> = ProviderKind.entries.associate { kind ->
        val defaults = ProviderConfig.defaultFor(kind)
        val legacyKey = if (kind == ProviderKind.DEEPSEEK) secrets.get(KEY_LEGACY_API_KEY) else null
        val apiKey = secrets.get(providerKeyAlias(kind.id)) ?: legacyKey.orEmpty()

        val model = prefs.getString(modelKey(kind.id), null)
            ?: if (kind == ProviderKind.DEEPSEEK) {
                prefs.getString(KEY_LEGACY_MODEL, defaults.model) ?: defaults.model
            } else {
                defaults.model
            }

        val baseUrl = prefs.getString(baseUrlKey(kind.id), null)
            ?: if (kind == ProviderKind.DEEPSEEK) {
                prefs.getString(KEY_LEGACY_BASE_URL, defaults.baseUrl) ?: defaults.baseUrl
            } else {
                defaults.baseUrl
            }

        kind.id to ProviderConfig(
            kind = kind.id,
            apiKey = apiKey,
            model = model,
            baseUrl = baseUrl,
        )
    }

    fun activeProviderKind(): String =
        prefs.getString(KEY_ACTIVE_PROVIDER, ProviderKind.DEEPSEEK.id) ?: ProviderKind.DEEPSEEK.id

    fun saveProviders(activeKind: String, providers: Map<String, ProviderConfig>) {
        val editor = prefs.edit()
        editor.putString(KEY_ACTIVE_PROVIDER, ProviderKind.fromId(activeKind).id)

        providers.forEach { (id, config) ->
            val kind = ProviderKind.fromId(id)
            editor.putString(modelKey(kind.id), config.model)
            editor.putString(baseUrlKey(kind.id), config.baseUrl)
            if (config.apiKey.isBlank()) {
                secrets.remove(providerKeyAlias(kind.id))
            } else {
                secrets.put(providerKeyAlias(kind.id), config.apiKey)
            }
            if (kind == ProviderKind.DEEPSEEK) {
                editor.remove(KEY_LEGACY_MODEL)
                editor.remove(KEY_LEGACY_BASE_URL)
                secrets.remove(KEY_LEGACY_API_KEY)
            }
        }

        editor.apply()
    }

    var bochaApiKey: String
        get() = secrets.get(KEY_BOCHA_API_KEY) ?: ""
        set(value) {
            if (value.isBlank()) secrets.remove(KEY_BOCHA_API_KEY) else secrets.put(KEY_BOCHA_API_KEY, value)
        }

    var searchProvider: String
        get() = prefs.getString(KEY_SEARCH_PROVIDER, SearchKind.DEEPSEEK.id) ?: SearchKind.DEEPSEEK.id
        set(value) = prefs.edit().putString(KEY_SEARCH_PROVIDER, value).apply()

    var searchCount: Int
        get() = prefs.getInt(KEY_SEARCH_COUNT, DEFAULT_SEARCH_COUNT).coerceIn(3, 10)
        set(value) = prefs.edit().putInt(KEY_SEARCH_COUNT, value.coerceIn(3, 10)).apply()

    var searchFetch: Boolean
        get() = prefs.getBoolean(KEY_SEARCH_FETCH, true)
        set(value) = prefs.edit().putBoolean(KEY_SEARCH_FETCH, value).apply()

    var searchDefaultMode: String
        get() = prefs.getString(KEY_SEARCH_MODE, SearchMode.AUTO) ?: SearchMode.AUTO
        set(value) = prefs.edit().putString(KEY_SEARCH_MODE, value).apply()

    fun saveSearch(
        provider: String,
        count: Int,
        fetchContent: Boolean,
        defaultMode: String,
        bochaKey: String,
    ) {
        this.searchProvider = SearchKind.fromId(provider).id
        this.searchCount = count
        this.searchFetch = fetchContent
        this.searchDefaultMode = when (defaultMode) {
            SearchMode.FORCE, SearchMode.OFF -> defaultMode
            else -> SearchMode.AUTO
        }
        this.bochaApiKey = bochaKey.trim()
    }

    fun ensureDebugKeys(deepSeekKey: String, bochaKey: String) {
        val deepSeekAlias = providerKeyAlias(ProviderKind.DEEPSEEK.id)
        if (
            deepSeekKey.isNotBlank() &&
            secrets.get(deepSeekAlias).isNullOrBlank() &&
            secrets.get(KEY_LEGACY_API_KEY).isNullOrBlank()
        ) {
            secrets.put(deepSeekAlias, deepSeekKey)
        }
        if (bochaKey.isNotBlank() && bochaApiKey.isBlank()) {
            secrets.put(KEY_BOCHA_API_KEY, bochaKey)
        }
    }

    private fun providerKeyAlias(kindId: String) = "provider_key_$kindId"
    private fun modelKey(kindId: String) = "provider_model_$kindId"
    private fun baseUrlKey(kindId: String) = "provider_base_$kindId"

    companion object {
        const val DEFAULT_SEARCH_COUNT = 5
        private const val KEY_ACTIVE_PROVIDER = "active_provider"
        private const val KEY_LEGACY_MODEL = "model"
        private const val KEY_LEGACY_BASE_URL = "base_url"
        private const val KEY_LEGACY_API_KEY = "deepseek_api_key"
        private const val KEY_BOCHA_API_KEY = "bocha_api_key"
        private const val KEY_SEARCH_PROVIDER = "search_provider"
        private const val KEY_SEARCH_COUNT = "search_count"
        private const val KEY_SEARCH_FETCH = "search_fetch"
        private const val KEY_SEARCH_MODE = "search_default_mode"
    }
}
