package com.paperchat.data.settings

/**
 * R-09：长期记忆的备份恢复语义。
 *
 * - REPLACE：完全使用备份值。
 * - MERGE：现有设置优先——只有本地文本为空时才导入备份文本；开关取「本地或备份」的 OR，
 *   避免恢复把已经开启的记忆悄悄关掉。
 *
 * 旧备份（v5 及更早）没有这两个字段，反序列化默认 `false` / `""`，按上述规则不会影响本地设置。
 */
object MemoryRestore {
    data class Value(val enabled: Boolean, val text: String)

    fun apply(local: Value, backup: Value, replace: Boolean): Value {
        if (replace) return backup.copy(text = MemoryText.truncate(backup.text))
        val text = local.text.takeIf { it.isNotBlank() } ?: backup.text
        return Value(
            enabled = local.enabled || backup.enabled,
            text = MemoryText.truncate(text),
        )
    }
}
