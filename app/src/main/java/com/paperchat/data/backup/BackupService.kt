package com.paperchat.data.backup

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.paperchat.data.AttachmentEntity
import com.paperchat.data.CitationEntity
import com.paperchat.data.ConversationEntity
import com.paperchat.data.DATABASE_VERSION
import com.paperchat.data.ExpertEntity
import com.paperchat.data.MessageEntity
import com.paperchat.data.ModelEntity
import com.paperchat.data.PaperChatDatabase
import com.paperchat.data.ProviderEntity
import com.paperchat.data.attachments.AttachmentStore
import com.paperchat.data.settings.SecretStore
import com.paperchat.data.settings.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

class BackupService(
    context: Context,
    private val database: PaperChatDatabase,
    private val attachmentStore: AttachmentStore,
    private val settingsStore: SettingsStore,
    private val secretStore: SecretStore,
    private val appVersion: String,
) {
    private val appContext = context.applicationContext
    private val dao = database.backupDao()

    suspend fun exportTo(output: OutputStream) = withContext(Dispatchers.IO) {
        val entities = database.withTransaction {
            BackupEntities(
                conversations = dao.getConversations(),
                messages = dao.getMessages(),
                citations = dao.getCitations(),
                attachments = dao.getAttachments(),
                providers = dao.getProviders(),
                models = dao.getModels(),
                experts = dao.getExperts(),
                contextCapsules = dao.getContextCapsules(),
                usageRecords = dao.getUsageRecords(),
                clarifications = dao.getClarifications(),
                excerpts = dao.getExcerpts(),
            )
        }
        val files = mutableMapOf<String, File>()
        val attachments = entities.attachments.map { attachment ->
            val localEntry = localEntry(attachment.id)
            files[localEntry] = File(attachment.localPath)
            val sendEntry = when {
                attachment.sendPath.isNullOrBlank() -> null
                attachment.sendPath == attachment.localPath -> localEntry
                else -> sendEntry(attachment.id).also { files[it] = File(attachment.sendPath) }
            }
            BackupAttachment(
                id = attachment.id,
                messageId = attachment.messageId,
                kind = attachment.kind,
                fileName = attachment.fileName,
                mimeType = attachment.mimeType,
                sizeBytes = attachment.sizeBytes,
                localEntry = localEntry,
                sendEntry = sendEntry,
                width = attachment.width,
                height = attachment.height,
                extractedText = attachment.extractedText,
                textTruncated = attachment.textTruncated,
                sortOrder = attachment.sortOrder,
                createdAt = attachment.createdAt,
            )
        }
        val data = BackupData(
            conversations = entities.conversations.sortedBy { it.createdAt },
            messages = entities.messages.sortedBy { it.createdAt },
            citations = entities.citations,
            attachments = attachments,
            providers = entities.providers,
            models = entities.models,
            experts = entities.experts,
            contextCapsules = entities.contextCapsules,
            usageRecords = entities.usageRecords,
            clarifications = entities.clarifications,
            excerpts = entities.excerpts.sortedBy { it.createdAt },
            settings = settingsStore.exportBackup(),
        )
        val backgroundFile = if (data.settings.chatBackground) exportChatBackground() else null
        if (backgroundFile != null) files[CHAT_BACKGROUND_ENTRY] = backgroundFile
        try {
            BackupCodec.write(
                output = output,
                data = data,
                files = files,
                appVersion = appVersion,
                databaseVersion = DATABASE_VERSION,
                exportedAt = System.currentTimeMillis(),
            )
        } finally {
            backgroundFile?.delete()
        }
    }

    suspend fun inspect(input: InputStream): BackupPreview = withContext(Dispatchers.IO) {
        BackupCodec.read(input).toPreview()
    }

    suspend fun restore(input: InputStream, mode: BackupRestoreMode): BackupRestoreResult =
        withContext(Dispatchers.IO) {
            val staging = File(appContext.cacheDir, "backup-restore-${UUID.randomUUID()}")
            var plan: RestorePlan? = null
            try {
                val parsed = BackupCodec.read(input) { entry, source ->
                    val target = File(staging, entry)
                    target.parentFile?.mkdirs()
                    target.outputStream().buffered().use { source.copyTo(it) }
                }
                val restorePlan = prepareRestore(parsed.data, staging, mode)
                plan = restorePlan
                database.withTransaction {
                    if (mode == BackupRestoreMode.REPLACE) {
                        dao.deleteAllUsageRecords()
                        dao.deleteAllExcerpts()
                        // R-04：草稿不进入 .paperchat；REPLACE 恢复后清空本地草稿记录，
                        // 旧草稿文件交给随后的 cleanupOrphans 处理。MERGE 不动本地草稿。
                        database.draftDao().clearAll()
                        dao.deleteAllConversations()
                        dao.deleteAllProviders()
                        dao.deleteAllExperts()
                    }
                    dao.insertProviders(restorePlan.providers)
                    dao.insertModels(restorePlan.models)
                    dao.insertExperts(restorePlan.experts)
                    dao.insertConversations(restorePlan.conversations)
                    dao.insertMessages(restorePlan.messages)
                    dao.insertContextCapsules(restorePlan.contextCapsules)
                    dao.insertCitations(restorePlan.citations)
                    dao.insertAttachments(restorePlan.attachments)
                    dao.insertUsageRecords(restorePlan.usageRecords)
                    dao.insertClarifications(restorePlan.clarifications)
                    dao.insertExcerpts(restorePlan.excerpts)
                    normalizeDefaults()
                }
                restorePlan.committed = true
                try {
                    if (mode == BackupRestoreMode.REPLACE) {
                        secretStore.clearAll()
                        attachmentStore.cleanupOrphans(restorePlan.allAttachmentPaths)
                    }
                    settingsStore.restoreBackup(
                        settings = restorePlan.settings,
                        replace = mode == BackupRestoreMode.REPLACE,
                        restoredChatBackgroundUri = restorePlan.chatBackgroundUri,
                    )
                    cleanupChatBackgrounds(restorePlan.chatBackgroundUri)
                } catch (error: Exception) {
                    throw BackupException("数据已恢复，但设置或旧文件清理失败，请重启应用后检查", error)
                }
                restorePlan.result
            } catch (error: BackupException) {
                if (plan?.committed != true) plan?.deleteNewFiles()
                throw error
            } catch (error: Exception) {
                if (plan?.committed != true) plan?.deleteNewFiles()
                throw BackupException("恢复失败，现有数据未更改", error)
            } finally {
                staging.deleteRecursively()
            }
        }

    private suspend fun prepareRestore(
        input: BackupData,
        staging: File,
        mode: BackupRestoreMode,
    ): RestorePlan {
        val data = input.withLinearBranchFallback()
        val replace = mode == BackupRestoreMode.REPLACE
        val existingProviders = if (replace) emptyList() else dao.getProviders()
        val existingModels = if (replace) emptyList() else dao.getModels()
        val existingExperts = if (replace) emptyList() else dao.getExperts()
        val newFiles = mutableListOf<File>()
        val providerIds = mutableMapOf<String, String>()
        val modelIds = mutableMapOf<String, String>()
        val expertIds = mutableMapOf<String, String>()
        val providers = mutableListOf<ProviderEntity>()
        val models = mutableListOf<ModelEntity>()
        val experts = mutableListOf<ExpertEntity>()
        var hasDefaultProvider = existingProviders.any { it.isDefault }
        val defaultModelProviders = existingModels
            .filter { it.isDefault }
            .map { it.providerId }
            .toMutableSet()

        data.providers.forEach { imported ->
            val existing = if (replace) {
                null
            } else if (imported.isLocked) {
                existingProviders.firstOrNull { it.isLocked }
                    ?: existingProviders.firstOrNull { it.id == imported.id }
            } else {
                existingProviders.firstOrNull { it.id == imported.id }
            }
            val targetId = existing?.id ?: imported.id
            providerIds[imported.id] = targetId
            if (existing == null) {
                val entity = imported.copy(
                    id = targetId,
                    isDefault = imported.isDefault && !hasDefaultProvider,
                )
                providers += entity
                hasDefaultProvider = hasDefaultProvider || entity.isDefault
            }
        }

        data.models.forEach { imported ->
            val targetProviderId = providerIds.getValue(imported.providerId)
            val existing = if (replace) {
                null
            } else {
                existingModels.firstOrNull {
                    it.providerId == targetProviderId && it.apiName == imported.apiName
                }
            }
            val idCollision = !replace && existingModels.any { it.id == imported.id } && existing == null
            val targetId = existing?.id ?: if (idCollision) UUID.randomUUID().toString() else imported.id
            modelIds[imported.id] = targetId
            if (existing == null) {
                val entity = imported.copy(
                    id = targetId,
                    providerId = targetProviderId,
                    isDefault = imported.isDefault && targetProviderId !in defaultModelProviders,
                )
                models += entity
                if (entity.isDefault) defaultModelProviders += targetProviderId
            }
        }

        data.experts.forEach { imported ->
            val existing = if (replace) null else existingExperts.firstOrNull { it.id == imported.id }
            val targetId = existing?.id ?: imported.id
            expertIds[imported.id] = targetId
            if (existing == null) {
                experts += imported.copy(
                    id = targetId,
                    rules = com.paperchat.data.ExpertRule.withClarifyDefaults(imported.rules),
                )
            }
        }

        val conversationIds = data.conversations.associate { imported ->
            imported.id to if (replace) imported.id else UUID.randomUUID().toString()
        }
        val messageIds = data.messages.associate { imported ->
            imported.id to if (replace) imported.id else UUID.randomUUID().toString()
        }
        val conversations = data.conversations.map { imported ->
            imported.copy(
                id = conversationIds.getValue(imported.id),
                providerId = imported.providerId?.let(providerIds::get),
                modelId = imported.modelId?.let(modelIds::get),
                expertId = imported.expertId?.let(expertIds::get),
                activeLeafMessageId = imported.activeLeafMessageId?.let(messageIds::get),
            )
        }
        val messages = data.messages.map { imported ->
            imported.copy(
                id = messageIds.getValue(imported.id),
                conversationId = conversationIds.getValue(imported.conversationId),
                parentId = imported.parentId?.let(messageIds::get),
            )
        }
        val contextCapsules = data.contextCapsules.map { imported ->
            imported.copy(
                id = if (replace) imported.id else UUID.randomUUID().toString(),
                conversationId = conversationIds.getValue(imported.conversationId),
                startMessageId = messageIds.getValue(imported.startMessageId),
                anchorMessageId = messageIds.getValue(imported.anchorMessageId),
                providerId = imported.providerId?.let(providerIds::get),
                modelId = imported.modelId?.let(modelIds::get),
            )
        }
        val citations = data.citations.map { imported ->
            imported.copy(
                id = if (replace) imported.id else UUID.randomUUID().toString(),
                messageId = messageIds.getValue(imported.messageId),
            )
        }
        val clarifications = data.clarifications.mapNotNull { imported ->
            val conversationId = conversationIds[imported.conversationId]
                ?: return@mapNotNull null
            val messageId = imported.messageId?.let(messageIds::get)
            if (imported.messageId != null && messageId == null) return@mapNotNull null
            imported.copy(
                id = if (replace) imported.id else UUID.randomUUID().toString(),
                conversationId = conversationId,
                messageId = messageId,
                providerId = imported.providerId?.let(providerIds::get),
                modelId = imported.modelId?.let(modelIds::get),
            )
        }
        val existingExcerptKeys = if (replace) {
            mutableSetOf()
        } else {
            dao.getExcerpts().mapTo(mutableSetOf()) { it.dedupeKey }
        }
        val excerpts = data.excerpts.mapNotNull { imported ->
            val mapped = com.paperchat.data.ExcerptRestore.plan(
                imported = imported,
                conversationIdMap = conversationIds,
                messageIdMap = messageIds,
                existingDedupeKeys = existingExcerptKeys,
                newId = if (replace) imported.id else UUID.randomUUID().toString(),
                replace = replace,
            )
            if (mapped != null) existingExcerptKeys += mapped.dedupeKey
            mapped
        }
        val originalMessages = data.messages.associateBy { it.id }
        val attachments = mutableListOf<AttachmentEntity>()
        data.attachments.forEach { imported ->
            val newMessageId = messageIds.getValue(imported.messageId)
            val newConversationId = conversationIds.getValue(
                originalMessages.getValue(imported.messageId).conversationId,
            )
            val extension = imported.fileName.substringAfterLast('.', "")
                .take(12)
                .replace(Regex("[^A-Za-z0-9]"), "")
                .ifBlank { "bin" }
            val localFile = attachmentStore.newFile(newConversationId, extension)
            val sendFile = when (imported.sendEntry) {
                null -> null
                imported.localEntry -> localFile
                else -> attachmentStore.newFile(newConversationId, extension)
            }
            try {
                newFiles += localFile
                File(staging, imported.localEntry).inputStream().buffered().use { source ->
                    localFile.outputStream().buffered().use { source.copyTo(it) }
                }
                if (sendFile != null && sendFile != localFile) {
                    newFiles += sendFile
                    File(staging, requireNotNull(imported.sendEntry)).inputStream().buffered().use { source ->
                        sendFile.outputStream().buffered().use { source.copyTo(it) }
                    }
                }
                attachments += imported.toEntity(
                    localPath = localFile.absolutePath,
                    sendPath = sendFile?.absolutePath,
                    id = if (replace) imported.id else UUID.randomUUID().toString(),
                    messageId = newMessageId,
                )
            } catch (error: Exception) {
                newFiles.forEach { it.delete() }
                throw BackupException("恢复附件失败：${imported.fileName}", error)
            }
        }
        val usageRecords = data.usageRecords.map { imported ->
            imported.copy(
                conversationId = imported.conversationId?.let { conversationIds[it] ?: it },
                messageId = imported.messageId?.let { messageIds[it] ?: it },
                providerId = imported.providerId?.let { providerIds[it] ?: it },
                modelId = imported.modelId?.let { modelIds[it] ?: it },
            )
        }
        val defaultExpertId = data.settings.expertDefaultId
            .let { expertIds[it] }
            .orEmpty()
        val chatBackgroundFile = if (data.settings.chatBackground) {
            val directory = File(appContext.filesDir, "appearance").apply { mkdirs() }
            val target = File(directory, "chat-background-${UUID.randomUUID()}")
            try {
                newFiles += target
                File(staging, CHAT_BACKGROUND_ENTRY).inputStream().buffered().use { source ->
                    target.outputStream().buffered().use { source.copyTo(it) }
                }
                target
            } catch (error: Exception) {
                newFiles.forEach { it.delete() }
                throw BackupException("恢复对话背景图片失败", error)
            }
        } else {
            null
        }
        return RestorePlan(
            providers = providers,
            models = models,
            experts = experts,
            conversations = conversations,
            messages = messages,
            contextCapsules = contextCapsules,
            citations = citations,
            attachments = attachments,
            usageRecords = usageRecords,
            clarifications = clarifications,
            excerpts = excerpts,
            settings = data.settings.copy(expertDefaultId = defaultExpertId),
            chatBackgroundUri = chatBackgroundFile?.let { Uri.fromFile(it).toString() },
            newFiles = newFiles,
            result = BackupRestoreResult(
                conversationCount = conversations.size,
                messageCount = messages.size,
                attachmentCount = attachments.size,
            ),
        )
    }

    private suspend fun normalizeDefaults() {
        val providers = dao.getProviders()
        val defaultProvider = providers.firstOrNull { it.isDefault && it.enabled }
            ?: providers.firstOrNull { it.enabled }
            ?: providers.firstOrNull()
        if (defaultProvider != null) {
            database.providerDao().setDefaultProvider(defaultProvider.id)
        }
        providers.forEach { provider ->
            val models = database.providerDao().getModels(provider.id)
            val defaultModel = models.firstOrNull {
                it.isDefault && it.enabled && it.available && !it.hidden
            } ?: models.firstOrNull { it.enabled && it.available && !it.hidden }
                ?: models.firstOrNull { it.available && !it.hidden }
            if (defaultModel != null) {
                if (!defaultModel.enabled) {
                    database.providerDao().updateModel(defaultModel.copy(enabled = true))
                }
                database.providerDao().setDefaultModel(provider.id, defaultModel.id)
            } else {
                database.providerDao().clearDefaultModels(provider.id)
            }
        }
    }

    private fun exportChatBackground(): File {
        val target = File.createTempFile("chat-background-", ".image", appContext.cacheDir)
        try {
            val source = appContext.contentResolver.openInputStream(
                Uri.parse(settingsStore.chatBackgroundUri),
            ) ?: throw BackupException("无法读取对话背景图片")
            source.use { input ->
                target.outputStream().buffered().use { input.copyTo(it) }
            }
            return target
        } catch (error: Exception) {
            target.delete()
            if (error is BackupException) throw error
            throw BackupException("备份对话背景图片失败", error)
        }
    }

    private fun cleanupChatBackgrounds(currentUri: String?) {
        val currentPath = currentUri?.let { runCatching { Uri.parse(it).path }.getOrNull() }
        File(appContext.filesDir, "appearance").listFiles()?.forEach { file ->
            if (file.absolutePath != currentPath) file.delete()
        }
    }

    private fun ParsedBackup.toPreview() = BackupPreview(
        appVersion = manifest.appVersion,
        exportedAt = manifest.exportedAt,
        conversationCount = manifest.conversationCount,
        messageCount = manifest.messageCount,
        attachmentCount = manifest.attachmentCount,
        attachmentBytes = manifest.files.sumOf { it.sizeBytes },
    )

    private fun localEntry(id: String) = "attachments/$id/local"

    private fun sendEntry(id: String) = "attachments/$id/send"

    private data class BackupEntities(
        val conversations: List<ConversationEntity>,
        val messages: List<MessageEntity>,
        val citations: List<CitationEntity>,
        val attachments: List<AttachmentEntity>,
        val providers: List<ProviderEntity>,
        val models: List<ModelEntity>,
        val experts: List<ExpertEntity>,
        val contextCapsules: List<com.paperchat.data.ContextCapsuleEntity>,
        val usageRecords: List<com.paperchat.data.usage.UsageRecordEntity>,
        val clarifications: List<com.paperchat.data.ClarificationEntity>,
        val excerpts: List<com.paperchat.data.ExcerptEntity>,
    )

    private class RestorePlan(
        val providers: List<ProviderEntity>,
        val models: List<ModelEntity>,
        val experts: List<ExpertEntity>,
        val conversations: List<ConversationEntity>,
        val messages: List<MessageEntity>,
        val contextCapsules: List<com.paperchat.data.ContextCapsuleEntity>,
        val citations: List<CitationEntity>,
        val attachments: List<AttachmentEntity>,
        val usageRecords: List<com.paperchat.data.usage.UsageRecordEntity>,
        val clarifications: List<com.paperchat.data.ClarificationEntity>,
        val excerpts: List<com.paperchat.data.ExcerptEntity>,
        val settings: BackupSettings,
        val chatBackgroundUri: String?,
        private val newFiles: List<File>,
        val result: BackupRestoreResult,
    ) {
        var committed: Boolean = false
        val allAttachmentPaths = attachments.flatMap { listOfNotNull(it.localPath, it.sendPath) }.toSet()

        fun deleteNewFiles() {
            newFiles.forEach { it.delete() }
        }
    }
}
