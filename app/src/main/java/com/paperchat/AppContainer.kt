package com.paperchat

import android.content.Context
import androidx.room.Room
import com.paperchat.data.ConversationRepository
import com.paperchat.data.DatabaseMigrations
import com.paperchat.data.DraftDao
import com.paperchat.data.ExcerptRepository
import com.paperchat.data.ExpertRepository
import com.paperchat.data.PaperChatDatabase
import com.paperchat.data.ProviderRepository
import com.paperchat.data.StorageManager
import com.paperchat.data.attachments.AttachmentProcessor
import com.paperchat.data.attachments.AttachmentStore
import com.paperchat.data.attachments.DocumentTextExtractor
import com.paperchat.data.library.LibraryRepository
import com.paperchat.data.library.LibraryStore
import com.paperchat.data.settings.SecretStore
import com.paperchat.data.settings.SettingsStore
import com.paperchat.data.usage.UsageRecorder
import com.paperchat.data.usage.UsageRepository
import com.paperchat.network.AndroidNetworkStatus
import com.paperchat.network.ConnectionTester
import com.paperchat.network.LlmClientFactory
import com.paperchat.network.NetworkStatus
import com.paperchat.network.models.ModelListClient
import com.paperchat.network.map.AmapWebClient
import com.paperchat.network.search.SearchService

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    private val database: PaperChatDatabase = Room.databaseBuilder(
        appContext,
        PaperChatDatabase::class.java,
        "paperchat.db",
    ).addMigrations(*DatabaseMigrations.ALL).build()

    private val secretStore: SecretStore = SecretStore(appContext)

    val attachmentStore: AttachmentStore = AttachmentStore(appContext)
    val draftDao: DraftDao = database.draftDao()
    val attachmentProcessor: AttachmentProcessor = AttachmentProcessor(
        appContext,
        attachmentStore,
    )

    /**
     * R-06：资料架。文件在 `filesDir/library/`，与附件目录分开；解析复用
     * [DocumentTextExtractor]，不与聊天附件各写一套。
     */
    val libraryStore: LibraryStore = LibraryStore(appContext)
    val libraryRepository: LibraryRepository = LibraryRepository(
        context = appContext,
        dao = database.libraryDao(),
        store = libraryStore,
        extractor = DocumentTextExtractor(appContext),
        attachmentStore = attachmentStore,
    )
    val amapWebClient: AmapWebClient = AmapWebClient()
    val repository: ConversationRepository = ConversationRepository(
        dao = database.chatDao(),
        database = database,
        attachmentStore = attachmentStore,
        amapWebClient = amapWebClient,
        // 导出会话包时用同一把 Web Key 拉静态图；Key 为空则不生成图片，只导出文本来源行。
        mapApiKey = BuildConfig.AMAP_WEB_KEY,
    )
    val settingsStore: SettingsStore = SettingsStore(appContext, secretStore)
    val excerptRepository: ExcerptRepository = ExcerptRepository(
        dao = database.excerptDao(),
        chatDao = database.chatDao(),
    )
    val expertRepository: ExpertRepository = ExpertRepository(
        dao = database.expertDao(),
        chatDao = database.chatDao(),
        database = database,
        settingsStore = settingsStore,
    )
    val providerRepository: ProviderRepository = ProviderRepository(
        dao = database.providerDao(),
        database = database,
        secrets = secretStore,
        settingsStore = settingsStore,
    )
    val usageRepository: UsageRepository =
        UsageRepository(database.usageDao(), database.clarificationDao())
    val usageRecorder: UsageRecorder = UsageRecorder(database.usageDao())
    val llmClientFactory: LlmClientFactory = LlmClientFactory()
    val networkStatus: NetworkStatus = AndroidNetworkStatus(appContext)
    val connectionTester: ConnectionTester = ConnectionTester(llmClientFactory, usageRecorder)
    val modelListClient: ModelListClient = ModelListClient()
    val searchService: SearchService = SearchService()
    val storageManager: StorageManager = StorageManager(appContext)
    val backupService: com.paperchat.data.backup.BackupService =
        com.paperchat.data.backup.BackupService(
            context = appContext,
            database = database,
            attachmentStore = attachmentStore,
            libraryStore = libraryStore,
            settingsStore = settingsStore,
            secretStore = secretStore,
            appVersion = BuildConfig.VERSION_NAME,
        )

    fun recoverLocalData() {
        runCatching { database.close() }
        check(appContext.deleteDatabase("paperchat.db")) { "无法重置数据库，请检查存储状态" }
        attachmentStore.clearAll()
        libraryStore.clearAll()
    }
}
