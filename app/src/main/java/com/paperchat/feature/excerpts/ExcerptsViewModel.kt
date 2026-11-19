package com.paperchat.feature.excerpts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.paperchat.AppContainer
import com.paperchat.data.ExcerptDates
import com.paperchat.data.ExcerptExport
import com.paperchat.data.ExcerptRepository
import com.paperchat.data.ExcerptWithSource
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.ZoneId

data class ExcerptItem(
    val id: String,
    val text: String,
    val note: String?,
    val conversationId: String?,
    val messageId: String?,
    val sourceTitle: String,
    val createdAt: Long,
    val sourceValid: Boolean,
)

data class ExcerptSection(
    val label: String,
    val items: List<ExcerptItem>,
)

data class ExcerptsUiState(
    val query: String = "",
    val totalCount: Int = 0,
    val sections: List<ExcerptSection> = emptyList(),
    val searching: Boolean = false,
    val loading: Boolean = true,
    val notice: String? = null,
) {
    val hitCount: Int get() = sections.sumOf { it.items.size }
}

/**
 * 摘抄本页面的状态：列表、搜索（250ms 防抖 + 序号丢弃过期结果）、批注、删除与导出。
 *
 * 摘抄与来源是否有效都来自 Room Flow，页面打开期间其它入口删除会话会让列表自动刷新。
 */
class ExcerptsViewModel(
    private val repository: ExcerptRepository,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: ZoneId = ZoneId.systemDefault(),
) : ViewModel() {
    private val _state = MutableStateFlow(ExcerptsUiState())
    val state = _state.asStateFlow()

    private var allItems: List<ExcerptItem> = emptyList()
    private var searchItems: List<ExcerptItem>? = null
    private var searchJob: Job? = null
    private var searchSequence = 0

    init {
        viewModelScope.launch {
            repository.observeCount().collect { count ->
                _state.update { it.copy(totalCount = count) }
            }
        }
        viewModelScope.launch {
            repository.observeExcerpts().collect { rows ->
                allItems = rows.map { it.toItem() }
                publish()
            }
        }
    }

    fun setQuery(query: String) {
        _state.update { it.copy(query = query) }
        searchJob?.cancel()
        searchSequence++
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            searchItems = null
            _state.update { it.copy(searching = false) }
            publish()
            return
        }
        val sequence = searchSequence
        _state.update { it.copy(searching = true) }
        searchJob = viewModelScope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            val results = runCatching { repository.search(trimmed) }.getOrDefault(emptyList())
            if (sequence != searchSequence) return@launch
            searchItems = results.map { it.toItem() }
            _state.update { it.copy(searching = false) }
            publish()
        }
    }

    fun clearQuery() = setQuery("")

    fun updateNote(id: String, note: String?) {
        viewModelScope.launch {
            runCatching { repository.updateNote(id, note) }
                .onFailure { showNotice("批注保存失败") }
        }
    }

    fun delete(id: String) {
        viewModelScope.launch {
            runCatching { repository.delete(id) }
                .onFailure { showNotice("删除失败，请重试") }
        }
    }

    fun clearAll() {
        viewModelScope.launch {
            runCatching { repository.deleteAll() }
                .onFailure { showNotice("清空失败，请重试") }
        }
    }

    /** 导出内容在后台生成；失败时回调 null，由页面显示行内错误。 */
    fun buildExport(onReady: (ExcerptExport?) -> Unit) {
        viewModelScope.launch {
            onReady(runCatching { repository.buildExport() }.getOrNull())
        }
    }

    fun clearNotice() {
        _state.update { it.copy(notice = null) }
    }

    private fun showNotice(message: String) {
        _state.update { it.copy(notice = message) }
    }

    private fun publish() {
        val items = searchItems ?: allItems
        val now = clock()
        _state.update { it.copy(sections = sectionsOf(items, now), loading = false) }
    }

    private fun sectionsOf(items: List<ExcerptItem>, now: Long): List<ExcerptSection> {
        val sections = mutableListOf<ExcerptSection>()
        var currentKey: String? = null
        var currentLabel = ""
        var current = mutableListOf<ExcerptItem>()
        items.forEach { item ->
            val key = ExcerptDates.dayKey(item.createdAt, zone)
            if (key != currentKey) {
                if (currentKey != null) sections += ExcerptSection(currentLabel, current)
                currentKey = key
                currentLabel = ExcerptDates.dayLabel(item.createdAt, now, zone)
                current = mutableListOf()
            }
            current += item
        }
        if (currentKey != null) sections += ExcerptSection(currentLabel, current)
        return sections
    }

    companion object {
        private const val SEARCH_DEBOUNCE_MS = 250L

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { ExcerptsViewModel(container.excerptRepository) }
        }
    }
}

private fun ExcerptWithSource.toItem(): ExcerptItem = ExcerptItem(
    id = excerpt.id,
    text = excerpt.text,
    note = excerpt.note,
    conversationId = excerpt.conversationId,
    messageId = excerpt.messageId,
    sourceTitle = excerpt.sourceTitle,
    createdAt = excerpt.createdAt,
    sourceValid = sourceValid,
)
