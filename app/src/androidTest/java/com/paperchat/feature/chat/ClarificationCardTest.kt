package com.paperchat.feature.chat

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.height
import com.google.common.truth.Truth.assertThat
import com.paperchat.data.ClarificationEntity
import com.paperchat.data.clarify.ClarifyAnswer
import com.paperchat.data.clarify.ClarifyOption
import com.paperchat.data.clarify.ClarifyProtocol
import com.paperchat.data.clarify.ClarifyQuestion
import com.paperchat.ui.theme.PaperChatTheme
import org.junit.Rule
import org.junit.Test

class ClarificationCardTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun singleChoiceUpdatesAnswerCountAndTabMark() {
        var answers by mutableStateOf<Map<String, ClarifyAnswer>>(emptyMap())
        rule.setContent {
            PaperChatTheme(motionScale = 0f) {
                ClarificationCard(
                    pending = pending(questions3),
                    answers = answers,
                    index = 0,
                    onIndexChange = {},
                    onAnswerChange = { id, answer -> answers = answers + (id to answer) },
                    onSubmit = {},
                    onSkip = {},
                )
            }
        }

        rule.onNodeWithText("已回答 0/3").assertExists()
        rule.onNodeWithText("增肌").performClick()
        rule.waitForIdle()

        rule.onNodeWithText("已回答 1/3").assertExists()
        rule.onNodeWithText("1 ✓").assertExists()
        rule.onNodeWithText("增肌").assertIsSelected()
    }

    @Test
    fun cardShowsOriginalQuestion() {
        rule.setContent {
            PaperChatTheme(motionScale = 0f) {
                ClarificationCard(
                    pending = pending(questions3),
                    answers = emptyMap(),
                    index = 0,
                    onIndexChange = {},
                    onAnswerChange = { _, _ -> },
                    onSubmit = {},
                    onSkip = {},
                )
            }
        }

        rule.onNodeWithText("你的问题：原始问题").assertExists()
    }

    @Test
    fun cardAnnouncesItselfAsLiveRegion() {
        rule.setContent {
            PaperChatTheme(motionScale = 0f) {
                ClarificationCard(
                    pending = pending(questions3),
                    answers = emptyMap(),
                    index = 0,
                    onIndexChange = {},
                    onAnswerChange = { _, _ -> },
                    onSubmit = {},
                    onSkip = {},
                )
            }
        }

        rule.onNodeWithTag("clarification-card").assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.LiveRegion,
                LiveRegionMode.Polite,
            ),
        )
    }

    @Test
    fun multiSelectStacksAndSingleSelectDeselectsOnSecondTap() {
        var answers by mutableStateOf<Map<String, ClarifyAnswer>>(emptyMap())
        var index by mutableStateOf(1)
        rule.setContent {
            PaperChatTheme(motionScale = 0f) {
                ClarificationCard(
                    pending = pending(questions3),
                    answers = answers,
                    index = index,
                    onIndexChange = { index = it },
                    onAnswerChange = { id, answer -> answers = answers + (id to answer) },
                    onSubmit = {},
                    onSkip = {},
                )
            }
        }

        rule.onNodeWithText("已康复").performClick()
        rule.onNodeWithText("仍有疼痛").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("已康复").assertIsOn()
        rule.onNodeWithText("仍有疼痛").assertIsOn()
        assertThat(answers.getValue("q2").selected).containsExactly("o1", "o2")

        rule.onNodeWithText("已康复").performClick()
        rule.waitForIdle()
        assertThat(answers.getValue("q2").selected).containsExactly("o2")
    }

    @Test
    fun customInputAndOptionsAreMutuallyExclusive() {
        var answers by mutableStateOf<Map<String, ClarifyAnswer>>(emptyMap())
        rule.setContent {
            PaperChatTheme(motionScale = 0f) {
                ClarificationCard(
                    pending = pending(questions3),
                    answers = answers,
                    index = 0,
                    onIndexChange = {},
                    onAnswerChange = { id, answer -> answers = answers + (id to answer) },
                    onSubmit = {},
                    onSkip = {},
                )
            }
        }

        rule.onNodeWithText("增肌").performClick()
        rule.onNodeWithText("其他").performClick()
        rule.onNode(hasSetTextAction()).performTextInput("每周三次")
        rule.waitForIdle()
        assertThat(answers.getValue("q1").custom).isEqualTo("每周三次")
        assertThat(answers.getValue("q1").selected).isEmpty()

        rule.onNodeWithText("减脂").performClick()
        rule.waitForIdle()
        assertThat(answers.getValue("q1").selected).containsExactly("o2")
        assertThat(answers.getValue("q1").custom).isEmpty()
    }

    @Test
    fun customAnswerIsCappedAndCounted() {
        var answers by mutableStateOf<Map<String, ClarifyAnswer>>(emptyMap())
        rule.setContent {
            PaperChatTheme(motionScale = 0f) {
                ClarificationCard(
                    pending = pending(questions3),
                    answers = answers,
                    index = 0,
                    onIndexChange = {},
                    onAnswerChange = { id, answer -> answers = answers + (id to answer) },
                    onSubmit = {},
                    onSkip = {},
                )
            }
        }

        rule.onNodeWithText("其他").performClick()
        rule.onNode(hasSetTextAction()).performTextInput("a".repeat(1005))
        rule.waitForIdle()

        assertThat(answers.getValue("q1").custom.length).isEqualTo(1000)
        rule.onNodeWithText("1000/1000").assertExists()
    }

    @Test
    fun tabsAndContinueMoveBetweenQuestions() {
        var answers by mutableStateOf<Map<String, ClarifyAnswer>>(emptyMap())
        var index by mutableStateOf(0)
        rule.setContent {
            PaperChatTheme(motionScale = 0f) {
                ClarificationCard(
                    pending = pending(questions3),
                    answers = answers,
                    index = index,
                    onIndexChange = { index = it },
                    onAnswerChange = { id, answer -> answers = answers + (id to answer) },
                    onSubmit = {},
                    onSkip = {},
                )
            }
        }

        rule.onNodeWithText("2").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("膝盖目前是什么状态？").assertExists()
        assertThat(index).isEqualTo(1)

        rule.onNodeWithText("继续").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("可用器械？").assertExists()
        assertThat(index).isEqualTo(2)
    }

    @Test
    fun lastQuestionButtonReadsDirectAnswerWhenNothingAnswered() {
        var index by mutableStateOf(0)
        rule.setContent {
            PaperChatTheme(motionScale = 0f) {
                ClarificationCard(
                    pending = pending(questions3),
                    answers = emptyMap(),
                    index = index,
                    onIndexChange = { index = it },
                    onAnswerChange = { _, _ -> },
                    onSubmit = {},
                    onSkip = {},
                )
            }
        }

        rule.onNodeWithText("3").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("直接回答").assertExists()
        rule.onNodeWithText("继续").assertDoesNotExist()
    }

    @Test
    fun lastQuestionWithAnswersShowsSubmit() {
        rule.setContent {
            PaperChatTheme(motionScale = 0f) {
                ClarificationCard(
                    pending = pending(questions3),
                    answers = mapOf("q1" to ClarifyAnswer(selected = listOf("o1"))),
                    index = 2,
                    onIndexChange = {},
                    onAnswerChange = { _, _ -> },
                    onSubmit = {},
                    onSkip = {},
                )
            }
        }

        rule.onNodeWithText("提交").assertExists()
        rule.onNodeWithText("继续").assertDoesNotExist()
    }

    @Test
    fun tenTabsKeepTheSameCardHeightAsOneQuestion() {
        var pending by mutableStateOf(pending(listOf(questions3.first())))
        rule.setContent {
            PaperChatTheme(motionScale = 0f) {
                ClarificationCard(
                    pending = pending,
                    answers = emptyMap(),
                    index = 0,
                    onIndexChange = {},
                    onAnswerChange = { _, _ -> },
                    onSubmit = {},
                    onSkip = {},
                )
            }
        }
        rule.waitForIdle()
        val oneHeight = rule.onNodeWithTag("clarification-card")
            .getUnclippedBoundsInRoot().height

        rule.runOnUiThread {
            pending = pending(
                List(10) { index ->
                    ClarifyQuestion(
                        id = "q$index",
                        question = "训练目标？",
                        options = listOf(
                            ClarifyOption("o1", "增肌"),
                            ClarifyOption("o2", "减脂"),
                        ),
                    )
                },
            )
        }
        rule.waitForIdle()
        val tenHeight = rule.onNodeWithTag("clarification-card")
            .getUnclippedBoundsInRoot().height

        assertThat(kotlin.math.abs((tenHeight - oneHeight).value)).isLessThan(0.5f)
    }

    @Test
    fun differentQuestionContentKeepsCardHeight() {
        val questions = listOf(
            ClarifyQuestion(
                id = "short",
                question = "目标？",
                options = listOf(
                    ClarifyOption("o1", "增肌"),
                    ClarifyOption("o2", "减脂"),
                ),
            ),
            ClarifyQuestion(
                id = "long",
                question = "膝盖目前是什么状态？过去半年内是否有过需要就医的疼痛？",
                multiSelect = true,
                options = List(5) { index ->
                    ClarifyOption("o$index", "需要长时间描述的选项 $index")
                },
            ),
        )
        var index by mutableStateOf(0)
        rule.setContent {
            PaperChatTheme(motionScale = 0f) {
                ClarificationCard(
                    pending = pending(questions),
                    answers = emptyMap(),
                    index = index,
                    onIndexChange = { index = it },
                    onAnswerChange = { _, _ -> },
                    onSubmit = {},
                    onSkip = {},
                )
            }
        }
        rule.waitForIdle()
        val shortHeight = rule.onNodeWithTag("clarification-card")
            .getUnclippedBoundsInRoot().height

        rule.runOnUiThread { index = 1 }
        rule.waitForIdle()
        val longHeight = rule.onNodeWithTag("clarification-card")
            .getUnclippedBoundsInRoot().height

        assertThat(kotlin.math.abs((longHeight - shortHeight).value)).isLessThan(0.5f)
    }

    @Test
    fun recordViewExpandsAnsweredClarifications() {
        val questions = listOf(
            ClarifyQuestion(
                id = "q1",
                question = "目标？",
                options = listOf(ClarifyOption("o1", "增肌")),
            ),
            ClarifyQuestion(id = "q2", question = "膝盖状态？"),
        )
        val record = ClarificationEntity(
            id = "cl1",
            conversationId = "c1",
            messageId = "m1",
            sourceText = "原始问题",
            questionsJson = ClarifyProtocol.encodeQuestions(questions),
            answersJson = ClarifyProtocol.encodeAnswers(
                mapOf(
                    "q1" to ClarifyAnswer(selected = listOf("o1")),
                    "q2" to ClarifyAnswer(custom = "医生有限制"),
                ),
            ),
            answersText = "目标？ —— 增肌\n膝盖状态？ —— 医生有限制",
            status = "ANSWERED",
            createdAt = 1,
            updatedAt = 1,
        )
        rule.setContent {
            PaperChatTheme(motionScale = 0f) {
                ClarificationRecordView(records = listOf(record))
            }
        }

        rule.onNodeWithText("澄清记录 · 2 问").assertExists()
        rule.onNodeWithText("目标？ —— 增肌").assertDoesNotExist()
        rule.onNodeWithText("澄清记录 · 2 问").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("目标？ —— 增肌").assertExists()
        rule.onNodeWithText("膝盖状态？ —— 医生有限制").assertExists()
    }

    @Test
    fun statusBarShowsWaitingTextAndCancel() {
        var cancelled = false
        rule.setContent {
            PaperChatTheme(motionScale = 0f) {
                ClarifyStatusBar(
                    phase = ClarifyPhase.AWAITING,
                    onCancel = { cancelled = true },
                )
            }
        }

        rule.onNodeWithText("等待你确认").assertExists()
        rule.onNodeWithText("取消").performClick()
        assertThat(cancelled).isTrue()
    }

    private fun pending(questions: List<ClarifyQuestion>) = PendingClarification(
        id = "clarify-1",
        sourceText = "原始问题",
        reason = "训练目标与膝盖限制可能冲突",
        questions = questions,
    )

    private val questions3 = listOf(
        ClarifyQuestion(
            id = "q1",
            question = "训练目标？",
            options = listOf(ClarifyOption("o1", "增肌"), ClarifyOption("o2", "减脂")),
        ),
        ClarifyQuestion(
            id = "q2",
            question = "膝盖目前是什么状态？",
            multiSelect = true,
            options = listOf(ClarifyOption("o1", "已康复"), ClarifyOption("o2", "仍有疼痛")),
        ),
        ClarifyQuestion(
            id = "q3",
            question = "可用器械？",
            options = listOf(ClarifyOption("o1", "哑铃"), ClarifyOption("o2", "弹力带")),
        ),
    )
}
