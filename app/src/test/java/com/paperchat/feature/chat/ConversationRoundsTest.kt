package com.paperchat.feature.chat

import com.google.common.truth.Truth.assertThat
import com.paperchat.data.MessageEntity
import com.paperchat.data.MessageRole
import org.junit.Test

/**
 * R-16 纯逻辑单测：分轮、首行标题、下标映射、跳转方式。
 */
class ConversationRoundsTest {

    private fun user(id: String, content: String) = MessageEntity(
        id = id,
        conversationId = "conversation",
        role = MessageRole.USER,
        content = content,
        createdAt = 0L,
    )

    private fun assistant(id: String, content: String) = MessageEntity(
        id = id,
        conversationId = "conversation",
        role = MessageRole.ASSISTANT,
        content = content,
        createdAt = 1L,
    )

    // ---- 分轮 ----

    @Test
    fun emptyMessagesProduceNoRounds() {
        assertThat(chatRounds(emptyList(), null)).isEmpty()
    }

    @Test
    fun eachUserMessageStartsARound() {
        val messages = listOf(
            user("u1", "第一个问题"),
            assistant("a1", "第一个回答"),
            user("u2", "第二个问题"),
            assistant("a2", "第二个回答"),
        )
        val rounds = chatRounds(messages, null)
        assertThat(rounds.map { it.userMessageId }).containsExactly("u1", "u2").inOrder()
        assertThat(rounds.map { it.index }).containsExactly(0, 1).inOrder()
        assertThat(rounds.map { it.label }).containsExactly("第一个问题", "第二个问题").inOrder()
    }

    @Test
    fun trailingAssistantMessageJoinsCurrentRound() {
        val messages = listOf(
            user("u1", "问题"),
            assistant("a1", "回答一"),
            assistant("a2", "回答二"),
        )
        assertThat(chatRounds(messages, null)).hasSize(1)
    }

    @Test
    fun assistantBeforeFirstUserMessageIsIgnored() {
        val messages = listOf(
            assistant("a0", "续写出来的回答"),
            user("u1", "问题"),
        )
        val rounds = chatRounds(messages, null)
        assertThat(rounds).hasSize(1)
        assertThat(rounds.first().userMessageId).isEqualTo("u1")
    }

    @Test
    fun streamingAssistantMarksItsRound() {
        val messages = listOf(
            user("u1", "问题一"),
            assistant("a1", "回答一"),
            user("u2", "问题二"),
            assistant("a2", ""),
        )
        val rounds = chatRounds(messages, streamingMessageId = "a2")
        assertThat(rounds.map { it.isStreaming }).containsExactly(false, true).inOrder()
    }

    @Test
    fun streamingUserIdDoesNotMarkAnyRound() {
        val messages = listOf(user("u1", "问题"), assistant("a1", "回答"))
        val rounds = chatRounds(messages, streamingMessageId = "u1")
        assertThat(rounds.single().isStreaming).isFalse()
    }

    @Test
    fun blankUserMessageFallsBackToAttachmentLabel() {
        val rounds = chatRounds(listOf(user("u1", "   \n  ")), null)
        assertThat(rounds.single().label).isEqualTo("附件")
    }

    // ---- 首行标题 ----

    @Test
    fun labelTakesFirstNonBlankLineOnly() {
        assertThat(roundLabel("第一行\n第二行")).isEqualTo("第一行")
        assertThat(roundLabel("\n\n  第一行  \n第二行")).isEqualTo("第一行")
    }

    @Test
    fun labelStripsMarkdownPreamble() {
        assertThat(roundLabel("## 标题")).isEqualTo("标题")
        assertThat(roundLabel("> 引用")).isEqualTo("引用")
        assertThat(roundLabel("- 列表项")).isEqualTo("列表项")
        assertThat(roundLabel("**加粗**与*斜体*")).isEqualTo("加粗与斜体")
    }

    @Test
    fun labelReplacesCodeFenceWithCodeWord() {
        assertThat(roundLabel("```kotlin\nval x = 1\n```")).isEqualTo("代码")
    }

    @Test
    fun labelKeepsLinkTextButDropsUrl() {
        assertThat(roundLabel("见 [文档](https://example.com)")).isEqualTo("见 文档")
    }

    @Test
    fun labelTruncatesWithEllipsis() {
        val long = "一二三四五六七八九十".repeat(6)
        val label = roundLabel(long)
        assertThat(label.length).isEqualTo(ROUND_LABEL_MAX_LENGTH)
        assertThat(label).endsWith("…")
    }

    @Test
    fun truncationDoesNotSplitSurrogatePairs() {
        // 20 个 emoji 之后接正文：在第 40 个 char 处截断时会切到代理对中间。
        val text = "🙂".repeat(30)
        val label = truncateLabel(text, 40)
        assertThat(label.last().isHighSurrogate()).isFalse()
        assertThat(label).endsWith("…")
    }

    // ---- 下标映射 ----

    @Test
    fun roundIndexMapsMessageToOwningRound() {
        val messages = listOf(
            user("u1", "一"),
            assistant("a1", "答一"),
            assistant("a1b", "答一续"),
            user("u2", "二"),
            assistant("a2", "答二"),
        )
        val rounds = chatRounds(messages, null)
        val ids = messages.map { it.id }
        assertThat(roundIndexAtMessage(rounds, ids, 0)).isEqualTo(0)
        assertThat(roundIndexAtMessage(rounds, ids, 1)).isEqualTo(0)
        assertThat(roundIndexAtMessage(rounds, ids, 2)).isEqualTo(0)
        assertThat(roundIndexAtMessage(rounds, ids, 3)).isEqualTo(1)
        assertThat(roundIndexAtMessage(rounds, ids, 4)).isEqualTo(1)
    }

    @Test
    fun roundIndexBeyondLastMessageClampsToLastRound() {
        val messages = listOf(user("u1", "一"), user("u2", "二"))
        val rounds = chatRounds(messages, null)
        assertThat(roundIndexAtMessage(rounds, messages.map { it.id }, 99)).isEqualTo(1)
    }

    @Test
    fun roundIndexRejectsNegativeOffset() {
        val messages = listOf(user("u1", "一"))
        val rounds = chatRounds(messages, null)
        assertThat(roundIndexAtMessage(rounds, messages.map { it.id }, -1)).isNull()
    }

    @Test
    fun currentRoundFallsBackToLastWhenBelowBody() {
        val messages = listOf(user("u1", "一"), user("u2", "二"))
        val rounds = chatRounds(messages, null)
        assertThat(
            currentRoundIndex(rounds, messages.map { it.id }, Int.MAX_VALUE),
        ).isEqualTo(1)
    }

    @Test
    fun currentRoundIsMinusOneWithoutRounds() {
        assertThat(currentRoundIndex(emptyList(), emptyList(), 0)).isEqualTo(-1)
    }

    @Test
    fun viewportOnListHeaderCountsAsFirstRound() {
        // 视口停在「加载更早」那一行时偏移是负数：读者看的是开头，应算第一轮。
        val messages = listOf(user("u1", "一"), user("u2", "二"), user("u3", "三"))
        val rounds = chatRounds(messages, null)
        assertThat(currentRoundIndex(rounds, messages.map { it.id }, -1)).isEqualTo(0)
        assertThat(currentRoundIndex(rounds, messages.map { it.id }, -5)).isEqualTo(0)
    }

    @Test
    fun labelKeepsLeadingNumbersThatAreNotListMarkers() {
        // 「2026 年…」「3 个方法」开头的数字属于正文，不能被当成有序列表序号吃掉。
        assertThat(roundLabel("2026 年的计划是什么")).isEqualTo("2026 年的计划是什么")
        assertThat(roundLabel("3 个方法哪个更好")).isEqualTo("3 个方法哪个更好")
        assertThat(roundLabel("1. 第一步")).isEqualTo("第一步")
    }

    @Test
    fun labelStripsNestedPrefixes() {
        assertThat(roundLabel("> - **重点**")).isEqualTo("重点")
        assertThat(roundLabel("### 三级标题")).isEqualTo("三级标题")
    }

    // ---- 跳转方式 ----

    @Test
    fun nearbyRoundKeepsAnimation() {
        assertThat(shouldSmoothScroll(from = 0, to = ROUND_SMOOTH_SCROLL_MAX)).isTrue()
    }

    @Test
    fun distantRoundTeleports() {
        assertThat(shouldSmoothScroll(from = 0, to = ROUND_SMOOTH_SCROLL_MAX + 1)).isFalse()
    }

    @Test
    fun unknownCurrentRoundTeleports() {
        assertThat(shouldSmoothScroll(from = -1, to = 3)).isFalse()
    }

    // ---- 刻度布局 ----

    private fun layout(
        roundCount: Int,
        heightPx: Float = 1000f,
        tickPx: Float = 3f,
        gapMinPx: Float = 3f,
        gapMaxPx: Float = 8f,
    ) = tickLayout(roundCount, heightPx, tickPx, gapMinPx, gapMaxPx)

    @Test
    fun fewRoundsUseMaximumGap() {
        val result = layout(roundCount = 6)
        assertThat(result.stride).isEqualTo(1)
        assertThat(result.gapPx).isEqualTo(8f)
        assertThat(result.drawnCount).isEqualTo(6)
    }

    @Test
    fun manyRoundsCompressGapToFit() {
        // 50 轮在 1000px 里放得下：间距被压到最小附近，但每轮仍是一根。
        val result = layout(roundCount = 50)
        assertThat(result.drawnCount).isEqualTo(50)
        assertThat(result.gapPx).isAtLeast(3f)
        assertThat(result.gapPx).isAtMost(8f)
        val total = (result.drawnCount - 1) * (3f + result.gapPx) + 3f
        assertThat(total).isAtMost(1000f)
    }

    @Test
    fun extremeRoundCountMergesTicksInsteadOfOverflowing() {
        val result = layout(roundCount = 1000)
        assertThat(result.stride).isGreaterThan(1)
        val total = (result.drawnCount - 1) * (3f + result.gapPx) + 3f
        // 允许浮点误差：刚好填满是正确结果，不能因 1e-4 的累计误差判失败。
        assertThat(total).isAtMost(1000f + 0.01f)
    }

    @Test
    fun singleRoundStaysInsideStrip() {
        val result = layout(roundCount = 1)
        assertThat(result.drawnCount).isEqualTo(1)
        assertThat(result.stride).isEqualTo(1)
    }

    @Test
    fun zeroRoundsDrawsNothing() {
        assertThat(layout(roundCount = 0).drawnCount).isEqualTo(0)
    }

    @Test
    fun everyPossibleRoundCountFitsAvailableHeight() {
        // 刻度带在任何轮数下都不能溢出——这是看不到界面时最需要保证的不变量。
        listOf(100f, 480f, 1000f, 2400f).forEach { height ->
            listOf(6, 7, 20, 50, 89, 90, 200, 1000).forEach { count ->
                val result = layout(roundCount = count, heightPx = height)
                val total = (result.drawnCount - 1) * (3f + result.gapPx) + 3f
                assertThat(total).isAtMost(height + 0.01f)
                assertThat(result.gapPx).isAtLeast(3f)
                assertThat(result.drawnCount).isAtMost(count)
            }
        }
    }

    @Test
    fun mergedTicksKeepCurrentRoundOnItsOwnSlot() {
        // 合并时当前轮的槽位必须落在已绘制范围内，否则会画到刻度带之外。
        val result = layout(roundCount = 1000)
        val currentIndex = 999
        val slot = currentIndex / result.stride
        assertThat(slot).isLessThan(result.drawnCount)
    }
}
