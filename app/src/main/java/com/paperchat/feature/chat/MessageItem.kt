package com.paperchat.feature.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.paperchat.data.AttachmentEntity
import com.paperchat.data.CitationEntity
import com.paperchat.data.MessageBranchInfo
import com.paperchat.data.MessageEntity
import com.paperchat.data.MessageRole
import com.paperchat.data.MessageStatus
import com.paperchat.data.history.HistoryCitationText
import com.paperchat.data.reader.ReaderUrls
import com.paperchat.data.usage.CostCalculator
import com.paperchat.data.usage.MessageUsage
import com.paperchat.ui.component.ThinkingDots
import com.paperchat.ui.component.TokenFormat
import com.paperchat.ui.markdown.MarkdownSelectionAction
import com.paperchat.ui.markdown.MarkdownView
import com.paperchat.ui.markdown.MdBlock
import com.paperchat.ui.markdown.MdPlace
import com.paperchat.ui.markdown.isSafeWebUrl
import com.paperchat.ui.markdown.rememberParsedBlocks
import com.paperchat.ui.motion.LocalMotionScale
import com.paperchat.ui.motion.PaperEase
import com.paperchat.ui.motion.inkDissolve
import com.paperchat.ui.theme.PaperTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun MessageItem(
    message: MessageEntity,
    streamingContent: String?,
    streamingReasoning: String?,
    isStreaming: Boolean,
    citations: List<CitationEntity>,
    attachments: List<AttachmentEntity>,
    isSearching: Boolean,
    canContinue: Boolean,
    onRegenerate: () -> Unit,
    onContinue: () -> Unit,
    onQuote: () -> Unit,
    onEdit: () -> Unit,
    onOpenAttachment: (AttachmentEntity) -> Unit,
    onOpenPlace: (CitationEntity) -> Unit = {},
    /** R-07：点击网页来源行进入来源阅读页；地点 / 路线卡仍走 [onOpenPlace]。 */
    onOpenWebSource: (CitationEntity) -> Unit = {},
    /** R-14：点击历史来源行跳回原会话；存在性校验与提示在 ViewModel 里。 */
    onOpenHistory: (CitationEntity) -> Unit = {},
    /** R-07：来源区的展开状态由 `ChatScreen` 持有，返回阅读页后仍保持。 */
    sourcesExpanded: Boolean = false,
    onSourcesExpandedChange: (Boolean) -> Unit = {},
    branchInfo: MessageBranchInfo? = null,
    branchSwitchEnabled: Boolean = true,
    onSwitchBranch: (String) -> Unit = {},
    animateEntrance: Boolean = true,
    actionsEnabled: Boolean = true,
    usage: MessageUsage? = null,
    focusCitationIdx: Int? = null,
    onFocusConsumed: () -> Unit = {},
    focusHighlight: Boolean = false,
    selectionActions: List<MarkdownSelectionAction> = emptyList(),
    /** R-03：长回答目录是否展开；展开状态由 `ChatPage` 统一持有，保证与查找栏互斥。 */
    outlineExpanded: Boolean = false,
    onOutlineExpandedChange: (Boolean) -> Unit = {},
    /** R-12：是否显示助手消息底部的「换模型」入口；门控在 [ModelSwitchRules]。 */
    showSwitchModel: Boolean = false,
    onSwitchModel: () -> Unit = {},
    /** 未同意高德隐私政策时传空字符串，地点 / 路线卡不发起静态图请求。 */
    mapApiKey: String = com.paperchat.BuildConfig.AMAP_WEB_KEY,
    /** 正文 ```map 围栏地点卡的点击入口；缺省 null 时卡片打开高德网页。 */
    onOpenInlinePlace: ((MdPlace) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val content = streamingContent ?: message.content
    val reasoning = streamingReasoning ?: message.reasoning
    val colors = PaperTheme.colors
    // 从摘抄本跳回来时给整条消息铺一层淡墨；1.4 秒后由 ChatPage 撤掉，颜色过渡沿用来源高亮的 240ms。
    val highlightColor by animateColorAsState(
        targetValue = if (focusHighlight) colors.washHighlight else Color.Transparent,
        animationSpec = tween(240),
        label = "messageFocusHighlight",
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(highlightColor),
    ) {
        if (branchInfo != null) {
            BranchSwitcher(
                info = branchInfo,
                enabled = branchSwitchEnabled,
                onSwitchBranch = onSwitchBranch,
            )
        }
        if (message.role == MessageRole.ASSISTANT) {
            AssistantMessage(
                message = message,
                content = content,
                reasoning = reasoning,
                isStreaming = isStreaming,
                isSearching = isSearching,
                canContinue = canContinue,
                citations = citations,
                onRegenerate = onRegenerate,
                onContinue = onContinue,
                onQuote = onQuote,
                onOpenPlace = onOpenPlace,
                onOpenWebSource = onOpenWebSource,
                onOpenHistory = onOpenHistory,
                sourcesExpanded = sourcesExpanded,
                onSourcesExpandedChange = onSourcesExpandedChange,
                animateEntrance = animateEntrance,
                actionsEnabled = actionsEnabled,
                usage = usage,
                focusCitationIdx = focusCitationIdx,
                onFocusConsumed = onFocusConsumed,
                selectionActions = selectionActions,
                outlineExpanded = outlineExpanded,
                onOutlineExpandedChange = onOutlineExpandedChange,
                showSwitchModel = showSwitchModel,
                onSwitchModel = onSwitchModel,
                mapApiKey = mapApiKey,
                onOpenInlinePlace = onOpenInlinePlace,
                modifier = Modifier,
            )
        } else {
            UserMessage(
                message = message,
                attachments = attachments,
                onOpenAttachment = onOpenAttachment,
                onQuote = onQuote,
                onEdit = onEdit,
                actionsEnabled = actionsEnabled,
                modifier = Modifier,
            )
        }
    }
}

@Composable
private fun BranchSwitcher(
    info: MessageBranchInfo,
    enabled: Boolean,
    onSwitchBranch: (String) -> Unit,
) {
    val colors = PaperTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = { info.previousId?.let(onSwitchBranch) },
            enabled = enabled && info.previousId != null,
        ) {
            Icon(
                imageVector = Icons.Rounded.ChevronLeft,
                contentDescription = "上一个分支",
                tint = colors.inkTertiary,
            )
        }
        Text(
            text = "${info.index + 1} / ${info.count}",
            style = MaterialTheme.typography.labelMedium,
            color = colors.inkTertiary,
        )
        IconButton(
            onClick = { info.nextId?.let(onSwitchBranch) },
            enabled = enabled && info.nextId != null,
        ) {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = "下一个分支",
                tint = colors.inkTertiary,
            )
        }
    }
}

@Composable
private fun UserMessage(
    message: MessageEntity,
    attachments: List<AttachmentEntity>,
    onOpenAttachment: (AttachmentEntity) -> Unit,
    onQuote: () -> Unit,
    onEdit: () -> Unit,
    actionsEnabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = PaperTheme.colors
    val clipboard = LocalClipboardManager.current
    val haptics = LocalHapticFeedback.current
    var menuOpen by remember(message.id) { mutableStateOf(false) }
    // 复制后的行内提示：1.5 秒自动消失，状态随消息 id 重置（与助手回答的 copied 同款）。
    var copied by remember(message.id) { mutableStateOf(false) }

    val openMenu: () -> Unit = {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        menuOpen = true
    }

    // 单击留给滚动 / 阅读：气泡上不挂 clickable，点一下没有动作，也不会被读屏读成「可点击」。
    // 菜单只挂在长按上：手势由 detectTapGestures 提供，语义里补一个带 label 的长按动作，
    // TalkBack 的操作菜单因此能读到「长按以打开消息操作」。动作禁用时手势与语义一起撤掉，
    // 免得读屏发现一个按了没反应的入口。
    val menuGesture = if (actionsEnabled) {
        Modifier
            .pointerInput(message.id) {
                detectTapGestures(onLongPress = { openMenu() })
            }
            .semantics(mergeDescendants = true) {
                onLongClick(label = "打开消息操作") {
                    openMenu()
                    true
                }
            }
    } else {
        Modifier
    }

    LaunchedEffect(copied) {
        if (!copied) return@LaunchedEffect
        delay(1_500)
        copied = false
    }

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .widthIn(max = maxWidth * 0.78f)
                .clip(RoundedCornerShape(14.dp))
                .background(colors.washContent)
                .then(menuGesture)
                .testTag("user-message-${message.id}")
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            if (message.content.isNotBlank()) {
                Text(
                    text = message.content,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.inkSecondary,
                )
            }
            if (attachments.isNotEmpty()) {
                if (message.content.isNotBlank()) Spacer(Modifier.height(9.dp))
                MessageAttachmentList(
                    attachments = attachments,
                    onOpen = onOpenAttachment,
                )
            }
            if (copied) {
                Text(
                    text = "已复制",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.inkTertiary,
                    // 独立成语义节点（不并进气泡的合并语义），再以 liveRegion 让读屏播报。
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .semantics(mergeDescendants = true) {
                            liveRegion = LiveRegionMode.Polite
                        }
                        .testTag("user-message-copied"),
                )
            }
        }

        DropdownMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
            containerColor = colors.paperElevated,
            shape = RoundedCornerShape(16.dp),
        ) {
            DropdownMenuItem(
                text = { Text("复制", style = MaterialTheme.typography.bodyMedium, color = colors.ink) },
                onClick = {
                    clipboard.setText(AnnotatedString(message.content))
                    copied = true
                    menuOpen = false
                },
            )
            DropdownMenuItem(
                text = { Text("引用", style = MaterialTheme.typography.bodyMedium, color = colors.ink) },
                onClick = {
                    onQuote()
                    menuOpen = false
                },
            )
            DropdownMenuItem(
                text = {
                    Text("编辑并重发", style = MaterialTheme.typography.bodyMedium, color = colors.ink)
                },
                onClick = {
                    onEdit()
                    menuOpen = false
                },
            )
        }
    }
}

@Composable
private fun AssistantMessage(
    message: MessageEntity,
    content: String,
    reasoning: String,
    isStreaming: Boolean,
    isSearching: Boolean,
    canContinue: Boolean,
    citations: List<CitationEntity>,
    onRegenerate: () -> Unit,
    onContinue: () -> Unit,
    onQuote: () -> Unit,
    onOpenPlace: (CitationEntity) -> Unit,
    onOpenWebSource: (CitationEntity) -> Unit = {},
    onOpenHistory: (CitationEntity) -> Unit = {},
    sourcesExpanded: Boolean = false,
    onSourcesExpandedChange: (Boolean) -> Unit = {},
    animateEntrance: Boolean,
    actionsEnabled: Boolean,
    usage: MessageUsage? = null,
    focusCitationIdx: Int? = null,
    onFocusConsumed: () -> Unit = {},
    selectionActions: List<MarkdownSelectionAction> = emptyList(),
    outlineExpanded: Boolean = false,
    onOutlineExpandedChange: (Boolean) -> Unit = {},
    showSwitchModel: Boolean = false,
    onSwitchModel: () -> Unit = {},
    /** 未同意高德隐私政策时传空字符串，地点 / 路线卡不发起静态图请求。 */
    mapApiKey: String = com.paperchat.BuildConfig.AMAP_WEB_KEY,
    /** 正文 ```map 围栏地点卡的点击入口；缺省 null 时卡片打开高德网页。 */
    onOpenInlinePlace: ((MdPlace) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = PaperTheme.colors
    // 网页 / 地点 / 路线共用 [n]，历史来源用 [hN]：两套编号可能撞车，高亮状态必须分开存。
    var highlighted by remember(message.id) { mutableStateOf<Int?>(null) }
    var highlightedHistory by remember(message.id) { mutableStateOf<Int?>(null) }
    var reasoningExpanded by remember(message.id) { mutableStateOf(false) }
    val sourceRequester = remember { BringIntoViewRequester() }
    val statusHeight = with(LocalDensity.current) {
        MaterialTheme.typography.bodySmall.lineHeight.toDp()
    }

    // R-03：一次解析同时服务正文与目录 —— MarkdownView 通过 parsedBlocks 复用这份块列表。
    val blocks = rememberParsedBlocks(content, isStreaming)
    val outline by produceState<MessageOutline?>(
        initialValue = null,
        content.length,
        blocks,
        isStreaming,
    ) {
        value = if (isStreaming) {
            null
        } else {
            withContext(Dispatchers.Default) { messageOutline(content.length, blocks) }
        }
    }
    // 每个顶层 H1–H3 一个锚点请求器：目录点击后由 LazyColumn 把标题块滚进视口（FR-R03-06）。
    val headingAnchors = remember(blocks) {
        blocks.mapIndexedNotNull { index, block ->
            if (block is MdBlock.Heading && block.level in 1..3) {
                index to BringIntoViewRequester()
            } else {
                null
            }
        }.toMap()
    }
    val messageRequester = remember { BringIntoViewRequester() }
    val headingPositions = remember(blocks) { mutableMapOf<Int, Rect>() }
    val windowHeightPx = LocalWindowInfo.current.containerSize.height
    var highlightedHeading by remember(message.id) { mutableStateOf<Int?>(null) }
    var pendingHeading by remember(message.id) { mutableStateOf<Int?>(null) }
    var outlineNotice by remember(message.id) { mutableStateOf<String?>(null) }

    LaunchedEffect(pendingHeading) {
        val index = pendingHeading ?: return@LaunchedEffect
        pendingHeading = null
        val block = blocks.getOrNull(index)
        val requester = headingAnchors[index]
        if (block is MdBlock.Heading && block.level in 1..3 && requester != null) {
            // 目录刚收起、条目高度还要重排：等一帧再请求定位，免得按旧布局算滚动量。
            withFrameNanos { }
            runCatching { requester.bringIntoView() }
            withFrameNanos { }
            // 自检：LazyColumn 的 BringIntoViewResponder 真把标题块挪进了窗口吗？
            // 拿不到位置（还没布局）时不误判；拿到了却仍在窗口外，就走降级路径。
            val bounds = headingPositions[index]
            val offScreen = bounds != null &&
                windowHeightPx > 0 &&
                (bounds.bottom <= 0f || bounds.top >= windowHeightPx)
            if (offScreen) {
                runCatching { messageRequester.bringIntoView() }
                outlineNotice = "未找到标题位置"
            } else {
                highlightedHeading = index
            }
        } else {
            // 锚点丢了（内容被改写或块已不在）：退回消息顶部，并明确提示，不静默失败。
            runCatching { messageRequester.bringIntoView() }
            outlineNotice = "未找到标题位置"
        }
    }
    LaunchedEffect(highlightedHeading) {
        val current = highlightedHeading ?: return@LaunchedEffect
        delay(1_400)
        if (highlightedHeading == current) highlightedHeading = null
    }
    LaunchedEffect(outlineNotice) {
        if (outlineNotice == null) return@LaunchedEffect
        delay(3_000)
        outlineNotice = null
    }

    // FR-MAP-09：从会话地图跳回来时，直接复用来源区的既有机制 —— 展开来源 + 标记高亮，
    // 不新造视觉样式。ChatPage 已经把这条消息滚进视野，这里只管展开并消费掉请求。
    LaunchedEffect(focusCitationIdx) {
        val index = focusCitationIdx ?: return@LaunchedEffect
        if (citations.any { !it.isHistory && it.idx == index }) {
            onSourcesExpandedChange(true)
            highlighted = index
        }
        onFocusConsumed()
    }

    LaunchedEffect(highlighted) {
        val current = highlighted ?: return@LaunchedEffect
        delay(120)
        runCatching { sourceRequester.bringIntoView() }
        delay(1400)
        if (highlighted == current) highlighted = null
    }

    LaunchedEffect(highlightedHistory) {
        val current = highlightedHistory ?: return@LaunchedEffect
        delay(120)
        runCatching { sourceRequester.bringIntoView() }
        delay(1400)
        if (highlightedHistory == current) highlightedHistory = null
    }

    val citationClickState = rememberUpdatedState(
        newValue = { index: Int ->
            if (citations.any { !it.isHistory && it.idx == index }) {
                onSourcesExpandedChange(true)
                highlighted = index
            }
        },
    )
    val onCitationClick: (Int) -> Unit = remember {
        { index -> citationClickState.value(index) }
    }
    // R-14：点击 [hN] 只展开来源区并高亮对应历史行，不直接跳会话。
    val historyClickState = rememberUpdatedState(
        newValue = { index: Int ->
            if (citations.any { it.isHistory && it.idx == index }) {
                onSourcesExpandedChange(true)
                highlightedHistory = index
            }
        },
    )
    val onHistoryCitationClick: (Int) -> Unit = remember {
        { index -> historyClickState.value(index) }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .bringIntoViewRequester(messageRequester),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            Modifier
                .padding(top = 9.dp)
                .size(4.dp)
                .background(colors.inkTertiary, CircleShape),
        )
        Spacer(Modifier.width(10.dp))

        Column(Modifier.weight(1f)) {
            if (reasoning.isNotBlank()) {
                ReasoningSection(
                    reasoning = reasoning,
                    streaming = isStreaming && content.isBlank(),
                    expanded = reasoningExpanded,
                    onToggle = { reasoningExpanded = !reasoningExpanded },
                )
                if (content.isNotBlank()) Spacer(Modifier.height(10.dp))
            }

            outline?.let { currentOutline ->
                OutlineSection(
                    outline = currentOutline,
                    expanded = outlineExpanded,
                    onToggle = { onOutlineExpandedChange(!outlineExpanded) },
                    onSelect = { entry ->
                        onOutlineExpandedChange(false)
                        pendingHeading = entry.blockIndex
                    },
                )
                outlineNotice?.let { notice ->
                    Text(
                        text = notice,
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.inkTertiary,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                Spacer(Modifier.height(4.dp))
            }

            when {
                content.isBlank() && isStreaming -> {
                    if (reasoning.isBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ThinkingDots(Modifier.size(42.dp, 16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (isSearching) "正在翻阅资料…" else "正在思考…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.inkTertiary,
                            )
                        }
                    }
                }

                content.isNotBlank() -> {
                    MarkdownView(
                        content = content,
                        streaming = isStreaming,
                        animateEntrance = animateEntrance,
                        onCitationClick = onCitationClick,
                        selectionActions = selectionActions,
                        parsedBlocks = blocks,
                        headingAnchors = headingAnchors,
                        headingPositions = headingPositions,
                        highlightedHeadingIndex = highlightedHeading,
                        onHistoryCitationClick = onHistoryCitationClick,
                        onOpenInlinePlace = onOpenInlinePlace,
                    )
                }

                else -> {
                    Text(
                        text = "没有收到内容",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.inkTertiary,
                    )
                }
            }

            if (isStreaming && isSearching && content.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .height(statusHeight),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ThinkingDots(Modifier.size(36.dp, 14.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "正在翻阅资料…",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkTertiary,
                    )
                }
            }

            if (!isStreaming) {
                if (message.status == MessageStatus.STOPPED) {
                    Text(
                        text = "已停止",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.inkTertiary,
                        modifier = Modifier.padding(top = 5.dp),
                    )
                }

                if (message.status == MessageStatus.FAILED && !message.error.isNullOrBlank()) {
                    Text(
                        text = message.error.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.danger,
                        modifier = Modifier.padding(top = 5.dp),
                    )
                }

                if (content.isNotBlank() && citations.isNotEmpty()) {
                    SourcesSection(
                        citations = citations,
                        highlighted = highlighted,
                        highlightedHistory = highlightedHistory,
                        expanded = sourcesExpanded,
                        requester = sourceRequester,
                        onToggle = { onSourcesExpandedChange(!sourcesExpanded) },
                        onOpenPlace = onOpenPlace,
                        onOpenWebSource = onOpenWebSource,
                        onOpenHistory = onOpenHistory,
                        mapApiKey = mapApiKey,
                    )
                }

                if (content.isNotBlank()) {
                    AssistantFooter(
                        content = content,
                        onRegenerate = onRegenerate,
                        onQuote = onQuote,
                        actionsEnabled = actionsEnabled,
                        showSwitchModel = showSwitchModel,
                        onSwitchModel = onSwitchModel,
                    )
                    usage?.let { AssistantUsageLine(it) }
                    Text(
                        text = "内容由 AI 生成，请自行核实",
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 10.5.sp),
                        color = colors.inkTertiary,
                        modifier = Modifier.padding(top = 7.dp),
                    )
                }

                if (message.status == MessageStatus.FAILED || message.status == MessageStatus.STOPPED) {
                    Row(
                        modifier = Modifier.padding(top = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (content.isNotBlank() && canContinue) {
                            Text(
                                text = "继续生成",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.accent,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clickable(
                                        enabled = actionsEnabled,
                                        role = Role.Button,
                                        onClick = onContinue,
                                    )
                                    .padding(vertical = 4.dp),
                            )
                        }
                        Text(
                            text = "重试",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.accent,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clickable(
                                    enabled = actionsEnabled,
                                    role = Role.Button,
                                    onClick = onRegenerate,
                                )
                                .padding(vertical = 4.dp),
                        )
                        // R-12：没有正文时底部动作区不出现，入口放在这一行；有正文时由
                        // AssistantFooter 的「复制 / 引用 / 重写 / 换模型」统一提供，避免重复。
                        if (content.isBlank() && showSwitchModel) {
                            Text(
                                text = "换模型",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.accent,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clickable(
                                        enabled = actionsEnabled,
                                        role = Role.Button,
                                        onClick = onSwitchModel,
                                    )
                                    .padding(vertical = 4.dp)
                                    .testTag("message-switch-model"),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReasoningSection(
    reasoning: String,
    streaming: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val colors = PaperTheme.colors
    val motionScale = LocalMotionScale.current.coerceIn(0f, 1f)
    val expandDuration = (240 * motionScale).toInt()
    val collapseDuration = (180 * motionScale).toInt()
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 90f else 0f,
        animationSpec = tween(expandDuration, easing = PaperEase),
        label = "reasoningChevron",
    )

    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clickable(role = Role.Button, onClick = onToggle)
                .testTag("reasoning-toggle")
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = colors.inkTertiary,
                modifier = Modifier
                    .size(14.dp)
                    .graphicsLayer {
                        rotationZ = if (motionScale <= 0f) {
                            if (expanded) 90f else 0f
                        } else {
                            chevronRotation
                        }
                    },
            )
            Spacer(Modifier.width(3.dp))
            Text(
                text = "思考过程",
                style = MaterialTheme.typography.labelMedium,
                color = colors.inkTertiary,
            )
            if (streaming) {
                Spacer(Modifier.width(8.dp))
                ThinkingDots(Modifier.size(32.dp, 12.dp))
            }
        }
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(tween(expandDuration, easing = PaperEase)) +
                expandVertically(
                    animationSpec = tween(expandDuration, easing = PaperEase),
                    expandFrom = Alignment.Top,
                ),
            exit = fadeOut(tween(collapseDuration)) +
                shrinkVertically(
                    animationSpec = tween(collapseDuration),
                    shrinkTowards = Alignment.Top,
                ),
        ) {
            Text(
                text = reasoning,
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkSecondary,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.washSubtle)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
            )
        }
    }
}

@Composable
private fun SourcesSection(
    citations: List<CitationEntity>,
    highlighted: Int?,
    highlightedHistory: Int?,
    expanded: Boolean,
    requester: BringIntoViewRequester,
    onToggle: () -> Unit,
    onOpenPlace: (CitationEntity) -> Unit,
    onOpenWebSource: (CitationEntity) -> Unit,
    onOpenHistory: (CitationEntity) -> Unit,
    mapApiKey: String,
) {
    val colors = PaperTheme.colors
    // R-14：网页 / 地点 / 路线在前，历史来源在后；组内按 idx 升序。
    val ordered = remember(citations) {
        citations.sortedWith(compareBy<CitationEntity>({ if (it.isHistory) 1 else 0 }, { it.idx }))
    }
    val visible = if (expanded) ordered else ordered.take(2)
    val webTotal = ordered.count { !it.isHistory }
    val historyTotal = ordered.count { it.isHistory }
    val visibleWeb = visible.filterNot { it.isHistory }
    val visibleHistory = visible.filter { it.isHistory }
    val uriHandler = LocalUriHandler.current
    // R-07：不可读的来源不跳页，只在这里给一次行内提示（失败不弹窗）。
    var notice by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(notice) {
        if (notice == null) return@LaunchedEffect
        delay(4_000)
        notice = null
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp),
    ) {
        HorizontalDivider(color = colors.rule.copy(alpha = 0.75f))
        if (visibleWeb.isNotEmpty()) {
            Text(
                text = "来源 · $webTotal",
                style = MaterialTheme.typography.labelMedium,
                color = colors.inkTertiary,
                modifier = Modifier.padding(top = 9.dp, bottom = 5.dp),
            )
        }

        visibleWeb.forEach { citation ->
            when {
                citation.isRoute -> RouteCard(
                    citation = citation,
                    apiKey = mapApiKey,
                    onOpen = { onOpenPlace(citation) },
                    modifier = Modifier.padding(vertical = 3.dp),
                )

                citation.isPlace -> PlaceCard(
                    citation = citation,
                    apiKey = mapApiKey,
                    onOpen = { onOpenPlace(citation) },
                    // 高亮沿用来源行那一套（wash 加深 240ms），从会话地图跳回来时能看出是哪一条。
                    highlighted = highlighted == citation.idx,
                    modifier = Modifier.padding(vertical = 3.dp),
                )

                else -> SourceRow(
                    citation = citation,
                    highlighted = highlighted == citation.idx,
                    requester = requester,
                    onOpen = {
                        val reason = ReaderUrls.rejectionForReader(citation.url)
                        if (reason == null) {
                            onOpenWebSource(citation)
                        } else {
                            notice = reason
                            // 保留浏览器入口：HTTP / HTTPS 的来源仍可从系统浏览器打开。
                            if (isSafeWebUrl(citation.url)) {
                                runCatching { uriHandler.openUri(citation.url) }
                            }
                        }
                    },
                )
            }
        }

        if (visibleHistory.isNotEmpty()) {
            Text(
                text = "历史会话 · $historyTotal",
                style = MaterialTheme.typography.labelMedium,
                color = colors.inkTertiary,
                modifier = Modifier.padding(top = 9.dp, bottom = 5.dp),
            )
            visibleHistory.forEach { citation ->
                HistorySourceRow(
                    citation = citation,
                    highlighted = highlightedHistory == citation.idx,
                    requester = requester,
                    onOpen = { onOpenHistory(citation) },
                )
            }
        }

        notice?.let { message ->
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkTertiary,
                modifier = Modifier
                    .padding(top = 4.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .testTag("source-notice"),
            )
        }

        if (citations.size > 2) {
            Text(
                text = if (expanded) {
                    "收起来源"
                } else {
                    "展开其余 ${citations.size - 2} 条"
                },
                style = MaterialTheme.typography.labelMedium,
                color = colors.accent.copy(alpha = 0.85f),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clickable(role = Role.Button, onClick = onToggle)
                    .padding(top = 4.dp, bottom = 2.dp),
            )
        }
    }
}

/**
 * R-14：历史来源行。
 *
 * 标题是会话标题快照，副标题「角色 · 时间」，片段两行省略；不显示域名与外链按钮，
 * 点击交给 [onOpen] 走会话跳转（不用 `LocalUriHandler`）。
 */
@Composable
private fun HistorySourceRow(
    citation: CitationEntity,
    highlighted: Boolean,
    requester: BringIntoViewRequester,
    onOpen: () -> Unit,
) {
    val colors = PaperTheme.colors
    val background by animateColorAsState(
        targetValue = if (highlighted) colors.washHighlight else Color.Transparent,
        animationSpec = tween(240),
        label = "historySourceHighlight",
    )
    val bringModifier = if (highlighted) {
        Modifier.bringIntoViewRequester(requester)
    } else {
        Modifier
    }
    val excerpt = HistoryCitationText.excerpt(citation)
    val subtitle = HistoryCitationText.subtitle(citation)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(bringModifier)
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .background(background)
            .semantics { selected = highlighted }
            .testTag("history-source-${citation.idx}")
            .clickable(role = Role.Button, onClick = onOpen)
            .padding(horizontal = 7.dp, vertical = 7.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(colors.washContent),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.History,
                contentDescription = null,
                tint = colors.inkSecondary,
                modifier = Modifier.size(13.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = "[h${citation.idx}] ${citation.title}",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (excerpt.isNotBlank()) {
                Text(
                    text = excerpt,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun SourceRow(
    citation: CitationEntity,
    highlighted: Boolean,
    requester: BringIntoViewRequester,
    onOpen: () -> Unit,
) {
    val colors = PaperTheme.colors
    val background by animateColorAsState(
        targetValue = if (highlighted) colors.washHighlight else Color.Transparent,
        animationSpec = tween(240),
        label = "sourceHighlight",
    )
    val initial = citation.domain?.firstOrNull()?.uppercase() ?: "·"
    val bringModifier = if (highlighted) {
        Modifier.bringIntoViewRequester(requester)
    } else {
        Modifier
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(bringModifier)
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .background(background)
            .semantics { selected = highlighted }
            .testTag("source-row-${citation.idx}")
            // R-07：网页来源改为进入应用内阅读页，不再直接跳浏览器。
            .clickable(role = Role.Button, onClick = onOpen)
            .padding(horizontal = 7.dp, vertical = 7.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(colors.washContent),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = initial,
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 10.sp),
                color = colors.inkSecondary,
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = "[${citation.idx}] ${citation.title}",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = citation.domain.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!citation.snippet.isNullOrBlank()) {
                Text(
                    text = citation.snippet.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun AssistantFooter(
    content: String,
    onRegenerate: () -> Unit,
    onQuote: () -> Unit,
    actionsEnabled: Boolean,
    showSwitchModel: Boolean = false,
    onSwitchModel: () -> Unit = {},
) {
    val colors = PaperTheme.colors
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1200)
            copied = false
        }
    }

    Row(
        modifier = Modifier.padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FooterAction(
            label = if (copied) "已复制" else "复制",
            icon = Icons.Rounded.ContentCopy,
            onClick = {
                clipboard.setText(AnnotatedString(content))
                copied = true
            },
        )
        FooterAction(
            label = "引用",
            icon = Icons.Rounded.FormatQuote,
            enabled = actionsEnabled,
            onClick = onQuote,
        )
        FooterAction(
            label = "重写",
            icon = Icons.Rounded.Refresh,
            enabled = actionsEnabled,
            onClick = onRegenerate,
        )
        // R-12：显式换模型重答 —— 与「复制 / 引用 / 重写」同层级的文字按钮，排在最后。
        if (showSwitchModel) {
            FooterAction(
                label = "换模型",
                icon = Icons.Rounded.SwapHoriz,
                enabled = actionsEnabled,
                onClick = onSwitchModel,
                tag = "message-switch-model",
            )
        }
    }
}

@Composable
private fun AssistantUsageLine(usage: MessageUsage) {
    val colors = PaperTheme.colors
    val speedText = TokenFormat.speed(usage.tokensPerSecond)
    // R-08：只有价格与 Token 都存在时才追加估算金额，未设置时不显示，避免噪声。
    val costText = CostCalculator.inlineText(usage.cost)
    val text = when {
        usage.fullyUnreported -> "用量未回报"
        else -> buildString {
            append("${TokenFormat.exact(usage.totalTokens)} Token")
            if (speedText != null) append(" · $speedText")
            if (costText != null) append(" · $costText")
        }
    }
    val description = if (usage.fullyUnreported) {
        "本次回答用量未回报"
    } else {
        buildString {
            append("输入 ${TokenFormat.exact(usage.inputTokens)} Token，")
            append("输出 ${TokenFormat.exact(usage.outputTokens)} Token，")
            append("总计 ${TokenFormat.exact(usage.totalTokens)} Token")
            if (speedText != null) append("，生成速度 $speedText")
            CostCalculator.spoken(usage.cost)?.let { append("，估算成本 $it") }
        }
    }
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium.copy(fontSize = 10.5.sp),
        color = colors.inkTertiary,
        modifier = Modifier
            .padding(top = 4.dp)
            .semantics { contentDescription = description },
    )
}

@Composable
private fun FooterAction(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    enabled: Boolean = true,
    onClick: () -> Unit,
    tag: String? = null,
) {
    val colors = PaperTheme.colors
    Row(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.inkTertiary.copy(alpha = if (enabled) 1f else 0.4f),
            modifier = Modifier.size(12.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
            color = colors.inkTertiary.copy(alpha = if (enabled) 1f else 0.4f),
        )
    }
}

/**
 * 长回答目录（FR-R03-05）：正文顶部的「目录 · N」文字按钮 + 内联展开的目录列表。
 *
 * 按钮不是图标按钮：次级墨色文字，展开态换成 accent。目录本体限高 240dp 可滚动、
 * 进出用 [inkDissolve]，不新造悬浮面板或底部弹窗。
 */
@Composable
private fun OutlineSection(
    outline: MessageOutline,
    expanded: Boolean,
    onToggle: () -> Unit,
    onSelect: (OutlineEntry) -> Unit,
) {
    val colors = PaperTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "目录 · ${outline.totalCount}",
            style = MaterialTheme.typography.labelLarge,
            color = if (expanded) colors.accent else colors.inkSecondary,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clickable(role = Role.Button, onClick = onToggle)
                .padding(horizontal = 4.dp, vertical = 4.dp)
                .semantics { contentDescription = "目录，${outline.totalCount} 个标题" },
        )
    }

    val panelProgress by animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = tween(durationMillis = 200, easing = PaperEase),
        label = "messageOutlinePanel",
    )
    if (panelProgress <= 0.001f) return

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 240.dp)
            .verticalScroll(rememberScrollState())
            .inkDissolve(progress = panelProgress, seed = 0.41f)
            .padding(vertical = 2.dp),
    ) {
        outline.entries.forEach { entry ->
            OutlineRow(entry = entry, onSelect = onSelect)
        }
        if (outline.hiddenCount > 0) {
            Text(
                text = "其余 ${outline.hiddenCount} 个标题未显示",
                style = MaterialTheme.typography.labelMedium,
                color = colors.inkTertiary,
                modifier = Modifier.padding(start = 4.dp, top = 6.dp, bottom = 4.dp),
            )
        }
    }
}

@Composable
private fun OutlineRow(
    entry: OutlineEntry,
    onSelect: (OutlineEntry) -> Unit,
) {
    val colors = PaperTheme.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clickable(role = Role.Button) { onSelect(entry) }
            .padding(start = (4 + outlineIndentDp(entry.level)).dp, end = 8.dp)
            .semantics { contentDescription = "H${entry.level}，${entry.fullTitle}" },
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = entry.title,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.inkSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
