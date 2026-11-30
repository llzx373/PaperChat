package com.paperchat.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

object DatabaseMigrations {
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

    val MIGRATION_5_6 = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "ALTER TABLE providers ADD COLUMN allowCleartext INTEGER NOT NULL DEFAULT 0",
            )
            db.execSQL(
                "ALTER TABLE providers ADD COLUMN allowInsecureTls INTEGER NOT NULL DEFAULT 0",
            )
        }
    }

    val MIGRATION_6_7 = object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `experts` (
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

    val MIGRATION_7_8 = object : Migration(7, 8) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE messages ADD COLUMN parentId TEXT")
            db.execSQL("ALTER TABLE conversations ADD COLUMN activeLeafMessageId TEXT")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_messages_parentId` ON `messages` (`parentId`)")
            db.execSQL(
                """
                UPDATE messages SET parentId = (
                    SELECT previous.id FROM messages AS previous
                    WHERE previous.conversationId = messages.conversationId
                        AND (
                            previous.createdAt < messages.createdAt
                            OR (previous.createdAt = messages.createdAt AND previous.rowid < messages.rowid)
                        )
                    ORDER BY previous.createdAt DESC, previous.rowid DESC
                    LIMIT 1
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                UPDATE conversations SET activeLeafMessageId = (
                    SELECT latest.id FROM messages AS latest
                    WHERE latest.conversationId = conversations.id
                    ORDER BY latest.createdAt DESC, latest.rowid DESC
                    LIMIT 1
                )
                """.trimIndent(),
            )
        }
    }

    val MIGRATION_8_9 = object : Migration(8, 9) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `context_capsules` (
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
                "CREATE INDEX IF NOT EXISTS `index_context_capsules_conversationId` " +
                    "ON `context_capsules` (`conversationId`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_context_capsules_startMessageId` " +
                    "ON `context_capsules` (`startMessageId`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_context_capsules_anchorMessageId` " +
                    "ON `context_capsules` (`anchorMessageId`)",
            )
        }
    }

    val MIGRATION_9_10 = object : Migration(9, 10) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE conversations ADD COLUMN generationOverridesJson TEXT")
        }
    }

    val MIGRATION_10_11 = object : Migration(10, 11) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `usage_records` (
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
                "CREATE INDEX IF NOT EXISTS `index_usage_records_createdAt` " +
                    "ON `usage_records` (`createdAt`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_usage_records_providerId_modelId` " +
                    "ON `usage_records` (`providerId`, `modelId`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_usage_records_messageId` " +
                    "ON `usage_records` (`messageId`)",
            )
        }
    }

    val MIGRATION_11_12 = object : Migration(11, 12) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `clarifications` (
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
                "CREATE INDEX IF NOT EXISTS `index_clarifications_conversationId` " +
                    "ON `clarifications` (`conversationId`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_clarifications_messageId` " +
                    "ON `clarifications` (`messageId`)",
            )

            val experts = mutableListOf<Pair<String, String?>>()
            db.query("SELECT id, rules FROM experts").use { cursor ->
                while (cursor.moveToNext()) {
                    experts += cursor.getString(0) to if (cursor.isNull(1)) null else cursor.getString(1)
                }
            }
            experts.forEach { (id, rules) ->
                db.execSQL(
                    "UPDATE experts SET rules = ? WHERE id = ?",
                    arrayOf<Any?>(ExpertRule.withClarifyDefaults(rules), id),
                )
            }
        }
    }

    val MIGRATION_12_13 = object : Migration(12, 13) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE conversations ADD COLUMN archived INTEGER NOT NULL DEFAULT 0")
        }
    }

    val MIGRATION_13_14 = object : Migration(13, 14) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE usage_records ADD COLUMN firstTokenAt INTEGER")
        }
    }

    val MIGRATION_14_15 = object : Migration(14, 15) {
        override fun migrate(db: SupportSQLiteDatabase) {
            val experts = mutableListOf<Pair<String, String?>>()
            db.query("SELECT id, rules FROM experts").use { cursor ->
                while (cursor.moveToNext()) {
                    experts += cursor.getString(0) to if (cursor.isNull(1)) null else cursor.getString(1)
                }
            }
            experts.forEach { (id, rules) ->
                db.execSQL(
                    "UPDATE experts SET rules = ? WHERE id = ?",
                    arrayOf<Any?>(ExpertRule.withMapDefaults(rules), id),
                )
            }
        }
    }

    val MIGRATION_15_16 = object : Migration(15, 16) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE citations ADD COLUMN kind TEXT NOT NULL DEFAULT 'web'")
            db.execSQL("ALTER TABLE citations ADD COLUMN latitude REAL")
            db.execSQL("ALTER TABLE citations ADD COLUMN longitude REAL")
            db.execSQL("ALTER TABLE citations ADD COLUMN address TEXT")
            db.execSQL("ALTER TABLE citations ADD COLUMN distanceMeters INTEGER")
        }
    }

    val MIGRATION_16_17 = object : Migration(16, 17) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE citations ADD COLUMN routeJson TEXT")
        }
    }

    val MIGRATION_17_18 = object : Migration(17, 18) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `excerpts` (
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
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_excerpts_createdAt` ON `excerpts` (`createdAt`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_excerpts_conversationId` " +
                    "ON `excerpts` (`conversationId`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_excerpts_messageId` ON `excerpts` (`messageId`)",
            )
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_excerpts_dedupeKey` " +
                    "ON `excerpts` (`dedupeKey`)",
            )
        }
    }

    val MIGRATION_18_19 = object : Migration(18, 19) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `drafts` (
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
                CREATE TABLE IF NOT EXISTS `draft_attachments` (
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
                "CREATE INDEX IF NOT EXISTS `index_draft_attachments_conversationId` " +
                    "ON `draft_attachments` (`conversationId`)",
            )
        }
    }

    /**
     * R-06：资料架。只建表与索引，不回填旧数据——资料需要原文文件，无法从旧库推导。
     */
    val MIGRATION_19_20 = object : Migration(19, 20) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `library_documents` (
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
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_library_documents_contentHash` " +
                    "ON `library_documents` (`contentHash`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_library_documents_lastUsedAt` " +
                    "ON `library_documents` (`lastUsedAt`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_library_documents_displayName` " +
                    "ON `library_documents` (`displayName`)",
            )
        }
    }

    /**
     * R-14：历史来源。citation 增加两个可空列，旧行保持 NULL（历史来源之外的类型不使用它们）。
     */
    val MIGRATION_20_21 = object : Migration(20, 21) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE citations ADD COLUMN sourceConversationId TEXT")
            db.execSQL("ALTER TABLE citations ADD COLUMN sourceMessageId TEXT")
        }
    }

    /**
     * R-15B：网页来源资料。新增可空 `sourceUrl` 与索引，旧资料保持 NULL。
     */
    val MIGRATION_21_22 = object : Migration(21, 22) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE library_documents ADD COLUMN sourceUrl TEXT")
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_library_documents_sourceUrl` " +
                    "ON `library_documents` (`sourceUrl`)",
            )
        }
    }

    /**
     * R-08：会话页三条用量聚合都按 conversationId 过滤；补一个覆盖索引，
     * 避免统计表变大后每次回答结束都全表扫描。
     */
    val MIGRATION_22_23 = object : Migration(22, 23) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS " +
                    "`index_usage_records_conversationId_messageId_requestKind` " +
                    "ON `usage_records` (`conversationId`, `messageId`, `requestKind`)",
            )
        }
    }

    val ALL = arrayOf(
        MIGRATION_1_2,
        MIGRATION_2_3,
        MIGRATION_3_4,
        MIGRATION_4_5,
        MIGRATION_5_6,
        MIGRATION_6_7,
        MIGRATION_7_8,
        MIGRATION_8_9,
        MIGRATION_9_10,
        MIGRATION_10_11,
        MIGRATION_11_12,
        MIGRATION_12_13,
        MIGRATION_13_14,
        MIGRATION_14_15,
        MIGRATION_15_16,
        MIGRATION_16_17,
        MIGRATION_17_18,
        MIGRATION_18_19,
        MIGRATION_19_20,
        MIGRATION_20_21,
        MIGRATION_21_22,
        MIGRATION_22_23,
    )
}
