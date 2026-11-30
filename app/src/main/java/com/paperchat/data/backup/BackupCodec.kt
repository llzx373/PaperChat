package com.paperchat.data.backup

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.HexFormat
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

internal const val CHAT_BACKGROUND_ENTRY = "appearance/chat-background"

/** 解压总量超过本次上限时的文案；`BackupService.restore` 据此把失败翻译成空间不足提示。 */
internal const val BACKUP_TOO_LARGE_MESSAGE = "备份解压后过大"

class BackupException(message: String, cause: Throwable? = null) : IOException(message, cause)

internal object BackupCodec {
    /**
     * R-06：v4 增加资料架（`data.libraryDocuments` 与 `library/<id>/original.<ext>` 条目）。
     * R-08：v5 增加模型单价（`data.settings.modelPricesJson`），旧备份缺省空列表。
     * R-09：v6 增加长期记忆（`data.settings.memoryEnabled` / `memoryText`），旧备份缺省 false / 空。
     * R-14：v7 增加历史会话检索设置与历史来源字段
     * （`citations[].sourceConversationId` / `sourceMessageId` / `kind = "history"`），旧备份缺省 null。
     * R-15B：v8 增加资料架网页来源 `libraryDocuments[].sourceUrl`，旧备份缺省 null。
     */
    const val FORMAT_VERSION = 8
    private const val MANIFEST_ENTRY = "manifest.json"
    private const val DATA_ENTRY = "data.json"
    private const val MAX_METADATA_BYTES = 64L * 1024 * 1024

    /** 备份总量上限；资料架原文也计入，超限时不生成半成品。 */
    const val MAX_TOTAL_BYTES = 2_000_000_000L
    private const val MAX_ENTRIES = 20_000
    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = false
    }

    fun write(
        output: OutputStream,
        data: BackupData,
        files: Map<String, File>,
        appVersion: String,
        databaseVersion: Int,
        exportedAt: Long,
    ): BackupManifest {
        val manifest = try {
            ZipOutputStream(output.buffered()).use { zip ->
                zip.writeJson(DATA_ENTRY, data)
                val fileManifest = files.toList().sortedBy { it.first }.map { (entry, file) ->
                    requireSafeEntry(entry)
                    if (!file.isFile) throw BackupException("附件不存在：$entry")
                    val digest = MessageDigest.getInstance("SHA-256")
                    zip.putNextEntry(ZipEntry(entry))
                    file.inputStream().buffered().use { input ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            digest.update(buffer, 0, read)
                            zip.write(buffer, 0, read)
                        }
                    }
                    zip.closeEntry()
                    BackupFileManifest(
                        entry = entry,
                        sizeBytes = file.length(),
                        sha256 = HexFormat.of().formatHex(digest.digest()),
                    )
                }
                val manifest = BackupManifest(
                    formatVersion = FORMAT_VERSION,
                    appVersion = appVersion,
                    databaseVersion = databaseVersion,
                    exportedAt = exportedAt,
                    conversationCount = data.conversations.size,
                    messageCount = data.messages.size,
                    attachmentCount = data.attachments.size,
                    files = fileManifest,
                    clarificationCount = data.clarifications.size,
                    excerptCount = data.excerpts.size,
                    libraryCount = data.libraryDocuments.size,
                )
                validate(manifest, data)
                if (files.keys != fileManifest.map { it.entry }.toSet()) {
                    throw BackupException("附件清单不一致")
                }
                zip.writeJson(MANIFEST_ENTRY, manifest)
                manifest
            }
        } catch (error: BackupException) {
            throw error
        } catch (error: Exception) {
            throw BackupException("备份写入失败", error)
        }
        return manifest
    }

    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    fun read(
        input: InputStream,
        // 本次允许的解压总量：restore 按设备剩余空间收紧，inspect 用默认的 MAX_TOTAL_BYTES。
        maxTotalBytes: Long = MAX_TOTAL_BYTES,
        attachmentSink: (entry: String, input: InputStream) -> Unit = { _, _ -> },
    ): ParsedBackup {
        var manifestBytes: ByteArray? = null
        var dataBytes: ByteArray? = null
        val entries = mutableSetOf<String>()
        val receivedFiles = mutableMapOf<String, BackupFileManifest>()
        val counter = Counter(maxTotalBytes)
        try {
            ZipInputStream(input.buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entries.size >= MAX_ENTRIES) throw BackupException("备份条目过多")
                    val name = entry.name
                    requireSafeEntry(name)
                    if (!entries.add(name)) throw BackupException("备份包含重复条目：$name")
                    when (name) {
                        MANIFEST_ENTRY -> manifestBytes = zip.readMetadata(counter)
                        DATA_ENTRY -> dataBytes = zip.readMetadata(counter)
                        else -> {
                            if (!name.startsWith("attachments/") &&
                                !name.startsWith("library/") &&
                                name != CHAT_BACKGROUND_ENTRY
                            ) {
                                throw BackupException("备份包含未知条目：$name")
                            }
                            val digest = MessageDigest.getInstance("SHA-256")
                            val hashing = HashingInputStream(zip, digest, counter)
                            attachmentSink(name, hashing)
                            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                            while (hashing.read(buffer) >= 0) {
                            }
                            receivedFiles[name] = BackupFileManifest(
                                entry = name,
                                sizeBytes = hashing.count,
                                sha256 = HexFormat.of().formatHex(digest.digest()),
                            )
                        }
                    }
                    zip.closeEntry()
                }
            }
        } catch (error: BackupException) {
            throw error
        } catch (error: Exception) {
            throw BackupException("无法读取备份文件", error)
        }

        val manifest = try {
            json.decodeFromStream<BackupManifest>(
                manifestBytes?.inputStream()
                    ?: throw BackupException("备份缺少 manifest.json"),
            )
        } catch (error: BackupException) {
            throw error
        } catch (error: Exception) {
            throw BackupException("备份清单格式无效", error)
        }
        val data = try {
            json.decodeFromStream<BackupData>(
                dataBytes?.inputStream()
                    ?: throw BackupException("备份缺少 data.json"),
            )
        } catch (error: BackupException) {
            throw error
        } catch (error: Exception) {
            throw BackupException("备份数据格式无效", error)
        }
        validate(manifest, data)
        val expected = manifest.files.associateBy { it.entry }
        if (expected.keys != receivedFiles.keys) {
            throw BackupException("备份附件与清单不一致")
        }
        receivedFiles.forEach { (name, received) ->
            val wanted = expected.getValue(name)
            if (wanted.sizeBytes != received.sizeBytes || !wanted.sha256.equals(received.sha256, true)) {
                throw BackupException("附件校验失败：$name")
            }
        }
        return ParsedBackup(manifest, data)
    }

    private fun validate(manifest: BackupManifest, data: BackupData) {
        if (manifest.formatVersion !in 1..FORMAT_VERSION) {
            throw BackupException("不支持的备份格式版本：${manifest.formatVersion}")
        }
        if (manifest.databaseVersion <= 0) throw BackupException("备份数据库版本无效")
        if (manifest.conversationCount != data.conversations.size ||
            manifest.messageCount != data.messages.size ||
            manifest.attachmentCount != data.attachments.size ||
            manifest.clarificationCount != data.clarifications.size ||
            manifest.excerptCount != data.excerpts.size ||
            manifest.libraryCount != data.libraryDocuments.size
        ) {
            throw BackupException("备份条目计数不一致")
        }
        val conversations = data.conversations.uniqueIds("会话")
        data.conversations.forEach { requireSafeId(it.id, "会话") }
        val messages = data.messages.uniqueIds("消息")
        data.citations.uniqueIds("引用")
        data.attachments.uniqueIds("附件")
        val providers = data.providers.uniqueIds("供应商")
        data.models.uniqueIds("模型")
        data.experts.uniqueIds("专家")
        data.contextCapsules.uniqueIds("摘要")
        data.usageRecords.uniqueIds("统计记录")
        data.clarifications.uniqueIds("澄清")
        data.excerpts.uniqueIds("摘抄")
        data.libraryDocuments.uniqueIds("资料")
        validateExcerpts(data.excerpts)
        validateLibrary(data.libraryDocuments)
        if (data.providers.count { it.isLocked } > 1) {
            throw BackupException("备份包含多个锁定供应商")
        }
        if (data.messages.any { it.conversationId !in conversations }) {
            throw BackupException("备份包含不属于任何会话的消息")
        }
        val messagesById = data.messages.associateBy { it.id }
        val verified = mutableSetOf<String>()
        data.messages.forEach { message ->
            val path = mutableSetOf<String>()
            var current = message
            while (current.id !in verified) {
                if (!path.add(current.id)) throw BackupException("备份消息分支存在循环引用")
                val parentId = current.parentId ?: break
                val parent = messagesById[parentId]
                    ?: throw BackupException("备份消息引用了不存在的父消息")
                if (parent.conversationId != message.conversationId) {
                    throw BackupException("备份消息父节点属于其他会话")
                }
                current = parent
            }
            verified.addAll(path)
        }
        data.conversations.forEach { conversation ->
            val leafId = conversation.activeLeafMessageId ?: return@forEach
            val leaf = messagesById[leafId] ?: throw BackupException("会话活动叶消息不存在")
            if (leaf.conversationId != conversation.id) {
                throw BackupException("会话活动叶属于其他会话")
            }
        }
        if (data.citations.any { it.messageId !in messages }) {
            throw BackupException("备份包含无效的消息引用")
        }
        // R-14：历史来源允许空 url 与空的源会话 / 消息（源可能已删除，恢复时按映射丢弃）；
        // 其余类型仍要求 URL，避免出现点不开的空来源。
        data.citations.forEach { citation ->
            if (!citation.isHistory && citation.url.isBlank()) {
                throw BackupException("备份来源缺少链接")
            }
        }
        if (data.attachments.any { it.messageId !in messages }) {
            throw BackupException("备份包含无效的消息附件")
        }
        data.clarifications.forEach { clarification ->
            if (clarification.conversationId !in conversations) {
                throw BackupException("备份包含无效的澄清会话")
            }
            val messageId = clarification.messageId ?: return@forEach
            val message = messagesById[messageId]
                ?: throw BackupException("备份澄清引用了不存在的消息")
            if (message.conversationId != clarification.conversationId) {
                throw BackupException("备份澄清消息属于其他会话")
            }
        }
        data.contextCapsules.forEach { capsule ->
            if (capsule.conversationId !in conversations || capsule.summary.isBlank() ||
                capsule.sourceMessageCount <= 0
            ) {
                throw BackupException("备份包含无效的上下文摘要")
            }
            val start = messagesById[capsule.startMessageId]
                ?: throw BackupException("摘要起始消息不存在")
            val anchor = messagesById[capsule.anchorMessageId]
                ?: throw BackupException("摘要锚点消息不存在")
            if (start.conversationId != capsule.conversationId ||
                anchor.conversationId != capsule.conversationId
            ) {
                throw BackupException("摘要锚点属于其他会话")
            }
        }
        if (data.models.any { it.providerId !in providers }) {
            throw BackupException("备份包含无效的供应商模型")
        }
        val modelsById = data.models.associateBy { it.id }
        data.conversations.forEach { conversation ->
            if (conversation.providerId != null && conversation.providerId !in providers) {
                throw BackupException("会话引用了不存在的供应商")
            }
            if (conversation.modelId != null && conversation.modelId !in modelsById) {
                throw BackupException("会话引用了不存在的模型")
            }
            if (conversation.providerId != null && conversation.modelId != null &&
                modelsById.getValue(conversation.modelId).providerId != conversation.providerId
            ) {
                throw BackupException("会话的供应商与模型不匹配")
            }
            if (conversation.expertId != null && data.experts.none { it.id == conversation.expertId }) {
                throw BackupException("会话引用了不存在的专家")
            }
        }
        val referencedEntries = mutableSetOf<String>()
        data.attachments.forEach { attachment ->
            requireSafeEntry(attachment.localEntry)
            if (!referencedEntries.add(attachment.localEntry)) {
                throw BackupException("多个附件使用了相同文件：${attachment.localEntry}")
            }
            attachment.sendEntry?.let { sendEntry ->
                requireSafeEntry(sendEntry)
                if (sendEntry != attachment.localEntry && !referencedEntries.add(sendEntry)) {
                    throw BackupException("多个附件使用了相同文件：$sendEntry")
                }
            }
        }
        data.libraryDocuments.forEach { document ->
            requireSafeEntry(document.entry)
            if (!referencedEntries.add(document.entry)) {
                throw BackupException("资料与附件使用了相同文件：${document.entry}")
            }
        }
        if (data.settings.chatBackground) referencedEntries += CHAT_BACKGROUND_ENTRY
        val manifestEntries = manifest.files.map { it.entry }
        if (manifestEntries.toSet().size != manifestEntries.size) {
            throw BackupException("附件清单包含重复路径")
        }
        if (referencedEntries != manifestEntries.toSet()) {
            throw BackupException("附件清单与数据引用不一致")
        }
        manifest.files.forEach { file ->
            requireSafeEntry(file.entry)
            if (file.sizeBytes < 0 || file.sha256.length != 64) {
                throw BackupException("附件清单内容无效：${file.entry}")
            }
        }
    }

    /**
     * 会话 ID 会成为附件目录名、资料 ID 会成为文件名；它们来自备份，必须在校验阶段
     * 拒绝路径分隔符与 `..`，不能只依赖 zip entry 的安全检查。
     */
    private fun requireSafeId(id: String, label: String) {
        val safe = id.isNotBlank() &&
            id.length <= 128 &&
            id != "." &&
            id != ".." &&
            id.none { it == '/' || it == '\\' || it == ':' || it.isISOControl() }
        if (!safe) throw BackupException("$label ID 无效")
    }

    private fun <T> List<T>.uniqueIds(label: String): Set<String> where T : Any {
        val ids = map { item ->
            val id = when (item) {
                is com.paperchat.data.ConversationEntity -> item.id
                is com.paperchat.data.MessageEntity -> item.id
                is com.paperchat.data.CitationEntity -> item.id
                is BackupAttachment -> item.id
                is com.paperchat.data.ProviderEntity -> item.id
                is com.paperchat.data.ModelEntity -> item.id
                is com.paperchat.data.ExpertEntity -> item.id
                is com.paperchat.data.ContextCapsuleEntity -> item.id
                is com.paperchat.data.usage.UsageRecordEntity -> item.id
                is com.paperchat.data.ClarificationEntity -> item.id
                is com.paperchat.data.ExcerptEntity -> item.id
                is BackupLibraryDocument -> item.id
                else -> error("Unsupported backup entity")
            }
            if (id.isBlank()) throw BackupException("$label ID 为空")
            id
        }
        if (ids.toSet().size != ids.size) throw BackupException("备份包含重复$label ID")
        return ids.toSet()
    }

    /** R-06：资料架记录校验：哈希、entry、文本、名称与大小。 */
    private fun validateLibrary(documents: List<BackupLibraryDocument>) {
        if (documents.isEmpty()) return
        val hashes = mutableSetOf<String>()
        val entries = mutableSetOf<String>()
        documents.forEach { document ->
            requireSafeId(document.id, "资料")
            if (!com.paperchat.data.library.LibraryRules.isContentHash(document.contentHash)) {
                throw BackupException("备份资料哈希无效：${document.displayName}")
            }
            if (!hashes.add(document.contentHash.lowercase())) {
                throw BackupException("备份包含重复的资料哈希")
            }
            requireSafeEntry(document.entry)
            if (!com.paperchat.data.library.LibraryRules.isLibraryEntry(document.entry)) {
                throw BackupException("备份资料路径无效：${document.entry}")
            }
            if (!entries.add(document.entry)) {
                throw BackupException("多个资料使用了相同文件：${document.entry}")
            }
            if (document.format !in com.paperchat.data.library.LibraryRules.SUPPORTED_FORMATS) {
                throw BackupException("备份资料格式无效：${document.format}")
            }
            if (document.displayName.isBlank() ||
                document.displayName.length >
                com.paperchat.data.library.LibraryRules.MAX_DISPLAY_NAME_CHARS
            ) {
                throw BackupException("备份资料显示名无效")
            }
            if (document.fileName.isBlank() ||
                document.fileName.length >
                com.paperchat.data.library.LibraryRules.MAX_FILE_NAME_CHARS
            ) {
                throw BackupException("备份资料文件名无效")
            }
            if (document.sizeBytes <= 0) throw BackupException("备份资料大小无效")
            if (document.createdAt <= 0) throw BackupException("备份资料缺少创建时间")
            if (document.useCount < 0) throw BackupException("备份资料使用次数无效")
            if (document.extractedText.isBlank()) {
                throw BackupException("备份资料缺少提取文本：${document.displayName}")
            }
            if (document.extractedText.length >
                com.paperchat.data.library.LibraryRules.MAX_TEXT_CHARS
            ) {
                throw BackupException("备份资料提取文本过长：${document.displayName}")
            }
            if (document.sourceUrl != null &&
                document.sourceUrl.length >
                com.paperchat.data.library.LibraryRules.MAX_SOURCE_URL_CHARS
            ) {
                throw BackupException("备份资料来源链接过长：${document.displayName}")
            }
        }
    }

    private fun validateExcerpts(excerpts: List<com.paperchat.data.ExcerptEntity>) {
        if (excerpts.isEmpty()) return
        val keys = mutableSetOf<String>()
        excerpts.forEach { excerpt ->
            if (excerpt.text.isBlank() ||
                excerpt.text.length > com.paperchat.data.ExcerptRules.MAX_TEXT_LENGTH
            ) {
                throw BackupException("备份包含无效的摘抄原文")
            }
            if (excerpt.note != null &&
                excerpt.note.length > com.paperchat.data.ExcerptRules.MAX_NOTE_LENGTH
            ) {
                throw BackupException("备份包含过长的摘抄批注")
            }
            if (excerpt.sourceTitle.isBlank() ||
                excerpt.sourceTitle.length > com.paperchat.data.ExcerptRules.MAX_SOURCE_TITLE_LENGTH
            ) {
                throw BackupException("备份包含无效的摘抄来源标题")
            }
            if (excerpt.createdAt <= 0) throw BackupException("备份摘抄缺少创建时间")
            if (excerpt.dedupeKey.isBlank() || !keys.add(excerpt.dedupeKey)) {
                throw BackupException("备份包含重复的摘抄去重键")
            }
        }
    }

    private fun requireSafeEntry(entry: String) {
        val segments = entry.split('/')
        if (entry.isBlank() || entry.startsWith('/') || entry.contains('\\') ||
            segments.any { it.isBlank() || it == "." || it == ".." || it.contains(':') }
        ) {
            throw BackupException("备份包含不安全路径：$entry")
        }
    }

    private fun ZipOutputStream.writeJson(name: String, value: Any) {
        val text = when (value) {
            is BackupData -> json.encodeToString(value)
            is BackupManifest -> json.encodeToString(value)
            else -> error("Unsupported backup JSON value")
        }
        putNextEntry(ZipEntry(name))
        val writer = java.io.OutputStreamWriter(this, Charsets.UTF_8)
        writer.write(text)
        writer.flush()
        closeEntry()
    }

    private fun InputStream.readMetadata(counter: Counter): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val read = read(buffer)
            if (read < 0) break
            counter.add(read)
            if (output.size() + read > MAX_METADATA_BYTES) {
                throw BackupException("备份元数据过大")
            }
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    private class Counter(private val maxTotalBytes: Long) {
        var value = 0L
            private set

        fun add(count: Int) {
            value += count
            if (value > maxTotalBytes) throw BackupException(BACKUP_TOO_LARGE_MESSAGE)
        }
    }

    private class HashingInputStream(
        private val delegate: InputStream,
        private val digest: MessageDigest,
        private val counter: Counter,
    ) : InputStream() {
        var count = 0L
            private set

        override fun read(): Int {
            val value = delegate.read()
            if (value >= 0) {
                digest.update(value.toByte())
                count++
                counter.add(1)
            }
            return value
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            val read = delegate.read(buffer, offset, length)
            if (read > 0) {
                digest.update(buffer, offset, read)
                count += read
                counter.add(read)
            }
            return read
        }
    }
}
