package com.paperchat

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.paperchat.data.ConversationRepository
import com.paperchat.data.PaperChatDatabase
import com.paperchat.data.ProviderRepository
import com.paperchat.data.StorageManager
import com.paperchat.data.attachments.AttachmentProcessor
import com.paperchat.data.attachments.AttachmentStore
import com.paperchat.data.settings.SecretStore
import com.paperchat.data.settings.SettingsStore
import com.paperchat.network.ConnectionTester
import com.paperchat.network.LlmClientFactory
import com.paperchat.network.models.ModelListClient
import com.paperchat.network.search.SearchService

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    private val database: PaperChatDatabase = Room.databaseBuilder(
        appContext,
        PaperChatDatabase::class.java,
        "paperchat.db",
    ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5).build()

    private val secretStore: SecretStore = SecretStore(appContext)

    val attachmentStore: AttachmentStore = AttachmentStore(appContext)
    val attachmentProcessor: AttachmentProcessor = AttachmentProcessor(
        appContext,
        attachmentStore,
    )
    val repository: ConversationRepository = ConversationRepository(
        dao = database.chatDao(),
        attachmentStore = attachmentStore,
    )
    val settingsStore: SettingsStore = SettingsStore(appContext, secretStore)
    val providerRepository: ProviderRepository = ProviderRepository(
        dao = database.providerDao(),
        database = database,
        secrets = secretStore,
        settingsStore = settingsStore,
    )
    val llmClientFactory: LlmClientFactory = LlmClientFactory()
    val connectionTester: ConnectionTester = ConnectionTester(llmClientFactory)
    val modelListClient: ModelListClient = ModelListClient()
    val searchService: SearchService = SearchService()
    val storageManager: StorageManager = StorageManager(appContext)

    private companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE conversations ADD COLUMN searchMode TEXT NOT NULL DEFAULT 'AUTO'",
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `citations` (
                        `id` TEXT NOT NULL,
                        `messageId` TEXT NOT NULL,
                        `idx` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        `url` TEXT NOT NULL,
                        `domain` TEXT,
                        `snippet` TEXT,
                        `provider` TEXT NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`messageId`) REFERENCES `messages`(`id`)
                            ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_citations_messageId` ON `citations` (`messageId`)",
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE conversations ADD COLUMN pinned INTEGER NOT NULL DEFAULT 0",
                )
                db.execSQL("ALTER TABLE conversations ADD COLUMN preview TEXT")
                db.execSQL(
                    """
                    UPDATE conversations SET preview = (
                        SELECT content FROM messages
                        WHERE messages.conversationId = conversations.id
                        ORDER BY createdAt DESC LIMIT 1
                    )
                    """.trimIndent(),
                )
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `attachments` (
                        `id` TEXT NOT NULL,
                        `messageId` TEXT NOT NULL,
                        `kind` TEXT NOT NULL,
                        `fileName` TEXT NOT NULL,
                        `mimeType` TEXT NOT NULL,
                        `sizeBytes` INTEGER NOT NULL,
                        `localPath` TEXT NOT NULL,
                        `sendPath` TEXT,
                        `width` INTEGER,
                        `height` INTEGER,
                        `extractedText` TEXT,
                        `textTruncated` INTEGER NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`messageId`) REFERENCES `messages`(`id`)
                            ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_attachments_messageId` " +
                        "ON `attachments` (`messageId`)",
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE conversations ADD COLUMN providerId TEXT")
                db.execSQL("ALTER TABLE conversations ADD COLUMN modelId TEXT")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `providers` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `protocol` TEXT NOT NULL,
                        `baseUrl` TEXT NOT NULL,
                        `enabled` INTEGER NOT NULL,
                        `isDefault` INTEGER NOT NULL,
                        `isLocked` INTEGER NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `lastTestAt` INTEGER,
                        `lastTestOk` INTEGER,
                        `lastTestMessage` TEXT,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `models` (
                        `id` TEXT NOT NULL,
                        `providerId` TEXT NOT NULL,
                        `apiName` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `enabled` INTEGER NOT NULL,
                        `available` INTEGER NOT NULL,
                        `hidden` INTEGER NOT NULL,
                        `isDefault` INTEGER NOT NULL,
                        `source` TEXT NOT NULL,
                        `curated` INTEGER NOT NULL,
                        `contextWindow` INTEGER NOT NULL,
                        `maxOutputTokens` INTEGER NOT NULL,
                        `supportsVision` INTEGER NOT NULL,
                        `supportsTools` INTEGER NOT NULL,
                        `supportsStreaming` INTEGER NOT NULL,
                        `supportsReasoning` INTEGER NOT NULL,
                        `capabilitiesOverridden` INTEGER NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        `lastSeenAt` INTEGER,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`providerId`) REFERENCES `providers`(`id`)
                            ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )

                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_models_providerId` ON `models` (`providerId`)",
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_models_providerId_apiName` " +
                        "ON `models` (`providerId`, `apiName`)",
                )
            }
        }
    }
}
