package com.paperchat.data.settings

import android.content.Context

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("paperchat_settings", Context.MODE_PRIVATE)
    private val secrets = SecretStore(context)

    var model: String
        get() = prefs.getString(KEY_MODEL, DEFAULT_MODEL) ?: DEFAULT_MODEL
        set(value) = prefs.edit().putString(KEY_MODEL, value).apply()

    var baseUrl: String
        get() = prefs.getString(KEY_BASE_URL, DEFAULT_BASE_URL) ?: DEFAULT_BASE_URL
        set(value) = prefs.edit().putString(KEY_BASE_URL, value).apply()

    var apiKey: String
        get() = secrets.get(KEY_API_KEY) ?: ""
        set(value) {
            if (value.isBlank()) secrets.remove(KEY_API_KEY) else secrets.put(KEY_API_KEY, value)
        }

    fun save(apiKey: String, model: String, baseUrl: String) {
        this.apiKey = apiKey.trim()
        this.model = model.trim().ifBlank { DEFAULT_MODEL }
        this.baseUrl = baseUrl.trim().trimEnd('/').ifBlank { DEFAULT_BASE_URL }
    }

    fun ensureDebugKey(debugKey: String) {
        if (debugKey.isNotBlank() && apiKey.isBlank()) {
            secrets.put(KEY_API_KEY, debugKey)
        }
    }

    companion object {
        const val DEFAULT_MODEL = "deepseek-flash"
        const val DEFAULT_BASE_URL = "https://api.deepseek.com"
        private const val KEY_MODEL = "model"
        private const val KEY_BASE_URL = "base_url"
        private const val KEY_API_KEY = "deepseek_api_key"
    }
}
