package com.paperchat.data

import androidx.room.Database
import androidx.room.RoomDatabase
import com.paperchat.data.backup.BackupDao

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
    ],
    version = 10,
    exportSchema = true,
)
abstract class PaperChatDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao
    abstract fun providerDao(): ProviderDao
    abstract fun expertDao(): ExpertDao
    abstract fun backupDao(): BackupDao
    abstract fun contextCapsuleDao(): ContextCapsuleDao
}
