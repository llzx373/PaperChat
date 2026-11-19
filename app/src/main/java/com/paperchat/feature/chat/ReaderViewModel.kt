package com.paperchat.feature.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.paperchat.AppContainer
import com.paperchat.data.reader.ReaderLoad
import com.paperchat.data.reader.ReaderPage
import com.paperchat.data.reader.ReaderRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 阅读页的三态：加载中、有正文、失败。 */
sealed interface ReaderStatus {
    data object Loading : ReaderStatus

    data class Content(
        val page: ReaderPage,
        val fromCache: Boolean,
        val stale: Boolean,
    ) : ReaderStatus

    data class Error(val reason: String, val canRetry: Boolean = true) : ReaderStatus
}

data class ReaderUiState(
    val url: String = "",
    val title: String = "",
    val domain: String = "",
    val status: ReaderStatus = ReaderStatus.Loading,
    val notice: String? = null,
    val refreshing: Boolean = false,
)

/**
 * R-07：来源阅读页的状态持有者。
 *
 * 抓取在 [ReaderRepository] 的 IO 上下文里跑；页面离开（返回、切页、进程回收）时
 * [cancel] 终止本次加载，已经写入缓存的内容保留。重试与刷新各自换一个新的请求序号，
 * 旧响应不会覆盖新状态。
 */
class ReaderViewModel(
    private val repository: ReaderRepository,
    private val noticeShown: () -> Boolean = { true },
    private val markNoticeShown: () -> Unit = {},
) : ViewModel() {

    private val _state = MutableStateFlow(ReaderUiState())
    val state = _state.asStateFlow()

    private var loadJob: Job? = null
    private var requestSeq = 0

    /** 打开阅读页；同一 URL 重进时不重复抓取（缓存或已有正文直接显示）。 */
    fun open(url: String, title: String?, domain: String?) {
        val key = url.trim()
        val previous = _state.value
        val sameUrl = key == previous.url
        val samePage = sameUrl &&
            previous.status !is ReaderStatus.Error &&
            previous.status !is ReaderStatus.Loading
        _state.update {
            it.copy(
                url = key,
                title = title?.trim().orEmpty(),
                domain = domain?.trim().orEmpty(),
                // 换了一条来源时立刻回加载态，不会短暂显示上一条的正文。
                status = if (sameUrl) it.status else ReaderStatus.Loading,
            )
        }
        if (!noticeShown()) {
            markNoticeShown()
            _state.update { it.copy(notice = NETWORK_NOTICE) }
        }
        if (samePage) return
        load(forceRefresh = false)
    }

    fun retry() = load(forceRefresh = false)

    fun refresh() = load(forceRefresh = true)

    /** 阅读页自己的行内提示（复制链接、摘抄结果等）。 */
    fun showNotice(text: String?) {
        _state.update { it.copy(notice = text) }
    }

    fun consumeNotice() {
        _state.update { it.copy(notice = null) }
    }

    /** 返回上一页时调用：取消抓取，保留已写入的缓存。 */
    fun cancel() {
        loadJob?.cancel()
        loadJob = null
    }

    private fun load(forceRefresh: Boolean) {
        val url = _state.value.url
        if (url.isBlank()) {
            _state.update { it.copy(status = ReaderStatus.Error("链接无效，无法在应用内读取")) }
            return
        }
        loadJob?.cancel()
        val seq = ++requestSeq
        loadJob = viewModelScope.launch {
            val current = _state.value.status
            val keepContent = current is ReaderStatus.Content
            _state.update {
                it.copy(
                    status = if (keepContent && forceRefresh) it.status else ReaderStatus.Loading,
                    refreshing = keepContent && forceRefresh,
                    notice = if (keepContent && forceRefresh) REFRESHING_NOTICE else it.notice,
                )
            }
            val result = repository.load(
                url = url,
                fallbackTitle = _state.value.title.ifBlank { null },
                forceRefresh = forceRefresh,
            )
            if (seq != requestSeq) return@launch
            _state.update { state ->
                when (result) {
                    is ReaderLoad.Success -> state.copy(
                        status = ReaderStatus.Content(
                            page = result.page,
                            fromCache = result.fromCache,
                            stale = result.stale,
                        ),
                        // 「正在刷新…」在拿到结果后让位给成功 / 失败提示；其他行内提示保持不动。
                        notice = result.warning
                            ?: state.notice.takeIf { it != REFRESHING_NOTICE },
                        refreshing = false,
                    )

                    is ReaderLoad.Failure -> if (state.status is ReaderStatus.Content) {
                        state.copy(
                            notice = "刷新失败，仍显示上次内容",
                            refreshing = false,
                        )
                    } else {
                        state.copy(
                            status = ReaderStatus.Error(result.reason),
                            refreshing = false,
                        )
                    }
                }
            }
        }
    }

    companion object {
        const val NETWORK_NOTICE = "将联网读取该页面"
        const val REFRESHING_NOTICE = "正在刷新…"

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                ReaderViewModel(
                    repository = container.readerRepository,
                    noticeShown = { container.settingsStore.readerNetworkNoticeShown },
                    markNoticeShown = { container.settingsStore.readerNetworkNoticeShown = true },
                )
            }
        }
    }
}
