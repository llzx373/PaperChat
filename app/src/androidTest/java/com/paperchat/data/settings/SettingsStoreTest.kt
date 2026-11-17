package com.paperchat.data.settings

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsStoreTest {
    @Test
    fun pageTransitionStylePersistsAndFallsBackSafely() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("paperchat_settings", Context.MODE_PRIVATE)
        val key = "page_transition_style"
        val previous = prefs.getString(key, null)

        try {
            prefs.edit().remove(key).commit()
            assertEquals(PageTransitionStyle.FADE, SettingsStore(context).pageTransitionStyle)

            SettingsStore(context).pageTransitionStyle = PageTransitionStyle.INK_BLUR
            assertEquals(PageTransitionStyle.INK_BLUR, SettingsStore(context).pageTransitionStyle)

            prefs.edit().putString(key, "invalid").commit()
            assertEquals(PageTransitionStyle.FADE, SettingsStore(context).pageTransitionStyle)
        } finally {
            if (previous == null) {
                prefs.edit().remove(key).commit()
            } else {
                prefs.edit().putString(key, previous).commit()
            }
        }
    }

    @Test
    fun searchHistoryKeepsRecentUniqueTermsAndClears() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("paperchat_settings", Context.MODE_PRIVATE)
        val key = "conversation_search_history"
        val previous = prefs.getString(key, null)

        try {
            prefs.edit().remove(key).commit()
            val store = SettingsStore(context)
            assertEquals(emptyList<String>(), store.searchHistory)

            store.recordSearch(" 上下文 ")
            store.recordSearch("深蹲")
            store.recordSearch("上下文")
            assertEquals(listOf("上下文", "深蹲"), store.searchHistory)

            store.recordSearch("长".repeat(100))
            assertEquals(
                SettingsStore.MAX_SEARCH_TERM_LENGTH,
                store.searchHistory.first().length,
            )

            repeat(SettingsStore.MAX_SEARCH_HISTORY + 2) { index ->
                store.recordSearch("词$index")
            }
            assertEquals(SettingsStore.MAX_SEARCH_HISTORY, store.searchHistory.size)
            assertEquals("词11", store.searchHistory.first())

            assertEquals(store.searchHistory, SettingsStore(context).searchHistory)

            store.clearSearchHistory()
            assertEquals(emptyList<String>(), SettingsStore(context).searchHistory)
        } finally {
            if (previous == null) {
                prefs.edit().remove(key).commit()
            } else {
                prefs.edit().putString(key, previous).commit()
            }
        }
    }

    @Test
    fun chatAppearancePersistsAndClampsValues() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("paperchat_settings", Context.MODE_PRIVATE)
        val keys = listOf("chat_button_opacity", "chat_background_uri", "chat_background_blur")
        val previous = keys.associateWith { prefs.all[it] }

        try {
            val store = SettingsStore(context)
            assertEquals(1f, store.chatButtonOpacity, 0f)
            assertEquals("", store.chatBackgroundUri)
            assertEquals(0f, store.chatBackgroundBlur, 0f)

            store.chatButtonOpacity = 0.35f
            store.chatBackgroundUri = "content://test/background"
            store.chatBackgroundBlur = 18f

            val restored = SettingsStore(context)
            assertEquals(0.35f, restored.chatButtonOpacity, 0f)
            assertEquals("content://test/background", restored.chatBackgroundUri)
            assertEquals(18f, restored.chatBackgroundBlur, 0f)

            restored.chatButtonOpacity = 2f
            restored.chatBackgroundBlur = -1f
            assertEquals(1f, restored.chatButtonOpacity, 0f)
            assertEquals(0f, restored.chatBackgroundBlur, 0f)
        } finally {
            prefs.edit().apply {
                previous.forEach { (key, value) ->
                    when (value) {
                        null -> remove(key)
                        is Float -> putFloat(key, value)
                        is String -> putString(key, value)
                    }
                }
            }.commit()
        }
    }
}
