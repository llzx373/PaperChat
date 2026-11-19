package com.paperchat.feature.chat

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 草稿文本保存调度（R-04）。
 *
 * - 防抖：连续输入只在最后一次之后 [debounceMs] 才写一次，后一次覆盖前一次。
 * - 串行：所有写入经过同一把 [Mutex]，不会出现旧快照覆盖新快照。
 * - 立即写：[flush] 不等防抖（切换会话、新建会话、发送、ON_STOP、离开页面）。
 *
 * 调用方只需要给出快照；会话 ID 为空（会话还没创建）时直接跳过，由创建后的补写负责。
 */
internal class DraftSaver(
    private val scope: CoroutineScope,
    private val writer: suspend (DraftSnapshot) -> Unit,
    private val debounceMs: Long = DraftRules.SAVE_DEBOUNCE_MS,
    private val now: () -> Long = System::currentTimeMillis,
) {
    data class DraftSnapshot(
        val conversationId: String,
        val text: String,
        val attachmentCount: Int,
        val updatedAt: Long,
    )

    private val mutex = Mutex()
    private var pendingJob: Job? = null
    private var pendingWriting = false
    private var lastSnapshot: DraftSnapshot? = null

    /** 最近一次交给写入器的快照；测试与断言用，不做状态来源。 */
    val latest: DraftSnapshot?
        get() = lastSnapshot

    /** 防抖保存；连续调用合并成一次写入。 */
    fun schedule(conversationId: String?, text: String, attachmentCount: Int) {
        if (conversationId == null) return
        val snapshot = DraftSnapshot(conversationId, text, attachmentCount, now())
        lastSnapshot = snapshot
        val previous = pendingJob
        pendingJob = scope.launch {
            delay(debounceMs)
            pendingWriting = true
            try {
                write(snapshot)
            } finally {
                pendingWriting = false
            }
        }
        // 上一任务已经进入写入时不要取消，否则写入会被打断；它会在新任务之前完成，
        // 由 Mutex 保证顺序，最终落库的仍是新快照。
        if (!pendingWriting) previous?.cancel()
    }

    /** 立即保存一次（不等防抖），用于切换会话 / 发送 / ON_STOP / 离开页面。 */
    fun flush(conversationId: String?, text: String, attachmentCount: Int) {
        if (conversationId == null) return
        val snapshot = DraftSnapshot(conversationId, text, attachmentCount, now())
        lastSnapshot = snapshot
        if (!pendingWriting) {
            pendingJob?.cancel()
            pendingJob = null
        }
        scope.launch { write(snapshot) }
    }

    /**
     * 立即写入一次，调用方自己等待完成（发送前落库、失败后重写）。
     *
     * 与 [schedule] / [flush] 共用同一把 [Mutex]，因此不会与防抖写入乱序。
     */
    suspend fun writeNow(conversationId: String, text: String, attachmentCount: Int) {
        val snapshot = DraftSnapshot(conversationId, text, attachmentCount, now())
        lastSnapshot = snapshot
        write(snapshot)
    }

    /** 放弃尚未到期的防抖写入（删除会话、清空全部、发送成功清理时使用）。 */
    fun cancel() {
        if (!pendingWriting) pendingJob?.cancel()
        pendingJob = null
    }

    private suspend fun write(snapshot: DraftSnapshot) {
        mutex.withLock { writer(snapshot) }
    }
}
