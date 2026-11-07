package com.paperchat.data

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [ConversationEntity::class, MessageEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class PaperChatDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao
}
