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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.paperchat.feature.providers.AddProviderPage
import com.paperchat.feature.providers.ProviderDetailPage
import com.paperchat.feature.providers.ProvidersPage
import com.paperchat.feature.providers.ProvidersViewModel
import com.paperchat.ui.motion.InkPageTransition
import com.paperchat.ui.motion.PaperEase
import com.paperchat.ui.motion.paperFade
import com.paperchat.ui.paper.PaperSurface
import com.paperchat.ui.theme.PaperTheme
import kotlinx.coroutines.launch

private sealed interface PaperPage {
    data object Chat : PaperPage
    data object Conversations : PaperPage
    data object Settings : PaperPage
    data object SearchProviders : PaperPage
    data object Providers : PaperPage
    data class ProviderDetail(val providerId: String) : PaperPage
    data object AddProvider : PaperPage
}

@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    providersViewModel: ProvidersViewModel,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val providersState by providersViewModel.state.collectAsStateWithLifecycle()
    val colors = PaperTheme.colors
    val listState = rememberLazyListState()

    var page by remember { mutableStateOf<PaperPage>(PaperPage.Chat) }
    var revealed by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { revealed = true }

    BackHandler(enabled = page != PaperPage.Chat) {
        page = when (val current = page) {
            is PaperPage.ProviderDetail -> {
                providersViewModel.closeProvider()
                PaperPage.Providers
            }

            PaperPage.AddProvider -> PaperPage.Providers
            PaperPage.Providers -> PaperPage.Settings
            PaperPage.SearchProviders -> PaperPage.Settings
            PaperPage.Settings -> PaperPage.Chat
            PaperPage.Conversations -> PaperPage.Chat
            else -> PaperPage.Chat
        }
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
                        conversations = if (state.conversationQuery.isBlank()) {
                            state.conversations
                        } else {
                            state.conversationSearchResults
                        },
                        currentId = state.conversationId,
                        query = state.conversationQuery,
                        onQueryChange = viewModel::setConversationQuery,
                        onSelect = { id ->
                            viewModel.setConversationQuery("")
                            viewModel.selectConversation(id)
                            page = PaperPage.Chat
                        },
                        onNew = {
                            viewModel.setConversationQuery("")
                            viewModel.newConversation()
                            page = PaperPage.Chat
                        },
                        onDelete = viewModel::deleteConversation,
                        onRename = viewModel::renameConversation,
                        onSetPinned = viewModel::setConversationPinned,
                        onPrepareExport = viewModel::prepareExport,
                        onClearAll = viewModel::clearAllConversations,
                        onDismiss = {
                            viewModel.setConversationQuery("")
                            page = PaperPage.Chat
                        },
                    )

                    PaperPage.Settings -> SettingsPage(
                        initial = state.settings,
                        activeProvider = state.activeProvider,
                        activeModel = state.activeModel,
                        onOpenProviders = { page = PaperPage.Providers },
                        onOpenSearchProviders = { page = PaperPage.SearchProviders },
                        onDismiss = { page = PaperPage.Chat },
                        onSave = { settings ->
                            viewModel.saveSettings(settings)
                            page = PaperPage.Chat
                        },
                    )

                    PaperPage.SearchProviders -> SearchProvidersPage(
                        initial = state.settings,
                        testState = state.searchTest,
                        onBack = {
                            viewModel.clearSearchTest()
                            page = PaperPage.Settings
                        },
                        onSave = { settings ->
                            viewModel.saveSettings(settings)
                            viewModel.clearSearchTest()
                            page = PaperPage.Settings
                        },
                        onTest = viewModel::testSearch,
                    )

                    PaperPage.Providers -> ProvidersPage(
                        cards = providersState.cards,
                        onBack = { page = PaperPage.Settings },
                        onAdd = { page = PaperPage.AddProvider },
                        onOpen = { providerId -> page = PaperPage.ProviderDetail(providerId) },
                    )

                    is PaperPage.ProviderDetail -> ProviderDetailPage(
                        providerId = current.providerId,
                        provider = providersState.selectedProvider,
                        selectedKey = providersState.selectedKey,
                        models = providersState.models,
                        loadingModels = providersState.loadingModels,
                        modelError = providersState.modelError,
                        connectionTest = providersState.connectionTest,
                        saving = providersState.saving,
                        error = providersState.error,
                        onOpen = providersViewModel::openProvider,
                        onBack = {
                            providersViewModel.closeProvider()
                            page = PaperPage.Providers
                        },
                        onSave = providersViewModel::updateProvider,
                        onTest = providersViewModel::testConnection,
                        onRefreshModels = { protocol, baseUrl, key ->
                            providersViewModel.refreshModels(
                                providerId = current.providerId,
                                protocol = protocol,
                                baseUrl = baseUrl,
                                apiKey = key,
                            )
                        },
                        onSetProviderEnabled = { enabled ->
                            providersViewModel.setProviderEnabled(current.providerId, enabled)
                        },
                        onAddCustomModel = providersViewModel::addCustomModel,
                        onUpdateModel = providersViewModel::updateModel,
                        onDeleteModel = providersViewModel::deleteModel,
                        onRestoreModel = providersViewModel::restoreModel,
                        onSetDefaultModel = { modelId ->
                            providersViewModel.setModelDefault(current.providerId, modelId)
                        },
                        onSetModelEnabled = providersViewModel::setModelEnabled,
                        onSetDefaultProvider = {
                            providersViewModel.setDefaultProvider(current.providerId)
                        },
                        onDeleteProvider = {
                            providersViewModel.deleteProvider(current.providerId) {
                                page = PaperPage.Providers
                            }
                        },
                    )

                    PaperPage.AddProvider -> AddProviderPage(
                        saving = providersState.saving,
                        error = providersState.error,
                        onBack = {
                            providersViewModel.clearError()
                            page = PaperPage.Providers
                        },
                        onCreate = { name, protocol, baseUrl, apiKey ->
                            providersViewModel.createProvider(name, protocol, baseUrl, apiKey) { id ->
                                page = PaperPage.ProviderDetail(id)
                            }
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
    val scope = rememberCoroutineScope()
    val colors = PaperTheme.colors
    val messages = state.messages
    val hasOmitted = state.omittedMessages > 0 && messages.isNotEmpty()
    val headerCount = (if (messages.isEmpty()) 1 else 0) + (if (hasOmitted) 1 else 0)
    val composerIndex = headerCount + messages.size
    var composerFocused by remember { mutableStateOf(false) }
    var unreadCount by remember { mutableStateOf(0) }
    var lastMessageCount by remember { mutableStateOf(messages.size) }

    val nearBottom by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            info.totalItemsCount == 0 ||
                (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 2
        }
    }

    val firstMessageId = messages.firstOrNull()?.id
    val lastMessageId = messages.lastOrNull()?.id

    LaunchedEffect(state.conversationId) {
        lastMessageCount = messages.size
        unreadCount = 0
    }

    LaunchedEffect(messages.size, nearBottom) {
        if (nearBottom) {
            unreadCount = 0
        } else if (messages.size > lastMessageCount) {
            unreadCount += messages.size - lastMessageCount
        }
        lastMessageCount = messages.size
    }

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

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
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

                if (hasOmitted) {
                    item(key = "omitted") {
                        Text(
                            text = "已省略较早的 ${state.omittedMessages} 条消息",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.inkTertiary,
                            modifier = Modifier.padding(vertical = 2.dp),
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
                            visible = state.activeProvider == null || state.activeModel == null,
                            enter = fadeIn(tween(200, easing = PaperEase)),
                            exit = fadeOut(tween(160)),
                        ) {
                            KeyPrompt(onClick = onOpenSettings)
                        }

                        state.error?.let { error ->
                            ErrorBanner(
                                message = error,
                                onDismiss = viewModel::clearError,
                                onRetry = viewModel::retryLast,
                                onOpenSettings = {
                                    viewModel.clearError()
                                    onOpenSettings()
                                },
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
                            activeModelName = state.activeModel?.displayName ?: "",
                            activeModelId = state.activeModel?.id,
                            modelOptions = state.enabledModels,
                            onToggleSearch = viewModel::toggleSearch,
                            onSelectProvider = viewModel::setSearchProvider,
                            onSelectCount = viewModel::setSearchCount,
                            onSelectModel = viewModel::selectModel,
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

            if (!nearBottom && messages.isNotEmpty()) {
                JumpToLatest(
                    count = unreadCount,
                    onClick = {
                        unreadCount = 0
                        scope.launch { listState.animateScrollToItem(composerIndex) }
                    },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 22.dp, bottom = 10.dp),
                )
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
            text = "还没有可用模型 · 去设置",
            style = MaterialTheme.typography.bodySmall,
            color = colors.accent,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ErrorBanner(
    message: String,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val colors = PaperTheme.colors
    val showSettings = message.contains("密钥") ||
        message.contains("API Key") ||
        message.contains("服务商") ||
        message.contains("设置")

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp, vertical = 4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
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
        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showSettings) {
                PaperTextButton(
                    text = "去设置",
                    onClick = onOpenSettings,
                    color = colors.accent,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            PaperTextButton(
                text = "重试",
                onClick = onRetry,
                color = colors.accent,
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

@Composable
private fun JumpToLatest(
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PaperTheme.colors
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(colors.paperElevated)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.ArrowDownward,
            contentDescription = null,
            tint = colors.accent,
            modifier = Modifier.size(13.dp),
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = if (count > 0) "回到最新 · $count" else "回到最新",
            style = MaterialTheme.typography.labelMedium,
            color = colors.accent,
        )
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
