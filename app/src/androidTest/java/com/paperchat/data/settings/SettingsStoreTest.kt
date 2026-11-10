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
}
