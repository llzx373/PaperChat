package com.paperchat.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DatabaseMigrationTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun migratesFromVersion1To11() = verifyMigration(startVersion = 1)

    @Test
    fun migratesFromVersion2To11() = verifyMigration(startVersion = 2)

    @Test
    fun migratesFromVersion3To11() = verifyMigration(startVersion = 3)

    @Test
    fun migratesFromVersion4To11() = verifyMigration(startVersion = 4)

    @Test
    fun migratesFromVersion5To11() = verifyMigration(startVersion = 5)

    @Test
    fun migratesFromVersion6To11() = verifyMigration(startVersion = 6)

    @Test
    fun migratesFromVersion7To11() = verifyMigration(startVersion = 7)

    private fun verifyMigration(startVersion: Int) = runBlocking {
        val name = "migration-$startVersion.db"
        context.deleteDatabase(name)
        val file = context.getDatabasePath(name)
        file.parentFile?.mkdirs()

        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            createSchema(db, startVersion)
            seedData(db, startVersion)
            db.version = startVersion
        }

        val room = Room.databaseBuilder(context, PaperChatDatabase::class.java, name)
            .addMigrations(*DatabaseMigrations.ALL)
            .allowMainThreadQueries()
            .build()

        try {
            val dao = room.chatDao()
            val providerDao = room.providerDao()
            val expertDao = room.expertDao()
            val conversation = dao.getConversation(CONVERSATION_ID)
            assertThat(conversation).isNotNull()
            assertThat(conversation!!.title).isEqualTo("迁移测试")
            assertThat(conversation.searchMode).isEqualTo(SearchMode.AUTO)
            assertThat(conversation.pinned).isFalse()
            assertThat(conversation.expertId).isNull()

            val messages = dao.getMessages(CONVERSATION_ID)
            assertThat(messages).hasSize(2)
            assertThat(messages[0].content).isEqualTo("迁移前的消息")
            assertThat(messages[0].parentId).isNull()
            assertThat(messages[1].parentId).isEqualTo(MESSAGE_ID)
            assertThat(conversation.activeLeafMessageId).isEqualTo(ASSISTANT_MESSAGE_ID)
            assertThat(dao.getActiveMessages(CONVERSATION_ID).map { it.id })
                .containsExactly(MESSAGE_ID, ASSISTANT_MESSAGE_ID)
                .inOrder()

            if (startVersion >= 2) {
                assertThat(dao.getCitations(CONVERSATION_ID)).hasSize(1)
            }
            if (startVersion >= 3) {
                val provider = providerDao.getProvider(PROVIDER_ID)
                assertThat(provider).isNotNull()
                assertThat(provider!!.allowCleartext).isFalse()
                assertThat(provider.allowInsecureTls).isFalse()
                assertThat(providerDao.getModel(MODEL_ID)).isNotNull()
            }
            if (startVersion >= 4) {
                assertThat(conversation.preview).isEqualTo("迁移前的预览")
            }

            dao.insertAttachments(
                listOf(
                    AttachmentEntity(
                        id = "new-attachment",
                        messageId = MESSAGE_ID,
                        kind = AttachmentKind.DOCUMENT,
                        fileName = "test.txt",
                        mimeType = "text/plain",
                        sizeBytes = 10,
                        localPath = "/tmp/test.txt",
                        createdAt = 10,
                    ),
                ),
            )
            assertThat(dao.getAttachments(MESSAGE_ID)).hasSize(1)

            expertDao.upsert(
                ExpertEntity(
                    id = "migration-expert",
                    name = "迁移专家",
                    description = "迁移后可用",
                    prompt = "迁移测试提示词",
                    rules = ExpertRule.DEFAULT_SET,
                    builtIn = false,
                    sortOrder = 0,
                    createdAt = 1L,
                    updatedAt = 1L,
                ),
            )
            assertThat(expertDao.getExpert("migration-expert")?.name).isEqualTo("迁移专家")
            room.contextCapsuleDao().insert(
                ContextCapsuleEntity(
                    id = "migration-capsule",
                    conversationId = CONVERSATION_ID,
                    startMessageId = MESSAGE_ID,
                    anchorMessageId = MESSAGE_ID,
                    summary = "迁移后的摘要",
                    sourceMessageCount = 1,
                    createdAt = 5,
                ),
            )
            assertThat(room.contextCapsuleDao().get("migration-capsule")?.summary)
                .isEqualTo("迁移后的摘要")
            assertThat(conversation.generationOverridesJson).isNull()
            dao.updateGenerationOverrides(CONVERSATION_ID, "{\"temperature\":0.2}")
            assertThat(dao.getConversation(CONVERSATION_ID)?.generationOverridesJson)
                .isEqualTo("{\"temperature\":0.2}")
            room.usageDao().upsert(
                com.paperchat.data.usage.UsageRecordEntity(
                    id = "migration-usage",
                    createdAt = 10,
                    providerName = "迁移供应商",
                    modelApiName = "model",
                    modelDisplayName = "模型",
                    protocol = "openai",
                    requestKind = com.paperchat.data.usage.UsageKind.CHAT,
                ),
            )
            assertThat(room.usageDao().getAll().single().providerName).isEqualTo("迁移供应商")
            assertThat(room.openHelper.writableDatabase.version).isEqualTo(11)
        } finally {
            room.close()
            context.deleteDatabase(name)
        }
    }

    private fun createSchema(db: SQLiteDatabase, version: Int) {
        db.execSQL(
            """
            CREATE TABLE `conversations` (
                `id` TEXT NOT NULL,
                `title` TEXT NOT NULL,
                `createdAt` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE `messages` (
                `id` TEXT NOT NULL,
                `conversationId` TEXT NOT NULL,
                `role` TEXT NOT NULL,
                `content` TEXT NOT NULL,
                `reasoning` TEXT NOT NULL,
                `status` TEXT NOT NULL,
                `createdAt` INTEGER NOT NULL,
                `error` TEXT,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`conversationId`) REFERENCES `conversations`(`id`)
                    ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX `index_messages_conversationId` ON `messages` (`conversationId`)")

        if (version >= 2) {
            db.execSQL(
                "ALTER TABLE conversations ADD COLUMN searchMode TEXT NOT NULL DEFAULT 'AUTO'",
            )
            db.execSQL(
                """
                CREATE TABLE `citations` (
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
            db.execSQL("CREATE INDEX `index_citations_messageId` ON `citations` (`messageId`)")
        }

        if (version >= 3) {
            db.execSQL("ALTER TABLE conversations ADD COLUMN providerId TEXT")
            db.execSQL("ALTER TABLE conversations ADD COLUMN modelId TEXT")
            db.execSQL(
                """
                CREATE TABLE `providers` (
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
                CREATE TABLE `models` (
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
            db.execSQL("CREATE INDEX `index_models_providerId` ON `models` (`providerId`)")
            db.execSQL(
                "CREATE UNIQUE INDEX `index_models_providerId_apiName` " +
                    "ON `models` (`providerId`, `apiName`)",
            )
        }

        if (version >= 4) {
            db.execSQL(
                "ALTER TABLE conversations ADD COLUMN pinned INTEGER NOT NULL DEFAULT 0",
            )
            db.execSQL("ALTER TABLE conversations ADD COLUMN preview TEXT")
        }

        if (version >= 5) {
            db.execSQL(
                """
                CREATE TABLE `attachments` (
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
                "CREATE INDEX `index_attachments_messageId` ON `attachments` (`messageId`)",
            )
        }
        if (version >= 6) {
            db.execSQL("ALTER TABLE providers ADD COLUMN allowCleartext INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE providers ADD COLUMN allowInsecureTls INTEGER NOT NULL DEFAULT 0")
        }
        if (version >= 7) {
            db.execSQL(
                """
                CREATE TABLE `experts` (
                    `id` TEXT NOT NULL,
                    `name` TEXT NOT NULL,
                    `description` TEXT NOT NULL,
                    `prompt` TEXT NOT NULL,
                    `rules` TEXT NOT NULL,
                    `builtIn` INTEGER NOT NULL,
                    `sortOrder` INTEGER NOT NULL,
                    `createdAt` INTEGER NOT NULL,
                    `updatedAt` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            db.execSQL("ALTER TABLE conversations ADD COLUMN expertId TEXT")
        }
    }

    private fun seedData(db: SQLiteDatabase, version: Int) {
        db.execSQL(
            "INSERT INTO conversations (id, title, createdAt, updatedAt) VALUES (?, ?, ?, ?)",
            arrayOf<Any?>(CONVERSATION_ID, "迁移测试", 1L, 2L),
        )
        db.execSQL(
            """
            INSERT INTO messages (id, conversationId, role, content, reasoning, status, createdAt, error)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(
                MESSAGE_ID,
                CONVERSATION_ID,
                MessageRole.USER,
                "迁移前的消息",
                "",
                "completed",
                3L,
                null,
            ),
        )
        db.execSQL(
            """
            INSERT INTO messages (id, conversationId, role, content, reasoning, status, createdAt, error)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(
                ASSISTANT_MESSAGE_ID,
                CONVERSATION_ID,
                MessageRole.ASSISTANT,
                "迁移前的回答",
                "",
                "completed",
                4L,
                null,
            ),
        )
        if (version >= 2) {
            db.execSQL(
                """
                INSERT INTO citations (id, messageId, idx, title, url, domain, snippet, provider)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """.trimIndent(),
                arrayOf<Any?>(
                    "citation",
                    MESSAGE_ID,
                    1,
                    "来源",
                    "https://example.com",
                    "example.com",
                    "摘要",
                    "deepseek",
                ),
            )
        }
        if (version >= 3) {
            db.execSQL(
                """
                INSERT INTO providers (
                    id, name, protocol, baseUrl, enabled, isDefault, isLocked,
                    sortOrder, createdAt, updatedAt, lastTestAt, lastTestOk, lastTestMessage
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """.trimIndent(),
                arrayOf<Any?>(
                    PROVIDER_ID,
                    "测试供应商",
                    "openai",
                    "https://example.com",
                    1,
                    1,
                    0,
                    0,
                    1L,
                    1L,
                    null,
                    null,
                    null,
                ),
            )
            db.execSQL(
                """
                INSERT INTO models (
                    id, providerId, apiName, displayName, enabled, available, hidden,
                    isDefault, source, curated, contextWindow, maxOutputTokens,
                    supportsVision, supportsTools, supportsStreaming, supportsReasoning,
                    capabilitiesOverridden, sortOrder, lastSeenAt, createdAt, updatedAt
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """.trimIndent(),
                arrayOf<Any?>(
                    MODEL_ID,
                    PROVIDER_ID,
                    "test-model",
                    "Test Model",
                    1,
                    1,
                    0,
                    1,
                    ModelSource.CUSTOM,
                    0,
                    128_000,
                    8_192,
                    0,
                    1,
                    1,
                    0,
                    0,
                    0,
                    null,
                    1L,
                    1L,
                ),
            )
        }
        if (version >= 4) {
            db.execSQL(
                "UPDATE conversations SET preview = ? WHERE id = ?",
                arrayOf<Any?>("迁移前的预览", CONVERSATION_ID),
            )
        }
    }

    private companion object {
        const val CONVERSATION_ID = "conversation-1"
        const val MESSAGE_ID = "message-1"
        const val ASSISTANT_MESSAGE_ID = "assistant-message-1"
        const val PROVIDER_ID = "provider-1"
        const val MODEL_ID = "model-1"
    }
}
