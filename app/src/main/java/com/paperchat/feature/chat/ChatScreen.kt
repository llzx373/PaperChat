package com.paperchat.feature.chat

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.paperchat.network.ProviderKind
import com.paperchat.ui.motion.InkPageTransition
import com.paperchat.ui.motion.PaperEase
import com.paperchat.ui.motion.paperFade
import com.paperchat.ui.paper.PaperSurface
import com.paperchat.ui.theme.PaperTheme

private enum class PaperPage { Chat, Conversations, Settings }

@Composable
fun ChatScreen(viewModel: ChatViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = PaperTheme.colors
    val listState = rememberLazyListState()

    var page by rememberSaveable { mutableStateOf(PaperPage.Chat) }
    var revealed by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { revealed = true }

    BackHandler(enabled = page != PaperPage.Chat) {
        page = PaperPage.Chat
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
            InkPageTransition(
                target = page,
                modifier = Modifier.fillMaxSize(),
            ) { current ->
                when (current) {
                    PaperPage.Chat -> ChatPage(
                        state = state,
                        viewModel = viewModel,
                        listState = listState,
                        onOpenConversations = { page = PaperPage.Conversations },
                        onNewChat = { viewModel.newConversation() },
                        onOpenSettings = { page = PaperPage.Settings },
                    )

                    PaperPage.Conversations -> ConversationsPage(
                        conversations = state.conversations,
                        currentId = state.conversationId,
                        onSelect = { id ->
                            viewModel.selectConversation(id)
                            page = PaperPage.Chat
                        },
                        onNew = {
                            viewModel.newConversation()
                            page = PaperPage.Chat
                        },
                        onDelete = viewModel::deleteConversation,
                        onDismiss = { page = PaperPage.Chat },
                    )

                    PaperPage.Settings -> SettingsPage(
                        initial = state.settings,
                        connectionTest = state.connectionTest,
                        onTest = viewModel::testConnection,
                        onClearConnectionTest = viewModel::clearConnectionTest,
                        onDismiss = { page = PaperPage.Chat },
                        onSave = { settings ->
                            viewModel.saveSettings(settings)
                            page = PaperPage.Chat
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatPage(
    state: ChatUiState,
    viewModel: ChatViewModel,
    listState: LazyListState,
    onOpenConversations: () -> Unit,
    onNewChat: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val messages = state.messages
    val headerCount = if (messages.isEmpty()) 1 else 0
    val composerIndex = headerCount + messages.size
    var composerFocused by remember { mutableStateOf(false) }

    val nearBottom by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            info.totalItemsCount == 0 ||
                (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 2
        }
    }

    val firstMessageId = messages.firstOrNull()?.id
    val lastMessageId = messages.lastOrNull()?.id

    LaunchedEffect(state.conversationId, firstMessageId, lastMessageId) {
        listState.scrollToItem(composerIndex)
    }

    LaunchedEffect(state.streamingContent.length) {
        if (nearBottom) listState.scrollToItem(composerIndex)
    }

    LaunchedEffect(composerFocused) {
        if (composerFocused) listState.animateScrollToItem(composerIndex)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        PaperTopBar(
            start = {
                PaperIcon(
                    icon = Icons.Rounded.Menu,
                    contentDescription = "纸页",
                    onClick = onOpenConversations,
                )
            },
            end = {
                PaperIcon(
                    icon = Icons.Rounded.Add,
                    contentDescription = "新对话",
                    onClick = {
                        onNewChat()
                        focusRequester.requestFocus()
                        keyboard?.show()
                    },
                )
                PaperIcon(
                    icon = Icons.Rounded.Tune,
                    contentDescription = "设置",
                    onClick = onOpenSettings,
                )
            },
        )

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(start = 22.dp, end = 22.dp, top = 8.dp, bottom = 0.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            if (messages.isEmpty()) {
                item(key = "empty") {
                    EmptyChatHeader(
                        onSuggestion = { suggestion ->
                            viewModel.updateInput(suggestion)
                            focusRequester.requestFocus()
                            keyboard?.show()
                        },
                    )
                }
            }

            items(
                items = messages,
                key = { message -> message.id },
            ) { message ->
                MessageItem(
                    message = message,
                    streamingContent = if (state.streamingMessageId == message.id) {
                        state.streamingContent
                    } else {
                        null
                    },
                    isStreaming = state.streamingMessageId == message.id,
                    citations = state.citations[message.id].orEmpty(),
                    isSearching = state.streamingMessageId == message.id && state.isSearching,
                    onRegenerate = { viewModel.regenerate(message.id) },
                    modifier = Modifier.paperFade(),
                )
            }

            item(key = "composer") {
                Column {
                    AnimatedVisibility(
                        visible = state.settings.activeProvider.apiKey.isBlank() &&
                            state.settings.activeProvider.providerKind != ProviderKind.OPENAI,
                        enter = fadeIn(tween(200, easing = PaperEase)),
                        exit = fadeOut(tween(160)),
                    ) {
                        KeyPrompt(onClick = onOpenSettings)
                    }

                    state.error?.let { error ->
                        ErrorBanner(
                            message = error,
                            onDismiss = viewModel::clearError,
                        )
                    }

                    state.searchNotice?.let { notice ->
                        SearchNotice(
                            message = notice,
                            onDismiss = viewModel::clearSearchNotice,
                        )
                    }

                    PaperComposer(
                        value = state.input,
                        onValueChange = viewModel::updateInput,
                        isStreaming = state.isStreaming,
                        hasHistory = messages.isNotEmpty(),
                        searchMode = state.searchMode,
                        searchProvider = state.settings.searchKind,
                        searchCount = state.settings.searchCount,
                        bochaConfigured = state.settings.bochaApiKey.isNotBlank(),
                        onCycleSearchMode = viewModel::cycleSearchMode,
                        onSelectProvider = viewModel::setSearchProvider,
                        onSelectCount = viewModel::setSearchCount,
                        onSend = {
                            viewModel.send()
                            focusRequester.requestFocus()
                            keyboard?.show()
                        },
                        onStop = viewModel::stop,
                        focusRequester = focusRequester,
                        onFocusStateChanged = { composerFocused = it },
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyChatHeader(onSuggestion: (String) -> Unit) {
    val colors = PaperTheme.colors

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 26.dp, bottom = 6.dp)
            .paperFade(delayMillis = 120),
    ) {
        Text(
            text = "今天想读点什么？",
            style = MaterialTheme.typography.headlineLarge,
            color = colors.ink.copy(alpha = 0.9f),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "把问题写下来，墨迹会替你铺开答案。",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.inkSecondary,
        )
        Spacer(Modifier.height(18.dp))

        listOf(
            "解释一下这篇论文的核心贡献",
            "帮我梳理最近 AI 领域的重要进展",
            "把这段话改写得更简洁",
        ).forEach { suggestion ->
            Text(
                text = suggestion,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.inkTertiary,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onSuggestion(suggestion) },
                    )
                    .padding(vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun KeyPrompt(onClick: () -> Unit) {
    val colors = PaperTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp, vertical = 2.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "还没有配置 API Key · 去设置",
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
            .padding(horizontal = 2.dp, vertical = 4.dp),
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
private fun SearchNotice(message: String, onDismiss: () -> Unit) {
    val colors = PaperTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = colors.inkTertiary,
            modifier = Modifier.weight(1f),
        )
        PaperTextButton(
            text = "知道了",
            onClick = onDismiss,
            color = colors.inkTertiary,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}
