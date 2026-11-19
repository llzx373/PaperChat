package com.paperchat.feature.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Refresh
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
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
import com.paperchat.data.usage.MessageUsage
import com.paperchat.ui.component.ThinkingDots
import com.paperchat.ui.component.TokenFormat
import com.paperchat.ui.markdown.MarkdownSelectionAction
import com.paperchat.ui.markdown.MarkdownView
import com.paperchat.ui.motion.LocalMotionScale
import com.paperchat.ui.motion.PaperEase
import com.paperchat.ui.theme.PaperTheme
import kotlinx.coroutines.delay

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
                animateEntrance = animateEntrance,
                actionsEnabled = actionsEnabled,
                usage = usage,
                focusCitationIdx = focusCitationIdx,
                onFocusConsumed = onFocusConsumed,
                selectionActions = selectionActions,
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

@OptIn(ExperimentalFoundationApi::class)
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

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .widthIn(max = maxWidth * 0.78f)
                .clip(RoundedCornerShape(14.dp))
                .background(colors.washContent)
                .combinedClickable(
                    enabled = actionsEnabled,
                    onClick = { menuOpen = true },
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        menuOpen = true
                    },
                )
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
    animateEntrance: Boolean,
    actionsEnabled: Boolean,
    usage: MessageUsage? = null,
    focusCitationIdx: Int? = null,
    onFocusConsumed: () -> Unit = {},
    selectionActions: List<MarkdownSelectionAction> = emptyList(),
    modifier: Modifier = Modifier,
) {
    val colors = PaperTheme.colors
    var highlighted by remember(message.id) { mutableStateOf<Int?>(null) }
    var sourcesExpanded by remember(message.id) { mutableStateOf(false) }
    var reasoningExpanded by remember(message.id) { mutableStateOf(false) }
    val sourceRequester = remember { BringIntoViewRequester() }
    val statusHeight = with(LocalDensity.current) {
        MaterialTheme.typography.bodySmall.lineHeight.toDp()
    }

    // FR-MAP-09：从会话地图跳回来时，直接复用来源区的既有机制 —— 展开来源 + 标记高亮，
    // 不新造视觉样式。ChatPage 已经把这条消息滚进视野，这里只管展开并消费掉请求。
    LaunchedEffect(focusCitationIdx) {
        val index = focusCitationIdx ?: return@LaunchedEffect
        if (citations.any { it.idx == index }) {
            sourcesExpanded = true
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

    val citationClickState = rememberUpdatedState(
        newValue = { index: Int ->
            if (citations.any { it.idx == index }) {
                sourcesExpanded = true
                highlighted = index
            }
        },
    )
    val onCitationClick: (Int) -> Unit = remember {
        { index -> citationClickState.value(index) }
    }

    Row(
        modifier = modifier.fillMaxWidth(),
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
                        expanded = sourcesExpanded,
                        requester = sourceRequester,
                        onToggle = { sourcesExpanded = !sourcesExpanded },
                        onOpenPlace = onOpenPlace,
                    )
                }

                if (content.isNotBlank()) {
                    AssistantFooter(
                        content = content,
                        onRegenerate = onRegenerate,
                        onQuote = onQuote,
                        actionsEnabled = actionsEnabled,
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
    expanded: Boolean,
    requester: BringIntoViewRequester,
    onToggle: () -> Unit,
    onOpenPlace: (CitationEntity) -> Unit,
) {
    val colors = PaperTheme.colors
    val visible = if (expanded) citations else citations.take(2)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp),
    ) {
        HorizontalDivider(color = colors.rule.copy(alpha = 0.75f))
        Text(
            text = "来源 · ${citations.size}",
            style = MaterialTheme.typography.labelMedium,
            color = colors.inkTertiary,
            modifier = Modifier.padding(top = 9.dp, bottom = 5.dp),
        )

        visible.forEach { citation ->
            when {
                citation.isRoute -> RouteCard(
                    citation = citation,
                    apiKey = com.paperchat.BuildConfig.AMAP_WEB_KEY,
                    onOpen = { onOpenPlace(citation) },
                    modifier = Modifier.padding(vertical = 3.dp),
                )

                citation.isPlace -> PlaceCard(
                    citation = citation,
                    apiKey = com.paperchat.BuildConfig.AMAP_WEB_KEY,
                    onOpen = { onOpenPlace(citation) },
                    // 高亮沿用来源行那一套（wash 加深 240ms），从会话地图跳回来时能看出是哪一条。
                    highlighted = highlighted == citation.idx,
                    modifier = Modifier.padding(vertical = 3.dp),
                )

                else -> SourceRow(
                    citation = citation,
                    highlighted = highlighted == citation.idx,
                    requester = requester,
                )
            }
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

@Composable
private fun SourceRow(
    citation: CitationEntity,
    highlighted: Boolean,
    requester: BringIntoViewRequester,
) {
    val colors = PaperTheme.colors
    val uriHandler = LocalUriHandler.current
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
            .clickable(role = Role.Button) {
                val url = citation.url
                if (url.startsWith("http://") || url.startsWith("https://")) {
                    uriHandler.openUri(url)
                }
            }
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
    }
}

@Composable
private fun AssistantUsageLine(usage: MessageUsage) {
    val colors = PaperTheme.colors
    val speedText = TokenFormat.speed(usage.tokensPerSecond)
    val text = when {
        usage.fullyUnreported -> "用量未回报"
        speedText != null -> "${TokenFormat.exact(usage.totalTokens)} Token · $speedText"
        else -> "${TokenFormat.exact(usage.totalTokens)} Token"
    }
    val description = if (usage.fullyUnreported) {
        "本次回答用量未回报"
    } else {
        buildString {
            append("输入 ${TokenFormat.exact(usage.inputTokens)} Token，")
            append("输出 ${TokenFormat.exact(usage.outputTokens)} Token，")
            append("总计 ${TokenFormat.exact(usage.totalTokens)} Token")
            if (speedText != null) append("，生成速度 $speedText")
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
) {
    val colors = PaperTheme.colors
    Row(
        modifier = Modifier
            .minimumInteractiveComponentSize()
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
