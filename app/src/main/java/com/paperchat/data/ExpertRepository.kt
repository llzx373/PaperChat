package com.paperchat.data

import androidx.room.withTransaction
import com.paperchat.data.settings.SettingsStore
import java.util.UUID

data class ExpertDraft(
    val name: String,
    val description: String,
    val prompt: String,
    val rules: String,
)

sealed interface ExpertResult {
    data class Success(val expert: ExpertEntity) : ExpertResult
    data class Error(val message: String) : ExpertResult
}

class ExpertRepository(
    private val dao: ExpertDao,
    private val chatDao: ChatDao,
    private val database: PaperChatDatabase,
    private val settingsStore: SettingsStore,
) {
    fun observeExperts() = dao.observeExperts()

    suspend fun getExpert(id: String?) = id?.let { dao.getExpert(it) }

    suspend fun seedBuiltIns() {
        database.withTransaction {
            ExpertSeeds.all.forEach { dao.insertIfAbsent(it) }
        }
    }

    val defaultExpertId: String
        get() = settingsStore.expertDefaultId

    suspend fun setDefaultExpert(id: String?) {
        if (id == null || dao.getExpert(id) == null) {
            settingsStore.expertDefaultId = ""
        } else {
            settingsStore.expertDefaultId = id
        }
    }

    suspend fun create(draft: ExpertDraft): ExpertResult {
        validate(draft)?.let { return ExpertResult.Error(it) }
        val now = System.currentTimeMillis()
        val expert = ExpertEntity(
            id = UUID.randomUUID().toString(),
            name = draft.name.trim(),
            description = draft.description.trim(),
            prompt = draft.prompt.trim(),
            rules = ExpertRule.normalize(draft.rules),
            builtIn = false,
            sortOrder = 0,
            createdAt = now,
            updatedAt = now,
        )
        dao.upsert(expert)
        return ExpertResult.Success(expert)
    }

    suspend fun update(id: String, draft: ExpertDraft): ExpertResult {
        val existing = dao.getExpert(id) ?: return ExpertResult.Error("专家不存在")
        if (existing.builtIn) return ExpertResult.Error("内置专家不可修改")
        validate(draft)?.let { return ExpertResult.Error(it) }
        val expert = existing.copy(
            name = draft.name.trim(),
            description = draft.description.trim(),
            prompt = draft.prompt.trim(),
            rules = ExpertRule.normalize(draft.rules),
            updatedAt = System.currentTimeMillis(),
        )
        dao.upsert(expert)
        return ExpertResult.Success(expert)
    }

    suspend fun delete(id: String): ExpertResult {
        val existing = dao.getExpert(id) ?: return ExpertResult.Error("专家不存在")
        if (existing.builtIn) return ExpertResult.Error("内置专家不可删除")
        database.withTransaction {
            chatDao.clearExpertFromConversations(id)
            dao.deleteCustom(id)
        }
        if (settingsStore.expertDefaultId == id) {
            settingsStore.expertDefaultId = ""
        }
        return ExpertResult.Success(existing)
    }

    suspend fun duplicate(id: String): ExpertResult {
        val source = dao.getExpert(id) ?: return ExpertResult.Error("专家不存在")
        val now = System.currentTimeMillis()
        val copy = source.copy(
            id = UUID.randomUUID().toString(),
            name = copyName(source.name),
            builtIn = false,
            createdAt = now,
            updatedAt = now,
        )
        dao.upsert(copy)
        return ExpertResult.Success(copy)
    }

    private fun validate(draft: ExpertDraft): String? = when {
        draft.name.isBlank() -> "请填写专家名称"
        draft.name.trim().length > MAX_NAME_LENGTH -> "专家名称不能超过 $MAX_NAME_LENGTH 个字"
        draft.description.trim().length > MAX_DESCRIPTION_LENGTH ->
            "专家简介不能超过 $MAX_DESCRIPTION_LENGTH 个字"
        draft.prompt.isBlank() -> "请填写系统提示词"
        draft.prompt.length > MAX_PROMPT_LENGTH -> "系统提示词不能超过 $MAX_PROMPT_LENGTH 个字符"
        else -> null
    }

    private fun copyName(name: String): String {
        val suffix = " 副本"
        val base = name.take((MAX_NAME_LENGTH - suffix.length).coerceAtLeast(1))
        return base + suffix
    }

    companion object {
        const val MAX_NAME_LENGTH = 30
        const val MAX_DESCRIPTION_LENGTH = 80
        const val MAX_PROMPT_LENGTH = 8000
    }
}
