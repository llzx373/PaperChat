package com.paperchat.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DatabaseMigrationTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun migratesFromVersion14To22() = verifyMigration(startVersion = 14)

    @Test
    fun migratesFromVersion15To22() = verifyMigration(startVersion = 15)

    @Test
    fun migratesFromVersion1To22() = verifyMigration(startVersion = 1)

    @Test
    fun migratesFromVersion2To22() = verifyMigration(startVersion = 2)

    @Test
    fun migratesFromVersion3To22() = verifyMigration(startVersion = 3)

    @Test
    fun migratesFromVersion4To22() = verifyMigration(startVersion = 4)

    @Test
    fun migratesFromVersion5To22() = verifyMigration(startVersion = 5)

    @Test
    fun migratesFromVersion6To22() = verifyMigration(startVersion = 6)

    @Test
    fun migratesFromVersion7To22() = verifyMigration(startVersion = 7)

    @Test
    fun migratesFromVersion10To22() = verifyMigration(startVersion = 10)

    @Test
    fun migratesFromVersion11To22() = verifyMigration(startVersion = 11)

    @Test
    fun migratesFromVersion12To22() = verifyMigration(startVersion = 12)

    @Test
    fun migratesFromVersion13To22() = verifyMigration(startVersion = 13)

    @Test
    fun migratesFromVersion16To22() = verifyMigration(startVersion = 16)

    @Test
    fun migratesFromVersion17To22() = verifyMigration(startVersion = 17)

    @Test
    fun migratesFromVersion18To22() = verifyMigration(startVersion = 18)

    @Test
    fun migratesFromVersion19To22() = verifyMigration(startVersion = 19)

    @Test
    fun migratesFromVersion20To22() = verifyMigration(startVersion = 20)

    @Test
    fun migratesFromVersion21To22() = verifyMigration(startVersion = 21)

    @Test
    fun migratesFromVersion22To23() = verifyMigration(startVersion = 22)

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
            assertThat(conversation.archived).isFalse()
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
                val migratedCitation = dao.getCitations(CONVERSATION_ID).single()
                assertThat(migratedCitation.sourceConversationId).isNull()
                assertThat(migratedCitation.sourceMessageId).isNull()
                // R-14：迁移后可以写入 history 引用，两个新列可空。
                dao.insertCitations(
                    listOf(
                        CitationEntity(
                            id = "migration-history-citation",
                            messageId = ASSISTANT_MESSAGE_ID,
                            idx = 1,
                            title = "历史会话",
                            url = "",
                            domain = null,
                            snippet = "助手 · 2026-11-12 14:30\n…片段…",
                            provider = "history",
                            kind = CitationKind.HISTORY,
                            sourceConversationId = CONVERSATION_ID,
                            sourceMessageId = MESSAGE_ID,
                        ),
                    ),
                )
                val history = dao.getCitations(CONVERSATION_ID)
                    .single { it.id == "migration-history-citation" }
                assertThat(history.isHistory).isTrue()
                assertThat(history.sourceConversationId).isEqualTo(CONVERSATION_ID)
                assertThat(history.sourceMessageId).isEqualTo(MESSAGE_ID)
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
                    firstTokenAt = 123,
                ),
            )
            assertThat(room.usageDao().getAll().single().providerName).isEqualTo("迁移供应商")
            assertThat(room.usageDao().getAll().single().firstTokenAt).isEqualTo(123)
            if (startVersion >= 7) {
                LEGACY_EXPERTS.forEach { (id, expected) ->
                    val migrated = expertDao.getExpert(id)
                    assertThat(migrated).isNotNull()
                    assertThat(migrated!!.rules).isEqualTo(expected)
                    assertThat(ExpertRule.isEnabled(migrated.rules, ExpertRule.CLARIFY)).isTrue()
                }
            }
            room.clarificationDao().upsert(
                ClarificationEntity(
                    id = "migration-clarification",
                    conversationId = CONVERSATION_ID,
                    messageId = MESSAGE_ID,
                    sourceText = "迁移后的问题",
                    reason = "缺少前提",
                    questionsJson = "[]",
                    answersJson = null,
                    answersText = null,
                    status = "AWAITING",
                    createdAt = 10,
                    updatedAt = 10,
                ),
            )
            assertThat(room.clarificationDao().get("migration-clarification")?.status)
                .isEqualTo("AWAITING")
            dao.setArchived(CONVERSATION_ID, true)
            assertThat(dao.getConversation(CONVERSATION_ID)?.archived).isTrue()
            assertThat(dao.observeConversations().first()).isEmpty()
            assertThat(dao.observeArchivedConversations().first().map { it.id })
                .containsExactly(CONVERSATION_ID)

            val excerptDao = room.excerptDao()
            assertThat(excerptDao.getAll()).isEmpty()
            assertThat(excerptDao.observeCount().first()).isEqualTo(0)
            excerptDao.insert(
                ExcerptEntity(
                    id = "migration-excerpt",
                    text = "迁移后的摘抄",
                    dedupeKey = ExcerptRules.dedupeKey(MESSAGE_ID, "迁移后的摘抄"),
                    conversationId = CONVERSATION_ID,
                    messageId = MESSAGE_ID,
                    sourceTitle = "迁移测试",
                    sourceRole = MessageRole.USER,
                    createdAt = 10,
                    updatedAt = 10,
                ),
            )
            assertThat(excerptDao.observeCount().first()).isEqualTo(1)
            assertThat(excerptDao.getAll().single().sourceTitle).isEqualTo("迁移测试")
            assertThat(excerptDao.observeAllWithSource().first().single().sourceValid).isTrue()
            excerptDao.updateNote("migration-excerpt", "迁移后的批注", 11)
            assertThat(excerptDao.getAll().single().note).isEqualTo("迁移后的批注")
            val duplicateRejected = runCatching {
                excerptDao.insert(
                    ExcerptEntity(
                        id = "migration-excerpt-duplicate",
                        text = "迁移后的摘抄",
                        dedupeKey = ExcerptRules.dedupeKey(MESSAGE_ID, "迁移后的摘抄"),
                        conversationId = CONVERSATION_ID,
                        messageId = MESSAGE_ID,
                        sourceTitle = "迁移测试",
                        createdAt = 12,
                        updatedAt = 12,
                    ),
                )
            }.isFailure
            assertThat(duplicateRejected).isTrue()
            excerptDao.delete("migration-excerpt")
            assertThat(excerptDao.observeCount().first()).isEqualTo(0)

            // R-04：迁移只建表与索引，不回填旧数据（旧草稿在内存里，无法恢复）。
            val draftDao = room.draftDao()
            assertThat(draftDao.getDraft(CONVERSATION_ID)).isNull()
            assertThat(draftDao.getAttachments(CONVERSATION_ID)).isEmpty()
            assertThat(draftDao.getAllAttachmentPaths()).isEmpty()
            draftDao.upsertText(CONVERSATION_ID, "迁移后的草稿", 30)
            assertThat(draftDao.getDraft(CONVERSATION_ID)?.text).isEqualTo("迁移后的草稿")
            draftDao.insertAttachments(
                listOf(
                    DraftAttachmentEntity(
                        id = "migration-draft-b",
                        conversationId = CONVERSATION_ID,
                        kind = AttachmentKind.DOCUMENT,
                        fileName = "b.txt",
                        mimeType = "text/plain",
                        sizeBytes = 1,
                        localPath = "/tmp/migration-b.txt",
                        sendPath = "/tmp/migration-b.txt",
                        extractedText = "迁移后的提取文本",
                        sortOrder = 1,
                        createdAt = 30,
                    ),
                    DraftAttachmentEntity(
                        id = "migration-draft-a",
                        conversationId = CONVERSATION_ID,
                        kind = AttachmentKind.IMAGE,
                        fileName = "a.jpg",
                        mimeType = "image/jpeg",
                        sizeBytes = 2,
                        localPath = "/tmp/migration-a.jpg",
                        sortOrder = 0,
                        createdAt = 30,
                    ),
                ),
            )
            assertThat(draftDao.getAttachments(CONVERSATION_ID).map { it.id })
                .containsExactly("migration-draft-a", "migration-draft-b")
                .inOrder()
            assertThat(draftDao.getAllAttachmentPaths())
                .containsExactly(
                    "/tmp/migration-a.jpg",
                    "/tmp/migration-b.txt",
                )
            // 外键级联：删除会话后草稿记录一起消失。
            dao.deleteConversation(CONVERSATION_ID)
            assertThat(draftDao.getDraft(CONVERSATION_ID)).isNull()
            assertThat(draftDao.getAttachments(CONVERSATION_ID)).isEmpty()

            // R-06：迁移只建表与索引，不回填资料；资料与消息 / 会话无外键关系。
            val libraryDao = room.libraryDao()
            assertThat(libraryDao.getAll()).isEmpty()
            assertThat(libraryDao.observeCount().first()).isEqualTo(0)
            val hash = "a".repeat(64)
            val document = com.paperchat.data.library.LibraryDocumentEntity(
                id = "migration-library",
                displayName = "迁移资料",
                fileName = "迁移资料.pdf",
                mimeType = "application/pdf",
                format = "pdf",
                sizeBytes = 2048,
                contentHash = hash,
                storedPath = "/tmp/migration-library.pdf",
                extractedText = "迁移后的提取文本",
                pageCount = 2,
                createdAt = 40,
            )
            libraryDao.insert(document)
            assertThat(libraryDao.observeCount().first()).isEqualTo(1)
            assertThat(libraryDao.getByHash(hash)?.displayName).isEqualTo("迁移资料")
            // R-15B：旧资料 sourceUrl 为 null；新资料可按来源 URL 查询。
            assertThat(libraryDao.get("migration-library")?.sourceUrl).isNull()
            val web = document.copy(
                id = "migration-web",
                contentHash = "b".repeat(64),
                sourceUrl = "https://example.com/a",
            )
            libraryDao.insert(web)
            assertThat(libraryDao.getBySourceUrl("https://example.com/a")?.id)
                .isEqualTo("migration-web")
            libraryDao.delete("migration-web")
            val duplicateHashRejected = runCatching {
                libraryDao.insert(document.copy(id = "migration-library-dup"))
            }.isFailure
            assertThat(duplicateHashRejected).isTrue()
            libraryDao.rename("migration-library", "迁移后改名")
            assertThat(libraryDao.get("migration-library")?.displayName).isEqualTo("迁移后改名")
            libraryDao.markUsed("migration-library", 99)
            assertThat(libraryDao.get("migration-library")?.useCount).isEqualTo(1)
            assertThat(libraryDao.observeTotalBytes().first()).isEqualTo(2048)
            libraryDao.delete("migration-library")
            assertThat(libraryDao.observeCount().first()).isEqualTo(0)

            assertThat(room.openHelper.writableDatabase.version).isEqualTo(DATABASE_VERSION)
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
        if (version >= 8) {
            db.execSQL("ALTER TABLE messages ADD COLUMN parentId TEXT")
            db.execSQL("ALTER TABLE conversations ADD COLUMN activeLeafMessageId TEXT")
            db.execSQL("CREATE INDEX `index_messages_parentId` ON `messages` (`parentId`)")
        }
        if (version >= 9) {
            db.execSQL(
                """
                CREATE TABLE `context_capsules` (
                    `id` TEXT NOT NULL,
                    `conversationId` TEXT NOT NULL,
                    `startMessageId` TEXT NOT NULL,
                    `anchorMessageId` TEXT NOT NULL,
                    `summary` TEXT NOT NULL,
                    `sourceMessageCount` INTEGER NOT NULL,
                    `providerId` TEXT,
                    `modelId` TEXT,
                    `promptVersion` INTEGER NOT NULL DEFAULT 1,
                    `createdAt` INTEGER NOT NULL,
                    PRIMARY KEY(`id`),
                    FOREIGN KEY(`conversationId`) REFERENCES `conversations`(`id`)
                        ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(`startMessageId`) REFERENCES `messages`(`id`)
                        ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(`anchorMessageId`) REFERENCES `messages`(`id`)
                        ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent(),
            )
            db.execSQL(
                "CREATE INDEX `index_context_capsules_conversationId` " +
                    "ON `context_capsules` (`conversationId`)",
            )
            db.execSQL(
                "CREATE INDEX `index_context_capsules_startMessageId` " +
                    "ON `context_capsules` (`startMessageId`)",
            )
            db.execSQL(
                "CREATE INDEX `index_context_capsules_anchorMessageId` " +
                    "ON `context_capsules` (`anchorMessageId`)",
            )
        }
        if (version >= 10) {
            db.execSQL("ALTER TABLE conversations ADD COLUMN generationOverridesJson TEXT")
        }
        if (version >= 11) {
            db.execSQL(
                """
                CREATE TABLE `usage_records` (
                    `id` TEXT NOT NULL,
                    `createdAt` INTEGER NOT NULL,
                    `completedAt` INTEGER,
                    `conversationId` TEXT,
                    `messageId` TEXT,
                    `providerId` TEXT,
                    `providerName` TEXT NOT NULL,
                    `modelId` TEXT,
                    `modelApiName` TEXT NOT NULL,
                    `modelDisplayName` TEXT NOT NULL,
                    `protocol` TEXT NOT NULL,
                    `requestKind` TEXT NOT NULL,
                    `status` TEXT NOT NULL,
                    `inputTokens` INTEGER,
                    `outputTokens` INTEGER,
                    `totalTokens` INTEGER,
                    `finishReason` TEXT,
                    `errorKind` TEXT,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            db.execSQL(
                "CREATE INDEX `index_usage_records_createdAt` ON `usage_records` (`createdAt`)",
            )
            db.execSQL(
                "CREATE INDEX `index_usage_records_providerId_modelId` " +
                    "ON `usage_records` (`providerId`, `modelId`)",
            )
            db.execSQL(
                "CREATE INDEX `index_usage_records_messageId` ON `usage_records` (`messageId`)",
            )
        }
        if (version >= 12) {
            db.execSQL(
                """
                CREATE TABLE `clarifications` (
                    `id` TEXT NOT NULL,
                    `conversationId` TEXT NOT NULL,
                    `messageId` TEXT,
                    `sourceText` TEXT NOT NULL,
                    `reason` TEXT,
                    `questionsJson` TEXT NOT NULL,
                    `answersJson` TEXT,
                    `answersText` TEXT,
                    `status` TEXT NOT NULL,
                    `providerId` TEXT,
                    `modelId` TEXT,
                    `createdAt` INTEGER NOT NULL,
                    `updatedAt` INTEGER NOT NULL,
                    PRIMARY KEY(`id`),
                    FOREIGN KEY(`conversationId`) REFERENCES `conversations`(`id`)
                        ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent(),
            )
            db.execSQL(
                "CREATE INDEX `index_clarifications_conversationId` " +
                    "ON `clarifications` (`conversationId`)",
            )
            db.execSQL(
                "CREATE INDEX `index_clarifications_messageId` " +
                    "ON `clarifications` (`messageId`)",
            )
        }
        if (version >= 13) {
            db.execSQL("ALTER TABLE conversations ADD COLUMN archived INTEGER NOT NULL DEFAULT 0")
        }
        if (version >= 14) {
            db.execSQL("ALTER TABLE usage_records ADD COLUMN firstTokenAt INTEGER")
        }
        if (version >= 16) {
            db.execSQL("ALTER TABLE citations ADD COLUMN kind TEXT NOT NULL DEFAULT 'web'")
            db.execSQL("ALTER TABLE citations ADD COLUMN latitude REAL")
            db.execSQL("ALTER TABLE citations ADD COLUMN longitude REAL")
            db.execSQL("ALTER TABLE citations ADD COLUMN address TEXT")
            db.execSQL("ALTER TABLE citations ADD COLUMN distanceMeters INTEGER")
        }
        if (version >= 17) {
            db.execSQL("ALTER TABLE citations ADD COLUMN routeJson TEXT")
        }
        if (version >= 18) {
            db.execSQL(
                """
                CREATE TABLE `excerpts` (
                    `id` TEXT NOT NULL,
                    `text` TEXT NOT NULL,
                    `note` TEXT,
                    `dedupeKey` TEXT NOT NULL,
                    `conversationId` TEXT,
                    `messageId` TEXT,
                    `sourceTitle` TEXT NOT NULL,
                    `sourceRole` TEXT,
                    `createdAt` INTEGER NOT NULL,
                    `updatedAt` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX `index_excerpts_createdAt` ON `excerpts` (`createdAt`)")
            db.execSQL(
                "CREATE INDEX `index_excerpts_conversationId` ON `excerpts` (`conversationId`)",
            )
            db.execSQL("CREATE INDEX `index_excerpts_messageId` ON `excerpts` (`messageId`)")
            db.execSQL(
                "CREATE UNIQUE INDEX `index_excerpts_dedupeKey` ON `excerpts` (`dedupeKey`)",
            )
        }
        if (version >= 19) {
            db.execSQL(
                """
                CREATE TABLE `drafts` (
                    `conversationId` TEXT NOT NULL,
                    `text` TEXT NOT NULL DEFAULT '',
                    `updatedAt` INTEGER NOT NULL,
                    PRIMARY KEY(`conversationId`),
                    FOREIGN KEY(`conversationId`) REFERENCES `conversations`(`id`)
                        ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TABLE `draft_attachments` (
                    `id` TEXT NOT NULL,
                    `conversationId` TEXT NOT NULL,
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
                    FOREIGN KEY(`conversationId`) REFERENCES `conversations`(`id`)
                        ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent(),
            )
            db.execSQL(
                "CREATE INDEX `index_draft_attachments_conversationId` " +
                    "ON `draft_attachments` (`conversationId`)",
            )
        }
        if (version >= 20) {
            db.execSQL(
                """
                CREATE TABLE `library_documents` (
                    `id` TEXT NOT NULL,
                    `displayName` TEXT NOT NULL,
                    `fileName` TEXT NOT NULL,
                    `mimeType` TEXT NOT NULL,
                    `format` TEXT NOT NULL,
                    `sizeBytes` INTEGER NOT NULL,
                    `contentHash` TEXT NOT NULL,
                    `storedPath` TEXT NOT NULL,
                    `extractedText` TEXT NOT NULL,
                    `textTruncated` INTEGER NOT NULL DEFAULT 0,
                    `pageCount` INTEGER,
                    `createdAt` INTEGER NOT NULL,
                    `lastUsedAt` INTEGER,
                    `useCount` INTEGER NOT NULL DEFAULT 0,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            db.execSQL(
                "CREATE UNIQUE INDEX `index_library_documents_contentHash` " +
                    "ON `library_documents` (`contentHash`)",
            )
            db.execSQL(
                "CREATE INDEX `index_library_documents_lastUsedAt` " +
                    "ON `library_documents` (`lastUsedAt`)",
            )
            db.execSQL(
                "CREATE INDEX `index_library_documents_displayName` " +
                    "ON `library_documents` (`displayName`)",
            )
        }
        if (version >= 21) {
            db.execSQL("ALTER TABLE citations ADD COLUMN sourceConversationId TEXT")
            db.execSQL("ALTER TABLE citations ADD COLUMN sourceMessageId TEXT")
        }
        if (version >= 22) {
            db.execSQL("ALTER TABLE library_documents ADD COLUMN sourceUrl TEXT")
            db.execSQL(
                "CREATE INDEX `index_library_documents_sourceUrl` " +
                    "ON `library_documents` (`sourceUrl`)",
            )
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
        if (version >= 7) {
            LEGACY_EXPERT_RULES.forEach { (id, rules) ->
                db.execSQL(
                    """
                    INSERT INTO experts (
                        id, name, description, prompt, rules, builtIn,
                        sortOrder, createdAt, updatedAt
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """.trimIndent(),
                    arrayOf<Any?>(
                        id,
                        "旧专家 $id",
                        "",
                        "旧提示词",
                        if (version >= 12) ExpertRule.withClarifyDefaults(rules) else rules,
                        0,
                        0,
                        1L,
                        1L,
                    ),
                )
            }
        }
        if (version >= 8) {
            db.execSQL(
                "UPDATE messages SET parentId = ? WHERE id = ?",
                arrayOf<Any?>(MESSAGE_ID, ASSISTANT_MESSAGE_ID),
            )
            db.execSQL(
                "UPDATE conversations SET activeLeafMessageId = ? WHERE id = ?",
                arrayOf<Any?>(ASSISTANT_MESSAGE_ID, CONVERSATION_ID),
            )
        }
    }

    private companion object {
        const val CONVERSATION_ID = "conversation-1"
        const val MESSAGE_ID = "message-1"
        const val ASSISTANT_MESSAGE_ID = "assistant-message-1"
        const val PROVIDER_ID = "provider-1"
        const val MODEL_ID = "model-1"
        val LEGACY_EXPERTS = linkedMapOf(
            "legacy-empty" to "CLARIFY",
            "legacy-single" to "FORMAT,CLARIFY",
            "legacy-clarify" to "FORMAT,CLARIFY",
            "legacy-unknown" to "FORMAT,CLARIFY",
        )
        val LEGACY_EXPERT_RULES = linkedMapOf(
            "legacy-empty" to "",
            "legacy-single" to "FORMAT",
            "legacy-clarify" to "FORMAT,CLARIFY",
            "legacy-unknown" to "FORMAT,UNKNOWN",
        )
    }
}
