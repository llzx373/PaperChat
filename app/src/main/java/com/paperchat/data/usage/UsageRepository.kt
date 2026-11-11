package com.paperchat.data.usage

class UsageRepository(private val dao: UsageDao) {
    fun observeDays(start: Long, end: Long, kind: String?) = dao.observeDays(start, end, kind)

    fun observeModels(start: Long, end: Long, kind: String?) = dao.observeModels(start, end, kind)

    suspend fun clearAll() = dao.clearAll()

    suspend fun markInterrupted() = dao.markInterrupted(System.currentTimeMillis())
}
