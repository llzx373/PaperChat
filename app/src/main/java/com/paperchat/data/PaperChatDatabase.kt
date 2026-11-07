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
    ],
    version = 4,
    exportSchema = false,
)
abstract class PaperChatDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao
    abstract fun providerDao(): ProviderDao
}
