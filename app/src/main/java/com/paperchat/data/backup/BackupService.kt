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
import com.paperchat.data.library.LibraryRules
import com.paperchat.data.library.LibraryStore
import com.paperchat.data.settings.SecretStore
import com.paperchat.data.settings.SettingsStore
import kotlinx.coroutines.CancellationException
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
    private val libraryStore: LibraryStore,
    private val settingsStore: SettingsStore,
    private val secretStore: SecretStore,
    private val appVersion: String,
) {
    private val appContext = context.applicationContext
    private val dao = database.backupDao()

    suspend fun exportTo(output: OutputStream): BackupExportResult = withContext(Dispatchers.IO) {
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
                libraryDocuments = dao.getLibraryDocuments(),
            )
        }
        val files = mutableMapOf<String, File>()
        val skippedAttachments = mutableListOf<String>()
        val attachments = entities.attachments.mapNotNull { attachment ->
            val localFile = File(attachment.localPath)
            if (!localFile.isFile) {
                // 旧记录对应的文件可能已被清理工具或手工操作删除。备份应继续完成，
                // 只跳过这一条并在结果里明确告知，不能因为一条坏记录让整次备份失败。
                skippedAttachments += attachment.fileName
                return@mapNotNull null
            }
            val localEntry = localEntry(attachment.id)
            files[localEntry] = localFile
            val sendEntry = when {
                attachment.sendPath.isNullOrBlank() -> null
                attachment.sendPath == attachment.localPath -> localEntry
                else -> {
                    val sendFile = File(attachment.sendPath)
                    if (sendFile.isFile) {
                        sendEntry(attachment.id).also { files[it] = sendFile }
                    } else {
                        // 发送副本缺失不影响本地原文；省略后发送会回退到 localPath。
                        null
                    }
                }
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
        val libraryDocuments = mutableListOf<BackupLibraryDocument>()
        entities.libraryDocuments.forEach { document ->
            val file = File(document.storedPath)
            // 文件丢失的资料只保留本机元数据：导出会因「附件不存在」失败，所以跳过文件与记录。
            if (!file.isFile) return@forEach
            val entry = LibraryRules.backupEntry(document.id, document.format)
            files[entry] = file
            libraryDocuments += BackupLibraryDocument(
                id = document.id,
                displayName = document.displayName,
                fileName = document.fileName,
                mimeType = document.mimeType,
                format = document.format,
                sizeBytes = document.sizeBytes,
                contentHash = document.contentHash,
                entry = entry,
                extractedText = document.extractedText,
                textTruncated = document.textTruncated,
                pageCount = document.pageCount,
                createdAt = document.createdAt,
                lastUsedAt = document.lastUsedAt,
                useCount = document.useCount,
                sourceUrl = document.sourceUrl,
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
            libraryDocuments = libraryDocuments,
            settings = settingsStore.exportBackup(),
        )
        val backgroundFile = if (data.settings.chatBackground) exportChatBackground() else null
        if (backgroundFile != null) files[CHAT_BACKGROUND_ENTRY] = backgroundFile
        val manifest = try {
            // 资料原文 + 提取文本可能接近上限：先按文件总量预估，超限直接失败，不写半成品。
            val totalBytes = files.values.sumOf { it.length() }
            if (totalBytes > BackupCodec.MAX_TOTAL_BYTES) {
                throw BackupException("备份超过 2GB，请先删除部分资料")
            }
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
        BackupExportResult(
            attachmentCount = manifest.attachmentCount,
            skippedAttachmentCount = skippedAttachments.size,
            skippedFileNames = skippedAttachments.distinct().take(3),
        )
    }

    suspend fun inspect(input: InputStream): BackupPreview = withContext(Dispatchers.IO) {
        BackupCodec.read(input).toPreview()
    }

    suspend fun restore(input: InputStream, mode: BackupRestoreMode): BackupRestoreResult =
        withContext(Dispatchers.IO) {
            // 解压 staging 与随后的附件 / 资料落盘都要写盘：先按剩余空间预检，
            // 避免超大备份写满磁盘后再触发「存储满 → 数据库异常」链。
            val maxTotalBytes = restoreByteBudget()
            val staging = File(appContext.cacheDir, "backup-restore-${UUID.randomUUID()}")
            var plan: RestorePlan? = null
            try {
                val parsed = readBackup(input, staging, maxTotalBytes)
                val restorePlan = prepareRestore(parsed.data, staging, mode)
                plan = restorePlan
                database.withTransaction {
                    if (mode == BackupRestoreMode.REPLACE) {
                        dao.deleteAllUsageRecords()
                        dao.deleteAllExcerpts()
                        // R-06：REPLACE 会替换资料架（libraryDocuments 属于备份数据）；MERGE 不动已有资料。
                        dao.deleteAllLibraryDocuments()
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
                    dao.insertLibraryDocuments(restorePlan.libraryDocuments)
                    normalizeDefaults()
                }
                restorePlan.committed = true
                try {
                    if (mode == BackupRestoreMode.REPLACE) {
                        secretStore.clearAll()
                        attachmentStore.cleanupOrphans(restorePlan.allAttachmentPaths)
                        // 旧资料文件在事务提交后才清理：回滚时旧记录与旧文件都还在。
                        libraryStore.cleanupOrphans(restorePlan.allLibraryPaths)
                    }
                    settingsStore.restoreBackup(
                        settings = restorePlan.settings,
                        replace = mode == BackupRestoreMode.REPLACE,
                        restoredChatBackgroundUri = restorePlan.chatBackgroundUri,
                    )
                    // 用恢复后的实际设置清理：MERGE 保留本地背景时不会误删本机文件，
                    // 同时能删掉恢复过程中写出但未被采用的背景副本。
                    cleanupChatBackgrounds(settingsStore.chatBackgroundUri)
                } catch (error: Exception) {
                    throw BackupException("数据已恢复，但设置或旧文件清理失败，请重启应用后检查", error)
                }
                restorePlan.result
            } catch (error: BackupException) {
                if (plan?.committed != true) plan?.deleteNewFiles()
                throw error
            } catch (cancel: CancellationException) {
                // 用户离开页面导致的协程取消不是“恢复失败”，不能改成普通异常继续执行。
                if (plan?.committed != true) plan?.deleteNewFiles()
                throw cancel
            } catch (error: Exception) {
                if (plan?.committed != true) plan?.deleteNewFiles()
                throw BackupException("恢复失败，现有数据未更改", error)
            } finally {
                staging.deleteRecursively()
            }
        }

    /**
     * 恢复前的剩余空间预检：返回本次允许解压的总字节数。
     *
     * staging 解压、附件与资料的最终副本都写在应用私有目录（同一分区），因此统一按
     * `cacheDir` 的可用空间做预算；预留 [RESTORE_SPACE_RESERVE_BYTES] 给解压期间的
     * 数据库 WAL、文件系统元数据等写入，并保留下限，避免预算被压成 0。
     */
    private fun restoreByteBudget(): Long {
        val usableSpace = appContext.cacheDir.usableSpace
        if (usableSpace < RESTORE_MIN_FREE_BYTES) {
            throw BackupException(insufficientSpaceMessage(RESTORE_MIN_FREE_BYTES))
        }
        val budget = (usableSpace - RESTORE_SPACE_RESERVE_BYTES)
            .coerceAtLeast(RESTORE_MIN_BUDGET_BYTES)
        return minOf(BackupCodec.MAX_TOTAL_BYTES, budget)
    }

    /** 解压到 staging，解压总量受本次剩余空间预算限制。 */
    private fun readBackup(input: InputStream, staging: File, maxTotalBytes: Long): ParsedBackup =
        try {
            BackupCodec.read(input, maxTotalBytes) { entry, source ->
                val target = File(staging, entry)
                target.parentFile?.mkdirs()
                target.outputStream().buffered().use { source.copyTo(it) }
            }
        } catch (error: BackupException) {
            // 预算来自剩余空间：超限说明设备装不下，给可行动的提示而不是内部限额。
            if (maxTotalBytes >= BackupCodec.MAX_TOTAL_BYTES ||
                error.message != BACKUP_TOO_LARGE_MESSAGE
            ) {
                throw error
            }
            throw BackupException(exceedsSpaceBudgetMessage(maxTotalBytes), error)
        }

    /** 预检失败：可用空间低于确定的门槛。只说明需要多少空间，不暴露内部目录。 */
    private fun insufficientSpaceMessage(requiredBytes: Long): String =
        "设备可用空间不足，需要约 ${megabytes(requiredBytes)} MB 可用空间，请清理后重试"

    /** 解压中途超限：备份真实大小未知，只能说超过当前可用的解压预算。 */
    private fun exceedsSpaceBudgetMessage(budgetBytes: Long): String =
        "设备可用空间不足，解压后需要超过约 ${megabytes(budgetBytes)} MB，请清理后重试"

    private fun megabytes(bytes: Long): Long = (bytes + MEBIBYTE - 1) / MEBIBYTE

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
        // R-14：历史来源的源会话 / 源消息要一起重写；映射不到（源不在备份里）时丢弃该行，
        // 保留助手消息本身，MERGE 与 REPLACE 一致。
        val citations = data.citations.mapNotNull { imported ->
            val messageId = messageIds.getValue(imported.messageId)
            if (imported.isHistory) {
                val sourceConversationId = imported.sourceConversationId
                    ?.let(conversationIds::get)
                    ?: return@mapNotNull null
                val sourceMessageId = imported.sourceMessageId
                    ?.let(messageIds::get)
                    ?: return@mapNotNull null
                imported.copy(
                    id = if (replace) imported.id else UUID.randomUUID().toString(),
                    messageId = messageId,
                    sourceConversationId = sourceConversationId,
                    sourceMessageId = sourceMessageId,
                )
            } else {
                imported.copy(
                    id = if (replace) imported.id else UUID.randomUUID().toString(),
                    messageId = messageId,
                )
            }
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
        val existingLibraryHashes = if (replace) {
            mutableSetOf()
        } else {
            dao.getLibraryDocuments().mapTo(mutableSetOf()) { it.contentHash.lowercase() }
        }
        val existingLibraryUrls = if (replace) {
            mutableSetOf()
        } else {
            dao.getLibraryDocuments().mapNotNullTo(mutableSetOf()) {
                it.sourceUrl?.let(LibraryRules::safeSourceUrl)
            }
        }
        val libraryDocuments = mutableListOf<com.paperchat.data.library.LibraryDocumentEntity>()
        data.libraryDocuments.forEach { imported ->
            // MERGE：先按 contentHash、再按 sourceUrl 去重；REPLACE：按原 ID 恢复。
            // sourceUrl 非法时置空，不阻断整份备份。
            val sourceUrl = LibraryRules.safeSourceUrl(imported.sourceUrl)
            if (imported.contentHash.lowercase() in existingLibraryHashes) return@forEach
            if (sourceUrl != null && sourceUrl in existingLibraryUrls) return@forEach
            val id = if (replace) imported.id else UUID.randomUUID().toString()
            // 文件写新生成的路径，不信任备份内的绝对路径；REPLACE 沿用原 ID 时加随机后缀，
            // 避免在事务提交前覆盖本机旧文件（恢复失败回滚不会丢旧资料）。
            val target = libraryStore.newFile(id, imported.format, unique = replace)
            try {
                newFiles += target
                val source = File(staging, imported.entry)
                if (!source.isFile) throw BackupException("备份缺少资料文件：${imported.entry}")
                source.inputStream().buffered().use { input ->
                    target.outputStream().buffered().use { input.copyTo(it) }
                }
                if (target.length() != imported.sizeBytes) {
                    throw BackupException("资料文件大小不一致：${imported.displayName}")
                }
                libraryDocuments += com.paperchat.data.library.LibraryDocumentEntity(
                    id = id,
                    displayName = imported.displayName,
                    fileName = imported.fileName,
                    mimeType = imported.mimeType,
                    format = imported.format,
                    sizeBytes = imported.sizeBytes,
                    contentHash = imported.contentHash.lowercase(),
                    storedPath = target.absolutePath,
                    extractedText = imported.extractedText,
                    textTruncated = imported.textTruncated,
                    pageCount = imported.pageCount,
                    createdAt = imported.createdAt,
                    lastUsedAt = imported.lastUsedAt,
                    useCount = imported.useCount,
                    sourceUrl = sourceUrl,
                )
                existingLibraryHashes += imported.contentHash.lowercase()
                sourceUrl?.let(existingLibraryUrls::add)
            } catch (error: Exception) {
                newFiles.forEach { it.delete() }
                if (error is BackupException) throw error
                throw BackupException("恢复资料失败：${imported.displayName}", error)
            }
        }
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
            libraryDocuments = libraryDocuments,
            settings = data.settings.copy(expertDefaultId = defaultExpertId),
            chatBackgroundUri = chatBackgroundFile?.let { Uri.fromFile(it).toString() },
            newFiles = newFiles,
            result = BackupRestoreResult(
                conversationCount = conversations.size,
                messageCount = messages.size,
                attachmentCount = attachments.size,
                libraryCount = libraryDocuments.size,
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
        libraryCount = manifest.libraryCount,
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
        val libraryDocuments: List<com.paperchat.data.library.LibraryDocumentEntity>,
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
        val libraryDocuments: List<com.paperchat.data.library.LibraryDocumentEntity>,
        val settings: BackupSettings,
        val chatBackgroundUri: String?,
        private val newFiles: List<File>,
        val result: BackupRestoreResult,
    ) {
        var committed: Boolean = false
        val allAttachmentPaths = attachments.flatMap { listOfNotNull(it.localPath, it.sendPath) }.toSet()
        val allLibraryPaths = libraryDocuments.map { it.storedPath }.toSet()

        fun deleteNewFiles() {
            newFiles.forEach { it.delete() }
        }
    }

    private companion object {
        /** 恢复前至少需要的可用空间；低于该值直接失败，不创建 staging、不写任何文件。 */
        const val RESTORE_MIN_FREE_BYTES = 64L * 1024 * 1024

        /** 解压期间预留给数据库 WAL、文件系统元数据等写入的空间。 */
        const val RESTORE_SPACE_RESERVE_BYTES = 64L * 1024 * 1024

        /** 空间紧张时仍允许的最小解压预算，避免预算被压成 0 后只读几十字节就失败。 */
        const val RESTORE_MIN_BUDGET_BYTES = 16L * 1024 * 1024

        const val MEBIBYTE = 1024L * 1024
    }
}
