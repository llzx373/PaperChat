package com.paperchat.data.clarify

import com.paperchat.data.ExpertRule
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

@Serializable
data class ClarifyOption(
    val id: String,
    val label: String,
)

@Serializable
data class ClarifyQuestion(
    val id: String,
    val question: String,
    val multiSelect: Boolean = false,
    val allowCustom: Boolean = true,
    val options: List<ClarifyOption> = emptyList(),
)

@Serializable
data class ClarifyAnswer(
    val selected: List<String> = emptyList(),
    val custom: String = "",
)

@Serializable
data class ClarifyResult(
    val needClarification: Boolean,
    val reason: String = "",
    val questions: List<ClarifyQuestion> = emptyList(),
)

object ClarifyMode {
    const val OFF = "OFF"
    const val SMART = "SMART"
    const val ALWAYS = "ALWAYS"

    fun normalize(value: String?): String = when (value?.trim()?.uppercase()) {
        OFF -> OFF
        ALWAYS -> ALWAYS
        else -> SMART
    }
}

object ClarifyStatus {
    const val AWAITING = "AWAITING"
    const val ANSWERED = "ANSWERED"
    const val SKIPPED = "SKIPPED"
    const val DISMISSED = "DISMISSED"
}

object ClarifyProtocol {
    const val MIN_QUESTIONS = 5
    const val MAX_QUESTIONS = 10
    const val DEFAULT_QUESTIONS = 6
    const val MAX_REASON_CHARS = 60
    const val MAX_QUESTION_CHARS = 60
    const val MAX_OPTION_CHARS = 20
    const val MAX_OPTIONS = 5
    const val MAX_CUSTOM_CHARS = 1000
    const val MAX_BLOCK_CHARS = 1200

    const val SKIP_PHRASES = "直接回答|不用问我|你来定|按你的理解"

    const val DEFAULT_PROMPT = "你是提问澄清助手。请判断用户最新一条问题是否必须在回答前澄清。\n\n" +
        "需要澄清：\n" +
        "1. 问题内部存在矛盾要求；\n" +
        "2. 同一问题有两种以上合理解读，且不同解读会得到明显不同的答案；\n" +
        "3. 缺少关键前提（目标、受众、平台、范围、时间、格式、评价标准），补上才能给出可用回答；\n" +
        "4. 模糊指代在上文中没有唯一对应项。\n\n" +
        "不要澄清：\n" +
        "1. 问候、闲聊、情绪表达；\n" +
        "2. 简单事实、翻译、改写、计算、格式转换；\n" +
        "3. 用户已给出足够约束，或表示由你自行决定；\n" +
        "4. 简短追问（如「继续」「为什么」）；\n" +
        "5. 上下文或附件已提供所需信息；\n" +
        "6. 任何合理解读都能给出有用答案。\n\n" +
        "最多提出 __MAX__ 个问题，按重要性排序。每题给 2–5 个互斥选项，选项要短、具体、可点选。\n" +
        "问题与选项使用与用户相同的语言。\n" +
        "只输出 JSON：{\"needClarification\":bool,\"reason\":string,\"questions\":[{\"id\":string,\"question\":string,\"multiSelect\":bool,\"allowCustom\":bool,\"options\":[{\"id\":string,\"label\":string}]}]}\n" +
        "不要输出 JSON 以外的任何内容。"

    const val ALWAYS_DIRECTIVE = "当前设置为「每轮必问」：只要问题不是完全明确，就至少提出 1 个问题；" +
        "只有确实没有任何歧义与缺失时才返回 needClarification=false。"

    const val ECHO_RULE = "本次问题附有〈clarification〉补充信息。" +
        "请在回答开头用不超过一句话说明你采用了其中哪些关键补充（例如「按增肌目标与哑铃器械来安排」），" +
        "然后再给出正式回答。不要复述整个补充块。"

    private const val BLOCK_PREFIX = "<clarification>\n用户在回答前补充了以下信息："
    private const val BLOCK_SUFFIX = "</clarification>"
    private const val OMITTED_MARK = "（其余澄清已省略）"

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    private val skipPhrasePattern = Regex(SKIP_PHRASES)

    fun buildPrompt(template: String?, maxQuestions: Int): String {
        val base = template?.trim().takeUnless { it.isNullOrEmpty() } ?: DEFAULT_PROMPT
        return base.replace("__MAX__", maxQuestions.coerceIn(MIN_QUESTIONS, MAX_QUESTIONS).toString())
    }

    fun shouldClarify(
        expertRules: String?,
        mode: String,
        editing: Boolean,
        hasAttachments: Boolean,
        text: String,
    ): Boolean {
        if (ClarifyMode.normalize(mode) == ClarifyMode.OFF) return false
        if (editing) return false
        if (hasAttachments) return false
        if (text.isBlank()) return false
        if (skipPhrasePattern.containsMatchIn(text)) return false
        if (expertRules != null && !ExpertRule.isEnabled(expertRules, ExpertRule.CLARIFY)) return false
        return true
    }

    fun parse(raw: String, maxQuestions: Int): ClarifyResult {
        val obj = runCatching { json.parseToJsonElement(extractJson(raw)).jsonObject }.getOrNull()
            ?: return ClarifyResult(false)
        if (obj.booleanOrNull("needClarification") != true) return ClarifyResult(false)
        val reason = obj.stringOrNull("reason").orEmpty().trim().take(MAX_REASON_CHARS)
        val limit = maxQuestions.coerceIn(MIN_QUESTIONS, MAX_QUESTIONS)
        val rawQuestions = obj.arrayOrNull("questions").orEmpty().take(limit)
        val rawIds = rawQuestions.map { question ->
            (question as? JsonObject)?.stringOrNull("id").orEmpty().trim()
        }
        val reindexIds = rawIds.any { it.isEmpty() } || rawIds.toSet().size != rawIds.size
        val questions = rawQuestions.mapIndexedNotNull { index, element ->
            val item = element as? JsonObject ?: return@mapIndexedNotNull null
            val text = item.stringOrNull("question").orEmpty().trim().take(MAX_QUESTION_CHARS)
            if (text.isEmpty()) return@mapIndexedNotNull null
            val allowCustom = item.booleanOrNull("allowCustom") ?: true
            val options = normalizeOptions(item.arrayOrNull("options").orEmpty())
            if (options.size < 2 && !allowCustom) return@mapIndexedNotNull null
            ClarifyQuestion(
                id = if (reindexIds) "q${index + 1}" else rawIds[index],
                question = text,
                multiSelect = item.booleanOrNull("multiSelect") ?: false,
                allowCustom = allowCustom,
                options = options,
            )
        }
        if (questions.isEmpty()) return ClarifyResult(false)
        return ClarifyResult(needClarification = true, reason = reason, questions = questions)
    }

    fun encodeQuestions(questions: List<ClarifyQuestion>): String =
        json.encodeToString(questions)

    fun decodeQuestions(raw: String?): List<ClarifyQuestion> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            json.decodeFromString<List<ClarifyQuestion>>(raw)
        }.getOrElse { emptyList() }
    }

    fun encodeAnswers(answers: Map<String, ClarifyAnswer>): String =
        json.encodeToString(answers)

    fun decodeAnswers(raw: String?): Map<String, ClarifyAnswer> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            json.decodeFromString<Map<String, ClarifyAnswer>>(raw)
        }.getOrElse { emptyMap() }
    }

    fun normalizeAnswers(
        questions: List<ClarifyQuestion>,
        answers: Map<String, ClarifyAnswer>,
    ): Map<String, ClarifyAnswer> {
        val result = LinkedHashMap<String, ClarifyAnswer>()
        questions.forEach { question ->
            val answer = answers[question.id] ?: return@forEach
            val optionIds = question.options.mapTo(mutableSetOf()) { it.id }
            val selected = answer.selected.filter { it in optionIds }.distinct()
            val custom = answer.custom.trim().take(MAX_CUSTOM_CHARS)
            if (selected.isNotEmpty() || custom.isNotEmpty()) {
                result[question.id] = ClarifyAnswer(selected = selected, custom = custom)
            }
        }
        return result
    }

    fun formatBlock(
        questions: List<ClarifyQuestion>,
        answers: Map<String, ClarifyAnswer>,
    ): String? {
        val normalized = normalizeAnswers(questions, answers)
        if (normalized.isEmpty()) return null
        val body = StringBuilder()
        var number = 0
        questions.forEach { question ->
            val answer = normalized[question.id] ?: return@forEach
            val text = answerText(question, answer) ?: return@forEach
            number++
            if (body.isNotEmpty()) body.append('\n')
            body.append(number).append(". ").append(question.question).append('\n')
            body.append("   答：").append(text)
        }
        if (body.isEmpty()) return null
        val available = MAX_BLOCK_CHARS - BLOCK_PREFIX.length - BLOCK_SUFFIX.length - 2
        val bodyText = if (body.length <= available) {
            body.toString()
        } else {
            body.take((available - OMITTED_MARK.length).coerceAtLeast(0)).toString() + OMITTED_MARK
        }
        return "$BLOCK_PREFIX\n$bodyText\n$BLOCK_SUFFIX"
    }

    fun answersText(
        questions: List<ClarifyQuestion>,
        answers: Map<String, ClarifyAnswer>,
    ): String? {
        val normalized = normalizeAnswers(questions, answers)
        if (normalized.isEmpty()) return null
        val lines = questions.mapNotNull { question ->
            val answer = normalized[question.id] ?: return@mapNotNull null
            val text = answerText(question, answer) ?: return@mapNotNull null
            "${question.question} —— $text"
        }
        return lines.takeIf { it.isNotEmpty() }?.joinToString("\n")
    }

    fun answerText(question: ClarifyQuestion, answer: ClarifyAnswer): String? {
        val labels = question.options
            .filter { it.id in answer.selected }
            .map { it.label }
            .distinct()
        val parts = buildList {
            if (labels.isNotEmpty()) add(labels.joinToString("、"))
            if (answer.custom.isNotBlank()) add(answer.custom.trim())
        }
        return parts.takeIf { it.isNotEmpty() }?.joinToString("；")
    }

    private fun normalizeOptions(rawOptions: List<JsonElement>): List<ClarifyOption> {
        val kept = rawOptions.take(MAX_OPTIONS).mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            val label = item.stringOrNull("label").orEmpty().trim().take(MAX_OPTION_CHARS)
            if (label.isEmpty()) return@mapNotNull null
            item.stringOrNull("id").orEmpty().trim() to label
        }
        val ids = kept.map { it.first }
        val reindex = ids.any { it.isEmpty() } || ids.toSet().size != ids.size
        return kept.mapIndexed { index, (id, label) ->
            ClarifyOption(id = if (reindex) "o${index + 1}" else id, label = label)
        }
    }

    private fun extractJson(raw: String): String {
        var text = raw.trim()
        if (text.startsWith("```")) {
            text = text.substringAfter('\n', "")
            text = text.substringBeforeLast("```").trim()
        }
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start < 0 || end <= start) return text
        return text.substring(start, end + 1)
    }

    private fun JsonObject.booleanOrNull(key: String): Boolean? =
        (this[key] as? JsonPrimitive)?.content?.trim()?.lowercase()?.let { value ->
            when (value) {
                "true" -> true
                "false" -> false
                else -> null
            }
        }

    private fun JsonObject.stringOrNull(key: String): String? = (this[key] as? JsonPrimitive)?.let {
        if (it.isString) it.content else null
    }

    private fun JsonObject.arrayOrNull(key: String): List<JsonElement>? =
        (this[key] as? JsonArray)
}
