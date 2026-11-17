package com.paperchat.data.usage

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ConversationUsageTest {

    @Test
    fun messageSpeedUsesReportedDuration() {
        val usage = MessageUsageRow(
            messageId = "m1",
            inputTokens = 120,
            outputTokens = 200,
            totalTokens = 320,
            requestCount = 1,
            unreportedCount = 0,
            reportedDurationMs = 4_000,
        ).toMessageUsage()

        assertThat(usage.tokensPerSecond).isNotNull()
        assertThat(usage.tokensPerSecond!!).isWithin(0.001).of(50.0)
        assertThat(usage.hasSpeed).isTrue()
        assertThat(usage.fullyUnreported).isFalse()
    }

    @Test
    fun shortOrMissingDurationHasNoSpeed() {
        val short = MessageUsageRow(
            messageId = "m1",
            inputTokens = 10,
            outputTokens = 5,
            totalTokens = 15,
            requestCount = 1,
            unreportedCount = 0,
            reportedDurationMs = 50,
        ).toMessageUsage()
        val unknown = short.copy(tokensPerSecond = null)

        assertThat(short.tokensPerSecond).isNull()
        assertThat(unknown.hasSpeed).isFalse()
    }

    @Test
    fun allUnreportedRequestsAreMarked() {
        val usage = MessageUsageRow(
            messageId = "m1",
            inputTokens = 0,
            outputTokens = 0,
            totalTokens = 0,
            requestCount = 2,
            unreportedCount = 2,
            reportedDurationMs = 0,
        ).toMessageUsage()

        assertThat(usage.fullyUnreported).isTrue()
        assertThat(usage.tokensPerSecond).isNull()
    }

    @Test
    fun conversationUsageMergesContinueIntoChat() {
        val rows = listOf(
            UsageKindRow(
                requestKind = UsageKind.CHAT,
                requestCount = 2,
                completedCount = 2,
                failedCount = 0,
                stoppedCount = 0,
                inputTokens = 100,
                outputTokens = 50,
                totalTokens = 150,
                unreportedCount = 0,
            ),
            UsageKindRow(
                requestKind = UsageKind.CONTINUE,
                requestCount = 1,
                completedCount = 1,
                failedCount = 0,
                stoppedCount = 0,
                inputTokens = 30,
                outputTokens = 10,
                totalTokens = 40,
                unreportedCount = 0,
            ),
            UsageKindRow(
                requestKind = UsageKind.COMPACT,
                requestCount = 1,
                completedCount = 1,
                failedCount = 0,
                stoppedCount = 0,
                inputTokens = 20,
                outputTokens = 5,
                totalTokens = 25,
                unreportedCount = 0,
            ),
            UsageKindRow(
                requestKind = UsageKind.CLARIFY,
                requestCount = 1,
                completedCount = 0,
                failedCount = 0,
                stoppedCount = 1,
                inputTokens = 10,
                outputTokens = 0,
                totalTokens = 10,
                unreportedCount = 0,
            ),
        )

        val usage = ConversationUsage.from(rows)

        assertThat(usage.total.requestCount).isEqualTo(5)
        assertThat(usage.total.totalTokens).isEqualTo(225L)
        assertThat(usage.total.stoppedCount).isEqualTo(1)
        assertThat(usage.summaryFor(UsageKind.CHAT)?.requestCount).isEqualTo(3)
        assertThat(usage.summaryFor(UsageKind.CHAT)?.totalTokens).isEqualTo(190L)
        assertThat(usage.summaryFor(UsageKind.COMPACT)?.totalTokens).isEqualTo(25L)
        assertThat(usage.summaryFor(UsageKind.CLARIFY)?.totalTokens).isEqualTo(10L)
    }
}
