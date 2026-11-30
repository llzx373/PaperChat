package com.paperchat.data

import androidx.room.Database
import androidx.room.RoomDatabase
import com.paperchat.data.backup.BackupDao
import com.paperchat.data.library.LibraryDao
import com.paperchat.data.library.LibraryDocumentEntity
import com.paperchat.data.usage.UsageDao
import com.paperchat.data.usage.UsageRecordEntity

/**
 * 数据库 schema 版本，唯一源头。
 *
 * `@Database(version = ...)` 要求编译期常量，因此此处必须是 `const val`；
 * 备份元数据等需要版本号的地方都应引用它，避免迁移后出现两份不同步的数字。
 */
internal const val DATABASE_VERSION = 23

@Database(
    entities = [
        ConversationEntity::class,
        MessageEntity::class,
        CitationEntity::class,
        ProviderEntity::class,
        ModelEntity::class,
        AttachmentEntity::class,
        ExpertEntity::class,
        ContextCapsuleEntity::class,
        UsageRecordEntity::class,
        ClarificationEntity::class,
        ExcerptEntity::class,
        DraftEntity::class,
        DraftAttachmentEntity::class,
        LibraryDocumentEntity::class,
    ],
    version = DATABASE_VERSION,
    exportSchema = true,
)
abstract class PaperChatDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao
    abstract fun providerDao(): ProviderDao
    abstract fun expertDao(): ExpertDao
    abstract fun backupDao(): BackupDao
    abstract fun contextCapsuleDao(): ContextCapsuleDao
    abstract fun usageDao(): UsageDao
    abstract fun clarificationDao(): ClarificationDao
    abstract fun excerptDao(): ExcerptDao
    abstract fun draftDao(): DraftDao
    abstract fun libraryDao(): LibraryDao
}
