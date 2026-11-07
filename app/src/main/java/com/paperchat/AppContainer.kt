package com.paperchat

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.paperchat.data.ConversationRepository
import com.paperchat.data.PaperChatDatabase
import com.paperchat.data.settings.SettingsStore
import com.paperchat.network.ConnectionTester
import com.paperchat.network.LlmClientFactory
import com.paperchat.network.search.SearchService

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    private val database: PaperChatDatabase = Room.databaseBuilder(
        appContext,
        PaperChatDatabase::class.java,
        "paperchat.db",
    ).addMigrations(MIGRATION_1_2).build()

    val repository: ConversationRepository = ConversationRepository(database.chatDao())
    val settingsStore: SettingsStore = SettingsStore(appContext)
    val llmClientFactory: LlmClientFactory = LlmClientFactory()
    val connectionTester: ConnectionTester = ConnectionTester(llmClientFactory)
    val searchService: SearchService = SearchService()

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
    }
}
