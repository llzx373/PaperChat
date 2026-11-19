package com.paperchat.feature.chat

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * R-04：保存调度单测——防抖合并、串行写入、立即写与取消。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DraftSaverTest {

    @Test
    fun consecutiveInputsCollapseIntoOneWrite() = runTest {
        val writes = mutableListOf<String>()
        val saver = DraftSaver(scope = this, writer = { writes += it.text })

        saver.schedule("c1", "a", 0)
        advanceTimeBy(200)
        saver.schedule("c1", "ab", 0)
        advanceTimeBy(200)
        saver.schedule("c1", "abc", 0)
        advanceTimeBy(DraftRules.SAVE_DEBOUNCE_MS - 1)
        assertThat(writes).isEmpty()

        advanceUntilIdle()
        assertThat(writes).containsExactly("abc")
        assertThat(saver.latest?.text).isEqualTo("abc")
        assertThat(saver.latest?.conversationId).isEqualTo("c1")
    }

    @Test
    fun writesAreSerializedAndRunInOrder() = runTest {
        val writes = mutableListOf<String>()
        var active = 0
        var maxActive = 0
        val saver = DraftSaver(
            scope = this,
            writer = { snapshot ->
                active++
                maxActive = maxOf(maxActive, active)
                delay(100)
                writes += snapshot.text
                active--
            },
        )

        saver.flush("c1", "first", 0)
        saver.flush("c1", "second", 0)
        saver.flush("c1", "third", 0)
        advanceUntilIdle()

        assertThat(maxActive).isEqualTo(1)
        assertThat(writes).containsExactly("first", "second", "third").inOrder()
        assertThat(saver.latest?.text).isEqualTo("third")
    }

    @Test
    fun flushWritesWithoutWaitingForDebounce() = runTest {
        val writes = mutableListOf<String>()
        val saver = DraftSaver(
            scope = this,
            writer = { writes += it.text },
            debounceMs = 60_000,
        )

        saver.schedule("c1", "还在打字", 0)
        advanceTimeBy(100)
        saver.flush("c1", "切走前保存", 0)
        advanceUntilIdle()

        assertThat(writes).containsExactly("切走前保存")
    }

    @Test
    fun writeNowCompletesBeforeReturning() = runTest {
        val writes = mutableListOf<String>()
        val saver = DraftSaver(scope = this, writer = { writes += it.text })

        saver.writeNow("c1", "发送前落库", 0)

        assertThat(writes).containsExactly("发送前落库")
    }

    @Test
    fun cancelDropsPendingDebouncedWrite() = runTest {
        val writes = mutableListOf<String>()
        val saver = DraftSaver(scope = this, writer = { writes += it.text })

        saver.schedule("c1", "待写入", 0)
        advanceTimeBy(100)
        saver.cancel()
        advanceUntilIdle()

        assertThat(writes).isEmpty()
    }

    @Test
    fun missingConversationIdIsSkipped() = runTest {
        val writes = mutableListOf<String>()
        val saver = DraftSaver(scope = this, writer = { writes += it.text })

        saver.schedule(null, "会话还没创建", 0)
        saver.flush(null, "会话还没创建", 0)
        advanceUntilIdle()

        assertThat(writes).isEmpty()
        assertThat(saver.latest).isNull()
    }

    @Test
    fun newerSnapshotWinsOverPendingDebounce() = runTest {
        val writes = mutableListOf<String>()
        val saver = DraftSaver(scope = this, writer = { writes += it.text })

        saver.schedule("c1", "旧文本", 0)
        advanceTimeBy(DraftRules.SAVE_DEBOUNCE_MS + 10)
        saver.schedule("c1", "新文本", 0)
        advanceUntilIdle()

        assertThat(writes).containsExactly("旧文本", "新文本").inOrder()
    }

    @Test
    fun attachmentCountIsCarriedToWriter() = runTest {
        val snapshots = mutableListOf<DraftSaver.DraftSnapshot>()
        val saver = DraftSaver(scope = this, writer = { snapshots += it })

        saver.writeNow("c1", "", 2)

        assertThat(snapshots).hasSize(1)
        assertThat(snapshots.single().text).isEmpty()
        assertThat(snapshots.single().attachmentCount).isEqualTo(2)
    }
}
