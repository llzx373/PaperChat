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
import com.paperchat.data.reader.DirectPageFetcher
import com.paperchat.data.reader.ReaderCache
import com.paperchat.data.reader.ReaderRemoteFetch
import com.paperchat.data.reader.ReaderRepository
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
import com.paperchat.network.search.DeepSeekSearchClient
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

    /**
     * R-13：PDF 阅读页的「上次读到第几页」。独立 `pdf_reader` 偏好文件，
     * 不新增 Room 表，也不进入 `.paperchat` 备份。
     */
    val pdfPagePreferences: com.paperchat.data.pdf.PdfPagePreferences =
        com.paperchat.data.pdf.PdfPagePreferences(
            com.paperchat.data.pdf.SharedPreferencesPdfPageStore(appContext),
        )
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

    /**
     * R-07：来源阅读页。缓存落在 `cacheDir/reader/`（「清理缓存」整目录删除，不进备份）；
     * 抓取顺序为缓存 → DeepSeek `/v1/tools/fetch` → 设备直连。
     */
    private val readerDeepSeekClient: DeepSeekSearchClient = DeepSeekSearchClient()
    val readerRepository: ReaderRepository = ReaderRepository(
        cache = ReaderCache.forContextCacheDir(appContext.cacheDir),
        direct = DirectPageFetcher(userAgent = "PaperChat/${BuildConfig.VERSION_NAME}"),
        remote = ReaderRemoteFetch { apiKey, baseUrl, url ->
            readerDeepSeekClient.fetchContent(apiKey, baseUrl, url)
        },
        credentials = { providerRepository.deepSeekSearchCredentials() },
        online = { networkStatus.isOnline() },
    )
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

    fun setMapPrivacyAgreed(agreed: Boolean) {
        if (!BuildConfig.AMAP_ENABLED) return
        com.paperchat.network.map.MapPrivacy.prepare(appContext, agreed)
    }

    fun recoverLocalData() {
        runCatching { database.close() }
        // 数据库重置后资料架记录已不存在；先把资料原文改名保留，避免恢复流程不可逆删除。
        // 改名失败的极端情况（例如存储已满）也不主动删除，至少不扩大损失。
        val libraryDir = libraryStore.rootDir()
        if (libraryDir.exists()) {
            val rescue = java.io.File(
                appContext.filesDir,
                "library-recovered-${System.currentTimeMillis()}",
            )
            runCatching { libraryDir.renameTo(rescue) }
        }
        check(appContext.deleteDatabase("paperchat.db")) { "无法重置数据库，请检查存储状态" }
        attachmentStore.clearAll()
    }
}
