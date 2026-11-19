package com.paperchat.data.settings

/**
 * R-09：长期记忆文本的长度规则。
 *
 * 上限按 Unicode 码点计算，避免截断到代理对中间产生半个 emoji；
 * 截断是硬限制（输入、粘贴、备份恢复、落库前都会走一遍），只截断不 trim——
 * 首尾空白是否算内容由 [com.paperchat.data.prompt.SystemPromptBuilder.memoryBlock] 判断。
 */
object MemoryText {
    const val MAX_CHARS = 4_000

    fun charCount(text: String): Int = text.codePointCount(0, text.length)

    fun truncate(raw: String): String {
        if (raw.isEmpty()) return ""
        val count = charCount(raw)
        if (count <= MAX_CHARS) return raw
        return raw.substring(0, raw.offsetByCodePoints(0, MAX_CHARS))
    }

    /** trim 后为空视为「没有记忆」。 */
    fun isEmpty(text: String): Boolean = text.isBlank()

    /**
     * 真正要注入的文本：开关关闭或内容为空时返回 null，调用方据此不产生任何字符、不增加空行。
     *
     * 内部请求（澄清判定、上下文压缩、连接测试、搜索工具声明）一律传 null，不经过这里。
     */
    fun active(enabled: Boolean, text: String): String? =
        if (enabled) text.takeIf { !isEmpty(it) } else null

    /** 设置页入口的副标题：「已开启 · N 字」/「未开启」。 */
    fun subtitle(enabled: Boolean, text: String): String = if (enabled) {
        "已开启 · ${charCount(text)} 字"
    } else {
        "未开启"
    }
}
