package com.paperchat

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.paperchat.data.settings.DarkMode
import com.paperchat.feature.chat.ChatScreen
import com.paperchat.feature.chat.ChatViewModel
import com.paperchat.feature.providers.ProvidersViewModel
import com.paperchat.ui.theme.PaperChatTheme

class MainActivity : ComponentActivity() {
    private val chatViewModel: ChatViewModel by viewModels {
        ChatViewModel.factory((application as PaperChatApp).container)
    }
    private val providersViewModel: ProvidersViewModel by viewModels {
        ProvidersViewModel.factory((application as PaperChatApp).container)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val settingsStore = (application as PaperChatApp).container.settingsStore
        val savedDarkMode = settingsStore.darkMode
        val savedPaperTone = settingsStore.paperTone
        val savedFontScale = settingsStore.fontScale
        val savedMotionScale = settingsStore.motionScale
        val systemDark = resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val dark = when (savedDarkMode) {
            DarkMode.LIGHT -> false
            DarkMode.DARK -> true
            else -> systemDark
        }

        window.isNavigationBarContrastEnforced = false

        val lightIconsStyle = if (dark) {
            SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        }

        enableEdgeToEdge(
            statusBarStyle = lightIconsStyle,
            navigationBarStyle = lightIconsStyle,
        )

        setContent {
            val state by chatViewModel.state.collectAsStateWithLifecycle()
            val settings = if (state.ready) state.settings else null
            val dark = when (settings?.darkMode ?: savedDarkMode) {
                DarkMode.LIGHT -> false
                DarkMode.DARK -> true
                else -> isSystemInDarkTheme()
            }

            LaunchedEffect(dark) {
                val style = if (dark) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(
                    statusBarStyle = style,
                    navigationBarStyle = style,
                )
            }

            PaperChatTheme(
                darkTheme = dark,
                paperTone = settings?.paperTone ?: savedPaperTone,
                fontScale = settings?.fontScale ?: savedFontScale,
                motionScale = settings?.motionScale ?: savedMotionScale,
            ) {
                ChatScreen(chatViewModel, providersViewModel)
            }
        }
    }
}
