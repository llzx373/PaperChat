package com.paperchat.feature.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.SelectionState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.paperchat.data.library.LibrarySaveResult
import com.paperchat.data.reader.ReaderArticle
import com.paperchat.data.reader.ReaderArticleAttachResult
import com.paperchat.data.reader.ReaderPage
import com.paperchat.ui.markdown.MarkdownSelectionAction
import com.paperchat.ui.markdown.isSafeWebUrl
import com.paperchat.ui.markdown.markdownSelectionMenu
import com.paperchat.ui.theme.PaperTheme
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 段落数超过这个值改用 `LazyColumn`，避免一次测量十万字。 */
internal const val READER_LAZY_PARAGRAPH_THRESHOLD = 2_000
private const val READER_NOTICE_MILLIS = 4_000L

/** R-15A / R-15B：阅读页动作的忙碌态，同一时刻只允许一个动作。 */
private enum class ReaderArticleAction { ASK, SAVE }

/**
 * R-07：来源阅读页（接 ViewModel 的入口）。
 *
 * 只做「把一条来源读成一张纸」：进入时加载、离开时取消；页面本身是纯展示，
 * 便于仪器测试直接注入 [ReaderUiState]。
 */
@Composable
fun ReaderRoute(
    viewModel: ReaderViewModel,
    url: String,
    title: String?,
    domain: String?,
    selectionActions: List<MarkdownSelectionAction>,
    hasConversation: Boolean = true,
    attachmentsAllowed: Boolean = true,
    onAskArticle: (ReaderArticle, (ReaderArticleAttachResult) -> Unit) -> Unit = { _, onResult ->
        onResult(ReaderArticleAttachResult.Unavailable("暂不可用"))
    },
    onSaveArticle: (ReaderArticle, (LibrarySaveResult) -> Unit) -> Unit = { _, onResult ->
        onResult(LibrarySaveResult.Failed("暂不可用"))
    },
    onBack: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(url) { viewModel.open(url, title, domain) }
    DisposableEffect(url) {
        onDispose { viewModel.cancel() }
    }

    ReaderScreen(
        state = state,
        selectionActions = selectionActions,
        hasConversation = hasConversation,
        attachmentsAllowed = attachmentsAllowed,
        onAskArticle = onAskArticle,
        onSaveArticle = onSaveArticle,
        onBack = onBack,
        onRetry = viewModel::retry,
        onRefresh = viewModel::refresh,
        onNotice = viewModel::showNotice,
        onConsumeNotice = viewModel::consumeNotice,
    )
}

/**
 * 阅读页的纯状态视图：顶栏、副标题、加载 / 失败 / 正文三态。
 *
 * 「在浏览器打开」继续用 [isSafeWebUrl] 兜底，只允许 HTTP / HTTPS；
 * 「复制链接」复制原始 URL 并给出行内提示。
 */
@Composable
fun ReaderScreen(
    state: ReaderUiState,
    selectionActions: List<MarkdownSelectionAction> = emptyList(),
    hasConversation: Boolean = true,
    attachmentsAllowed: Boolean = true,
    onAskArticle: (ReaderArticle, (ReaderArticleAttachResult) -> Unit) -> Unit = { _, onResult ->
        onResult(ReaderArticleAttachResult.Unavailable("暂不可用"))
    },
    onSaveArticle: (ReaderArticle, (LibrarySaveResult) -> Unit) -> Unit = { _, onResult ->
        onResult(LibrarySaveResult.Failed("暂不可用"))
    },
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onRefresh: () -> Unit,
    onNotice: (String) -> Unit,
    onConsumeNotice: () -> Unit = {},
) {
    val colors = PaperTheme.colors
    val uriHandler = LocalUriHandler.current
    val clipboard = LocalClipboardManager.current
    var menuOpen by remember { mutableStateOf(false) }
    var busyAction by remember { mutableStateOf<ReaderArticleAction?>(null) }

    val content = state.status as? ReaderStatus.Content
    val displayTitle = content?.page?.title?.takeIf { it.isNotBlank() }
        ?: state.title.takeIf { it.isNotBlank() }
        ?: state.domain
    val displayDomain = content?.page?.domain?.takeIf { it.isNotBlank() }
        ?: state.domain

    fun openInBrowser() {
        val url = state.url
        if (!isSafeWebUrl(url)) {
            onNotice("这个链接不是网页地址，只能在浏览器中打开")
            return
        }
        runCatching { uriHandler.openUri(url) }
            .onFailure { onNotice("没有可用的浏览器") }
    }

    fun copyLink() {
        if (state.url.isBlank()) return
        clipboard.setText(AnnotatedString(state.url))
        onNotice("已复制链接")
    }

    LaunchedEffect(state.notice) {
        if (state.notice == null) return@LaunchedEffect
        delay(READER_NOTICE_MILLIS)
        onConsumeNotice()
    }

    Column(modifier = Modifier.fillMaxSize().testTag("reader-page")) {
        PaperTopBar(
            start = {
                PaperIcon(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回",
                    onClick = onBack,
                )
            },
            center = {
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .padding(horizontal = 2.dp)
                        .testTag("reader-title"),
                )
            },
            end = {
                PaperIcon(
                    icon = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = "在浏览器打开",
                    onClick = { openInBrowser() },
                )
                Box {
                    PaperIcon(
                        icon = Icons.Rounded.MoreVert,
                        contentDescription = "更多",
                        onClick = { menuOpen = true },
                    )
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                        containerColor = colors.paperElevated,
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text("刷新", style = MaterialTheme.typography.bodyMedium, color = colors.ink)
                            },
                            onClick = {
                                menuOpen = false
                                onRefresh()
                            },
                            modifier = Modifier.testTag("reader-refresh"),
                        )
                        DropdownMenuItem(
                            text = {
                                Text("复制链接", style = MaterialTheme.typography.bodyMedium, color = colors.ink)
                            },
                            onClick = {
                                menuOpen = false
                                copyLink()
                            },
                            modifier = Modifier.testTag("reader-copy-link"),
                        )
                    }
                }
            },
        )

        ReaderSubtitle(
            domain = displayDomain,
            fetchedAt = content?.page?.fetchedAt,
            fromCache = content?.fromCache == true,
            stale = content?.stale == true,
        )

        // R-15A / R-15B：正文就绪时提供整篇提问与存入资料架；没有会话时禁用「问整篇」。
        if (content != null) {
            val article = ReaderArticle(
                url = content.page.url,
                title = displayTitle,
                domain = displayDomain,
                text = content.page.text,
                truncated = content.page.truncated,
            )
            ReaderArticleActions(
                showAsk = attachmentsAllowed,
                hasConversation = hasConversation,
                busyAction = busyAction,
                onAsk = {
                    if (busyAction == null && hasConversation) {
                        busyAction = ReaderArticleAction.ASK
                        onAskArticle(article) { result ->
                            busyAction = null
                            when (result) {
                                ReaderArticleAttachResult.Added -> Unit
                                is ReaderArticleAttachResult.Unavailable -> onNotice(result.message)
                                is ReaderArticleAttachResult.Failed -> onNotice(result.message)
                            }
                        }
                    }
                },
                onSave = {
                    if (busyAction == null) {
                        busyAction = ReaderArticleAction.SAVE
                        onSaveArticle(article) { result ->
                            busyAction = null
                            onNotice(
                                when (result) {
                                    is LibrarySaveResult.Saved -> "已存入资料架"
                                    is LibrarySaveResult.Duplicate -> "这个来源已在资料架"
                                    is LibrarySaveResult.Failed -> result.message
                                },
                            )
                        }
                    }
                },
            )
        }

        // R-07：刷新时保留正文，只在顶部显示细进度线（不换成整页加载态）。
        if (state.refreshing) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .testTag("reader-refreshing"),
                color = colors.accent,
                trackColor = colors.rule,
            )
        }

        state.notice?.let { notice ->
            ReaderNotice(message = notice, onDismiss = onConsumeNotice)
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            when (val status = state.status) {
                ReaderStatus.Loading -> ReaderLoading()

                is ReaderStatus.Error -> ReaderFailure(
                    reason = status.reason,
                    canRetry = status.canRetry,
                    onRetry = onRetry,
                    onOpenInBrowser = { openInBrowser() },
                )

                is ReaderStatus.Content -> ReaderContent(
                    page = status.page,
                    selectionActions = selectionActions,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
private fun ReaderArticleActions(
    showAsk: Boolean,
    hasConversation: Boolean,
    busyAction: ReaderArticleAction?,
    onAsk: () -> Unit,
    onSave: () -> Unit,
) {
    val colors = PaperTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 17.dp, vertical = 1.dp)
            .testTag("reader-actions"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (showAsk) {
            PaperTextButton(
                text = if (busyAction == ReaderArticleAction.ASK) "正在加入…" else "问整篇",
                onClick = onAsk,
                color = colors.accent,
                style = MaterialTheme.typography.labelMedium,
                enabled = hasConversation && busyAction == null,
            )
            if (!hasConversation) {
                Text(
                    text = "请先打开一个会话",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.inkTertiary,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
        }
        Spacer(Modifier.weight(1f))
        PaperTextButton(
            text = if (busyAction == ReaderArticleAction.SAVE) "正在保存…" else "存入资料架",
            onClick = onSave,
            color = colors.inkSecondary,
            style = MaterialTheme.typography.labelMedium,
            enabled = busyAction == null,
        )
    }
}

@Composable
private fun ReaderSubtitle(
    domain: String,
    fetchedAt: Long?,
    fromCache: Boolean,
    stale: Boolean,
) {
    val colors = PaperTheme.colors
    val metaStyle = MaterialTheme.typography.bodySmall.copy(color = colors.inkTertiary)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 17.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (domain.isNotBlank()) {
            Text(
                text = domain,
                style = metaStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        if (fetchedAt != null) {
            Text(
                text = (if (domain.isBlank()) "" else " · ") + readerStampLabel(fetchedAt, fromCache),
                style = metaStyle,
                maxLines = 1,
                modifier = Modifier.testTag("reader-stamp"),
            )
        }
        if (fromCache) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (stale) "缓存已过期" else "缓存",
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
                color = colors.inkSecondary,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(colors.washSubtle)
                    .padding(horizontal = 6.dp, vertical = 1.dp)
                    .testTag("reader-cache-badge"),
            )
        }
    }
}

@Composable
private fun ReaderNotice(message: String, onDismiss: () -> Unit) {
    val colors = PaperTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 15.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = colors.inkTertiary,
            modifier = Modifier
                .weight(1f)
                .semantics { liveRegion = LiveRegionMode.Polite }
                .testTag("reader-notice"),
        )
        PaperTextButton(
            text = "知道了",
            onClick = onDismiss,
            color = colors.inkTertiary,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

@Composable
private fun ReaderLoading() {
    val colors = PaperTheme.colors
    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("reader-loading"),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "正在读取…",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.inkTertiary,
            )
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(
                modifier = Modifier
                    .width(96.dp)
                    .height(2.dp),
                color = colors.accent,
                trackColor = colors.rule,
            )
        }
    }
}

@Composable
private fun ReaderFailure(
    reason: String,
    canRetry: Boolean,
    onRetry: () -> Unit,
    onOpenInBrowser: () -> Unit,
) {
    val colors = PaperTheme.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp)
            .testTag("reader-error"),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "无法读取这个页面",
            style = MaterialTheme.typography.titleMedium,
            color = colors.ink,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = reason,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.inkSecondary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (canRetry) {
                PaperTextButton(
                    text = "重试",
                    onClick = onRetry,
                    color = colors.accent,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            PaperTextButton(
                text = "在浏览器打开",
                onClick = onOpenInBrowser,
                color = colors.inkSecondary,
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

@Composable
private fun ReaderContent(
    page: ReaderPage,
    selectionActions: List<MarkdownSelectionAction>,
    modifier: Modifier = Modifier,
) {
    val paragraphs = remember(page.text) { readerParagraphs(page.text) }
    val selection = remember { SelectionState() }
    val bodyStyle = MaterialTheme.typography.bodyLarge

    SelectionContainer(
        modifier = modifier
            .testTag("reader-content")
            .markdownSelectionMenu(selectionActions, selection),
        state = selection,
    ) {
        if (paragraphs.size > READER_LAZY_PARAGRAPH_THRESHOLD) {
            LazyColumn(
                state = rememberLazyListState(),
                contentPadding = PaddingValues(horizontal = 17.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(count = paragraphs.size, key = { it }) { index ->
                    ReaderParagraph(paragraphs[index], bodyStyle)
                }
                if (page.truncated) {
                    item(key = "truncated") { ReaderTruncatedNote() }
                }
            }
        } else {
            // 以抓取时间做 key：刷新成功后回到顶部，旋转 / 字体缩放时仍由 rememberScrollState 保留位置。
            androidx.compose.runtime.key(page.fetchedAt) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 17.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    paragraphs.forEach { paragraph ->
                        ReaderParagraph(paragraph, bodyStyle)
                    }
                    if (page.truncated) ReaderTruncatedNote()
                }
            }
        }
    }
}

@Composable
private fun ReaderParagraph(text: String, style: androidx.compose.ui.text.TextStyle) {
    Text(
        text = text,
        style = style,
        color = PaperTheme.colors.ink,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ReaderTruncatedNote() {
    Text(
        text = "内容过长，已截断",
        style = MaterialTheme.typography.bodySmall,
        color = PaperTheme.colors.inkTertiary,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            .testTag("reader-truncated"),
    )
}

/** 正文按行切段：段落间距 12dp 由布局给，空行不单独占位。 */
internal fun readerParagraphs(text: String): List<String> =
    text.split('\n').map { it.trim() }.filter { it.isNotEmpty() }

/** 副标题时间：缓存命中给「缓存于 yyyy-MM-dd HH:mm」，本次抓取给「刚刚读取」。 */
internal fun readerStampLabel(
    fetchedAt: Long,
    fromCache: Boolean,
    zone: ZoneId = ZoneId.systemDefault(),
): String {
    if (!fromCache) return "刚刚读取"
    val formatted = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
        .format(Instant.ofEpochMilli(fetchedAt).atZone(zone))
    return "缓存于 $formatted"
}
