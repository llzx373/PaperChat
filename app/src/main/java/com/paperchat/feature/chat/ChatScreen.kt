package com.paperchat.feature.chat

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.paperchat.ui.motion.PaperEase
import com.paperchat.ui.motion.emerge
import com.paperchat.ui.paper.PaperSurface
import com.paperchat.ui.theme.PaperTheme

@Composable
fun ChatScreen(viewModel: ChatViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = PaperTheme.colors
    val listState = rememberLazyListState()
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showConversations by rememberSaveable { mutableStateOf(false) }
    var revealed by remember { mutableStateOf(false) }
    val pageOpen = showSettings || showConversations

    LaunchedEffect(Unit) { revealed = true }

    BackHandler(enabled = pageOpen) {
        showSettings = false
        showConversations = false
    }

    val paperScale by animateFloatAsState(
        targetValue = if (revealed) 1f else 0.972f,
        animationSpec = tween(700, easing = PaperEase),
        label = "paperScale",
    )
    val paperAlpha by animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = tween(520, easing = PaperEase),
        label = "paperAlpha",
    )

    val orderedMessages = remember(state.messages) { state.messages.asReversed() }

    LaunchedEffect(state.messages.size, state.streamingContent.length) {
        if (orderedMessages.isNotEmpty() && listState.firstVisibleItemIndex <= 1) {
            listState.scrollToItem(0)
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(colors.desk),
    ) {
        PaperSurface(
            modifier = Modifier
                .fillMaxSize()
                .padding(6.dp)
                .graphicsLayer {
                    scaleX = paperScale
                    scaleY = paperScale
                    alpha = paperAlpha
                },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
                    .imePadding(),
            ) {
                ChatTopBar(
                    title = state.title,
                    onConversations = {
                        showSettings = false
                        showConversations = true
                    },
                    onNewChat = {
                        viewModel.newConversation()
                        focusRequester.requestFocus()
                    },
                    onSettings = {
                        showConversations = false
                        showSettings = true
                    },
                )

                if (state.messages.isEmpty()) {
                    EmptyChat(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        onSuggestion = { suggestion ->
                            viewModel.updateInput(suggestion)
                            focusRequester.requestFocus()
                            keyboard?.show()
                        },
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        reverseLayout = true,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(
                            start = 20.dp,
                            end = 20.dp,
                            top = 18.dp,
                            bottom = 18.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(26.dp),
                    ) {
                        itemsIndexed(
                            items = orderedMessages,
                            key = { _, message -> message.id },
                        ) { index, message ->
                            MessageItem(
                                message = message,
                                streamingContent = if (state.streamingMessageId == message.id) {
                                    state.streamingContent
                                } else {
                                    null
                                },
                                isStreaming = state.streamingMessageId == message.id,
                                onRegenerate = { viewModel.regenerate(message.id) },
                                modifier = Modifier.emerge(
                                    delayMillis = (index.coerceAtMost(5)) * 30,
                                    offsetY = 8.dp,
                                    blurRadius = 3.dp,
                                ),
                            )
                        }
                    }
                }

                if (state.settings.apiKey.isBlank()) {
                    KeyPrompt(
                        onClick = {
                            showConversations = false
                            showSettings = true
                        },
                    )
                }

                state.error?.let { error ->
                    ErrorBanner(
                        message = error,
                        onDismiss = viewModel::clearError,
                    )
                }

                ChatInputBar(
                    value = state.input,
                    onValueChange = viewModel::updateInput,
                    isStreaming = state.isStreaming,
                    onSend = viewModel::send,
                    onStop = viewModel::stop,
                    focusRequester = focusRequester,
                )
            }
        }

        AnimatedVisibility(
            visible = showConversations,
            modifier = Modifier.fillMaxSize(),
            enter = slideInHorizontally(
                initialOffsetX = { -it },
                animationSpec = tween(300, easing = PaperEase),
            ) + fadeIn(tween(160)),
            exit = slideOutHorizontally(
                targetOffsetX = { -it },
                animationSpec = tween(260, easing = PaperEase),
            ) + fadeOut(tween(160)),
        ) {
            ConversationsPage(
                conversations = state.conversations,
                currentId = state.conversationId,
                onSelect = { id ->
                    viewModel.selectConversation(id)
                    showConversations = false
                },
                onNew = {
                    viewModel.newConversation()
                    showConversations = false
                },
                onDelete = viewModel::deleteConversation,
                onDismiss = { showConversations = false },
            )
        }

        AnimatedVisibility(
            visible = showSettings,
            modifier = Modifier.fillMaxSize(),
            enter = slideInHorizontally(
                initialOffsetX = { it },
                animationSpec = tween(300, easing = PaperEase),
            ) + fadeIn(tween(160)),
            exit = slideOutHorizontally(
                targetOffsetX = { it },
                animationSpec = tween(260, easing = PaperEase),
            ) + fadeOut(tween(160)),
        ) {
            SettingsPage(
                initial = state.settings,
                onDismiss = { showSettings = false },
                onSave = { apiKey, model, baseUrl ->
                    viewModel.saveSettings(apiKey, model, baseUrl)
                    showSettings = false
                },
            )
        }
    }
}

@Composable
private fun ChatTopBar(
    title: String,
    onConversations: () -> Unit,
    onNewChat: () -> Unit,
    onSettings: () -> Unit,
) {
    val colors = PaperTheme.colors
    val statusTop = WindowInsets.statusBars
        .asPaddingValues()
        .calculateTopPadding()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = statusTop + 8.dp, start = 10.dp, end = 8.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onConversations) {
            Icon(
                Icons.Rounded.Menu,
                contentDescription = "纸页",
                tint = colors.inkSecondary,
                modifier = Modifier.size(21.dp),
            )
        }
        Text(
            text = title.ifBlank { "PaperChat" },
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium.copy(
                fontFamily = FontFamily.Serif,
                fontSize = 17.sp,
            ),
            color = colors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        IconButton(onClick = onNewChat) {
            Icon(
                Icons.Rounded.Add,
                contentDescription = "新对话",
                tint = colors.inkSecondary,
                modifier = Modifier.size(21.dp),
            )
        }
        IconButton(onClick = onSettings) {
            Icon(
                Icons.Rounded.Tune,
                contentDescription = "设置",
                tint = colors.inkSecondary,
                modifier = Modifier.size(21.dp),
            )
        }
    }
}

@Composable
private fun EmptyChat(
    modifier: Modifier = Modifier,
    onSuggestion: (String) -> Unit,
) {
    val colors = PaperTheme.colors

    Column(
        modifier = modifier
            .padding(horizontal = 28.dp)
            .emerge(delayMillis = 220, offsetY = 12.dp, blurRadius = 4.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "今天想读点什么？",
            style = MaterialTheme.typography.headlineLarge,
            color = colors.ink.copy(alpha = 0.9f),
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "把问题写下来，墨迹会替你铺开答案。",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.inkSecondary,
        )
        Spacer(Modifier.height(30.dp))

        listOf(
            "解释一下这篇论文的核心贡献",
            "帮我梳理最近 AI 领域的重要进展",
            "把这段话改写得更简洁",
        ).forEach { suggestion ->
            Surface(
                modifier = Modifier
                    .padding(bottom = 10.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onSuggestion(suggestion) },
                color = colors.wash.copy(alpha = 0.55f),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, colors.rule.copy(alpha = 0.7f)),
            ) {
                Text(
                    text = suggestion,
                    modifier = Modifier.padding(horizontal = 15.dp, vertical = 11.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.inkSecondary,
                )
            }
        }
    }
}

@Composable
private fun KeyPrompt(onClick: () -> Unit) {
    val colors = PaperTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp, vertical = 2.dp)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "还没有配置 DeepSeek API Key · 去设置",
            style = MaterialTheme.typography.bodySmall,
            color = colors.accent,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ErrorBanner(message: String, onDismiss: () -> Unit) {
    val colors = PaperTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = colors.danger,
            modifier = Modifier.weight(1f),
        )
        IconButton(
            onClick = onDismiss,
            modifier = Modifier.size(28.dp),
        ) {
            Icon(
                Icons.Rounded.Close,
                contentDescription = "关闭",
                tint = colors.inkTertiary,
                modifier = Modifier.size(15.dp),
            )
        }
    }
}

@Composable
private fun ChatInputBar(
    value: String,
    onValueChange: (String) -> Unit,
    isStreaming: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
    focusRequester: FocusRequester,
) {
    val colors = PaperTheme.colors
    val enabled = value.isNotBlank() || isStreaming

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        color = colors.paperElevated,
        shape = RoundedCornerShape(28.dp),
        border = BorderStroke(1.dp, colors.rule.copy(alpha = 0.85f)),
        shadowElevation = 3.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 7.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 9.dp)
                    .focusRequester(focusRequester),
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.ink),
                cursorBrush = SolidColor(colors.accent),
                maxLines = 6,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { onSend() }),
                decorationBox = { innerTextField ->
                    Box(Modifier.fillMaxWidth()) {
                        if (value.isEmpty()) {
                            Text(
                                text = "写下你的问题…",
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.inkTertiary,
                            )
                        }
                        innerTextField()
                    }
                },
            )

            Spacer(Modifier.width(8.dp))

            InkActionButton(
                isStreaming = isStreaming,
                enabled = enabled,
                onClick = { if (isStreaming) onStop() else onSend() },
            )
        }
    }
}

@Composable
private fun InkActionButton(
    isStreaming: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = PaperTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.9f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 600f),
        label = "sendScale",
    )
    val background = when {
        !enabled -> colors.rule
        isStreaming -> colors.accentWarm
        else -> colors.ink
    }

    Box(
        modifier = Modifier
            .size(40.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(background)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (isStreaming) Icons.Rounded.Stop else Icons.Rounded.ArrowUpward,
            contentDescription = if (isStreaming) "停止" else "发送",
            tint = if (enabled) colors.paper else colors.inkTertiary,
            modifier = Modifier.size(19.dp),
        )
    }
}
