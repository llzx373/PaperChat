package com.paperchat.feature.chat

import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.paperchat.AppContainer
import com.paperchat.data.pdf.PdfAskAction
import com.paperchat.data.pdf.PdfAskPayload
import com.paperchat.data.pdf.PdfDocumentException
import com.paperchat.data.pdf.PdfDocumentSource
import com.paperchat.data.pdf.PdfOutlineEntry
import com.paperchat.data.pdf.PdfOutlineRules
import com.paperchat.data.pdf.PdfPageMetrics
import com.paperchat.data.pdf.PdfPageRenderer
import com.paperchat.data.pdf.PdfPageTextCache
import com.paperchat.data.pdf.PdfPageTextReader
import com.paperchat.data.pdf.PdfPagePreferences
import com.paperchat.data.pdf.PdfReaderRules
import com.paperchat.data.pdf.PdfReaderSource
import com.paperchat.data.pdf.PdfSearchIndex
import com.paperchat.data.pdf.PdfSearchResult
import com.paperchat.data.pdf.PdfSearchRules
import com.paperchat.data.pdf.PdfSearchScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** 阅读页三态：正在打开、已就绪（当前页 + 总页数）、失败（具体原因）。 */
sealed interface PdfReaderStatus {
    data object Opening : PdfReaderStatus

    data class Ready(val pageIndex: Int, val pageCount: Int) : PdfReaderStatus

    data class Error(val reason: String, val fileMissing: Boolean) : PdfReaderStatus
}

/** 本页文字弹层的四态。 */
sealed interface PdfPageTextState {
    data object Loading : PdfPageTextState

    data class Content(val text: String, val truncated: Boolean) : PdfPageTextState

    data object Empty : PdfPageTextState

    data class Failed(val reason: String) : PdfPageTextState
}

data class PdfPageTextSheet(
    val pageIndex: Int,
    val state: PdfPageTextState,
)

/** R-15C：查找弹层的状态。 */
data class PdfSearchUiState(
    val query: String = "",
    val scope: PdfSearchScope = PdfSearchScope.DOCUMENT,
    val running: Boolean = false,
    val scannedPages: Int = 0,
    val totalPages: Int = 0,
    val results: List<PdfSearchResult> = emptyList(),
    val pagesWithoutText: Int = 0,
    val failedPages: Int = 0,
    val note: String? = null,
    val error: String? = null,
)

data class PdfReaderUiState(
    val sourceKey: String = "",
    val title: String = "",
    val status: PdfReaderStatus = PdfReaderStatus.Opening,
    /** 当前显示的页面位图；翻页时保留上一页直到新页渲染完成，避免闪白。 */
    val image: Bitmap? = null,
    val imagePageIndex: Int = -1,
    val sheet: PdfPageTextSheet? = null,
    val notice: String? = null,
    val filePath: String? = null,
    val outline: List<PdfOutlineEntry> = emptyList(),
    val outlineLoaded: Boolean = false,
    val search: PdfSearchUiState? = null,
) {
    val ready: PdfReaderStatus.Ready? get() = status as? PdfReaderStatus.Ready

    val pageIndex: Int get() = ready?.pageIndex ?: imagePageIndex.coerceAtLeast(0)

    val pageCount: Int get() = ready?.pageCount ?: 0

    val pageNumber: Int get() = pageIndex + 1
}

/**
 * R-13：PDF 阅读页的状态持有者。
 *
 * 渲染与文本提取各自跑在单线程 IO 上下文中；`PdfRenderer` 与 `PDFBox` 的实例只在
 * 对应线程使用，关闭时再各自加锁。翻页用递增序号丢弃过期渲染，文本提取可取消；
 * 离开页面时关闭原生资源、清空位图缓存，并把最后页码立即写入 SharedPreferences。
 */
class PdfReaderViewModel(
    context: Context,
    private val preferences: PdfPagePreferences,
) : ViewModel() {

    private val appContext = context.applicationContext
    private val rendererDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val textDispatcher = Dispatchers.IO.limitedParallelism(1)

    private val _state = MutableStateFlow(PdfReaderUiState())
    val state = _state.asStateFlow()

    private val bitmapCache = object : LruCache<Int, Bitmap>(PdfPageMetrics.cacheBudgetBytes()) {
        override fun sizeOf(key: Int, value: Bitmap): Int = value.byteCount
    }
    private val textCache = PdfPageTextCache()

    private var renderer: PdfPageRenderer? = null
    private var textReader: PdfPageTextReader? = null
    private var document: PdfDocumentSource? = null
    private var openedSourceKey: String? = null

    private var openJob: Job? = null
    private var renderJob: Job? = null
    private var textJob: Job? = null
    private var pageSaveJob: Job? = null
    private var outlineJob: Job? = null
    private var searchJob: Job? = null
    private var searchSeq = 0
    private val searchIndex = PdfSearchIndex()
    private var renderSeq = 0
    private var viewportWidthDp = 0f
    private var lastRenderedWidthPx = 0

    /**
     * 打开一个来源。同一来源且渲染器仍在时直接复用（旋转 / 重进不重新打开文件）；
     * 否则清掉上一份资源，按 [resolve] 找到本地文件后打开渲染器。
     *
     * [resolve] 由调用方注入（附件走 `AttachmentEntity.localPath`，资料走
     * `LibraryDocumentEntity.storedPath`），找不到文件时进入错误态。
     */
    fun open(
        source: PdfReaderSource,
        resolve: suspend (PdfReaderSource) -> PdfDocumentSource?,
    ) {
        if (source.sourceKey == openedSourceKey && renderer != null) {
            val status = _state.value.status
            if (status is PdfReaderStatus.Ready || status is PdfReaderStatus.Opening) return
        }
        cancelJobs()
        closeResources()
        openedSourceKey = source.sourceKey
        document = null
        viewportWidthDp = 0f
        lastRenderedWidthPx = 0
        bitmapCache.evictAll()
        textCache.clear()
        searchIndex.clear()
        _state.value = PdfReaderUiState(
            sourceKey = source.sourceKey,
            status = PdfReaderStatus.Opening,
        )

        openJob = viewModelScope.launch {
            val resolved = try {
                resolve(source)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                null
            }
            if (resolved == null) {
                fail(PdfPageRenderer.ERROR_MISSING, fileMissing = true)
                return@launch
            }
            document = resolved
            _state.update {
                it.copy(
                    title = resolved.displayName.trim().ifBlank { it.title },
                    filePath = resolved.file.absolutePath,
                )
            }
            openRenderer(resolved)
        }
    }

    private suspend fun openRenderer(resolved: PdfDocumentSource) {
        val opened = withContext(rendererDispatcher) {
            runCatching { PdfPageRenderer.open(resolved.file) }
        }
        val renderer = opened.getOrElse { error ->
            fail(
                reason = (error as? PdfDocumentException)?.reason
                    ?: error.message
                    ?: PdfPageRenderer.ERROR_CORRUPT,
                fileMissing = !resolved.file.isFile,
            )
            return
        }
        this.renderer = renderer
        val pageCount = withContext(rendererDispatcher) { renderer.pageCount }
        if (pageCount <= 0) {
            fail("PDF 没有页面", fileMissing = false)
            return
        }
        val pageNumber = preferences.resolvedPageNumber(resolved.sourceKey, pageCount)
        val pageIndex = PdfReaderRules.pageIndexOf(pageNumber, pageCount)
        _state.update {
            it.copy(status = PdfReaderStatus.Ready(pageIndex = pageIndex, pageCount = pageCount))
        }
        renderPage(pageIndex)
        loadOutline(resolved)
    }

    /**
     * R-15C：异步读取 PDF 自带大纲；失败或没有大纲时保持空列表，界面不显示入口。
     */
    private fun loadOutline(resolved: PdfDocumentSource) {
        outlineJob?.cancel()
        outlineJob = viewModelScope.launch {
            val entries = withContext(textDispatcher) {
                runCatching {
                    PdfOutlineRules.flatten(textReaderFor(resolved).outline())
                }.getOrDefault(emptyList())
            }
            _state.update { it.copy(outline = entries, outlineLoaded = true) }
        }
    }

    private fun fail(reason: String, fileMissing: Boolean) {
        closeResources()
        _state.update {
            it.copy(status = PdfReaderStatus.Error(reason = reason, fileMissing = fileMissing))
        }
    }

    /**
     * 翻到指定 0 基页；越界夹取，已就绪的同一页不重复渲染。
     *
     * 页码偏好只在渲染成功后写入（见 [renderPage]）；渲染失败时页码回退到仍然显示的那一页，
     * 避免出现「顶栏显示第 N 页、画的却是第 N-1 页」，也避免把打不开的页记成上次位置。
     */
    fun goToPage(pageIndex: Int) {
        val ready = _state.value.ready ?: return
        val target = pageIndex.coerceIn(0, ready.pageCount - 1)
        val shown = _state.value.imagePageIndex
        // 已经显示的就是这一页：不重复渲染；但上次渲染失败（图像不是这一页）时允许重试。
        if (target == ready.pageIndex && shown == target) return
        _state.update {
            it.copy(
                status = ready.copy(pageIndex = target),
                notice = null,
            )
        }
        renderPage(target)
    }

    fun nextPage() {
        val ready = _state.value.ready ?: return
        goToPage(PdfReaderRules.nextPageIndex(ready.pageIndex, ready.pageCount))
    }

    fun previousPage() {
        val ready = _state.value.ready ?: return
        goToPage(PdfReaderRules.previousPageIndex(ready.pageIndex, ready.pageCount))
    }

    /** 跳页输入：非法时返回 false，界面据此显示「请输入 1–M」。 */
    fun jumpTo(input: String): Boolean {
        val ready = _state.value.ready ?: return false
        return when (val result = PdfReaderRules.parseJump(input, ready.pageCount)) {
            is com.paperchat.data.pdf.PdfJumpResult.Jump -> {
                goToPage(result.pageNumber - 1)
                true
            }

            is com.paperchat.data.pdf.PdfJumpResult.Invalid -> {
                _state.update { it.copy(notice = result.message) }
                false
            }
        }
    }

    /** 跳页提示（非法输入等）由界面负责显示，这里只记录 / 清除。 */
    fun showNotice(text: String?) {
        _state.update { it.copy(notice = text) }
    }

    fun consumeNotice() {
        _state.update { it.copy(notice = null) }
    }

    /** Compose 测量到的可用宽度（dp）；宽度明显变化时按新宽度重渲染当前页。 */
    fun setViewportWidth(widthDp: Float) {
        if (widthDp <= 0f) return
        viewportWidthDp = widthDp
        val ready = _state.value.ready ?: return
        val px = targetWidthPx()
        if (lastRenderedWidthPx <= 0 || abs(px - lastRenderedWidthPx) <= lastRenderedWidthPx * 0.05f) {
            return
        }
        bitmapCache.evictAll()
        renderPage(ready.pageIndex)
    }

    private fun renderPage(index: Int) {
        val renderer = renderer ?: return
        val seq = ++renderSeq
        renderJob?.cancel()

        val cached = bitmapCache.get(index)
        if (cached != null) {
            applyImage(index, cached, seq)
            renderJob = viewModelScope.launch { prefetchNeighbours(index, seq) }
            return
        }

        renderJob = viewModelScope.launch {
            val widthPx = targetWidthPx()
            val rendered = withContext(rendererDispatcher) {
                runCatching { renderer.renderPage(index, widthPx) }.getOrNull()
            }
            if (seq != renderSeq) return@launch
            if (rendered == null) {
                val shown = _state.value.imagePageIndex
                if (shown < 0) {
                    // 还没有任何页面图可显示：进错误态，而不是让「正在打开 PDF…」转下去。
                    fail(reason = "第 ${index + 1} 页渲染失败", fileMissing = false)
                    return@launch
                }
                // 页码回退到仍然显示的那一页，避免「顶栏第 N 页、画面第 N-1 页」，
                // 也避免把打不开的页记成上次位置；再次点击该页会重新渲染。
                _state.update { current ->
                    val ready = current.ready
                    current.copy(
                        status = ready?.copy(
                            pageIndex = shown.coerceIn(0, ready.pageCount - 1),
                        ) ?: current.status,
                        notice = "第 ${index + 1} 页渲染失败",
                    )
                }
                return@launch
            }
            lastRenderedWidthPx = widthPx
            bitmapCache.put(index, rendered)
            trimBitmapCache(index)
            applyImage(index, rendered, seq)
            schedulePageSave(index)
            prefetchNeighbours(index, seq)
        }
    }

    private fun applyImage(index: Int, bitmap: Bitmap, seq: Int) {
        if (seq != renderSeq) return
        _state.update { current ->
            if (current.imagePageIndex == index && current.image === bitmap) {
                current
            } else {
                current.copy(image = bitmap, imagePageIndex = index)
            }
        }
    }

    /** 当前页前后各一页的预渲染；最多 3 张，失败静默忽略。 */
    private suspend fun prefetchNeighbours(index: Int, seq: Int) {
        val renderer = renderer ?: return
        val pageCount = _state.value.ready?.pageCount ?: return
        val widthPx = targetWidthPx()
        for (neighbour in listOf(index - 1, index + 1)) {
            if (seq != renderSeq) return
            if (neighbour < 0 || neighbour >= pageCount) continue
            if (bitmapCache.get(neighbour) != null) continue
            val bitmap = withContext(rendererDispatcher) {
                runCatching { renderer.renderPage(neighbour, widthPx) }.getOrNull()
            } ?: continue
            bitmapCache.put(neighbour, bitmap)
            trimBitmapCache(_state.value.ready?.pageIndex ?: index)
        }
    }

    /** 位图缓存只保留当前页 ±1；更远的页移除引用，交给 GC 释放。 */
    private fun trimBitmapCache(currentIndex: Int) {
        val min = currentIndex - PdfReaderRules.CACHE_NEIGHBOUR_PAGES
        val max = currentIndex + PdfReaderRules.CACHE_NEIGHBOUR_PAGES
        bitmapCache.snapshot().keys.toList().forEach { key ->
            if (key !in min..max) bitmapCache.remove(key)
        }
    }

    private fun targetWidthPx(): Int = PdfPageMetrics.targetWidthPx(
        availableWidthDp = viewportWidthDp,
        density = appContext.resources.displayMetrics.density,
        screenWidthPx = appContext.resources.displayMetrics.widthPixels,
    )

    /** 打开本页文字弹层（Loading → 内容 / 空 / 失败）；与查找弹层互斥。 */
    fun openPageText(pageIndex: Int) {
        cancelSearchJob()
        _state.update {
            it.copy(
                sheet = PdfPageTextSheet(pageIndex, PdfPageTextState.Loading),
                notice = null,
                search = null,
            )
        }
        extractPageText(pageIndex)
    }

    fun retryPageText() {
        val sheet = _state.value.sheet ?: return
        _state.update { it.copy(sheet = sheet.copy(state = PdfPageTextState.Loading)) }
        extractPageText(sheet.pageIndex)
    }

    fun closePageText() {
        textJob?.cancel()
        textJob = null
        _state.update { it.copy(sheet = null) }
    }

    // ---- R-15C：PDF 文本层查找 ----

    /** 打开查找弹层；与「本页文字」和目录弹层互斥。 */
    fun openSearch() {
        cancelSearchJob()
        textJob?.cancel()
        textJob = null
        _state.update {
            it.copy(sheet = null, notice = null, search = PdfSearchUiState())
        }
    }

    fun closeSearch() {
        cancelSearchJob()
        _state.update { it.copy(search = null) }
    }

    fun setSearchQuery(value: String) {
        resetSearch { it.copy(query = value.take(PdfSearchRules.MAX_QUERY_CHARS)) }
    }

    fun setSearchScope(scope: PdfSearchScope) {
        resetSearch { it.copy(scope = scope) }
    }

    /**
     * 用户明确点「搜索」后开始；编辑查询 / 切换范围不会自动全量扫描。
     *
     * 全文模式先索引当前页并立即给出该页命中，再按页号顺序补齐其余页面；
     * 已建立的索引在本次 PDF 阅读会话内复用。
     */
    fun startSearch() {
        val current = _state.value.search ?: return
        val ready = _state.value.ready ?: return
        if (document == null) {
            _state.update { it.copy(search = it.search?.copy(error = "PDF 尚未打开")) }
            return
        }
        val query = PdfSearchRules.normalizeQuery(current.query) ?: run {
            _state.update {
                it.copy(search = it.search?.copy(error = "请输入要查找的文字", note = null))
            }
            return
        }

        val scope = current.scope
        cancelSearchJob()
        val seq = searchSeq
        _state.update {
            it.copy(
                search = it.search?.copy(
                    running = true,
                    scannedPages = 0,
                    totalPages = if (scope == PdfSearchScope.CURRENT_PAGE) 1 else ready.pageCount,
                    results = emptyList(),
                    pagesWithoutText = 0,
                    failedPages = 0,
                    note = null,
                    error = null,
                ),
            )
        }
        searchJob = viewModelScope.launch {
            if (scope == PdfSearchScope.CURRENT_PAGE) {
                searchCurrentPage(seq, ready.pageIndex, query)
            } else {
                searchDocument(seq, ready.pageCount, query, ready.pageIndex)
            }
        }
    }

    /** 用户主动停止：保留已经找到的结果。 */
    fun cancelSearch() {
        val search = _state.value.search ?: return
        cancelSearchJob()
        _state.update {
            it.copy(
                search = it.search?.copy(
                    running = false,
                    note = "已停止搜索，显示已找到的 ${search.results.size} 页",
                ),
            )
        }
    }

    private fun resetSearch(transform: (PdfSearchUiState) -> PdfSearchUiState) {
        cancelSearchJob()
        _state.update { current ->
            val search = current.search ?: return@update current
            current.copy(
                search = transform(search).copy(
                    running = false,
                    scannedPages = 0,
                    totalPages = 0,
                    results = emptyList(),
                    pagesWithoutText = 0,
                    failedPages = 0,
                    note = null,
                    error = null,
                ),
            )
        }
    }

    private suspend fun searchCurrentPage(seq: Int, pageIndex: Int, query: String) {
        val raw = pageTextForSearch(pageIndex)
        if (seq != searchSeq) return
        if (raw == null) {
            updateSearch(seq) {
                it.copy(
                    running = false,
                    totalPages = 1,
                    scannedPages = 0,
                    error = "本页文字读取失败",
                )
            }
            return
        }
        val normalized = PdfSearchRules.normalizeText(raw)
        searchIndex.put(pageIndex, normalized)
        val result = PdfSearchRules.resultFor(pageIndex, normalized, query)
        updateSearch(seq) {
            it.copy(
                running = false,
                scannedPages = 1,
                totalPages = 1,
                results = listOfNotNull(result),
                pagesWithoutText = if (normalized.isBlank()) 1 else 0,
                failedPages = 0,
                note = if (normalized.isBlank()) "本页没有可搜索的文字" else null,
                error = null,
            )
        }
    }

    private suspend fun searchDocument(
        seq: Int,
        pageCount: Int,
        query: String,
        currentPage: Int,
    ) {
        val results = mutableListOf<PdfSearchResult>()
        var pagesWithoutText = 0
        var failedPages = 0

        fun recomputeExisting() {
            results.clear()
            pagesWithoutText = 0
            for (index in 0 until pageCount) {
                val stored = searchIndex.get(index) ?: continue
                if (stored.isBlank()) {
                    pagesWithoutText++
                } else {
                    PdfSearchRules.resultFor(index, stored, query)?.let { results += it }
                }
            }
        }

        fun report(running: Boolean = true, note: String? = null) {
            updateSearch(seq) {
                it.copy(
                    running = running,
                    scannedPages = searchIndex.indexedPages,
                    totalPages = pageCount,
                    results = results.sortedBy { result -> result.pageIndex },
                    pagesWithoutText = pagesWithoutText,
                    failedPages = failedPages,
                    note = note,
                )
            }
        }

        recomputeExisting()
        report()

        // 先索引当前页，让用户立刻看到当前页的命中；扫描循环随后从第 1 页补齐。
        if (searchIndex.get(currentPage) == null) {
            val raw = pageTextForSearch(currentPage)
            if (seq != searchSeq) return
            if (raw == null) {
                failedPages++
            } else {
                val normalized = PdfSearchRules.normalizeText(raw)
                if (searchIndex.put(currentPage, normalized)) {
                    val stored = searchIndex.get(currentPage).orEmpty()
                    if (stored.isBlank()) {
                        pagesWithoutText++
                    } else {
                        PdfSearchRules.resultFor(currentPage, stored, query)?.let { results += it }
                    }
                } else {
                    report(running = false, note = "文档内容较多，仅搜索已读取的部分")
                    return
                }
            }
            report()
        }

        val startedAt = System.currentTimeMillis()
        var note: String? = null
        var lastReported = searchIndex.indexedPages
        for (index in 0 until pageCount) {
            if (seq != searchSeq) return
            currentCoroutineContext().ensureActive()
            if (results.size >= PdfSearchRules.MAX_RESULT_PAGES) {
                note = "结果过多，仅显示前 ${PdfSearchRules.MAX_RESULT_PAGES} 页"
                break
            }
            if (searchIndex.isFull) {
                note = "文档过长，仅搜索已读取的部分"
                break
            }
            if (System.currentTimeMillis() - startedAt > PdfSearchRules.TIME_BUDGET_MS) {
                note = "搜索时间较长，已搜索 ${searchIndex.indexedPages} / $pageCount 页"
                break
            }
            if (searchIndex.get(index) != null) continue

            val raw = pageTextForSearch(index)
            if (seq != searchSeq) return
            if (raw == null) {
                failedPages++
                continue
            }
            val normalized = PdfSearchRules.normalizeText(raw)
            if (!searchIndex.put(index, normalized)) {
                note = "文档内容较多，仅搜索已读取的部分"
                break
            }
            val stored = searchIndex.get(index).orEmpty()
            if (stored.isBlank()) {
                pagesWithoutText++
            } else {
                PdfSearchRules.resultFor(index, stored, query)?.let { results += it }
            }
            if (searchIndex.indexedPages - lastReported >= 10) {
                lastReported = searchIndex.indexedPages
                report()
            }
        }
        if (seq != searchSeq) return

        val sorted = results.sortedBy { it.pageIndex }
        val noText = pageCount > 0 &&
            searchIndex.indexedPages > 0 &&
            pagesWithoutText == pageCount
        val finalNote = note ?: when {
            noText -> "这份 PDF 没有可搜索的文字层"
            sorted.isEmpty() && pagesWithoutText > 0 ->
                "$pagesWithoutText 页没有文字层，未参与搜索"

            else -> null
        }
        updateSearch(seq) {
            it.copy(
                running = false,
                scannedPages = searchIndex.indexedPages,
                totalPages = pageCount,
                results = sorted,
                pagesWithoutText = pagesWithoutText,
                failedPages = failedPages,
                note = finalNote,
                error = if (sorted.isEmpty() && searchIndex.indexedPages == 0 && failedPages > 0) {
                    "PDF 文字读取失败"
                } else {
                    null
                },
            )
        }
    }

    private suspend fun pageTextForSearch(pageIndex: Int): String? {
        textCache.get(pageIndex)?.let { return it }
        val resolved = document ?: return null
        val text = withContext(textDispatcher) {
            try {
                textReaderFor(resolved).pageText(pageIndex)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                null
            }
        } ?: return null
        textCache.put(pageIndex, text)
        return text
    }

    private fun updateSearch(
        seq: Int,
        transform: (PdfSearchUiState) -> PdfSearchUiState,
    ) {
        if (seq != searchSeq) return
        _state.update { current ->
            val search = current.search ?: return@update current
            current.copy(search = transform(search))
        }
    }

    private fun cancelSearchJob() {
        searchJob?.cancel()
        searchJob = null
        searchSeq++
    }

    private fun extractPageText(pageIndex: Int) {
        textJob?.cancel()
        val cached = textCache.get(pageIndex)
        if (cached != null) {
            showSheetText(pageIndex, cached)
            return
        }
        val resolved = document ?: return
        textJob = viewModelScope.launch {
            val extracted = withContext(textDispatcher) {
                try {
                    textReaderFor(resolved).pageText(pageIndex)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    null
                }
            }
            if (extracted == null) {
                _state.update { current ->
                    if (current.sheet?.pageIndex != pageIndex) {
                        current
                    } else {
                        current.copy(
                            sheet = current.sheet.copy(
                                state = PdfPageTextState.Failed("本页文字读取失败"),
                            ),
                        )
                    }
                }
                return@launch
            }
            textCache.put(pageIndex, extracted)
            showSheetText(pageIndex, extracted)
        }
    }

    private fun showSheetText(pageIndex: Int, text: String) {
        val slice = PdfReaderRules.limitText(text, PdfReaderRules.SHEET_MAX_CHARS)
        val state = if (slice.text.isBlank()) {
            PdfPageTextState.Empty
        } else {
            PdfPageTextState.Content(text = slice.text, truncated = slice.truncated)
        }
        _state.update { current ->
            if (current.sheet?.pageIndex != pageIndex) {
                current
            } else {
                current.copy(sheet = current.sheet.copy(state = state))
            }
        }
    }

    /**
     * 「问这一页」：取本页文字（最多 4,000 字）；没有文本层时按视觉能力渲染当前页 JPEG。
     * 阅读页不直接发消息，只把结果交给界面去写输入框或加入草稿。
     *
     * 「有没有会话 / 有没有文本层 / 有没有视觉能力」的判定集中在
     * [PdfReaderRules.decideAsk]，这里只按判定结果执行，避免两处各写一遍 `if`。
     */
    fun requestAsk(
        pageIndex: Int,
        hasConversation: Boolean,
        supportsVision: Boolean,
        onResult: (PdfAskPayload) -> Unit,
    ) {
        val resolved = document
        if (resolved == null) {
            onResult(PdfAskPayload.Failed(PdfPageRenderer.ERROR_MISSING))
            return
        }
        viewModelScope.launch {
            val text = pageTextForAsk(pageIndex, resolved)
            val action = PdfReaderRules.decideAsk(
                hasConversation = hasConversation,
                hasTextLayer = !text.isNullOrBlank(),
                supportsVision = supportsVision,
            )
            when (action) {
                PdfAskAction.NO_CONVERSATION ->
                    onResult(PdfAskPayload.Failed("请先打开一个会话"))

                PdfAskAction.QUOTE_TEXT -> onResult(PdfAskPayload.Text(text.orEmpty()))

                PdfAskAction.NEED_VISION ->
                    onResult(PdfAskPayload.Failed("扫描页需要图片能力，请切换支持视觉的模型"))

                PdfAskAction.ATTACH_IMAGE -> {
                    val jpeg = renderPageJpeg(pageIndex)
                    if (jpeg == null) {
                        onResult(PdfAskPayload.Failed("本页图片生成失败"))
                    } else {
                        onResult(PdfAskPayload.Image(jpeg))
                    }
                }
            }
        }
    }

    private suspend fun pageTextForAsk(pageIndex: Int, resolved: PdfDocumentSource): String? {
        val text = textCache.get(pageIndex) ?: run {
            val extracted = withContext(textDispatcher) {
                try {
                    textReaderFor(resolved).pageText(pageIndex)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    null
                }
            } ?: return null
            textCache.put(pageIndex, extracted)
            extracted
        }
        val slice = PdfReaderRules.limitText(text, PdfReaderRules.ASK_MAX_CHARS)
        return slice.text.takeIf { it.isNotBlank() }
    }

    /** 当前页 JPEG：长边 ≤ 1,568px、质量 85、单张 ≤ 3MB。 */
    private suspend fun renderPageJpeg(pageIndex: Int): ByteArray? {
        val renderer = renderer ?: return null
        val cached = bitmapCache.get(pageIndex)
        val source = cached ?: withContext(rendererDispatcher) {
            runCatching {
                renderer.renderPage(
                    pageIndex,
                    targetWidthPx(),
                    PdfReaderRules.ASK_IMAGE_MAX_LONG_EDGE,
                )
            }.getOrNull()
        } ?: return null
        return withContext(Dispatchers.Default) {
            compressJpeg(source, PdfReaderRules.ASK_IMAGE_MAX_LONG_EDGE)
        }
    }

    private fun compressJpeg(source: Bitmap, maxLongEdge: Int): ByteArray? {
        val longest = max(source.width, source.height)
        val scaled = if (longest > maxLongEdge) {
            val scale = maxLongEdge.toFloat() / longest
            Bitmap.createScaledBitmap(
                source,
                (source.width * scale).roundToInt().coerceAtLeast(1),
                (source.height * scale).roundToInt().coerceAtLeast(1),
                true,
            )
        } else {
            source
        }
        return try {
            var quality = PdfReaderRules.ASK_IMAGE_QUALITY
            var bytes: ByteArray
            while (true) {
                val output = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, output)
                bytes = output.toByteArray()
                if (bytes.size <= PdfReaderRules.ASK_IMAGE_MAX_BYTES || quality <= 40) break
                quality -= 15
            }
            bytes.takeIf { it.isNotEmpty() }
        } finally {
            if (scaled !== source) scaled.recycle()
        }
    }

    private fun schedulePageSave(pageIndex: Int) {
        val sourceKey = _state.value.sourceKey
        if (sourceKey.isBlank()) return
        pageSaveJob?.cancel()
        pageSaveJob = viewModelScope.launch {
            delay(PdfReaderRules.PAGE_SAVE_DEBOUNCE_MS)
            preferences.savePageNumber(sourceKey, pageIndex + 1)
        }
    }

    /** 退出页面 / 进程回收前立即写入最后页码。 */
    fun flushPage() {
        pageSaveJob?.cancel()
        pageSaveJob = null
        val current = _state.value
        if (current.sourceKey.isBlank()) return
        val ready = current.ready ?: return
        preferences.savePageNumber(current.sourceKey, ready.pageIndex + 1)
    }

    /** 内存压力：清空非当前页的位图缓存，当前页保留。 */
    fun onTrimMemory(level: Int) {
        if (level < ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) return
        val current = _state.value.ready?.pageIndex
        if (current != null) {
            bitmapCache.snapshot().keys.toList().forEach { key ->
                if (key != current) bitmapCache.remove(key)
            }
        }
        cancelSearchJob()
        searchIndex.clear()
        textCache.clear()
        _state.update {
            it.copy(
                search = it.search?.copy(
                    running = false,
                    note = "内存不足，搜索已停止",
                ),
            )
        }
    }

    /** 返回 / 切页时调用：写入页码、取消未完成任务、关闭 PdfRenderer 与 PDFBox 文档。 */
    fun close() {
        flushPage()
        cancelJobs()
        closeResources()
        openedSourceKey = null
        document = null
        bitmapCache.evictAll()
        textCache.clear()
        searchIndex.clear()
        _state.update {
            it.copy(
                sheet = null,
                notice = null,
                outline = emptyList(),
                outlineLoaded = false,
                search = null,
            )
        }
    }

    private fun cancelJobs() {
        openJob?.cancel()
        renderJob?.cancel()
        textJob?.cancel()
        outlineJob?.cancel()
        searchJob?.cancel()
        openJob = null
        renderJob = null
        textJob = null
        outlineJob = null
        searchJob = null
        searchSeq++
        renderSeq++
    }

    private fun closeResources() {
        val currentRenderer = renderer
        renderer = null
        runCatching { currentRenderer?.close() }
        val currentReader = textReader
        textReader = null
        runCatching { currentReader?.close() }
    }

    @Synchronized
    private fun textReaderFor(resolved: PdfDocumentSource): PdfPageTextReader =
        textReader ?: PdfPageTextReader(appContext, resolved.file).also { textReader = it }

    override fun onCleared() {
        flushPage()
        cancelJobs()
        closeResources()
        bitmapCache.evictAll()
        textCache.clear()
        searchIndex.clear()
        super.onCleared()
    }

    companion object {
        const val ERROR_TITLE = "无法打开这个 PDF"

        fun factory(context: Context, container: AppContainer): ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    PdfReaderViewModel(
                        context = context,
                        preferences = container.pdfPagePreferences,
                    )
                }
            }
    }
}

/** 阅读页错误态「在系统中打开」需要的文件对象；文件已丢失时返回 null。 */
fun PdfReaderUiState.readableFile(): File? =
    filePath?.let { File(it) }?.takeIf { it.isFile }
