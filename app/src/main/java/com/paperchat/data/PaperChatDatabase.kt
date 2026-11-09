package com.paperchat.data

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        ConversationEntity::class,
        MessageEntity::class,
        CitationEntity::class,
        ProviderEntity::class,
        ModelEntity::class,
        AttachmentEntity::class,
        ExpertEntity::class,
    ],
    version = 7,
    exportSchema = true,
)
abstract class PaperChatDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao
    abstract fun providerDao(): ProviderDao
    abstract fun expertDao(): ExpertDao
}
