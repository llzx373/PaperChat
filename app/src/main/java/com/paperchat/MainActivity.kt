package com.paperchat

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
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

        val dark = resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES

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
            PaperChatTheme {
                ChatScreen(chatViewModel, providersViewModel)
            }
        }
    }
}
