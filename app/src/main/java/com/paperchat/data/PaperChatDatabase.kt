package com.paperchat.data

import androidx.room.Database
import androidx.room.RoomDatabase
import com.paperchat.data.backup.BackupDao
import com.paperchat.data.usage.UsageDao
import com.paperchat.data.usage.UsageRecordEntity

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
    ],
    version = 17,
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
}
