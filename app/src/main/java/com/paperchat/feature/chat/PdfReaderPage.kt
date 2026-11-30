package com.paperchat.feature.chat

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.paperchat.data.pdf.PdfAskPayload
import com.paperchat.data.pdf.PdfDocumentSource
import com.paperchat.data.pdf.PdfJumpResult
import com.paperchat.data.pdf.PdfOutlineEntry
import com.paperchat.data.pdf.PdfOutlineRules
import com.paperchat.data.pdf.PdfPageAttachResult
import com.paperchat.data.pdf.PdfPageMetrics
import com.paperchat.data.pdf.PdfReaderRules
import com.paperchat.data.pdf.PdfReaderSource
import com.paperchat.data.pdf.PdfSearchResult
import com.paperchat.data.pdf.PdfSearchScope
import com.paperchat.ui.component.PaperTextField
import com.paperchat.ui.motion.inkDissolve
import com.paperchat.ui.theme.PaperTheme
import java.io.File
import kotlinx.coroutines.launch

/**
 * R-13：PDF 阅读页（接 ViewModel 的入口）。
 *
 * 进入时解析本地文件并打开 `PdfRenderer`，离开时由 `ChatScreen` 调用 `close()`；
 * 旋转只重建界面，ViewModel 保留当前页与位图，不重新打开文件。
 */
@Composable
fun PdfReaderRoute(
    viewModel: PdfReaderViewModel,
    source: PdfReaderSource,
    hasConversation: Boolean,
    supportsVision: Boolean,
    resolve: suspend (PdfReaderSource) -> PdfDocumentSource?,
    onBack: () -> Unit,
    onReturnToChat: () -> Unit,
    onQuotePage: (fileName: String, pageNumber: Int, text: String, withInstruction: Boolean) -> Unit,
    onAttachPageImage: (
        fileName: String,
        pageNumber: Int,
        jpeg: ByteArray,
        onResult: (PdfPageAttachResult) -> Unit,
    ) -> Unit,
    onOpenSearch: () -> Unit = {},
    onCloseSearch: () -> Unit = {},
    onSearchQueryChange: (String) -> Unit = {},
    onSearchScopeChange: (PdfSearchScope) -> Unit = {},
    onStartSearch: () -> Unit = {},
    onCancelSearch: () -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(source.sourceKey) { viewModel.open(source, resolve) }
    DisposableEffect(context, viewModel) {
        val callbacks = object : ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) = viewModel.onTrimMemory(level)

            override fun onConfigurationChanged(newConfig: Configuration) = Unit

            override fun onLowMemory() {
                viewModel.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
            }
        }
        context.registerComponentCallbacks(callbacks)
        onDispose { context.unregisterComponentCallbacks(callbacks) }
    }

    PdfReaderScreen(
        state = state,
        hasConversation = hasConversation,
        onBack = onBack,
        onViewportWidth = viewModel::setViewportWidth,
        onPrevious = viewModel::previousPage,
        onNext = viewModel::nextPage,
        onJump = { input -> viewModel.jumpTo(input) },
        onOpenText = { pageIndex -> viewModel.openPageText(pageIndex) },
        onRetryText = viewModel::retryPageText,
        onCloseText = viewModel::closePageText,
        onQuoteText = { text ->
            onQuotePage(state.title, state.pageNumber, text, false)
            onReturnToChat()
        },
        onNotice = viewModel::showNotice,
        onDismissNotice = viewModel::consumeNotice,
        onOpenInSystem = { file -> openPdfInSystem(context, file) },
        onOpenSearch = onOpenSearch,
        onCloseSearch = onCloseSearch,
        onSearchQueryChange = onSearchQueryChange,
        onSearchScopeChange = onSearchScopeChange,
        onStartSearch = onStartSearch,
        onCancelSearch = onCancelSearch,
        onAsk = {
            val pageIndex = state.pageIndex
            val pageNumber = pageIndex + 1
            val fileName = state.title
            // 会话 / 文本层 / 视觉能力的判定统一在 PdfReaderRules.decideAsk；
            // 无会话的提示也由它给出的原因统一显示。
            viewModel.requestAsk(pageIndex, hasConversation, supportsVision) { payload ->
                when (payload) {
                    is PdfAskPayload.Text -> {
                        onQuotePage(fileName, pageNumber, payload.text, true)
                        onReturnToChat()
                    }

                    is PdfAskPayload.Image -> onAttachPageImage(
                        fileName,
                        pageNumber,
                        payload.jpeg,
                    ) { result ->
                        when (result) {
                            // 只有真的加入了草稿才离开阅读页；超限 / 失败都留在原地给行内提示。
                            PdfPageAttachResult.ADDED -> onReturnToChat()

                            PdfPageAttachResult.LIMIT_REACHED -> viewModel.showNotice(
                                "图片数量已达上限，本页未加入",
                            )

                            PdfPageAttachResult.UNAVAILABLE -> viewModel.showNotice(
                                "当前无法加入图片，请检查会话与模型",
                            )

                            PdfPageAttachResult.FAILED -> viewModel.showNotice("本页图片加入失败")
                        }
                    }

                    is PdfAskPayload.Failed -> viewModel.showNotice(payload.reason)
                }
            }
        },
    )
}

/**
 * 阅读页的纯状态视图：顶栏、翻页 / 跳页 / 缩放、本页文字弹层与标记。
 *
 * 只接收 [PdfReaderUiState] 与回调，仪器测试可以直接注入状态；页面宽度为屏幕减 32dp、
 * 最大 1,000dp 居中，不套 760dp 阅读列。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfReaderScreen(
    state: PdfReaderUiState,
    hasConversation: Boolean,
    onBack: () -> Unit,
    onViewportWidth: (Float) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onJump: (String) -> Boolean,
    onOpenText: (Int) -> Unit,
    onRetryText: () -> Unit,
    onCloseText: () -> Unit,
    onQuoteText: (String) -> Unit,
    onNotice: (String) -> Unit,
    onDismissNotice: () -> Unit,
    onOpenInSystem: (File) -> Unit,
    onAsk: () -> Unit,
    onOpenSearch: () -> Unit = {},
    onCloseSearch: () -> Unit = {},
    onSearchQueryChange: (String) -> Unit = {},
    onSearchScopeChange: (PdfSearchScope) -> Unit = {},
    onStartSearch: () -> Unit = {},
    onCancelSearch: () -> Unit = {},
) {
    val colors = PaperTheme.colors
    val clipboard = LocalClipboardManager.current
    var jumpOpen by remember { mutableStateOf(false) }
    var outlineOpen by remember { mutableStateOf(false) }
    LaunchedEffect(state.sourceKey) {
        outlineOpen = false
        jumpOpen = false
    }
    val ready = state.ready
    val pageCount = ready?.pageCount ?: 0
    val pageNumber = ready?.let { it.pageIndex + 1 } ?: 0
    val canPrevious = ready != null && ready.pageIndex > 0
    val canNext = ready != null && ready.pageIndex < ready.pageCount - 1
    val subtitle = when (val status = state.status) {
        PdfReaderStatus.Opening -> "正在打开…"
        is PdfReaderStatus.Error -> "无法打开"
        is PdfReaderStatus.Ready -> "第 ${status.pageIndex + 1} / 共 ${status.pageCount} 页"
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        LaunchedEffect(maxWidth) { onViewportWidth(maxWidth.value) }

        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier
                    // 页面宽度 = 屏幕宽度减 32dp、最大 1,000dp：列宽上限加回两侧各 16dp 边距。
                    .widthIn(
                        max = (PdfReaderRules.PAGE_MAX_WIDTH_DP +
                            PdfReaderRules.PAGE_HORIZONTAL_INSET_DP * 2).dp,
                    )
                    .fillMaxWidth()
                    .fillMaxHeight(),
            ) {
                PaperTopBar(
                    start = {
                        PaperIcon(
                            icon = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "返回",
                            onClick = onBack,
                        )
                    },
                    center = {
                        Column {
                            Text(
                                text = state.title.ifBlank { "PDF" },
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFeatureSettings = "tnum",
                                ),
                                color = colors.inkTertiary,
                            )
                        }
                    },
                    end = {
                        if (state.outline.isNotEmpty()) {
                            PaperTextButton(
                                text = "目录",
                                onClick = {
                                    onCloseSearch()
                                    onCloseText()
                                    outlineOpen = true
                                },
                                color = colors.inkSecondary,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                        if (ready != null) {
                            PaperTextButton(
                                text = "查找",
                                onClick = {
                                    outlineOpen = false
                                    onOpenSearch()
                                },
                                color = colors.inkSecondary,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    },
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(PdfReaderRules.PAGE_HORIZONTAL_INSET_DP.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    when (val status = state.status) {
                        PdfReaderStatus.Opening -> PdfReaderLoading()
                        is PdfReaderStatus.Error -> PdfReaderError(
                            reason = status.reason,
                            file = state.readableFile(),
                            onBack = onBack,
                            onOpenInSystem = onOpenInSystem,
                        )

                        is PdfReaderStatus.Ready -> {
                            val bitmap = state.image
                            if (bitmap == null) {
                                PdfReaderLoading()
                            } else {
                                PdfPageCanvas(
                                    bitmap = bitmap.asImageBitmap(),
                                    pageKey = state.imagePageIndex,
                                    pageNumber = state.imagePageIndex + 1,
                                    pageCount = status.pageCount,
                                )
                            }
                        }
                    }
                }

                state.notice?.let { notice ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = notice,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.inkSecondary,
                            modifier = Modifier.weight(1f),
                        )
                        PaperTextButton(
                            text = "知道了",
                            onClick = onDismissNotice,
                            color = colors.inkTertiary,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.paperTop.copy(alpha = 0.94f))
                        .navigationBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PaperIcon(
                            icon = Icons.Rounded.ChevronLeft,
                            contentDescription = "上一页",
                            onClick = onPrevious,
                            enabled = canPrevious,
                            tint = colors.inkSecondary,
                        )
                        PaperTextButton(
                            text = if (ready != null) "$pageNumber / $pageCount" else "– / –",
                            onClick = { if (ready != null) jumpOpen = true },
                            color = colors.ink,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFeatureSettings = "tnum",
                            ),
                            enabled = ready != null,
                        )
                        PaperIcon(
                            icon = Icons.Rounded.ChevronRight,
                            contentDescription = "下一页",
                            onClick = onNext,
                            enabled = canNext,
                            tint = colors.inkSecondary,
                        )
                        Spacer(Modifier.weight(1f))
                        PaperTextButton(
                            text = "本页文字",
                            onClick = { if (ready != null) onOpenText(ready.pageIndex) },
                            color = colors.inkSecondary,
                            enabled = ready != null,
                        )
                    }
                    if (!hasConversation) {
                        Text(
                            text = "请先打开一个会话",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.inkTertiary,
                            modifier = Modifier.padding(start = 12.dp, bottom = 2.dp),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PdfPrimaryButton(
                            text = "问这一页",
                            enabled = hasConversation && ready != null,
                            onClick = onAsk,
                        )
                    }
                }
            }
        }
    }

    if (jumpOpen && ready != null) {
        JumpDialog(
            // R-13：超过 5,000 页的超大文档仍可翻页，但跳页输入收敛到前 5,000 页。
            pageCount = PdfReaderRules.jumpablePageCount(pageCount),
            currentPage = pageNumber,
            onDismiss = { jumpOpen = false },
            onJump = { page ->
                if (onJump(page.toString())) {
                    jumpOpen = false
                }
            },
        )
    }

    state.search?.let { search ->
        ModalBottomSheet(
            onDismissRequest = onCloseSearch,
            containerColor = colors.paperElevated,
            contentColor = colors.ink,
        ) {
            PdfSearchSheet(
                state = search,
                onQueryChange = onSearchQueryChange,
                onScopeChange = onSearchScopeChange,
                onSearch = onStartSearch,
                onCancel = onCancelSearch,
                onSelect = { result ->
                    onCloseSearch()
                    onJump((result.pageIndex + 1).toString())
                },
            )
        }
    }

    if (outlineOpen && state.outline.isNotEmpty()) {
        ModalBottomSheet(
            onDismissRequest = { outlineOpen = false },
            containerColor = colors.paperElevated,
            contentColor = colors.ink,
        ) {
            PdfOutlineSheet(
                entries = state.outline,
                onSelect = { entry ->
                    outlineOpen = false
                    onJump((entry.pageIndex + 1).toString())
                },
            )
        }
    }

    state.sheet?.let { sheet ->
        ModalBottomSheet(
            onDismissRequest = onCloseText,
            containerColor = colors.paperElevated,
            contentColor = colors.ink,
        ) {
            PageTextSheet(
                state = state,
                sheet = sheet,
                onRetry = onRetryText,
                onCopy = { text ->
                    clipboard.setText(AnnotatedString(text))
                    onNotice("已复制本页文字")
                },
                onQuote = { text ->
                    onCloseText()
                    onQuoteText(text)
                },
            )
        }
    }
}

@Composable
private fun PdfReaderLoading() {
    val colors = PaperTheme.colors
    Text(
        text = "正在打开 PDF…",
        style = MaterialTheme.typography.bodyMedium,
        color = colors.inkTertiary,
    )
}

@Composable
private fun PdfReaderError(
    reason: String,
    file: File?,
    onBack: () -> Unit,
    onOpenInSystem: (File) -> Unit,
) {
    val colors = PaperTheme.colors
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(horizontal = 24.dp),
    ) {
        Text(
            text = PdfReaderViewModel.ERROR_TITLE,
            style = MaterialTheme.typography.titleMedium,
            color = colors.ink,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = reason,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.inkSecondary,
        )
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            PaperTextButton(text = "返回", onClick = onBack, color = colors.accent)
            if (file != null) {
                PaperTextButton(
                    text = "在系统中打开",
                    onClick = { onOpenInSystem(file) },
                    color = colors.inkSecondary,
                )
            }
        }
    }
}

/**
 * 一页纸：白底（PDF 内容不反色）、保持原始比例、四周 16dp 纸色边。
 *
 * 缩放 1×–4×、双击在 1× / 2× 间切换，放大后可拖动；翻页时重置为 1×。
 * 页码与按钮在页面之外，不随缩放移动。
 */
@Composable
private fun PdfPageCanvas(
    bitmap: ImageBitmap,
    pageKey: Int,
    pageNumber: Int,
    pageCount: Int,
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val fade = remember { Animatable(1f) }

    LaunchedEffect(pageKey) {
        scale = 1f
        offset = Offset.Zero
        fade.snapTo(0f)
        fade.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = PdfReaderRules.PAGE_FADE_MILLIS,
                easing = LinearEasing,
            ),
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .inkDissolve(fade.value)
            .onSizeChanged { size = it }
            .pointerInput(pageKey) {
                detectTransformGestures { _, pan, zoom, _ ->
                    scale = PdfPageMetrics.clampZoom(scale * zoom)
                    offset = if (scale > PdfReaderRules.MIN_ZOOM) {
                        Offset(
                            PdfPageMetrics.clampPan(offset.x + pan.x, size.width.toFloat(), scale),
                            PdfPageMetrics.clampPan(offset.y + pan.y, size.height.toFloat(), scale),
                        )
                    } else {
                        Offset.Zero
                    }
                }
            }
            .pointerInput(pageKey) {
                detectTapGestures(
                    onDoubleTap = {
                        scale = PdfPageMetrics.doubleTapZoom(scale)
                        if (scale <= PdfReaderRules.MIN_ZOOM) offset = Offset.Zero
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Image(
            bitmap = bitmap,
            contentDescription = "第 $pageNumber 页，共 $pageCount 页",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                },
        )
    }
}

@Composable
private fun PdfSearchSheet(
    state: PdfSearchUiState,
    onQueryChange: (String) -> Unit,
    onScopeChange: (PdfSearchScope) -> Unit,
    onSearch: () -> Unit,
    onCancel: () -> Unit,
    onSelect: (PdfSearchResult) -> Unit,
) {
    val colors = PaperTheme.colors
    val clear: (@Composable () -> Unit)? = if (state.query.isBlank()) {
        null
    } else {
        {
            PaperTextButton(
                text = "清除",
                onClick = { onQueryChange("") },
                color = colors.inkTertiary,
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp)
            .navigationBarsPadding()
            .padding(bottom = 10.dp)
            .testTag("pdf-search-sheet"),
    ) {
        Text(
            text = "查找",
            style = MaterialTheme.typography.titleMedium,
            color = colors.ink,
        )
        Spacer(Modifier.height(8.dp))
        PaperTextField(
            value = state.query,
            onValueChange = onQueryChange,
            placeholder = "查找文本…",
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Text,
                imeAction = ImeAction.Search,
            ),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            trailing = clear,
            modifier = Modifier.testTag("pdf-search-input"),
        )
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            SearchScopeButton(
                text = "全文",
                selected = state.scope == PdfSearchScope.DOCUMENT,
                onClick = { onScopeChange(PdfSearchScope.DOCUMENT) },
            )
            SearchScopeButton(
                text = "本页",
                selected = state.scope == PdfSearchScope.CURRENT_PAGE,
                onClick = { onScopeChange(PdfSearchScope.CURRENT_PAGE) },
            )
            Spacer(Modifier.weight(1f))
            if (state.running) {
                PaperTextButton(
                    text = "取消",
                    onClick = onCancel,
                    color = colors.inkSecondary,
                    style = MaterialTheme.typography.labelMedium,
                )
            } else {
                PaperTextButton(
                    text = "搜索",
                    onClick = onSearch,
                    color = colors.accent,
                    style = MaterialTheme.typography.labelMedium,
                    enabled = state.query.isNotBlank(),
                )
            }
        }
        if (state.running) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = "正在搜索 ${state.scannedPages} / ${state.totalPages} 页",
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkTertiary,
                modifier = Modifier
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .testTag("pdf-search-progress"),
            )
            val fraction = if (state.totalPages > 0) {
                state.scannedPages.toFloat() / state.totalPages
            } else {
                0f
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
                    .height(2.dp)
                    .background(colors.rule.copy(alpha = 0.5f)),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(fraction.coerceIn(0f, 1f))
                        .height(2.dp)
                        .background(colors.accent),
                )
            }
        }
        state.error?.let { error ->
            Spacer(Modifier.height(6.dp))
            Text(
                text = error,
                style = MaterialTheme.typography.bodySmall,
                color = colors.danger,
                modifier = Modifier.testTag("pdf-search-error"),
            )
        }
        state.note?.let { note ->
            Spacer(Modifier.height(6.dp))
            Text(
                text = note,
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkTertiary,
                modifier = Modifier.testTag("pdf-search-note"),
            )
        }
        if (state.results.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Column(Modifier.fillMaxWidth()) {
                state.results.forEach { result ->
                    SearchResultRow(result = result, onSelect = onSelect)
                }
            }
        } else if (!state.running && state.totalPages > 0 &&
            state.error == null && state.note == null
        ) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = "没有找到匹配的文字",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.inkSecondary,
                modifier = Modifier.testTag("pdf-search-empty"),
            )
        }
        if (state.pagesWithoutText > 0) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "${state.pagesWithoutText} 页没有文字层，未参与搜索",
                style = MaterialTheme.typography.labelSmall,
                color = colors.inkTertiary,
            )
        }
        if (state.failedPages > 0) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = "${state.failedPages} 页读取失败，未参与搜索",
                style = MaterialTheme.typography.labelSmall,
                color = colors.danger,
            )
        }
    }
}

@Composable
private fun SearchScopeButton(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = PaperTheme.colors
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = if (selected) colors.accent else colors.inkTertiary,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) colors.washSelected else Color.Transparent)
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag("pdf-search-scope-$text"),
    )
}

@Composable
private fun SearchResultRow(
    result: PdfSearchResult,
    onSelect: (PdfSearchResult) -> Unit,
) {
    val colors = PaperTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button) { onSelect(result) }
            .padding(vertical = 8.dp)
            .testTag("pdf-search-result-${result.pageIndex}"),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "第 ${result.pageIndex + 1} 页",
                style = MaterialTheme.typography.labelLarge.copy(
                    fontFeatureSettings = "tnum",
                ),
                color = colors.ink,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "${result.hitCount} 处",
                style = MaterialTheme.typography.labelSmall,
                color = colors.inkTertiary,
            )
        }
        Text(
            text = result.snippet,
            style = MaterialTheme.typography.bodySmall,
            color = colors.inkSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PdfOutlineSheet(
    entries: List<PdfOutlineEntry>,
    onSelect: (PdfOutlineEntry) -> Unit,
) {
    val colors = PaperTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp)
            .navigationBarsPadding()
            .padding(bottom = 10.dp)
            .testTag("pdf-outline-sheet"),
    ) {
        Text(
            text = "目录",
            style = MaterialTheme.typography.titleMedium,
            color = colors.ink,
        )
        Text(
            text = "共 ${entries.size} 项",
            style = MaterialTheme.typography.labelSmall,
            color = colors.inkTertiary,
        )
        Spacer(Modifier.height(8.dp))
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 420.dp),
        ) {
            itemsIndexed(items = entries) { _, entry ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button) { onSelect(entry) }
                        .heightIn(min = 44.dp)
                        .padding(
                            start = (entry.depth.coerceIn(0, PdfOutlineRules.MAX_DEPTH - 1) * 12).dp,
                            end = 4.dp,
                            top = 4.dp,
                            bottom = 4.dp,
                        )
                        .testTag("pdf-outline-entry-${entry.pageIndex}"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = entry.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "第 ${entry.pageIndex + 1} 页",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFeatureSettings = "tnum",
                        ),
                        color = colors.inkTertiary,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PageTextSheet(
    state: PdfReaderUiState,
    sheet: PdfPageTextSheet,
    onRetry: () -> Unit,
    onCopy: (String) -> Unit,
    onQuote: (String) -> Unit,
) {
    val colors = PaperTheme.colors
    val pageNumber = sheet.pageIndex + 1
    val content = sheet.state as? PdfPageTextState.Content

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp)
            .navigationBarsPadding()
            .padding(bottom = 10.dp),
    ) {
        Text(
            text = "第 $pageNumber 页文字",
            style = MaterialTheme.typography.titleMedium,
            color = colors.ink,
        )
        Spacer(Modifier.height(10.dp))
        when (val textState = sheet.state) {
            PdfPageTextState.Loading -> Text(
                text = "正在读取本页文字…",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.inkTertiary,
            )

            PdfPageTextState.Empty -> Text(
                text = "本页没有可提取的文字，可用「问这一页」发送图片。",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.inkSecondary,
            )

            is PdfPageTextState.Failed -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = textState.reason,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.danger,
                    modifier = Modifier.weight(1f),
                )
                PaperTextButton(
                    text = "重试",
                    onClick = onRetry,
                    color = colors.accent,
                    style = MaterialTheme.typography.labelMedium,
                )
            }

            is PdfPageTextState.Content -> {
                SelectionContainer {
                    Text(
                        text = textState.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.inkSecondary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp)
                            .verticalScroll(rememberScrollState()),
                    )
                }
                if (textState.truncated) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "本页文字较长，已截取前 ${PdfReaderRules.SHEET_MAX_CHARS} 字",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.inkTertiary,
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PaperTextButton(
                text = "复制本页文字",
                onClick = { content?.let { onCopy(it.text) } },
                color = colors.inkSecondary,
                enabled = content != null,
            )
            PaperTextButton(
                text = "引用到输入框",
                onClick = { content?.let { onQuote(it.text) } },
                color = colors.accent,
                enabled = content != null && state.ready != null,
            )
        }
    }
}

@Composable
private fun JumpDialog(
    pageCount: Int,
    currentPage: Int,
    onDismiss: () -> Unit,
    onJump: (Int) -> Unit,
) {
    val colors = PaperTheme.colors
    var input by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.paperElevated,
        titleContentColor = colors.ink,
        textContentColor = colors.inkSecondary,
        title = { Text("跳页", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column {
                Text(
                    text = "当前第 $currentPage 页，共 $pageCount 页",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkTertiary,
                )
                Spacer(Modifier.height(8.dp))
                PaperTextField(
                    value = input,
                    onValueChange = { value ->
                        input = value.filter(Char::isDigit).take(6)
                        error = null
                    },
                    placeholder = "1–$pageCount",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                error?.let { message ->
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.danger,
                    )
                }
            }
        },
        confirmButton = {
            PaperTextButton(
                text = "跳转",
                onClick = {
                    when (val result = PdfReaderRules.parseJump(input, pageCount)) {
                        is PdfJumpResult.Jump -> onJump(result.pageNumber)
                        is PdfJumpResult.Invalid -> error = result.message
                    }
                },
                color = colors.accent,
            )
        },
        dismissButton = {
            PaperTextButton(text = "取消", onClick = onDismiss, color = colors.inkTertiary)
        },
    )
}

/** 主按钮：纸色底上的实心强调色，禁用时只降低颜色、不换成红色。 */
@Composable
private fun PdfPrimaryButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = PaperTheme.colors
    val foreground = if (colors.isDark) Color(0xFF14120F) else Color.White
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = if (enabled) foreground else colors.inkTertiary,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .background(if (enabled) colors.accent else colors.rule)
            .clickable(role = Role.Button, enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    )
}

/** 用系统应用打开原始 PDF：只经 FileProvider 授予临时读权限，不新增权限。 */
fun openPdfInSystem(context: Context, file: File) {
    if (!file.isFile) return
    val uri = runCatching {
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }.getOrNull() ?: return
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/pdf")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}
