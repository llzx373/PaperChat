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
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.paperchat.data.settings.DarkMode
import com.paperchat.data.settings.MotionPolicy
import com.paperchat.data.settings.PageTransitionStyle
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
    private val backupViewModel: com.paperchat.feature.backup.BackupViewModel by viewModels {
        com.paperchat.feature.backup.BackupViewModel.factory(
            applicationContext,
            (application as PaperChatApp).container,
        )
    }
    private val usageStatsViewModel: com.paperchat.feature.usage.UsageStatsViewModel by viewModels {
        com.paperchat.feature.usage.UsageStatsViewModel.factory(
            (application as PaperChatApp).container,
        )
    }
    private val modelPricesViewModel: com.paperchat.feature.usage.ModelPricesViewModel by viewModels {
        com.paperchat.feature.usage.ModelPricesViewModel.factory(
            (application as PaperChatApp).container,
        )
    }
    private val excerptsViewModel: com.paperchat.feature.excerpts.ExcerptsViewModel by viewModels {
        com.paperchat.feature.excerpts.ExcerptsViewModel.factory(
            (application as PaperChatApp).container,
        )
    }
    private val libraryViewModel: com.paperchat.feature.library.LibraryViewModel by viewModels {
        com.paperchat.feature.library.LibraryViewModel.factory(
            (application as PaperChatApp).container,
        )
    }
    private val readerViewModel: com.paperchat.feature.chat.ReaderViewModel by viewModels {
        com.paperchat.feature.chat.ReaderViewModel.factory((application as PaperChatApp).container)
    }
    // R-13：PDF 阅读页。整页生命周期用 Activity 级 ViewModel，旋转时保留当前页与位图。
    private val pdfReaderViewModel: com.paperchat.feature.chat.PdfReaderViewModel by viewModels {
        com.paperchat.feature.chat.PdfReaderViewModel.factory(
            context = applicationContext,
            container = (application as PaperChatApp).container,
        )
    }

    private val animatorsEnabled = mutableStateOf(true)
    private val lowRamDevice = mutableStateOf(false)

    override fun onResume() {
        super.onResume()
        animatorsEnabled.value = MotionPolicy.animatorsEnabled()
        lowRamDevice.value = MotionPolicy.isLowRamDevice(this)
        chatViewModel.refreshNetworkStatus()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 只关闭最近任务（Recents）缩略图，不阻止用户主动截图；未使用 FLAG_SECURE（会禁掉用户截图/录屏）。
        setRecentsScreenshotEnabled(false)
        animatorsEnabled.value = MotionPolicy.animatorsEnabled()
        lowRamDevice.value = MotionPolicy.isLowRamDevice(this)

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
            val appearance by chatViewModel.appearanceState.collectAsStateWithLifecycle(initialValue = null)
            val settings = if (appearance?.ready == true) appearance?.settings else null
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

            val configuredMotion = settings?.motionScale ?: savedMotionScale
            val effectiveMotion = MotionPolicy.effective(
                configured = configuredMotion,
                animatorsEnabled = animatorsEnabled.value,
                lowRamDevice = lowRamDevice.value,
            )
            val pageTransitionStyle = PageTransitionStyle.PAGE_COVER

            PaperChatTheme(
                darkTheme = dark,
                paperTone = settings?.paperTone ?: savedPaperTone,
                fontScale = settings?.fontScale ?: savedFontScale,
                motionScale = effectiveMotion,
                pageTransitionStyle = pageTransitionStyle,
            ) {
                ChatScreen(
                    chatViewModel,
                    providersViewModel,
                    backupViewModel,
                    usageStatsViewModel,
                    modelPricesViewModel,
                    excerptsViewModel,
                    libraryViewModel,
                    readerViewModel,
                    pdfReaderViewModel,
                )
            }
        }
    }
}
