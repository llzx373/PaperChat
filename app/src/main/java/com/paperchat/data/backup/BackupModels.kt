package com.paperchat.data.backup

import com.paperchat.data.AttachmentEntity
import com.paperchat.data.CitationEntity
import com.paperchat.data.ClarificationEntity
import com.paperchat.data.ContextCapsuleEntity
import com.paperchat.data.ConversationEntity
import com.paperchat.data.ExpertEntity
import com.paperchat.data.MessageEntity
import com.paperchat.data.ModelEntity
import com.paperchat.data.ProviderEntity
import com.paperchat.data.SearchMode
import com.paperchat.data.clarify.ClarifyMode
import com.paperchat.data.clarify.ClarifyProtocol
import com.paperchat.data.settings.DarkMode
import com.paperchat.data.settings.FontScale
import com.paperchat.data.settings.GenerationOverrides
import com.paperchat.data.settings.MotionScale
import com.paperchat.data.settings.PageTransitionStyle
import com.paperchat.data.settings.PaperTone
import com.paperchat.data.settings.SettingsStore
import com.paperchat.network.search.SearchKind
import kotlinx.serialization.Serializable

@Serializable
data class BackupSettings(
    val deepSeekSearchBaseUrl: String = "",
    val bochaBaseUrl: String = SettingsStore.DEFAULT_BOCHA_BASE_URL,
    val searchTimeoutMs: Int = SettingsStore.DEFAULT_SEARCH_TIMEOUT_MS,
    val bochaFreshness: String = SettingsStore.DEFAULT_FRESHNESS,
    val searchProvider: String = SearchKind.DEEPSEEK.id,
    val deepSeekSearchEnabled: Boolean = true,
    val bochaSearchEnabled: Boolean = true,
    val searchCount: Int = SettingsStore.DEFAULT_SEARCH_COUNT,
    val searchFetch: Boolean = true,
    val searchDefaultMode: String = SearchMode.AUTO,
    val paperTone: String = PaperTone.MORNING,
    val darkMode: String = DarkMode.SYSTEM,
    val fontScale: Float = FontScale.STANDARD,
    val chatButtonOpacity: Float = 1f,
    val chatBackground: Boolean = false,
    val chatBackgroundBlur: Float = 0f,
    val motionScale: Float = MotionScale.REDUCED,
    val pageTransitionStyle: String = PageTransitionStyle.FADE.id,
    val contextBudgetEnabled: Boolean = true,
    val autoTitleEnabled: Boolean = true,
    val keepKeyboardEnabled: Boolean = true,
    /** R-16：会话右缘的回合导航开关。旧备份缺省 true。 */
    val roundRailEnabled: Boolean = true,
    /** R-16：出现刻度所需的最少轮数。旧备份缺省 1（两轮及以上就出现）。 */
    val roundRailMinRounds: Int = 1,
    val streamingEnabled: Boolean = true,
    val autoCompactEnabled: Boolean = true,
    val compactRecentMessages: Int = 8,
    val compactPrompt: String = SettingsStore.DEFAULT_COMPACT_PROMPT,
    val compactProviderId: String = "",
    val compactModelId: String = "",
    val clarifyMode: String = ClarifyMode.SMART,
    val clarifyMaxQuestions: Int = ClarifyProtocol.DEFAULT_QUESTIONS,
    val clarifyPrompt: String = ClarifyProtocol.DEFAULT_PROMPT,
    val clarifyProviderId: String = "",
    val clarifyModelId: String = "",
    /** R-09：长期记忆开关与原文。旧备份缺省 false / 空文本。 */
    val memoryEnabled: Boolean = false,
    val memoryText: String = "",
    /** R-14：历史会话检索开关与首次确认标记。旧备份缺省 false / false。 */
    val historySearchEnabled: Boolean = false,
    val historySearchAcknowledged: Boolean = false,
    val generation: GenerationOverrides = GenerationOverrides(),
    val onboardingDone: Boolean = true,
    val expertDefaultId: String = "",
    val mapCity: String = "",
    val mapLatitude: Double? = null,
    val mapLongitude: Double? = null,
    /**
     * R-08：模型单价表的 JSON 数组（`[{"providerName":…,"modelApiName":…}]`）。
     * 旧备份没有该字段，默认空列表；价格是用户输入，不是密钥。
     */
    val modelPricesJson: String = "[]",
)

@Serializable
data class BackupAttachment(
    val id: String,
    val messageId: String,
    val kind: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val localEntry: String,
    val sendEntry: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    val extractedText: String? = null,
    val textTruncated: Boolean = false,
    val sortOrder: Int = 0,
    val createdAt: Long,
)

@Serializable
data class BackupData(
    val conversations: List<ConversationEntity> = emptyList(),
    val messages: List<MessageEntity> = emptyList(),
    val citations: List<CitationEntity> = emptyList(),
    val attachments: List<BackupAttachment> = emptyList(),
    val providers: List<ProviderEntity> = emptyList(),
    val models: List<ModelEntity> = emptyList(),
    val experts: List<ExpertEntity> = emptyList(),
    val contextCapsules: List<ContextCapsuleEntity> = emptyList(),
    val usageRecords: List<com.paperchat.data.usage.UsageRecordEntity> = emptyList(),
    val clarifications: List<ClarificationEntity> = emptyList(),
    val excerpts: List<com.paperchat.data.ExcerptEntity> = emptyList(),
    /** R-06：资料架。旧备份没有该字段，默认空列表，导入后资料架为空。 */
    val libraryDocuments: List<BackupLibraryDocument> = emptyList(),
    val settings: BackupSettings = BackupSettings(),
)

/**
 * R-06：资料架在备份中的形状。
 *
 * 与 [com.paperchat.data.library.LibraryDocumentEntity] 字段一致，但本机绝对路径
 * `storedPath` 换成 zip 内 entry（`library/<id>/original.<ext>`）；恢复时重新生成本地路径，
 * 不信任备份里的路径。
 */
@Serializable
data class BackupLibraryDocument(
    val id: String,
    val displayName: String,
    val fileName: String,
    val mimeType: String,
    val format: String,
    val sizeBytes: Long,
    val contentHash: String,
    val entry: String,
    val extractedText: String,
    val textTruncated: Boolean = false,
    val pageCount: Int? = null,
    val createdAt: Long,
    val lastUsedAt: Long? = null,
    val useCount: Int = 0,
    /** R-15B：网页来源的规范化 URL；本地文件导入的资料与旧备份为 null。 */
    val sourceUrl: String? = null,
)

@Serializable
data class BackupFileManifest(
    val entry: String,
    val sizeBytes: Long,
    val sha256: String,
)

@Serializable
data class BackupManifest(
    val formatVersion: Int,
    val appVersion: String,
    val databaseVersion: Int,
    val exportedAt: Long,
    val conversationCount: Int,
    val messageCount: Int,
    val attachmentCount: Int,
    val files: List<BackupFileManifest>,
    val clarificationCount: Int = 0,
    val excerptCount: Int = 0,
    val libraryCount: Int = 0,
)

data class BackupPreview(
    val appVersion: String,
    val exportedAt: Long,
    val conversationCount: Int,
    val messageCount: Int,
    val attachmentCount: Int,
    val attachmentBytes: Long,
    val libraryCount: Int = 0,
)

data class BackupRestoreResult(
    val conversationCount: Int,
    val messageCount: Int,
    val attachmentCount: Int,
    val libraryCount: Int = 0,
)

data class BackupExportResult(
    val attachmentCount: Int,
    val skippedAttachmentCount: Int,
    val skippedFileNames: List<String> = emptyList(),
)

enum class BackupRestoreMode {
    MERGE,
    REPLACE,
}

internal data class ParsedBackup(
    val manifest: BackupManifest,
    val data: BackupData,
)

internal fun BackupAttachment.toEntity(
    localPath: String,
    sendPath: String?,
    id: String = this.id,
    messageId: String = this.messageId,
) = AttachmentEntity(
    id = id,
    messageId = messageId,
    kind = kind,
    fileName = fileName,
    mimeType = mimeType,
    sizeBytes = sizeBytes,
    localPath = localPath,
    sendPath = sendPath,
    width = width,
    height = height,
    extractedText = extractedText,
    textTruncated = textTruncated,
    sortOrder = sortOrder,
    createdAt = createdAt,
)

internal fun BackupData.withLinearBranchFallback(): BackupData {
    val indexedMessages = messages.withIndex()
        .sortedWith(compareBy({ it.value.conversationId }, { it.value.createdAt }, { it.index }))
    val parentIds = mutableMapOf<String, String?>()
    val activeLeaves = mutableMapOf<String, String>()
    indexedMessages.groupBy { it.value.conversationId }.forEach { (conversationId, entries) ->
        val conversation = conversations.firstOrNull { it.id == conversationId } ?: return@forEach
        val legacy = conversation.activeLeafMessageId == null && entries.all { it.value.parentId == null }
        var previousId: String? = null
        entries.forEach { entry ->
            parentIds[entry.value.id] = if (legacy) previousId else entry.value.parentId
            previousId = entry.value.id
        }
        if (legacy) activeLeaves[conversationId] = previousId ?: return@forEach
    }
    return copy(
        conversations = conversations.map { conversation ->
            conversation.copy(
                activeLeafMessageId = conversation.activeLeafMessageId
                    ?: activeLeaves[conversation.id],
            )
        },
        messages = messages.map { message ->
            message.copy(parentId = parentIds[message.id] ?: message.parentId)
        },
    )
}
