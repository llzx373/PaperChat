package com.paperchat.feature.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.paperchat.AppContainer
import com.paperchat.data.library.LibraryDocumentEntity
import com.paperchat.data.library.LibraryImportFailure
import com.paperchat.data.library.LibraryRepository
import com.paperchat.data.library.LibraryRules
import com.paperchat.data.library.LibrarySaveResult
import com.paperchat.data.reader.ReaderArticle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 导入结果汇总；失败项行内展开，不弹窗。 */
data class LibraryImportReport(
    val added: Int = 0,
    val duplicates: List<String> = emptyList(),
    val failures: List<LibraryImportFailure> = emptyList(),
    val cancelled: Boolean = false,
) {
    val isEmpty: Boolean
        get() = added == 0 && duplicates.isEmpty() && failures.isEmpty() && !cancelled

    /** 一行摘要：「导入完成：成功 2、已存在 1、失败 1」。 */
    fun summary(): String {
        if (cancelled) return "已取消导入：本次新增的资料已移除"
        val parts = buildList {
            add("成功 $added")
            if (duplicates.isNotEmpty()) add("已存在 ${duplicates.size}")
            if (failures.isNotEmpty()) add("失败 ${failures.size}")
        }
        return "导入完成：${parts.joinToString("、")}"
    }
}

data class LibraryUiState(
    val documents: List<LibraryDocumentEntity> = emptyList(),
    /** 搜索结果；null 表示没有在搜索。 */
    val results: List<LibraryDocumentEntity>? = null,
    /** 预览时按 id 加载的完整资料（含正文），列表本身不带正文。 */
    val preview: LibraryDocumentEntity? = null,
    val query: String = "",
    val totalCount: Int = 0,
    val totalBytes: Long = 0,
    val importing: Boolean = false,
    val importDone: Int = 0,
    val importTotal: Int = 0,
    val report: LibraryImportReport? = null,
    val notice: String? = null,
) {
    val searching: Boolean get() = query.isNotBlank()

    val visible: List<LibraryDocumentEntity> get() = results ?: documents
}

/**
 * 资料架页面状态（R-06）。
 *
 * 搜索只按 `displayName` / `fileName`，防抖 250ms；列表与计数直接来自 Room 的 Flow，
 * 导入 / 重命名 / 删除后无需手动刷新。
 */
@OptIn(FlowPreview::class)
class LibraryViewModel(
    private val repository: LibraryRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(LibraryUiState())
    val state = _state.asStateFlow()

    private val query = MutableStateFlow("")
    private var importJob: Job? = null

    @Volatile
    private var cancelRequested = false

    init {
        viewModelScope.launch {
            repository.observeAll().collect { documents ->
                _state.update { it.copy(documents = documents) }
            }
        }
        viewModelScope.launch {
            combine(
                repository.observeCount(),
                repository.observeTotalBytes(),
            ) { count, bytes -> count to bytes }
                .collect { (count, bytes) ->
                    _state.update { it.copy(totalCount = count, totalBytes = bytes) }
                }
        }
        viewModelScope.launch {
            query
                .debounce { if (it.isBlank()) 0L else SEARCH_DEBOUNCE_MS }
                .distinctUntilChanged()
                .collectLatest { value ->
                    if (value.isBlank()) {
                        _state.update { it.copy(results = null) }
                    } else {
                        repository.search(value).collect { results ->
                            _state.update { it.copy(results = results) }
                        }
                    }
                }
        }
    }

    fun setQuery(value: String) {
        query.value = value
        _state.update { it.copy(query = value) }
    }

    fun clearQuery() = setQuery("")

    fun startImport(uris: List<Uri>) {
        if (uris.isEmpty()) return
        if (importJob?.isActive == true) return
        cancelRequested = false
        val total = minOf(uris.size, LibraryRules.MAX_IMPORT_FILES)
        _state.update {
            it.copy(
                importing = true,
                importDone = 0,
                importTotal = total,
                report = null,
                notice = null,
            )
        }
        importJob = viewModelScope.launch {
            val result = repository.import(
                uris = uris,
                onProgress = { done, count ->
                    _state.update { it.copy(importDone = done, importTotal = count) }
                },
                cancelled = { cancelRequested },
            )
            val report = LibraryImportReport(
                added = result.added.size,
                duplicates = result.duplicates,
                failures = result.failures,
                cancelled = result.cancelled,
            )
            _state.update {
                it.copy(
                    importing = false,
                    importDone = 0,
                    importTotal = 0,
                    report = report.takeUnless { r -> r.isEmpty },
                )
            }
        }
    }

    /** 取消导入：当前文件处理完后回滚本次新增的资料；确认对话框在页面里。 */
    fun cancelImport() {
        if (importJob?.isActive != true) return
        cancelRequested = true
        _state.update { it.copy(importing = false) }
    }

    fun dismissReport() {
        _state.update { it.copy(report = null) }
    }

    fun clearNotice() {
        _state.update { it.copy(notice = null) }
    }

    fun rename(id: String, displayName: String) {
        viewModelScope.launch {
            val ok = repository.rename(id, displayName)
            if (!ok) {
                _state.update { it.copy(notice = "显示名需要 1–${LibraryRules.MAX_DISPLAY_NAME_CHARS} 个字符") }
            }
        }
    }

    fun delete(id: String) {
        viewModelScope.launch {
            repository.delete(id)
            _state.update { if (it.preview?.id == id) it.copy(preview = null) else it }
        }
    }

    /** 预览时才加载完整正文，列表投影不带 extractedText。 */
    fun preview(id: String) {
        viewModelScope.launch {
            val document = repository.get(id)
            if (document == null) {
                _state.update { it.copy(notice = "资料已不存在") }
            } else {
                _state.update { it.copy(preview = document) }
            }
        }
    }

    fun dismissPreview() {
        _state.update { it.copy(preview = null) }
    }

    /**
     * R-15B：来源阅读页「存入资料架」。结果只回到阅读页行内提示，不切换页面；
     * 资料列表由 Room Flow 自动刷新。
     */
    fun saveReaderArticle(
        article: ReaderArticle,
        onResult: (LibrarySaveResult) -> Unit = {},
    ) {
        viewModelScope.launch {
            val result = try {
                repository.saveReaderPage(article)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                LibrarySaveResult.Failed(error.message ?: "保存资料失败")
            }
            onResult(result)
        }
    }

    companion object {
        private const val SEARCH_DEBOUNCE_MS = 250L

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { LibraryViewModel(container.libraryRepository) }
        }
    }
}
