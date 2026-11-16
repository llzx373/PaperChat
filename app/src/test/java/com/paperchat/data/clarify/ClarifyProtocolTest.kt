package com.paperchat.data.clarify

import com.google.common.truth.Truth.assertThat
import com.paperchat.data.ExpertRule
import org.junit.Test

class ClarifyProtocolTest {

    @Test
    fun parsesValidJsonAndNormalizesFields() {
        val result = ClarifyProtocol.parse(
            """
            {
              "needClarification": true,
              "reason": "目标不清",
              "questions": [
                {
                  "id": "q1",
                  "question": "训练目标更偏向哪一个？",
                  "multiSelect": false,
                  "allowCustom": true,
                  "options": [
                    {"id": "o1", "label": "增肌"},
                    {"id": "o2", "label": "减脂"}
                  ]
                }
              ]
            }
            """.trimIndent(),
            maxQuestions = 6,
        )

        assertThat(result.needClarification).isTrue()
        assertThat(result.reason).isEqualTo("目标不清")
        assertThat(result.questions).hasSize(1)
        assertThat(result.questions.single().options.map { it.label })
            .containsExactly("增肌", "减脂").inOrder()
    }

    @Test
    fun parsesJsonWrappedInCodeFence() {
        val result = ClarifyProtocol.parse(
            "```json\n{\"needClarification\":true,\"questions\":[{\"question\":\"选哪个？\"," +
                "\"options\":[{\"label\":\"A\"},{\"label\":\"B\"}]}]}\n```",
            maxQuestions = 6,
        )

        assertThat(result.needClarification).isTrue()
        assertThat(result.questions.single().id).isEqualTo("q1")
        assertThat(result.questions.single().options.map { it.id }).containsExactly("o1", "o2").inOrder()
    }

    @Test
    fun missingNeedClarificationTreatedAsFalse() {
        assertThat(ClarifyProtocol.parse("""{"questions":[]}""", 6).needClarification).isFalse()
        assertThat(ClarifyProtocol.parse("not json", 6).needClarification).isFalse()
        assertThat(
            ClarifyProtocol.parse("""{"needClarification":"yes"}""", 6).needClarification,
        ).isFalse()
    }

    @Test
    fun duplicateOrMissingQuestionAndOptionIdsAreReindexed() {
        val result = ClarifyProtocol.parse(
            """
            {"needClarification":true,"questions":[
              {"id":"x","question":"A","options":[{"id":"dup","label":"a"},{"id":"dup","label":"b"}]},
              {"id":"x","question":"B","options":[{"label":"c"},{"label":"d"}]}
            ]}
            """.trimIndent(),
            6,
        )

        assertThat(result.questions.map { it.id }).containsExactly("q1", "q2").inOrder()
        assertThat(result.questions[0].options.map { it.id }).containsExactly("o1", "o2").inOrder()
        assertThat(result.questions[1].options.map { it.id }).containsExactly("o1", "o2").inOrder()
    }

    @Test
    fun truncatesQuestionCountAndTextLengths() {
        val questions = (1..10).joinToString(",") {
            """{"question":"$it-${"问".repeat(80)}","options":[{"label":"${"选".repeat(30)}"},{"label":"b"}]}"""
        }
        val result = ClarifyProtocol.parse(
            """{"needClarification":true,"reason":"${"因".repeat(80)}","questions":[$questions]}""",
            maxQuestions = 6,
        )

        assertThat(result.reason).hasLength(ClarifyProtocol.MAX_REASON_CHARS)
        assertThat(result.questions).hasSize(6)
        assertThat(result.questions.first().question)
            .hasLength(ClarifyProtocol.MAX_QUESTION_CHARS)
        assertThat(result.questions.first().options.first().label)
            .hasLength(ClarifyProtocol.MAX_OPTION_CHARS)
    }

    @Test
    fun keepsFreeTextQuestionButDropsInvalidQuestions() {
        val result = ClarifyProtocol.parse(
            """
            {"needClarification":true,"questions":[
              {"question":"你希望按什么标准判断？","allowCustom":true,"options":[]},
              {"question":"只能二选一","allowCustom":false,"options":[{"label":"只有一个"}]},
              {"question":"  ","options":[{"label":"a"},{"label":"b"}]},
              {"question":"保留","options":[{"label":"a"},{"label":"b"},{"label":"c"},
                {"label":"d"},{"label":"e"},{"label":"f"}]},
              {"question":"选项全空","allowCustom":false,"options":[{"label":""},{"label":""}]}
            ]}
            """.trimIndent(),
            10,
        )

        assertThat(result.questions.map { it.question })
            .containsExactly("你希望按什么标准判断？", "保留").inOrder()
        assertThat(result.questions.last().options).hasSize(ClarifyProtocol.MAX_OPTIONS)
    }

    @Test
    fun zeroUsableQuestionsMeansNoClarification() {
        val result = ClarifyProtocol.parse(
            """{"needClarification":true,"questions":[{"question":"","options":[]}]}""",
            6,
        )

        assertThat(result.needClarification).isFalse()
        assertThat(result.questions).isEmpty()
    }

    @Test
    fun answersDropUnknownOptionsAndEmptyAnswers() {
        val questions = listOf(
            ClarifyQuestion(
                id = "q1",
                question = "目标",
                options = listOf(
                    ClarifyOption("o1", "增肌"),
                    ClarifyOption("o2", "减脂"),
                ),
            ),
            ClarifyQuestion(id = "q2", question = "器械"),
        )
        val answers = ClarifyProtocol.normalizeAnswers(
            questions,
            mapOf(
                "q1" to ClarifyAnswer(selected = listOf("o2", "missing", "o2"), custom = ""),
                "q2" to ClarifyAnswer(selected = emptyList(), custom = "  "),
                "unknown" to ClarifyAnswer(selected = listOf("o1"), custom = "x"),
            ),
        )

        assertThat(answers.keys).containsExactly("q1")
        assertThat(answers.getValue("q1").selected).containsExactly("o2")
    }

    @Test
    fun formatsClarificationBlockAndOmitsEmptyQuestions() {
        val questions = listOf(
            ClarifyQuestion(
                id = "q1",
                question = "训练目标更偏向哪一个？",
                options = listOf(ClarifyOption("o1", "增肌"), ClarifyOption("o2", "减脂")),
            ),
            ClarifyQuestion(id = "q2", question = "膝盖目前是什么状态？"),
            ClarifyQuestion(id = "q3", question = "可用器械？"),
        )
        val block = ClarifyProtocol.formatBlock(
            questions,
            mapOf(
                "q1" to ClarifyAnswer(selected = listOf("o1")),
                "q3" to ClarifyAnswer(custom = "哑铃、弹力带"),
            ),
        )!!

        assertThat(block).startsWith("<clarification>")
        assertThat(block).endsWith("</clarification>")
        assertThat(block).contains("1. 训练目标更偏向哪一个？\n   答：增肌")
        assertThat(block).contains("2. 可用器械？\n   答：哑铃、弹力带")
        assertThat(block).doesNotContain("膝盖目前是什么状态")
    }

    @Test
    fun emptyAnswersProduceNoBlock() {
        assertThat(
            ClarifyProtocol.formatBlock(
                listOf(ClarifyQuestion("q1", "问题")),
                mapOf("q1" to ClarifyAnswer()),
            ),
        ).isNull()
        assertThat(ClarifyProtocol.formatBlock(emptyList(), emptyMap())).isNull()
    }

    @Test
    fun clarificationBlockIsTruncatedAndStaysWellFormed() {
        val questions = (1..10).map { index ->
            ClarifyQuestion("q$index", "问题$index：" + "长".repeat(50))
        }
        val answers = questions.associate { it.id to ClarifyAnswer(custom = "答".repeat(200)) }
        val block = ClarifyProtocol.formatBlock(questions, answers)!!

        assertThat(block.length).isAtMost(ClarifyProtocol.MAX_BLOCK_CHARS)
        assertThat(block).endsWith("</clarification>")
        assertThat(block).contains("（其余澄清已省略）")
    }

    @Test
    fun answersTextUsesQuestionAndAnswerPairs() {
        val questions = listOf(
            ClarifyQuestion(
                id = "q1",
                question = "目标？",
                options = listOf(ClarifyOption("o1", "增肌")),
            ),
        )
        val text = ClarifyProtocol.answersText(
            questions,
            mapOf("q1" to ClarifyAnswer(selected = listOf("o1"), custom = "每周三次")),
        )

        assertThat(text).isEqualTo("目标？ —— 增肌；每周三次")
    }

    @Test
    fun promptReplacesMaxPlaceholderAndFallsBackToDefault() {
        val prompt = ClarifyProtocol.buildPrompt("最多 __MAX__ 个问题", 9)
        assertThat(prompt).isEqualTo("最多 9 个问题")
        assertThat(ClarifyProtocol.buildPrompt("   ", 9))
            .isEqualTo(ClarifyProtocol.DEFAULT_PROMPT.replace("__MAX__", "9"))
        assertThat(ClarifyProtocol.buildPrompt(null, 99))
            .isEqualTo(ClarifyProtocol.DEFAULT_PROMPT.replace("__MAX__", "10"))
    }

    @Test
    fun shouldClarifyHonorsExpertModeAndSkipConditions() {
        val enabled = ExpertRule.DEFAULT_SET
        assertThat(ClarifyProtocol.shouldClarify(enabled, ClarifyMode.SMART, false, false, "帮我看看"))
            .isTrue()
        assertThat(ClarifyProtocol.shouldClarify(null, ClarifyMode.SMART, false, false, "帮我看看"))
            .isTrue()
        assertThat(ClarifyProtocol.shouldClarify(enabled, ClarifyMode.OFF, false, false, "帮我看看"))
            .isFalse()
        assertThat(
            ClarifyProtocol.shouldClarify(
                ExpertRule.toggle(enabled, ExpertRule.CLARIFY, false),
                ClarifyMode.ALWAYS,
                false,
                false,
                "帮我看看",
            ),
        ).isFalse()
        assertThat(ClarifyProtocol.shouldClarify(enabled, ClarifyMode.SMART, true, false, "帮我看看"))
            .isFalse()
        assertThat(ClarifyProtocol.shouldClarify(enabled, ClarifyMode.SMART, false, true, "帮我看看"))
            .isFalse()
        assertThat(ClarifyProtocol.shouldClarify(enabled, ClarifyMode.SMART, false, false, "  "))
            .isFalse()
        ClarifyProtocol.SKIP_PHRASES.split('|').forEach { phrase ->
            assertThat(
                ClarifyProtocol.shouldClarify(
                    enabled,
                    ClarifyMode.ALWAYS,
                    false,
                    false,
                    "帮我看看，$phrase",
                ),
            ).isFalse()
        }
    }
}
