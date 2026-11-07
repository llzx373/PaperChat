package com.paperchat

import android.content.Context
import androidx.room.Room
import com.paperchat.data.ConversationRepository
import com.paperchat.data.PaperChatDatabase
import com.paperchat.data.settings.SettingsStore
import com.paperchat.network.DeepSeekClient

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    private val database: PaperChatDatabase = Room.databaseBuilder(
        appContext,
        PaperChatDatabase::class.java,
        "paperchat.db",
    ).build()

    val repository: ConversationRepository = ConversationRepository(database.chatDao())
    val settingsStore: SettingsStore = SettingsStore(appContext)
    val deepSeekClient: DeepSeekClient = DeepSeekClient()
}
