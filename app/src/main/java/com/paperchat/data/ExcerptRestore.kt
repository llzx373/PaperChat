package com.paperchat.data

/**
 * 备份恢复时的摘抄映射（纯逻辑，供 `BackupService` 使用）。
 *
 * - 合并（MERGE）：会话 / 消息换成恢复后的新 ID，映射不到时置为 null；按新消息 ID 重算
 *   [ExcerptEntity.dedupeKey]，与已有摘抄相同则跳过（返回 null），否则插入新 ID。
 * - 替换（REPLACE）：沿用原 ID 与原去重键，只把引用重写成恢复后的 ID（缺失时保留快照值）。
 */
object ExcerptRestore {
    fun plan(
        imported: ExcerptEntity,
        conversationIdMap: Map<String, String>,
        messageIdMap: Map<String, String>,
        existingDedupeKeys: Set<String>,
        newId: String,
        replace: Boolean,
    ): ExcerptEntity? {
        if (replace) {
            return imported.copy(
                conversationId = imported.conversationId?.let { conversationIdMap[it] ?: it },
                messageId = imported.messageId?.let { messageIdMap[it] ?: it },
            )
        }
        val conversationId = imported.conversationId?.let { conversationIdMap[it] }
        val messageId = imported.messageId?.let { messageIdMap[it] }
        val dedupeKey = ExcerptRules.dedupeKey(messageId, imported.text)
        if (dedupeKey in existingDedupeKeys) return null
        return imported.copy(
            id = newId,
            conversationId = conversationId,
            messageId = messageId,
            dedupeKey = dedupeKey,
        )
    }
}
