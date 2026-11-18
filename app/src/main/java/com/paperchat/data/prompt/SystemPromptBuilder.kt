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
    const val MAP_RULE = "当问题涉及具体地点、店铺、地址或「附近 / 哪里」这类地理信息时，调用 map_search 工具。" +
        "只有用户明确问「某地址在哪里」或「这个坐标是什么地方」时才调用 geocode 工具（给地址则解析坐标，给坐标则反查地址）；" +
        "已有 map_search 结果时不要重复解析。" +
        "地点结果与网页结果共用同一套 [1]、[2] 编号，引用方式完全相同。" +
        "绝对不要编造地点名称、地址或坐标；没有搜索结果时直接说明无法确认。" +
        "不要声称已规划路线或已导航，只给出查询到的事实信息。" +
        "需要把地点放进正文时，使用 ```map 围栏包一段 JSON 数组，每个地点一个对象，" +
        "字段为 name、address、latitude、longitude（可选 distanceMeters），最多 5 个；" +
        "围栏里的地点只能来自 map_search 或 geocode 的返回结果，禁止编造。"

    fun build(
        expert: ExpertEntity?,
        continuation: Boolean,
        searchActive: Boolean,
        mapActive: Boolean = false,
        mapReference: String? = null,
        now: ZonedDateTime = ZonedDateTime.now(),
    ): String {
        val prompt = expert?.prompt?.trim().orEmpty()
        return if (expert == null || prompt.isEmpty()) {
            defaultPrompt(continuation, searchActive, mapActive, mapReference, now)
        } else {
            expertPrompt(expert, prompt, continuation, searchActive, mapActive, mapReference, now)
        }
    }

    private fun defaultPrompt(
        continuation: Boolean,
        searchActive: Boolean,
        mapActive: Boolean,
        mapReference: String?,
        now: ZonedDateTime,
    ): String = buildString {
        append(BASE_IDENTITY)
        append(FORMAT_RULE)
        append(ACCURACY_RULE)
        append(ATTACHMENT_RULE)
        if (continuation) append(CONTINUATION_RULE)
        if (searchActive) {
            append(SEARCH_RULE)
        }
        if (mapActive) {
            append(MAP_RULE)
        }
        if (searchActive || mapActive) {
            append("\n\n")
            append(timePrompt(now))
            mapReference?.takeIf { it.isNotBlank() }?.let {
                append("\n\n")
                append(it)
            }
        }
    }

    private fun expertPrompt(
        expert: ExpertEntity,
        prompt: String,
        continuation: Boolean,
        searchActive: Boolean,
        mapActive: Boolean,
        mapReference: String?,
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
        }
        if (mapActive) {
            append("\n\n")
            append(MAP_RULE)
        }
        if (searchActive || mapActive) {
            append("\n\n")
            append(timePrompt(now))
            mapReference?.takeIf { it.isNotBlank() }?.let {
                append("\n\n")
                append(it)
            }
        }
    }

    fun mapReferencePrompt(city: String, latitude: Double?, longitude: Double?): String = buildString {
        append("用户当前的地理参照：$city")
        if (latitude != null && longitude != null) {
            append("（%.6f,%.6f）".format(longitude, latitude))
        }
        append("。用户说「附近」「这边」时以此为准；不要假设其它位置，也不要声称已定位。")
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
