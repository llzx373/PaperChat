package com.paperchat.data.prompt

import com.paperchat.data.ExpertEntity
import com.paperchat.data.ExpertRule
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

object SystemPromptBuilder {
    const val BASE_IDENTITY = "你是 PaperChat 中的 AI 助手，运行在用户的手机上。"
    const val FORMAT_RULE = "请用简洁、结构化的 Markdown 回答，代码块标注语言。需要画流程图、时序图、状态图或关系图时，使用 ```mermaid 代码块。"
    const val ACCURACY_RULE = "不要编造事实；不确定时直接说明。回答语言与用户一致。"
    const val ATTACHMENT_RULE = "用户可能发送图片或文件；文件内容会以 <document name=\"...\"> 包裹，请结合文件内容回答。"
    const val CONTINUATION_RULE = "你正在续写一条被中断的助手回复。请从断开处自然继续，不要重复已经输出的内容，也不要重新开头。"
    const val SEARCH_RULE = "当问题需要最新或可核查的信息时，调用 web_search 工具检索。" +
        "如果提供了搜索结果，必须基于这些结果回答，并在句末用 [1]、[2] 这样的编号标注引用。" +
        "不要编造来源；没有依据时明确说明。"

    fun build(
        expert: ExpertEntity?,
        continuation: Boolean,
        searchActive: Boolean,
        now: ZonedDateTime = ZonedDateTime.now(),
    ): String {
        val prompt = expert?.prompt?.trim().orEmpty()
        return if (expert == null || prompt.isEmpty()) {
            defaultPrompt(continuation, searchActive, now)
        } else {
            expertPrompt(expert, prompt, continuation, searchActive, now)
        }
    }

    private fun defaultPrompt(
        continuation: Boolean,
        searchActive: Boolean,
        now: ZonedDateTime,
    ): String = buildString {
        append(BASE_IDENTITY)
        append(FORMAT_RULE)
        append(ACCURACY_RULE)
        append(ATTACHMENT_RULE)
        if (continuation) append(CONTINUATION_RULE)
        if (searchActive) {
            append(SEARCH_RULE)
            append("\n\n")
            append(timePrompt(now))
        }
    }

    private fun expertPrompt(
        expert: ExpertEntity,
        prompt: String,
        continuation: Boolean,
        searchActive: Boolean,
        now: ZonedDateTime,
    ): String = buildString {
        append(prompt)
        if (ExpertRule.isEnabled(expert.rules, ExpertRule.FORMAT)) {
            append("\n\n")
            append(FORMAT_RULE)
        }
        if (ExpertRule.isEnabled(expert.rules, ExpertRule.ACCURACY)) {
            append("\n\n")
            append(ACCURACY_RULE)
        }
        if (ExpertRule.isEnabled(expert.rules, ExpertRule.ATTACHMENTS)) {
            append("\n\n")
            append(ATTACHMENT_RULE)
        }
        if (continuation) {
            append("\n\n")
            append(CONTINUATION_RULE)
        }
        if (searchActive) {
            append("\n\n")
            append(SEARCH_RULE)
            append("\n\n")
            append(timePrompt(now))
        }
    }

    private fun timePrompt(now: ZonedDateTime): String {
        val time = now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
        return buildString {
            append("当前时间：$time\n")
            append("时区：${now.zone.id}（UTC${now.offset.id}）\n")
            append("涉及「今天 / 昨天 / 本周 / 最近 / 最新」等相对时间时，以该时间为准；")
            append("生成搜索查询时，把相对时间转换为明确日期。")
        }
    }
}
