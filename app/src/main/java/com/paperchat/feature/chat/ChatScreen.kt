package com.paperchat.feature.chat

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.paperchat.data.pdf.PdfReaderSource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.paperchat.data.AttachmentEntity
import com.paperchat.data.AttachmentKind
import com.paperchat.data.CitationEntity
import com.paperchat.data.ExpertResult
import com.paperchat.data.MessageRole
import com.paperchat.data.SearchMode
import com.paperchat.data.settings.GenerationCapabilities
import com.paperchat.data.settings.GenerationOverrides
import com.paperchat.feature.experts.ExpertDetailPage
import com.paperchat.feature.experts.ExpertsPage
import com.paperchat.feature.excerpts.ExcerptsPage
import com.paperchat.feature.excerpts.ExcerptsViewModel
import com.paperchat.feature.providers.AddProviderPage
import com.paperchat.feature.providers.ProviderDetailPage
import com.paperchat.feature.providers.ProvidersPage
import com.paperchat.feature.providers.ProvidersViewModel
import com.paperchat.network.NetworkSecurity
import com.paperchat.ui.markdown.MarkdownSelectionAction
import com.paperchat.ui.markdown.MdPlace
import com.paperchat.ui.motion.InkPageTransition
import com.paperchat.ui.motion.InkTransitionDefaults
import com.paperchat.ui.motion.LocalMotionScale
import com.paperchat.ui.motion.PageTransitionMotion
import com.paperchat.ui.motion.PaperEase
import com.paperchat.ui.motion.inkDissolve
import com.paperchat.ui.component.PaperAdaptivePage
import com.paperchat.ui.motion.paperEmerge
import com.paperchat.ui.paper.PaperSurface
import com.paperchat.ui.paper.edgeDissolve
import com.paperchat.ui.theme.PaperTheme
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

private sealed interface PaperPage {
    data object Onboarding : PaperPage
    data object Chat : PaperPage
    data object Conversations : PaperPage
    data object Excerpts : PaperPage
    data object Settings : PaperPage
    data object GenerationParams : PaperPage
    data object ContextSettings : PaperPage
    data object StorageSettings : PaperPage
    data object UsageStats : PaperPage
    data object ModelPrices : PaperPage
    data object SearchProviders : PaperPage
    data object Providers : PaperPage
    data object Memory : PaperPage
    data object Map : PaperPage
    data class ProviderDetail(val providerId: String) : PaperPage
    data object AddProvider : PaperPage
    data class Experts(val fromChat: Boolean = false) : PaperPage
    data class ExpertDetail(val expertId: String?, val fromChat: Boolean = false) : PaperPage
    /**
     * 资料架。管理入口有三个：设置 → 数据、宽屏左栏头部、手机会话列表头部；
     * 挂载入口是输入区附件菜单。返回目标由 [returnTo] 决定，与 [fromChat] 解耦。
     */
    data class Library(
        /** true = 从对话进入：行尾给出「插入到当前会话」入口；行点击仍是预览，管理入口一律 false。 */
        val fromChat: Boolean = false,
        val returnTo: LibraryReturn = LibraryReturn.Settings,
    ) : PaperPage

    /**
     * R-13：PDF 阅读页。
     *
     * [source] 只带附件 / 资料 ID，进入后由 `ChatViewModel.resolvePdfSource` 解析本地文件；
     * [returnTo] 记录从哪进来，返回时回到聊天或资料架。
     */
    data class PdfReader(
        val source: PdfReaderSource,
        val returnTo: PdfReaderReturn = PdfReaderReturn.Chat,
        val libraryFromChat: Boolean = false,
        val libraryReturn: LibraryReturn = LibraryReturn.Settings,
    ) : PaperPage

    /**
     * R-07：来源阅读页。
     *
     * [messageId] / [citationIdx] 记录「从哪条来源进来的」，摘抄时用它们作为来源消息；
     * [title] / [domain] 是来源行的快照，正文抓到之前顶栏与副标题先用它们。
     */
    data class Reader(
        val url: String,
        val title: String,
        val domain: String,
        val messageId: String,
        val citationIdx: Int,
    ) : PaperPage
}

/** R-13：PDF 阅读页的返回目标。 */
private enum class PdfReaderReturn { Chat, Library }

/** 资料架的返回目标：从哪个入口进来就回哪一层。 */
private enum class LibraryReturn { Chat, Settings, Conversations }

@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    providersViewModel: ProvidersViewModel,
    backupViewModel: com.paperchat.feature.backup.BackupViewModel,
    usageStatsViewModel: com.paperchat.feature.usage.UsageStatsViewModel,
    modelPricesViewModel: com.paperchat.feature.usage.ModelPricesViewModel,
    excerptsViewModel: ExcerptsViewModel,
    libraryViewModel: com.paperchat.feature.library.LibraryViewModel,
    readerViewModel: ReaderViewModel,
    pdfReaderViewModel: PdfReaderViewModel,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val excerptsState by excerptsViewModel.state.collectAsStateWithLifecycle()
    val libraryState by libraryViewModel.state.collectAsStateWithLifecycle()
    val colors = PaperTheme.colors
    val activity = androidx.activity.compose.LocalActivity.current
    val listState = rememberLazyListState()
    // R-11：左栏独立的列表滚动位置，与右侧消息列表互不影响（rememberLazyListState 自带 saveable）。
    val paneListState = rememberLazyListState()
    val emergedMessageIds = remember { mutableStateMapOf<String, Unit>() }

    var page by remember { mutableStateOf<PaperPage?>(null) }
    var pageTransition by remember { mutableStateOf(PageTransitionMotion.FADE) }
    var revealed by remember { mutableStateOf(false) }
    var emptyChatEmerged by remember { mutableStateOf(false) }
    // 会话地图点标记后要跳回的消息与来源编号（messageId to citation.idx）；消费后置空。
    var focusCitation by remember { mutableStateOf<Pair<String, Int>?>(null) }
    // 摘抄本点来源行后要跳回的消息（conversationId to messageId）；只滚动并高亮整条消息，不展开来源。
    var focusExcerpt by remember { mutableStateOf<Pair<String, String>?>(null) }
    // 地图页的输入：按消息先后拼装来源，由 placesForMap 过滤掉非地点 / 无坐标并合并同一坐标。
    val mapPlaces = remember(state.messages, state.citations) {
        placesForMap(state.messages.flatMap { message -> state.citations[message.id].orEmpty() })
    }
    // R-07：来源区展开状态由页面持有，进阅读页再返回时不会回到「只显示 2 条」。
    val expandedSourceMessageIds = remember { mutableStateMapOf<String, Unit>() }
    // R-03：查找栏 / 查询词 / 长回答目录展开也是页面内状态，但 ChatPage 会随页面转场离开组合
    // 被销毁（滚动位置由 listState 自己保存）。这里由宿主层持有并 rememberSaveable，
    // 进设置 / 会话列表 / 阅读页再回来时原样恢复，旋转与进程回收同样不丢。
    val chatFindOpen = rememberSaveable { mutableStateOf(false) }
    val chatFindQuery = rememberSaveable { mutableStateOf("") }
    val chatExpandedOutlineMessageId = rememberSaveable { mutableStateOf<String?>(null) }
    // R-16：回合面板是否展开。和查找栏一样由宿主层持有，进出别的页面再回来保持原样。
    val chatRoundPanelOpen = rememberSaveable { mutableStateOf(false) }
    // 这份查找状态属于哪个会话：换了会话就不再恢复，别把上一场的查询带进新会话。
    val chatFindConversationId = rememberSaveable { mutableStateOf<String?>(null) }
    // R-13：从 PDF 阅读页「问这一页 / 引用到输入框」返回时，把焦点送回输入框（光标在末尾）。
    var composerFocusSignal by remember { mutableIntStateOf(0) }
    // R-13：阅读页的页面参数存 saveable，旋转 / 进程回收后仍回到同一个 PDF（页码由偏好恢复）。
    var savedPdfSourceKey by rememberSaveable { mutableStateOf<String?>(null) }
    var savedPdfReturn by rememberSaveable { mutableStateOf(PdfReaderReturn.Chat.name) }
    var savedPdfLibraryFromChat by rememberSaveable { mutableStateOf(false) }
    var savedPdfLibraryReturn by rememberSaveable { mutableStateOf(LibraryReturn.Settings.name) }
    // 只有「从阅读页离开」才关闭解析器；旋转导致 page 重建时不关闭。
    var pdfReaderOpen by remember { mutableStateOf(false) }

    fun navigateTo(target: PaperPage, transition: PageTransitionMotion) {
        if (target is PaperPage.PdfReader) {
            savedPdfSourceKey = target.source.sourceKey
            savedPdfReturn = target.returnTo.name
            savedPdfLibraryFromChat = target.libraryFromChat
            savedPdfLibraryReturn = target.libraryReturn.name
        } else {
            savedPdfSourceKey = null
        }
        pageTransition = transition
        page = target
    }

    LaunchedEffect(Unit) { revealed = true }

    // R-13：旋转 / 进程回收后恢复阅读页（page 本身不是 saveable）。
    LaunchedEffect(Unit) {
        val key = savedPdfSourceKey ?: return@LaunchedEffect
        if (page != null) return@LaunchedEffect
        val source = when {
            key.startsWith("${PdfReaderSource.PREFIX_ATTACHMENT}:") ->
                PdfReaderSource.Attachment(key.removePrefix("${PdfReaderSource.PREFIX_ATTACHMENT}:"))

            key.startsWith("${PdfReaderSource.PREFIX_LIBRARY}:") ->
                PdfReaderSource.Library(key.removePrefix("${PdfReaderSource.PREFIX_LIBRARY}:"))

            else -> null
        } ?: return@LaunchedEffect
        val returnTo = runCatching { PdfReaderReturn.valueOf(savedPdfReturn) }
            .getOrDefault(PdfReaderReturn.Chat)
        val libraryReturn = runCatching { LibraryReturn.valueOf(savedPdfLibraryReturn) }
            .getOrDefault(LibraryReturn.Settings)
        pageTransition = PageTransitionMotion.FADE
        page = PaperPage.PdfReader(source, returnTo, savedPdfLibraryFromChat, libraryReturn)
    }

    // R-04：应用进入后台（ON_STOP）时立即落库，进程被系统回收后仍能恢复草稿。
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) viewModel.flushDraft()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(state.ready) {
        if (state.ready && page == null) {
            navigateTo(
                target = if (state.showOnboarding) PaperPage.Onboarding else PaperPage.Chat,
                transition = PageTransitionMotion.FADE,
            )
        }
    }

    LaunchedEffect(state.ready, page) {
        if (state.ready && page != null) {
            androidx.compose.runtime.withFrameNanos { }
            activity?.reportFullyDrawn()
        }
    }

    // R-13：只有真正离开阅读页（page 从 PdfReader 切走）才关闭 PdfRenderer / PDFBox 文档；
    // 旋转或进程重建时先恢复同一个阅读页，不会误关。
    LaunchedEffect(page) {
        if (page is PaperPage.PdfReader) {
            pdfReaderOpen = true
        } else if (pdfReaderOpen) {
            pdfReaderOpen = false
            pdfReaderViewModel.close()
        }
    }

    LaunchedEffect(
        state.conversationId,
        state.messages.lastOrNull()?.id,
    ) {
        val emptyHeaderVisible = state.messages.isEmpty() &&
            state.clarifyPhase == ClarifyPhase.IDLE
        val headerCount = (if (emptyHeaderVisible) 1 else 0) +
            (if (state.omittedMessages > 0 && state.messages.isNotEmpty()) 1 else 0) +
            (if (state.historyOmittedMessages > 0 && state.messages.isNotEmpty()) 1 else 0)
        listState.scrollToItem(headerCount + state.messages.size)
    }

    val motion = LocalMotionScale.current
    val paperScale by animateFloatAsState(
        targetValue = if (revealed) 1f else 0.972f,
        animationSpec = tween((700 * motion).toInt(), easing = PaperEase),
        label = "paperScale",
    )
    val paperAlpha by animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = tween((520 * motion).toInt(), easing = PaperEase),
        label = "paperAlpha",
    )

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(colors.paperBottom),
    ) {
        // FR-R11-01：用可用宽度（系统栏已在外层扣掉）判定断点，不读物理折叠状态。
        val twoPane = isTwoPaneWidth(maxWidth)

        // FR-R11-04：变宽后手机布局下的「纸页」全页列表自动关闭回到聊天，避免与左栏重复；
        // 变窄只恢复菜单入口，不自动打开列表。
        LaunchedEffect(twoPane, page) {
            if (twoPane && page == PaperPage.Conversations) {
                viewModel.setConversationQuery("")
                navigateTo(PaperPage.Chat, PageTransitionMotion.EXIT_TO_LEFT)
            }
        }

        BackHandler(enabled = page != null && page != PaperPage.Chat) {
            when (val current = page) {
                is PaperPage.ProviderDetail -> {
                    providersViewModel.closeProvider()
                    navigateTo(PaperPage.Providers, PageTransitionMotion.EXIT_TO_RIGHT)
                }

                is PaperPage.ExpertDetail -> navigateTo(
                    PaperPage.Experts(current.fromChat),
                    PageTransitionMotion.EXIT_TO_RIGHT,
                )

                is PaperPage.Experts -> navigateTo(
                    if (current.fromChat) PaperPage.Chat else PaperPage.Settings,
                    PageTransitionMotion.EXIT_TO_RIGHT,
                )

                is PaperPage.Library -> navigateTo(
                    when (current.returnTo) {
                        LibraryReturn.Chat -> PaperPage.Chat
                        LibraryReturn.Settings -> PaperPage.Settings
                        LibraryReturn.Conversations -> PaperPage.Conversations
                    },
                    PageTransitionMotion.EXIT_TO_RIGHT,
                )

                PaperPage.AddProvider, PaperPage.Providers -> navigateTo(
                    if (current == PaperPage.AddProvider) PaperPage.Providers else PaperPage.Settings,
                    PageTransitionMotion.EXIT_TO_RIGHT,
                )

                PaperPage.SearchProviders, PaperPage.UsageStats -> navigateTo(
                    PaperPage.Settings,
                    PageTransitionMotion.EXIT_TO_RIGHT,
                )

                PaperPage.GenerationParams,
                PaperPage.ContextSettings,
                PaperPage.StorageSettings,
                -> navigateTo(PaperPage.Settings, PageTransitionMotion.EXIT_TO_RIGHT)

                PaperPage.ModelPrices -> navigateTo(PaperPage.UsageStats, PageTransitionMotion.EXIT_TO_RIGHT)

                PaperPage.Memory -> navigateTo(PaperPage.Settings, PageTransitionMotion.EXIT_TO_RIGHT)

                PaperPage.Settings -> navigateTo(PaperPage.Chat, PageTransitionMotion.EXIT_TO_RIGHT)
                PaperPage.Excerpts -> navigateTo(
                    // 宽屏没有全页会话列表，摘抄本返回直接回双栏聊天。
                    if (twoPane) PaperPage.Chat else PaperPage.Conversations,
                    PageTransitionMotion.EXIT_TO_RIGHT,
                )

                PaperPage.Conversations -> navigateTo(PaperPage.Chat, PageTransitionMotion.EXIT_TO_LEFT)
                PaperPage.Map -> navigateTo(PaperPage.Chat, PageTransitionMotion.EXIT_TO_RIGHT)
                is PaperPage.Reader -> navigateTo(PaperPage.Chat, PageTransitionMotion.EXIT_TO_RIGHT)
                is PaperPage.PdfReader -> navigateTo(
                    when (current.returnTo) {
                        PdfReaderReturn.Chat -> PaperPage.Chat
                        PdfReaderReturn.Library ->
                            PaperPage.Library(current.libraryFromChat, current.libraryReturn)
                    },
                    PageTransitionMotion.EXIT_TO_RIGHT,
                )
                PaperPage.Onboarding, null -> Unit
                else -> navigateTo(PaperPage.Chat, PageTransitionMotion.EXIT_TO_RIGHT)
            }
        }

        PaperSurface(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = paperScale
                    scaleY = paperScale
                    alpha = paperAlpha
                },
        ) {
            val currentPage = page
            if (state.ready && currentPage != null) {
                InkPageTransition(
                    target = currentPage,
                    transition = pageTransition,
                    modifier = Modifier.fillMaxSize(),
                ) { current ->
                // FR-MAP-09：会话地图页要横向出血铺满整张纸，是全幅特例 —— 放在 PaperAdaptivePage
                // 之外（其余 11 个页面仍共用 760dp 内容列，不为此改动每个分支）。
                if (current == PaperPage.Map) {
                    ConversationMapPage(
                        places = mapPlaces,
                        apiKey = com.paperchat.BuildConfig.AMAP_WEB_KEY,
                        onBack = {
                            navigateTo(PaperPage.Chat, PageTransitionMotion.EXIT_TO_RIGHT)
                        },
                        onOpenPlace = { messageId, citationIdx ->
                            focusCitation = messageId to citationIdx
                            navigateTo(PaperPage.Chat, PageTransitionMotion.EXIT_TO_RIGHT)
                        },
                    )
                } else if (current is PaperPage.PdfReader) {
                    // R-13：PDF 阅读页是第二个全幅特例 —— 不套 760dp 阅读列，页面自身按
                    // 「屏幕宽度减 32dp、最大 1,000dp」居中，宽度与阅读列解耦。
                    val pdfSource = current.source
                    PdfReaderRoute(
                        viewModel = pdfReaderViewModel,
                        source = pdfSource,
                        hasConversation = state.conversationId != null,
                        supportsVision = state.activeModel?.supportsVision == true,
                        resolve = { source -> viewModel.resolvePdfSource(source) },
                        onBack = {
                            navigateTo(
                                when (current.returnTo) {
                                    PdfReaderReturn.Chat -> PaperPage.Chat
                                    PdfReaderReturn.Library ->
                                        PaperPage.Library(
                                            current.libraryFromChat,
                                            current.libraryReturn,
                                        )
                                },
                                PageTransitionMotion.EXIT_TO_RIGHT,
                            )
                        },
                        onReturnToChat = {
                            composerFocusSignal++
                            navigateTo(PaperPage.Chat, PageTransitionMotion.EXIT_TO_RIGHT)
                        },
                        onQuotePage = { fileName, pageNumber, text, withInstruction ->
                            viewModel.insertPdfPageQuote(
                                fileName = fileName,
                                pageNumber = pageNumber,
                                text = text,
                                withInstruction = withInstruction,
                            )
                        },
                        onAttachPageImage = { fileName, pageNumber, jpeg, onResult ->
                            viewModel.attachPdfPageImage(
                                fileName = fileName,
                                pageNumber = pageNumber,
                                jpeg = jpeg,
                                onResult = onResult,
                            )
                        },
                        onOpenSearch = pdfReaderViewModel::openSearch,
                        onCloseSearch = pdfReaderViewModel::closeSearch,
                        onSearchQueryChange = pdfReaderViewModel::setSearchQuery,
                        onSearchScopeChange = pdfReaderViewModel::setSearchScope,
                        onStartSearch = pdfReaderViewModel::startSearch,
                        onCancelSearch = pdfReaderViewModel::cancelSearch,
                    )
                } else if (current == PaperPage.Chat) {
                    // FR-R11-01：聊天页走自适应容器 —— 单栏与 PaperAdaptivePage 一致，宽屏左侧常驻会话列表。
                    AdaptiveChatScaffold(
                        pane = {
                            ConversationPane(
                                conversations = if (state.conversationQuery.isBlank()) {
                                    state.conversations
                                } else {
                                    state.conversationSearchResults
                                },
                                archivedConversations = state.archivedConversations,
                                snippets = state.conversationSearchSnippets,
                                currentId = state.conversationId,
                                query = state.conversationQuery,
                                searchHistory = state.searchHistory,
                                excerptCount = excerptsState.totalCount,
                                onQueryChange = viewModel::setConversationQuery,
                                onClearSearchHistory = viewModel::clearSearchHistory,
                                onOpenExcerpts = {
                                    navigateTo(
                                        PaperPage.Excerpts,
                                        PageTransitionMotion.COVER_FROM_RIGHT,
                                    )
                                },
                                onOpenLibrary = {
                                    // 宽屏左栏常驻，返回直接回双栏聊天。
                                    navigateTo(
                                        PaperPage.Library(
                                            fromChat = false,
                                            returnTo = LibraryReturn.Chat,
                                        ),
                                        PageTransitionMotion.COVER_FROM_RIGHT,
                                    )
                                },
                                onNew = {
                                    viewModel.setConversationQuery("")
                                    viewModel.newConversation()
                                },
                                onOpenSettings = {
                                    navigateTo(
                                        PaperPage.Settings,
                                        PageTransitionMotion.COVER_FROM_RIGHT,
                                    )
                                },
                                onSelect = viewModel::selectConversationInPane,
                                onDelete = { id ->
                                    // FR-R11-06：删除当前会话后左栏接着选中下一个会话；
                                    // 先删再选，避免切换时把已删会话的草稿写回库里。
                                    val next = state.conversations.firstOrNull { it.id != id }?.id
                                        ?: state.archivedConversations.firstOrNull { it.id != id }?.id
                                    viewModel.deleteConversation(
                                        id,
                                        nextConversationId = if (id == state.conversationId) {
                                            next
                                        } else {
                                            null
                                        },
                                    )
                                },
                                onRename = viewModel::renameConversation,
                                onSetPinned = viewModel::setConversationPinned,
                                onSetArchived = viewModel::setConversationArchived,
                                onPrepareExport = viewModel::prepareExport,
                                onPrepareBundleExport = viewModel::prepareBundleExport,
                                onClearAll = viewModel::clearAllConversations,
                                listState = paneListState,
                            )
                        },
                    ) { twoPane ->
                        ChatPage(
                            state = state,
                            viewModel = viewModel,
                            listState = listState,
                            findOpenState = chatFindOpen,
                            findQueryState = chatFindQuery,
                            expandedOutlineMessageIdState = chatExpandedOutlineMessageId,
                            roundPanelOpenState = chatRoundPanelOpen,
                            findConversationIdState = chatFindConversationId,
                            showConversationMenu = !twoPane,
                            animatePaneSwap = twoPane,
                            emergedMessageIds = emergedMessageIds.keys,
                            animateEmptyEntrance = !emptyChatEmerged,
                            onEmptyChatEmerged = { emptyChatEmerged = true },
                            onMessageEmerged = { emergedMessageIds[it] = Unit },
                            mapPlaceCount = mapPlaces.size,
                            onOpenMap = {
                                navigateTo(PaperPage.Map, PageTransitionMotion.COVER_FROM_RIGHT)
                            },
                            focusCitation = focusCitation,
                            focusExcerptMessage = focusExcerpt
                                ?.takeIf { it.first == state.conversationId }
                                ?.second,
                            // R-14：历史来源点击先校验源会话 / 消息是否存在（提示在 ViewModel 里），
                            // 通过后复用摘抄本跳转：切换会话 + 激活分支 + 滚动 + 1.4 秒高亮。
                            onOpenHistory = { conversationId, messageId ->
                                viewModel.openHistorySource(conversationId, messageId) { target, message ->
                                    focusExcerpt = target to message
                                    viewModel.selectConversation(target, message)
                                }
                            },
                            onFocusConsumed = {
                                focusCitation = null
                                focusExcerpt = null
                            },
                            onOpenConversations = {
                                navigateTo(PaperPage.Conversations, PageTransitionMotion.COVER_FROM_LEFT)
                            },
                            onNewChat = { viewModel.newConversation() },
                            onOpenSettings = {
                                navigateTo(PaperPage.Settings, PageTransitionMotion.COVER_FROM_RIGHT)
                            },
                            onOpenExperts = {
                                viewModel.clearError()
                                navigateTo(
                                    PaperPage.Experts(fromChat = true),
                                    PageTransitionMotion.COVER_FROM_RIGHT,
                                )
                            },
                            onOpenLibrary = {
                                navigateTo(
                                    PaperPage.Library(
                                        fromChat = true,
                                        returnTo = LibraryReturn.Chat,
                                    ),
                                    PageTransitionMotion.COVER_FROM_RIGHT,
                                )
                            },
                            expandedSourceMessageIds = expandedSourceMessageIds.keys,
                            onSourceExpandedChange = { messageId, expanded ->
                                if (expanded) {
                                    expandedSourceMessageIds[messageId] = Unit
                                } else {
                                    expandedSourceMessageIds.remove(messageId)
                                }
                            },
                            onOpenWebSource = { citation ->
                                // R-07：URL 在 SourceRow 里已经校验过；这里只负责跳页。
                                navigateTo(
                                    PaperPage.Reader(
                                        url = citation.url,
                                        title = citation.title,
                                        domain = citation.domain.orEmpty(),
                                        messageId = citation.messageId,
                                        citationIdx = citation.idx,
                                    ),
                                    PageTransitionMotion.COVER_FROM_RIGHT,
                                )
                            },
                            focusComposerSignal = composerFocusSignal,
                            onOpenPdfAttachment = { attachment ->
                                navigateTo(
                                    PaperPage.PdfReader(
                                        PdfReaderSource.Attachment(attachment.id),
                                    ),
                                    PageTransitionMotion.COVER_FROM_RIGHT,
                                )
                            },
                        )
                    }
                } else {
                PaperAdaptivePage {
                when (current) {
                    PaperPage.Chat -> Unit

                    PaperPage.Onboarding -> OnboardingPage(
                        hasModel = state.activeServiceReady,
                        onStart = {
                            viewModel.completeOnboarding()
                            navigateTo(PaperPage.Chat, PageTransitionMotion.FADE)
                        },
                        onConfigure = {
                            viewModel.completeOnboarding()
                            navigateTo(PaperPage.Providers, PageTransitionMotion.COVER_FROM_RIGHT)
                        },
                    )

                    PaperPage.Conversations -> ConversationsPage(
                        conversations = if (state.conversationQuery.isBlank()) {
                            state.conversations
                        } else {
                            state.conversationSearchResults
                        },
                        archivedConversations = state.archivedConversations,
                        snippets = state.conversationSearchSnippets,
                        currentId = state.conversationId,
                        query = state.conversationQuery,
                        searchHistory = state.searchHistory,
                        excerptCount = excerptsState.totalCount,
                        onQueryChange = viewModel::setConversationQuery,
                        onClearSearchHistory = viewModel::clearSearchHistory,
                        onOpenExcerpts = {
                            navigateTo(PaperPage.Excerpts, PageTransitionMotion.COVER_FROM_RIGHT)
                        },
                        onOpenLibrary = {
                            navigateTo(
                                PaperPage.Library(
                                    fromChat = false,
                                    returnTo = LibraryReturn.Conversations,
                                ),
                                PageTransitionMotion.COVER_FROM_RIGHT,
                            )
                        },
                        onSelect = { id ->
                            val transition = if (id == state.conversationId) {
                                PageTransitionMotion.EXIT_TO_LEFT
                            } else {
                                PageTransitionMotion.COVER_FROM_RIGHT
                            }
                            val branchMessageId = state.conversationSearchTargets[id]
                            viewModel.setConversationQuery("")
                            viewModel.selectConversation(id, branchMessageId)
                            navigateTo(PaperPage.Chat, transition)
                        },
                        onNew = {
                            viewModel.setConversationQuery("")
                            viewModel.newConversation()
                            navigateTo(PaperPage.Chat, PageTransitionMotion.COVER_FROM_RIGHT)
                        },
                        onDelete = { id -> viewModel.deleteConversation(id) },
                        onRename = viewModel::renameConversation,
                        onSetPinned = viewModel::setConversationPinned,
                        onSetArchived = viewModel::setConversationArchived,
                        onPrepareExport = viewModel::prepareExport,
                        onPrepareBundleExport = viewModel::prepareBundleExport,
                        onClearAll = viewModel::clearAllConversations,
                        onDismiss = {
                            viewModel.setConversationQuery("")
                            navigateTo(PaperPage.Chat, PageTransitionMotion.EXIT_TO_LEFT)
                        },
                    )

                    PaperPage.Excerpts -> ExcerptsPage(
                        state = excerptsState,
                        onBack = {
                            // 宽屏没有全页会话列表，摘抄本返回直接回双栏聊天。
                            navigateTo(
                                if (twoPane) PaperPage.Chat else PaperPage.Conversations,
                                PageTransitionMotion.EXIT_TO_RIGHT,
                            )
                        },
                        onQueryChange = excerptsViewModel::setQuery,
                        onClearQuery = excerptsViewModel::clearQuery,
                        onUpdateNote = excerptsViewModel::updateNote,
                        onDelete = excerptsViewModel::delete,
                        onClearAll = excerptsViewModel::clearAll,
                        onQuote = { text ->
                            viewModel.quoteExcerpt(text)
                            navigateTo(PaperPage.Chat, PageTransitionMotion.EXIT_TO_RIGHT)
                        },
                        onOpenSource = { item ->
                            val conversationId = item.conversationId
                            val messageId = item.messageId
                            if (conversationId != null && messageId != null) {
                                focusExcerpt = conversationId to messageId
                                viewModel.selectConversation(conversationId, messageId)
                                navigateTo(PaperPage.Chat, PageTransitionMotion.EXIT_TO_RIGHT)
                            }
                        },
                        onBuildExport = excerptsViewModel::buildExport,
                        onClearNotice = excerptsViewModel::clearNotice,
                    )

                    PaperPage.Settings -> SettingsPage(
                        initial = state.settings,
                        activeProvider = state.activeProvider,
                        activeModel = state.activeModel,
                        storageUsage = state.storageUsage,
                        defaultExpertName = state.experts
                            .firstOrNull { it.id == state.settings.defaultExpertId }
                            ?.name,
                        onOpenProviders = {
                            navigateTo(PaperPage.Providers, PageTransitionMotion.COVER_FROM_RIGHT)
                        },
                        onOpenExperts = {
                            viewModel.clearError()
                            navigateTo(
                                PaperPage.Experts(fromChat = false),
                                PageTransitionMotion.COVER_FROM_RIGHT,
                            )
                        },
                        onOpenGeneration = {
                            navigateTo(
                                PaperPage.GenerationParams,
                                PageTransitionMotion.COVER_FROM_RIGHT,
                            )
                        },
                        onOpenContext = {
                            navigateTo(
                                PaperPage.ContextSettings,
                                PageTransitionMotion.COVER_FROM_RIGHT,
                            )
                        },
                        onOpenSearchProviders = {
                            navigateTo(PaperPage.SearchProviders, PageTransitionMotion.COVER_FROM_RIGHT)
                        },
                        onOpenUsage = {
                            navigateTo(PaperPage.UsageStats, PageTransitionMotion.COVER_FROM_RIGHT)
                        },
                        onOpenLibrary = {
                            navigateTo(
                                PaperPage.Library(fromChat = false),
                                PageTransitionMotion.COVER_FROM_RIGHT,
                            )
                        },
                        onOpenStorage = {
                            navigateTo(
                                PaperPage.StorageSettings,
                                PageTransitionMotion.COVER_FROM_RIGHT,
                            )
                        },
                        onOpenMemory = {
                            navigateTo(PaperPage.Memory, PageTransitionMotion.COVER_FROM_RIGHT)
                        },
                        onDismiss = {
                            navigateTo(PaperPage.Chat, PageTransitionMotion.EXIT_TO_RIGHT)
                        },
                        onSave = viewModel::saveSettings,
                    )

                    PaperPage.GenerationParams -> GenerationParamsPage(
                        initial = state.settings,
                        activeProvider = state.activeProvider,
                        activeModel = state.activeModel,
                        onBack = {
                            navigateTo(PaperPage.Settings, PageTransitionMotion.EXIT_TO_RIGHT)
                        },
                        onSave = viewModel::saveSettings,
                    )

                    PaperPage.ContextSettings -> ContextSettingsPage(
                        initial = state.settings,
                        enabledModels = state.enabledModels,
                        onBack = {
                            navigateTo(PaperPage.Settings, PageTransitionMotion.EXIT_TO_RIGHT)
                        },
                        onSave = viewModel::saveSettings,
                    )

                    PaperPage.StorageSettings -> StorageSettingsPage(
                        storageUsage = state.storageUsage,
                        settingsNotice = state.settingsNotice,
                        backupState = backupViewModel.state.collectAsStateWithLifecycle().value,
                        onBack = {
                            navigateTo(PaperPage.Settings, PageTransitionMotion.EXIT_TO_RIGHT)
                        },
                        onRefreshStorage = viewModel::refreshStorageUsage,
                        onClearCache = viewModel::clearCache,
                        onDeleteAllConversations = viewModel::clearAllConversations,
                        onClearNotice = viewModel::clearSettingsNotice,
                        onBackup = backupViewModel::export,
                        onInspectBackup = backupViewModel::inspect,
                        onRestoreBackup = { mode ->
                            backupViewModel.restore(mode, viewModel::refreshAfterRestore)
                        },
                        onDismissBackupPreview = backupViewModel::dismissPreview,
                        onClearBackupNotice = backupViewModel::clearNotice,
                    )

                    PaperPage.Memory -> MemoryPage(
                        initial = state.settings,
                        onBack = {
                            navigateTo(PaperPage.Settings, PageTransitionMotion.EXIT_TO_RIGHT)
                        },
                        onSave = viewModel::saveMemory,
                    )

                    PaperPage.UsageStats -> com.paperchat.feature.usage.UsageStatsPage(
                        state = usageStatsViewModel.state.collectAsStateWithLifecycle().value,
                        onBack = {
                            navigateTo(PaperPage.Settings, PageTransitionMotion.EXIT_TO_RIGHT)
                        },
                        onSelectPeriod = usageStatsViewModel::selectPeriod,
                        onSelectKind = usageStatsViewModel::selectKind,
                        onSelectMetric = usageStatsViewModel::selectMetric,
                        onSelectDate = usageStatsViewModel::selectDate,
                        onClear = usageStatsViewModel::clearStats,
                        onOpenPrices = {
                            navigateTo(PaperPage.ModelPrices, PageTransitionMotion.COVER_FROM_RIGHT)
                        },
                    )

                    PaperPage.ModelPrices -> {
                        val pricesState by modelPricesViewModel.state.collectAsStateWithLifecycle()
                        com.paperchat.feature.usage.ModelPricesPage(
                            rows = pricesState.rows,
                            ready = pricesState.ready,
                            saving = pricesState.saving,
                            notice = pricesState.notice,
                            noticeIsError = pricesState.noticeIsError,
                            onBack = {
                                navigateTo(PaperPage.UsageStats, PageTransitionMotion.EXIT_TO_RIGHT)
                            },
                            onSave = modelPricesViewModel::save,
                            onClear = modelPricesViewModel::clear,
                        )
                    }

                    PaperPage.SearchProviders -> SearchProvidersPage(
                        initial = state.settings,
                        testState = state.searchTest,
                        onBack = {
                            viewModel.clearSearchTest()
                            navigateTo(PaperPage.Settings, PageTransitionMotion.EXIT_TO_RIGHT)
                        },
                        onSave = { settings ->
                            viewModel.saveSettings(settings)
                            viewModel.clearSearchTest()
                            navigateTo(PaperPage.Settings, PageTransitionMotion.EXIT_TO_RIGHT)
                        },
                        onTest = viewModel::testSearch,
                        onMapPrivacyDecision = viewModel::answerMapPrivacy,
                    )

                    PaperPage.Providers -> {
                        val providersState by providersViewModel.state.collectAsStateWithLifecycle()
                        ProvidersPage(
                            cards = providersState.cards,
                            onBack = {
                                navigateTo(PaperPage.Settings, PageTransitionMotion.EXIT_TO_RIGHT)
                            },
                            onAdd = {
                                navigateTo(PaperPage.AddProvider, PageTransitionMotion.COVER_FROM_RIGHT)
                            },
                            onOpen = { providerId ->
                                navigateTo(
                                    PaperPage.ProviderDetail(providerId),
                                    PageTransitionMotion.COVER_FROM_RIGHT,
                                )
                            },
                        )
                    }

                    is PaperPage.ProviderDetail -> {
                        val providersState by providersViewModel.state.collectAsStateWithLifecycle()
                        ProviderDetailPage(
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
                                navigateTo(PaperPage.Providers, PageTransitionMotion.EXIT_TO_RIGHT)
                            },
                            onSave = providersViewModel::updateProvider,
                            onTest = providersViewModel::testConnection,
                            onRefreshModels = { protocol, baseUrl, key, allowCleartext, allowInsecureTls ->
                                providersViewModel.refreshModels(
                                    providerId = current.providerId,
                                    protocol = protocol,
                                    baseUrl = baseUrl,
                                    apiKey = key,
                                    allowCleartext = allowCleartext,
                                    allowInsecureTls = allowInsecureTls,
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
                                    navigateTo(PaperPage.Providers, PageTransitionMotion.EXIT_TO_RIGHT)
                                }
                            },
                        )
                    }

                    PaperPage.AddProvider -> {
                        val providersState by providersViewModel.state.collectAsStateWithLifecycle()
                        AddProviderPage(
                            saving = providersState.saving,
                            error = providersState.error,
                            onBack = {
                                providersViewModel.clearError()
                                navigateTo(PaperPage.Providers, PageTransitionMotion.EXIT_TO_RIGHT)
                            },
                            onCreate = { name, protocol, baseUrl, apiKey, allowCleartext, allowInsecureTls ->
                                providersViewModel.createProvider(
                                    name = name,
                                    protocol = protocol,
                                    baseUrl = baseUrl,
                                    apiKey = apiKey,
                                    allowCleartext = allowCleartext,
                                    allowInsecureTls = allowInsecureTls,
                                ) { id ->
                                    navigateTo(
                                        PaperPage.ProviderDetail(id),
                                        PageTransitionMotion.COVER_FROM_RIGHT,
                                    )
                                }
                            },
                        )
                    }

                    is PaperPage.Experts -> ExpertsPage(
                        experts = state.experts,
                        defaultExpertId = state.settings.defaultExpertId.ifBlank { null },
                        onBack = {
                            navigateTo(
                                if (current.fromChat) PaperPage.Chat else PaperPage.Settings,
                                PageTransitionMotion.EXIT_TO_RIGHT,
                            )
                        },
                        onAdd = {
                            viewModel.clearError()
                            navigateTo(
                                PaperPage.ExpertDetail(
                                    expertId = null,
                                    fromChat = current.fromChat,
                                ),
                                PageTransitionMotion.COVER_FROM_RIGHT,
                            )
                        },
                        onOpen = { expertId ->
                            viewModel.clearError()
                            navigateTo(
                                PaperPage.ExpertDetail(
                                    expertId = expertId,
                                    fromChat = current.fromChat,
                                ),
                                PageTransitionMotion.COVER_FROM_RIGHT,
                            )
                        },
                    )

                    is PaperPage.ExpertDetail -> ExpertDetailPage(
                        expert = current.expertId?.let { id ->
                            state.experts.firstOrNull { it.id == id }
                        },
                        isNew = current.expertId == null,
                        isDefault = current.expertId != null &&
                            state.settings.defaultExpertId == current.expertId,
                        error = state.error,
                        onBack = {
                            viewModel.clearError()
                            navigateTo(
                                PaperPage.Experts(current.fromChat),
                                PageTransitionMotion.EXIT_TO_RIGHT,
                            )
                        },
                        onSave = { draft ->
                            val expertId = current.expertId
                            if (expertId == null) {
                                viewModel.createExpert(draft) { result ->
                                    if (result is ExpertResult.Success) {
                                        viewModel.clearError()
                                        navigateTo(
                                            PaperPage.Experts(current.fromChat),
                                            PageTransitionMotion.EXIT_TO_RIGHT,
                                        )
                                    }
                                }
                            } else {
                                viewModel.updateExpert(expertId, draft) { result ->
                                    if (result is ExpertResult.Success) {
                                        viewModel.clearError()
                                        navigateTo(
                                            PaperPage.Experts(current.fromChat),
                                            PageTransitionMotion.EXIT_TO_RIGHT,
                                        )
                                    }
                                }
                            }
                        },
                        onSetDefault = { makeDefault ->
                            viewModel.setDefaultExpert(
                                if (makeDefault) current.expertId else null,
                            )
                        },
                        onDuplicate = {
                            current.expertId?.let { id ->
                                viewModel.duplicateExpert(id) { result ->
                                    if (result is ExpertResult.Success) {
                                        viewModel.clearError()
                                        navigateTo(
                                            PaperPage.ExpertDetail(
                                                expertId = result.expert.id,
                                                fromChat = current.fromChat,
                                            ),
                                            PageTransitionMotion.COVER_FROM_RIGHT,
                                        )
                                    }
                                }
                            }
                        },
                        onDelete = {
                            current.expertId?.let { id ->
                                viewModel.deleteExpert(id) { result ->
                                    if (result is ExpertResult.Success) {
                                        viewModel.clearError()
                                        navigateTo(
                                            PaperPage.Experts(current.fromChat),
                                            PageTransitionMotion.EXIT_TO_RIGHT,
                                        )
                                    }
                                }
                            }
                        },
                    )
                    // R-07：来源阅读页。与其他页面一样放在 760dp 阅读列内，不横向出血。
                    is PaperPage.Reader -> ReaderRoute(
                        viewModel = readerViewModel,
                        url = current.url,
                        title = current.title,
                        domain = current.domain,
                        selectionActions = buildSelectionActions { action, text ->
                            // R-01 动作层直接复用：引用写输入框但不关页，摘抄来源用来源标题 + 来源消息。
                            if (action == SelectionAction.EXCERPT) {
                                viewModel.excerptSelection(
                                    messageId = current.messageId,
                                    text = text,
                                    sourceTitle = current.title,
                                ) { notice ->
                                    readerViewModel.showNotice(notice ?: "已在摘抄本")
                                }
                            } else {
                                if (action == SelectionAction.QUOTE) {
                                    viewModel.insertSelectionQuote(text)
                                } else {
                                    viewModel.insertSelectionInstruction(action, text)
                                }
                                readerViewModel.showNotice("已写入输入框")
                            }
                        },
                        hasConversation = state.conversationId != null,
                        attachmentsAllowed = state.allowsAttachments,
                        onAskArticle = { article, onResult ->
                            viewModel.attachReaderArticle(article) { result ->
                                if (result is com.paperchat.data.reader.ReaderArticleAttachResult.Added) {
                                    composerFocusSignal++
                                    navigateTo(PaperPage.Chat, PageTransitionMotion.EXIT_TO_RIGHT)
                                }
                                onResult(result)
                            }
                        },
                        onSaveArticle = { article, onResult ->
                            libraryViewModel.saveReaderArticle(article, onResult)
                        },
                        onBack = {
                            navigateTo(PaperPage.Chat, PageTransitionMotion.EXIT_TO_RIGHT)
                        },
                    )

                    // 不可达：地图页在上面按全幅特例单独渲染，这里只用于让 when 保持穷尽。
                    PaperPage.Map -> Unit

                    is PaperPage.Library -> com.paperchat.feature.library.LibraryPage(
                        state = libraryState,
                        fromChat = current.fromChat,
                        mountEnabled = state.allowsAttachments &&
                            state.editingMessageId == null &&
                            !state.isStreaming &&
                            !state.attachmentsBusy,
                        onBack = {
                            navigateTo(
                                when (current.returnTo) {
                                    LibraryReturn.Chat -> PaperPage.Chat
                                    LibraryReturn.Settings -> PaperPage.Settings
                                    LibraryReturn.Conversations -> PaperPage.Conversations
                                },
                                PageTransitionMotion.EXIT_TO_RIGHT,
                            )
                        },
                        onQueryChange = libraryViewModel::setQuery,
                        onClearQuery = libraryViewModel::clearQuery,
                        onImport = libraryViewModel::startImport,
                        onCancelImport = libraryViewModel::cancelImport,
                        onDismissReport = libraryViewModel::dismissReport,
                        onClearNotice = libraryViewModel::clearNotice,
                        onRename = libraryViewModel::rename,
                        onDelete = libraryViewModel::delete,
                        onMount = { id ->
                            viewModel.attachLibraryDocument(id)
                            navigateTo(PaperPage.Chat, PageTransitionMotion.EXIT_TO_RIGHT)
                        },
                        onPreview = libraryViewModel::preview,
                        onDismissPreview = libraryViewModel::dismissPreview,
                        onReadPdf = { id ->
                            navigateTo(
                                PaperPage.PdfReader(
                                    source = PdfReaderSource.Library(id),
                                    returnTo = PdfReaderReturn.Library,
                                    libraryFromChat = current.fromChat,
                                    libraryReturn = current.returnTo,
                                ),
                                PageTransitionMotion.COVER_FROM_RIGHT,
                            )
                        },
                    )
                }
                }
                }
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
    /**
     * R-03：查找栏、查询词、长回答目录展开的状态由 `ChatScreen` 持有并 rememberSaveable，
     * 离开对话页（设置 / 会话列表 / 阅读页）再返回时不会丢。
     */
    findOpenState: MutableState<Boolean>,
    findQueryState: MutableState<String>,
    expandedOutlineMessageIdState: MutableState<String?>,
    /** R-16：回合面板展开状态，由 `ChatScreen` 持有并 rememberSaveable。 */
    roundPanelOpenState: MutableState<Boolean>,
    /** R-03：这份查找状态属于哪个会话；换会话后不再恢复，避免带着上一场的查询进新会话。 */
    findConversationIdState: MutableState<String?>,
    showConversationMenu: Boolean = true,
    animatePaneSwap: Boolean = false,
    emergedMessageIds: Set<String>,
    animateEmptyEntrance: Boolean,
    onEmptyChatEmerged: () -> Unit,
    onMessageEmerged: (String) -> Unit,
    mapPlaceCount: Int,
    onOpenMap: () -> Unit,
    focusCitation: Pair<String, Int>?,
    focusExcerptMessage: String?,
    onFocusConsumed: () -> Unit,
    onOpenConversations: () -> Unit,
    onNewChat: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenExperts: () -> Unit,
    onOpenLibrary: () -> Unit,
    /** R-07：已展开来源的消息；状态由 `ChatScreen` 持有，进出阅读页保持不变。 */
    expandedSourceMessageIds: Set<String> = emptySet(),
    onSourceExpandedChange: (String, Boolean) -> Unit = { _, _ -> },
    onOpenWebSource: (CitationEntity) -> Unit = {},
    /** R-14：点击历史来源行；`ChatScreen` 负责校验、切换会话并高亮目标消息。 */
    onOpenHistory: (String?, String?) -> Unit = { _, _ -> },
    /** R-13：附件预览弹窗里的「阅读原文」；由 `ChatScreen` 负责跳页。 */
    onOpenPdfAttachment: (AttachmentEntity) -> Unit = {},
    /** R-13：从 PDF 阅读页返回聊天时递增，用来把焦点送回输入框。 */
    focusComposerSignal: Int = 0,
) {
    val focusRequester = remember { FocusRequester() }
    val hazeState = rememberHazeState()
    // FR-R11-03：宽屏在左栏切换会话时，只让右栏内容层做一次 ≤180ms 的 inkDissolve，
    // 顶栏标题与左栏选中态立即更新；手机布局（页面转场）下整段不生效。
    val paneSwapProgress = remember { Animatable(1f) }
    var paneSwapConversation by remember { mutableStateOf(state.conversationId) }
    LaunchedEffect(state.conversationId) {
        if (paneSwapConversation != state.conversationId) {
            paneSwapConversation = state.conversationId
            if (animatePaneSwap) {
                paneSwapProgress.snapTo(0f)
                paneSwapProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = InkTransitionDefaults.PaneSwapDurationMillis,
                        easing = PaperEase,
                    ),
                )
            }
        }
    }
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val colors = PaperTheme.colors
    // R-04：离开对话页（返回键或切到设置 / 会话列表）时立即落库。
    DisposableEffect(viewModel) {
        onDispose { viewModel.flushDraft() }
    }
    val messages = state.messages
    val hasOmitted = state.omittedMessages > 0 && messages.isNotEmpty()
    val hasHistoryOmitted = state.historyOmittedMessages > 0 && messages.isNotEmpty()
    val clarifyBusy = state.clarifyPhase != ClarifyPhase.IDLE
    // R-01：划词动作只写输入框，插入后按「保持键盘」开关决定是否弹出键盘。
    val keepKeyboardEnabled = state.settings.keepKeyboardEnabled
    val requestComposerFocus: () -> Unit = remember(keepKeyboardEnabled) {
        {
            focusRequester.requestFocus()
            if (keepKeyboardEnabled) keyboard?.show()
        }
    }
    // R-13：PDF 阅读页写入引用后回到聊天，焦点与光标落在输入框末尾（不自动发送）。
    LaunchedEffect(focusComposerSignal) {
        if (focusComposerSignal > 0) {
            androidx.compose.runtime.withFrameNanos { }
            requestComposerFocus()
        }
    }
    val showEmptyHeader = messages.isEmpty() && !clarifyBusy
    val headerCount = (if (showEmptyHeader) 1 else 0) +
        (if (hasOmitted) 1 else 0) + (if (hasHistoryOmitted) 1 else 0)
    // FR-MAP-09：从会话地图点标记回来时，先把目标消息滚到眼前，再交给 MessageItem 展开来源并高亮。
    var focusTarget by remember { mutableStateOf<Pair<String, Int>?>(null) }
    // R-02：从摘抄本跳回来时只高亮整条消息，1.4 秒后自动撤掉。
    var highlightedMessageId by remember { mutableStateOf<String?>(null) }

    // R-03：会话内查找。状态不写 ViewModel / Room；关闭时只清查找态，不动 listState，
    // 滚动位置留在原处。开关、查询词与目录展开由 ChatScreen 持有，进出别的页面后仍在；
    // 命中结果是重算出来的，这里只留本轮会话里的缓存。
    var findOpen by findOpenState
    var findQuery by findQueryState
    var findHits by remember { mutableStateOf<List<FindHit>>(emptyList()) }
    var findIndex by remember { mutableIntStateOf(0) }
    var findSearching by remember { mutableStateOf(false) }
    var findNotice by remember { mutableStateOf<String?>(null) }
    var findEvaluatedQuery by remember { mutableStateOf("") }
    var findSeq by remember { mutableIntStateOf(0) }
    // 同一时刻只展开一条消息的目录（查找栏打开时强制收起，二者互斥）。
    var expandedOutlineMessageId by expandedOutlineMessageIdState
    val findFocusRequester = remember { FocusRequester() }
    val findQueryNormalized = normalizeFindQuery(findQuery)
    val findableMessages = remember(messages, state.streamingMessageId) {
        findTargets(messages, state.streamingMessageId)
    }

    fun closeFindBar() {
        // 本来就没开着：不要顺手清掉摘抄跳转的高亮，也不要无故收键盘。
        if (!findOpen && findQuery.isEmpty() && findHits.isEmpty()) return
        // 递增序号让在算的结果作废，避免关闭后结果又写回来。
        findSeq += 1
        findOpen = false
        findQuery = ""
        findHits = emptyList()
        findIndex = 0
        findSearching = false
        findNotice = null
        findEvaluatedQuery = ""
        highlightedMessageId = null
        keyboard?.hide()
    }

    suspend fun scrollToFindHit(messageId: String) {
        val target = messageListIndex(
            messageIds = messages.map { it.id },
            messageId = messageId,
            headerCount = headerCount,
        )
        if (target == null) {
            findNotice = "当前结果已更新"
            return
        }
        // 目标已经在视口里就只高亮，不重复滚动。
        val visible = listState.layoutInfo.visibleItemsInfo.any { it.index == target }
        if (!visible) listState.animateScrollToItem(target)
        highlightedMessageId = messageId
    }

    // 从别的页面返回时恢复出来的查找栏不主动抢焦点、不弹键盘：用户只是回到对话页，
    // 不想被键盘顶走半屏；只有本次亲手打开查找栏才这么做。
    var findFocusFromRestore by remember { mutableStateOf(findOpen) }
    LaunchedEffect(findOpen) {
        if (findOpen) {
            if (findFocusFromRestore) {
                findFocusFromRestore = false
            } else {
                androidx.compose.runtime.withFrameNanos { }
                runCatching { findFocusRequester.requestFocus() }
                keyboard?.show()
            }
        }
    }

    // 查询 / 已加载消息变化都会重新计算：向上加载更多后保持当前命中，找不到则回到第一条。
    LaunchedEffect(findOpen, findQueryNormalized, findableMessages) {
        if (!findOpen) return@LaunchedEffect
        if (findQueryNormalized.isEmpty()) {
            findHits = emptyList()
            findIndex = 0
            findSearching = false
            findEvaluatedQuery = ""
            return@LaunchedEffect
        }
        if (findQueryNormalized != findEvaluatedQuery) findNotice = null
        val seq = findSeq + 1
        findSeq = seq
        kotlinx.coroutines.delay(FIND_DEBOUNCE_MILLIS)
        findSearching = true
        val results = withContext(Dispatchers.Default) {
            findMessageHits(findableMessages, findQueryNormalized)
        }
        if (seq != findSeq) return@LaunchedEffect
        findSearching = false
        val queryChanged = findQueryNormalized != findEvaluatedQuery
        findEvaluatedQuery = findQueryNormalized
        val previousId = findHits.getOrNull(findIndex)?.messageId
        findHits = results
        val preserved = if (queryChanged) -1 else results.indexOfFirst { it.messageId == previousId }
        findIndex = if (preserved >= 0) preserved else 0
        if (!queryChanged && previousId != null && preserved < 0) findNotice = "当前结果已更新"
        // 只有换了关键词才自动跳到第一条；向上加载更多只是重算、保持当前命中，不把用户从顶部拽走。
        if (queryChanged) {
            results.getOrNull(findIndex)?.let { hit -> scrollToFindHit(hit.messageId) }
        }
    }
    LaunchedEffect(findNotice) {
        if (findNotice == null) return@LaunchedEffect
        kotlinx.coroutines.delay(3_000)
        findNotice = null
    }
    LaunchedEffect(focusCitation, focusExcerptMessage, messages) {
        val citationTarget = focusCitation
        val excerptTarget = focusExcerptMessage
        val messageId = citationTarget?.first ?: excerptTarget ?: return@LaunchedEffect
        // 从摘抄本跳到另一页纸时消息还没加载：先等着，别把「还没到」当成「不在分支里」。
        if (excerptTarget != null && messages.isEmpty()) return@LaunchedEffect
        val index = messageListIndex(
            messageIds = messages.map { it.id },
            messageId = messageId,
            headerCount = headerCount,
        )
        if (index == null) {
            // R-14：历史来源可能在默认窗口外，切换会话与扩窗都还没跑完。只要目标会话
            // 还有更早消息没加载，就先等下一批，别把「还没到」当成「已不在分支」。
            if (excerptTarget != null && state.historyOmittedMessages > 0) return@LaunchedEffect
            // 目标消息被历史裁剪或不属于当前会话：直接消费，免得下次进来又触发一次跳转。
            if (excerptTarget != null) viewModel.showExcerptNotice("消息已不在当前分支")
            onFocusConsumed()
            return@LaunchedEffect
        }
        listState.animateScrollToItem(index)
        // 滚动到位后才展开来源：展开会改变条目高度，先展开会把滚动目标顶跑。
        if (citationTarget != null) {
            focusTarget = citationTarget
        } else if (excerptTarget != null) {
            highlightedMessageId = excerptTarget
        }
        onFocusConsumed()
    }
    LaunchedEffect(highlightedMessageId) {
        val current = highlightedMessageId ?: return@LaunchedEffect
        kotlinx.coroutines.delay(1_400)
        if (highlightedMessageId == current) highlightedMessageId = null
    }
    val pendingClarification = state.pendingClarification
        ?.takeIf { state.clarifyPhase == ClarifyPhase.AWAITING }
    BackHandler(enabled = clarifyBusy) {
        viewModel.cancelClarification()
    }
    // 查找栏是覆盖在正文上的一层：返回键先关它，再轮到澄清流程。
    BackHandler(enabled = findOpen) {
        closeFindBar()
    }
    val cardCount = if (pendingClarification != null) 1 else 0
    val latestIndex = headerCount + messages.size
    val composerIndex = latestIndex + cardCount
    val messageIds = remember(messages) { messages.mapTo(mutableSetOf()) { it.id } }
    var roundPanelOpen by roundPanelOpenState
    // 换会话时收起面板，避免把上一场的面板状态带到新会话。
    val roundPanelConversationId = rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(state.conversationId) {
        if (roundPanelConversationId.value != state.conversationId) {
            roundPanelConversationId.value = state.conversationId
            roundPanelOpen = false
        }
    }

    val activeCapsules = remember(messages, state.contextCapsules) {
        state.contextCapsules.filter { capsule ->
            capsule.anchorMessageId in messageIds
        }.associateBy { it.anchorMessageId }
    }
    var composerFocused by remember { mutableStateOf(false) }
    var unreadCount by remember { mutableStateOf(0) }
    var lastMessageCount by remember { mutableStateOf(messages.size) }

    // R-16：回合导航。轮次由已加载消息现算，不写库、不建索引。
    val rounds = remember(messages, state.streamingMessageId) {
        chatRounds(messages, state.streamingMessageId)
    }
    val roundMessageIds = remember(messages) { messages.map { it.id } }
    // 只读 listState.layoutInfo 这一处快照状态：滚动时重算当前轮，但不会因为滚动而重组。
    // 必须带上消息与头部条数作为 key——否则闭包固化了首次组合的 rounds，新消息进来后当前轮会算错。
    val activeRoundIndex by remember(rounds, roundMessageIds, headerCount, latestIndex) {
        derivedStateOf {
            val info = listState.layoutInfo
            val firstVisible = info.visibleItemsInfo.firstOrNull()?.index ?: latestIndex
            currentRoundIndex(
                rounds = rounds,
                messageIds = roundMessageIds,
                firstVisibleOffset = firstVisible - headerCount,
            )
        }
    }
    val roundRailEnabled = state.settings.roundRailEnabled
    // 查找栏与回合面板互斥：两者都是「跳到别处」的入口，同时开着会互相挡住视线。
    LaunchedEffect(findOpen) {
        if (findOpen) roundPanelOpen = false
    }
    BackHandler(enabled = roundPanelOpen) {
        roundPanelOpen = false
    }
    fun jumpToRound(round: ChatRound) {
        roundPanelOpen = false
        val target = messageListIndex(
            messageIds = roundMessageIds,
            messageId = round.userMessageId,
            headerCount = headerCount,
        ) ?: return
        val from = activeRoundIndex
        scope.launch {
            // 远距离瞬移 + 高亮：跨越几十条时逐条动画会把中间所有条目都组合一遍。
            if (shouldSmoothScroll(from, round.index)) {
                listState.animateScrollToItem(target)
            } else {
                listState.scrollToItem(target)
            }
        }
        highlightedMessageId = round.userMessageId
    }
    var viewerAttachment by remember { mutableStateOf<AttachmentEntity?>(null) }
    var viewerPlace by remember { mutableStateOf<CitationEntity?>(null) }
    // 正文 ```map 围栏地点卡打开的全屏地图；与来源区 viewerPlace 互不干扰（后者还要存快照）。
    var viewerInlinePlace by remember { mutableStateOf<MdPlace?>(null) }
    var conversationSettingsOpen by remember { mutableStateOf(false) }
    var contextUsageOpen by rememberSaveable { mutableStateOf(false) }
    var cameraUri by remember { mutableStateOf<Uri?>(null) }
    var cameraFile by remember { mutableStateOf<File?>(null) }
    val context = LocalContext.current

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(4),
    ) { uris ->
        viewModel.attachImages(uris)
    }
    val documentPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        viewModel.attachDocuments(uris)
    }
    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success ->
        val uri = cameraUri
        val file = cameraFile
        cameraUri = null
        cameraFile = null
        if (success && uri != null) {
            viewModel.attachImages(listOf(uri))
        } else {
            file?.delete()
        }
    }

    val takePhoto: () -> Unit = {
        val directory = File(context.cacheDir, "camera").apply { mkdirs() }
        val file = File(directory, "${UUID.randomUUID()}.jpg")
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        cameraFile = file
        cameraUri = uri
        runCatching { cameraLauncher.launch(uri) }.onFailure {
            file.delete()
            cameraFile = null
            cameraUri = null
        }
    }

    val nearBottom by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            info.totalItemsCount == 0 ||
                (info.visibleItemsInfo.lastOrNull()?.index ?: -1) >= info.totalItemsCount - 1
        }
    }

    val scrolledFromTop by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0
        }
    }

    val revealClarification = remember(pendingClarification?.id) {
        pendingClarification != null && nearBottom
    }

    LaunchedEffect(state.conversationId) {
        lastMessageCount = messages.size
        unreadCount = 0
        // R-03：会话切换（含新建会话）时关掉查找栏并清空结果，不带着上一场的查询进新会话。
        // 查找态改由 ChatScreen 持有后，重新进入对话页也会跑一遍这里 —— 只有会话真的换了
        // 才清，否则返回对话页时会把刚恢复的查找栏当场关掉。会话还没加载出来（null）时
        // 先不判断，免得进程回收后刚恢复的查找栏被误清。
        val conversationId = state.conversationId
        if (conversationId != null && findConversationIdState.value != conversationId) {
            findConversationIdState.value = conversationId
            closeFindBar()
            expandedOutlineMessageId = null
        }
    }

    // 分支切换会整体换掉当前分支的消息集合：这时也关查找栏；向上加载更多只是往前追加、
    // 已有 id 全部保留，不会命中这里，走的是上面「保持当前命中」的重查路径。
    var findMessageSnapshot by remember { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(messageIds) {
        val previous = findMessageSnapshot
        if (findOpen && previous.isNotEmpty() && !messageIds.containsAll(previous)) {
            closeFindBar()
        }
        findMessageSnapshot = messageIds.toList()
    }

    LaunchedEffect(messages.size, nearBottom) {
        if (nearBottom) {
            unreadCount = 0
        } else if (messages.size > lastMessageCount) {
            unreadCount += messages.size - lastMessageCount
        }
        lastMessageCount = messages.size
    }

    LaunchedEffect(messageIds) {
        messages.forEach { onMessageEmerged(it.id) }
    }

    LaunchedEffect(messages.isEmpty()) {
        if (messages.isEmpty()) onEmptyChatEmerged()
    }

    LaunchedEffect(composerFocused) {
        if (composerFocused) listState.animateScrollToItem(latestIndex)
    }

    LaunchedEffect(pendingClarification?.id) {
        if (pendingClarification != null) {
            if (revealClarification) {
                androidx.compose.runtime.withFrameNanos { }
                val target = if (state.error != null) composerIndex else latestIndex
                listState.animateScrollToItem(target)
            } else {
                unreadCount += 1
            }
        }
    }

    LaunchedEffect(state.clarifyNotice) {
        if (state.clarifyNotice != null) {
            kotlinx.coroutines.delay(3_000)
            viewModel.clearClarifyNotice()
        }
    }

    LaunchedEffect(state.excerptNotice) {
        if (state.excerptNotice != null) {
            kotlinx.coroutines.delay(3_000)
            viewModel.clearExcerptNotice()
        }
    }

    // R-14：历史来源点击失败的行内提示同样 3 秒自动淡出。
    LaunchedEffect(state.historyNotice) {
        if (state.historyNotice != null) {
            kotlinx.coroutines.delay(3_000)
            viewModel.clearHistoryNotice()
        }
    }

    // R-11：宽屏左栏切换会话时的行内提示（如「已停止当前回答」）自动淡出。
    LaunchedEffect(state.paneNotice) {
        if (state.paneNotice != null) {
            kotlinx.coroutines.delay(3_000)
            viewModel.clearPaneNotice()
        }
    }

    val density = LocalDensity.current
    val statusTop = WindowInsets.statusBars
        .asPaddingValues()
        .calculateTopPadding()
    var topBarHeight by remember { mutableStateOf(statusTop + 52.dp) }
    val topInset = topBarHeight + 8.dp
    var listHeight by remember { mutableIntStateOf(0) }
    var emptyHeaderHeight by remember { mutableIntStateOf(0) }
    var composerHeight by remember { mutableIntStateOf(0) }
    val composerSpacerHeight = with(density) {
        emptyComposerSpacing(
            availableHeight = listHeight.toDp(),
            topInset = topInset,
            headerHeight = emptyHeaderHeight.toDp(),
            composerHeight = composerHeight.toDp(),
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .hazeSource(hazeState)
                .then(
                    if (animatePaneSwap) {
                        // 进度用 lambda 传入，只在 graphicsLayer 延迟块里读取：
                        // 切换会话的 180ms 动画不会每帧重组整个 ChatPage。
                        Modifier.inkDissolve(progress = { paneSwapProgress.value })
                    } else {
                        Modifier
                    },
                ),
        ) {
            if (state.settings.chatBackgroundUri.isNotBlank()) {
                ChatBackgroundImage(
                    uri = state.settings.chatBackgroundUri,
                    blur = state.settings.chatBackgroundBlur,
                )
            }
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { size ->
                        val shrink = listHeight - size.height
                        listHeight = size.height
                        if (shrink > 0 && composerFocused) {
                            scope.launch { listState.scrollBy(shrink.toFloat()) }
                        }
                    }
                    .edgeDissolve(
                        top = topBarHeight,
                        intensity = if (scrolledFromTop) 1f else 0f,
                    ),
                contentPadding = PaddingValues(
                    start = 22.dp,
                    end = 22.dp,
                    top = topInset,
                    bottom = 0.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                if (showEmptyHeader) {
                    item(key = "empty") {
                        Box(Modifier.onSizeChanged { emptyHeaderHeight = it.height }) {
                            EmptyChatHeader(
                                animateEntrance = animateEmptyEntrance,
                                onSuggestion = { suggestion ->
                                    if (!clarifyBusy) {
                                        viewModel.updateInput(suggestion)
                                        focusRequester.requestFocus()
                                        keyboard?.show()
                                    }
                                },
                            )
                        }
                        Spacer(Modifier.height(composerSpacerHeight))
                    }
                }

                if (hasHistoryOmitted) {
                    item(key = "history-omitted") {
                        PaperTextButton(
                            text = "加载较早的消息（还有 ${state.historyOmittedMessages} 条）",
                            onClick = viewModel::loadEarlierMessages,
                            color = colors.inkSecondary,
                            style = MaterialTheme.typography.labelMedium,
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
                    // 用户气泡与助手消息/澄清卡片的高度差异很大，声明类型有助于复用测量结果。
                    contentType = { message -> message.role },
                ) { message ->
                    val shouldEmerge = remember(message.id) { message.id !in emergedMessageIds }
                    val selectionEnabled = selectionActionsEnabled(
                        streaming = state.streamingMessageId == message.id,
                        clarifyActive = clarifyBusy,
                        editing = state.editingMessageId != null,
                    )
                    val selectionActions = remember(
                        message.id,
                        selectionEnabled,
                        requestComposerFocus,
                    ) {
                        if (selectionEnabled) {
                            buildSelectionActions { action, text ->
                                if (action == SelectionAction.EXCERPT) {
                                    viewModel.excerptSelection(message.id, text)
                                } else {
                                    if (action == SelectionAction.QUOTE) {
                                        viewModel.insertSelectionQuote(text)
                                    } else {
                                        viewModel.insertSelectionInstruction(action, text)
                                    }
                                    requestComposerFocus()
                                }
                            }
                        } else {
                            emptyList()
                        }
                    }
                    MessageItem(
                        message = message,
                        animateEntrance = shouldEmerge,
                        streamingContent = if (state.streamingMessageId == message.id) {
                            state.streamingContent
                        } else {
                            null
                        },
                        streamingReasoning = if (state.streamingMessageId == message.id) {
                            state.streamingReasoning
                        } else {
                            null
                        },
                        isStreaming = state.streamingMessageId == message.id,
                        citations = state.citations[message.id].orEmpty(),
                        attachments = state.attachments[message.id].orEmpty(),
                        isSearching = state.streamingMessageId == message.id && state.isSearching,
                        canContinue = message.id == messages.lastOrNull()?.id,
                        onRegenerate = { viewModel.regenerate(message.id) },
                        onContinue = { viewModel.continueGeneration(message.id) },
                        onQuote = {
                            if (!clarifyBusy) {
                                viewModel.quoteMessage(message.id)
                                focusRequester.requestFocus()
                                keyboard?.show()
                            }
                        },
                        onEdit = {
                            if (!clarifyBusy) {
                                viewModel.startEdit(message.id)
                                focusRequester.requestFocus()
                                keyboard?.show()
                            }
                        },
                        onOpenAttachment = { attachment ->
                            viewerAttachment = attachment
                            if (!AttachmentKind.isImage(attachment.kind) && attachment.extractedText == null) {
                                viewModel.loadAttachment(attachment.id) { loaded ->
                                    if (viewerAttachment?.id == loaded.id) viewerAttachment = loaded
                                }
                            }
                        },
                        onOpenPlace = { citation ->
                            if (state.settings.amapPrivacyAgreed) {
                                viewerPlace = citation
                            } else {
                                viewModel.requestMapPrivacy()
                            }
                        },
                        onOpenWebSource = onOpenWebSource,
                        onOpenHistory = { citation ->
                            onOpenHistory(citation.sourceConversationId, citation.sourceMessageId)
                        },
                        sourcesExpanded = message.id in expandedSourceMessageIds,
                        onSourcesExpandedChange = { expanded ->
                            onSourceExpandedChange(message.id, expanded)
                        },
                        branchInfo = state.branchInfos[message.id],
                        branchSwitchEnabled = !state.isStreaming && !clarifyBusy,
                        onSwitchBranch = viewModel::switchBranch,
                        actionsEnabled = !clarifyBusy,
                        usage = state.messageUsage[message.id],
                        selectionActions = selectionActions,
                        focusCitationIdx = focusTarget?.takeIf { it.first == message.id }?.second,
                        onFocusConsumed = { focusTarget = null },
                        focusHighlight = highlightedMessageId == message.id,
                        outlineExpanded = expandedOutlineMessageId == message.id,
                        onOutlineExpandedChange = { expanded ->
                            expandedOutlineMessageId = if (expanded) message.id else null
                        },
                        // R-12：助手消息底部「换模型」入口。门控在 ModelSwitchRules：
                        // 仅 assistant、非流式、澄清空闲、可用模型 ≥ 2（加载中先显示）。
                        showSwitchModel = ModelSwitchRules.shouldShowMessageAction(
                            role = message.role,
                            streaming = state.isStreaming,
                            clarifyPhase = state.clarifyPhase,
                            modelCount = state.enabledModels.size,
                            modelsLoading = !state.modelsLoaded,
                        ),
                        onSwitchModel = { viewModel.openModelSwitch(message.id) },
                        mapApiKey = if (state.settings.amapPrivacyAgreed) {
                            com.paperchat.BuildConfig.AMAP_WEB_KEY
                        } else {
                            ""
                        },
                        onOpenInlinePlace = { place ->
                            if (state.settings.amapPrivacyAgreed) {
                                viewerInlinePlace = place
                            } else {
                                viewModel.requestMapPrivacy()
                            }
                        },
                        modifier = if (shouldEmerge) Modifier.paperEmerge() else Modifier,
                    )
                    if (message.role == MessageRole.USER) {
                        ClarificationRecordView(
                            records = state.clarificationRecords[message.id].orEmpty(),
                        )
                    }
                    activeCapsules[message.id]?.let { capsule ->
                        ContextCapsuleView(
                            capsule = capsule,
                            recompacting = state.isCompacting,
                            enabled = !state.isCompacting && !state.isStreaming && !clarifyBusy,
                            onRecompact = { viewModel.recompactCapsule(capsule.id) },
                            onDelete = { viewModel.deleteContextCapsule(capsule.id) },
                        )
                    }
                }

                if (pendingClarification != null) {
                    item(key = "clarification") {
                        ClarificationCard(
                            pending = pendingClarification,
                            answers = state.clarifyAnswers,
                            index = state.clarifyIndex,
                            onIndexChange = viewModel::setClarifyIndex,
                            onAnswerChange = viewModel::updateClarifyAnswer,
                            onSubmit = viewModel::submitClarification,
                            onSkip = viewModel::skipClarification,
                        )
                    }
                }

                item(key = "composer") {
                    Column(Modifier.onSizeChanged { composerHeight = it.height }) {
                        AnimatedVisibility(
                            visible = !state.activeServiceReady,
                            enter = fadeIn(tween(200, easing = PaperEase)),
                            exit = fadeOut(tween(160)),
                        ) {
                            KeyPrompt(
                                message = if (state.activeModel == null) {
                                    "还没有可用模型 · 去设置"
                                } else {
                                    "请填写 API Key · 去设置"
                                },
                                onClick = onOpenSettings,
                            )
                        }

                        state.error?.let { error ->
                            ErrorBanner(
                                message = error,
                                actionsEnabled = !clarifyBusy && !state.isStreaming,
                                onDismiss = viewModel::clearError,
                                onRetry = viewModel::retryLast,
                                // R-12：只有可重试错误且可用模型 ≥ 2 时才提供「换模型」；
                                // 编辑历史消息时不提供（编辑流程与模型切换无关）。
                                showSwitchModel = state.editingMessageId == null &&
                                    messages.any { it.role == MessageRole.ASSISTANT } &&
                                    ModelSwitchRules.shouldShowErrorAction(
                                        message = error,
                                        modelCount = state.enabledModels.size,
                                        clarifyBusy = clarifyBusy,
                                        modelsLoading = !state.modelsLoaded,
                                    ),
                                onSwitchModel = {
                                    messages.lastOrNull { it.role == MessageRole.ASSISTANT }
                                        ?.let { viewModel.openModelSwitch(it.id) }
                                },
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

                        state.attachmentNotice?.let { notice ->
                            SearchNotice(
                                message = notice,
                                onDismiss = viewModel::clearAttachmentNotice,
                            )
                        }

                        state.compactNotice?.let { notice ->
                            SearchNotice(
                                message = notice,
                                onDismiss = viewModel::clearCompactNotice,
                            )
                        }

                        state.clarifyNotice?.let { notice ->
                            SearchNotice(
                                message = notice,
                                onDismiss = viewModel::clearClarifyNotice,
                            )
                        }

                        state.excerptNotice?.let { notice ->
                            SearchNotice(
                                message = notice,
                                onDismiss = viewModel::clearExcerptNotice,
                            )
                        }

                        // R-14：历史来源点击失败（原会话 / 原消息已删除）的行内提示。
                        state.historyNotice?.let { notice ->
                            SearchNotice(
                                message = notice,
                                onDismiss = viewModel::clearHistoryNotice,
                            )
                        }

                        // 切换会话会停止生成，用一条约 3 秒后自动消失的行内提示说明刚才发生了什么。
                        // 独立字段、独立位置：不会盖住上面的错误条，也不会被错误条盖住。
                        state.conversationNotice?.let { notice ->
                            SearchNotice(
                                message = notice,
                                onDismiss = viewModel::clearConversationNotice,
                            )
                        }

                        // R-11：宽屏切换会话的提示与失败重试，都是行内提示条。
                        state.paneNotice?.let { notice ->
                            SearchNotice(
                                message = notice,
                                onDismiss = viewModel::clearPaneNotice,
                            )
                        }

                        state.paneError?.let { notice ->
                            SearchNotice(
                                message = notice,
                                onDismiss = viewModel::clearPaneError,
                                onRetry = viewModel::retryPaneSelection,
                            )
                        }

                        if (state.editingMessageId != null && !clarifyBusy) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 2.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "正在编辑这条消息，发送后创建新分支，原对话保留",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.inkTertiary,
                                    modifier = Modifier.weight(1f),
                                )
                                PaperTextButton(
                                    text = "取消",
                                    onClick = viewModel::cancelEdit,
                                    color = colors.inkTertiary,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }

                        if (clarifyBusy) {
                            ClarifyStatusBar(
                                phase = state.clarifyPhase,
                                onCancel = viewModel::cancelClarification,
                            )
                        } else {
                        PaperComposer(
                            value = state.input,
                            onValueChange = viewModel::updateInput,
                            isStreaming = state.isStreaming,
                            hasHistory = messages.isNotEmpty(),
                            supportsVision = state.activeModel?.supportsVision == true,
                            supportsTools = state.activeModel?.supportsTools == true,
                            online = state.isOnline,
                            draftAttachments = state.draftAttachments,
                            attachmentsBusy = state.attachmentsBusy,
                            editing = state.editingMessageId != null,
                            allowsAttachments = state.allowsAttachments,
                            allowsSearch = state.allowsSearch,
                            searchMode = state.searchMode,
                            searchProvider = state.settings.searchKind,
                            searchCount = state.settings.searchCount,
                            bochaConfigured = state.settings.bochaApiKey.isNotBlank(),
                            deepSeekConfigured = state.settings.deepSeekSearchKey.isNotBlank() ||
                                state.settings.deepSeekProviderKeyConfigured,
                            deepSeekSearchEnabled = state.settings.deepSeekSearchEnabled,
                            bochaSearchEnabled = state.settings.bochaSearchEnabled,
                            onToggleSearch = viewModel::toggleSearch,
                            onSelectProvider = viewModel::setSearchProvider,
                            onSelectCount = viewModel::setSearchCount,
                            onPickImages = {
                                imagePicker.launch(
                                    PickVisualMediaRequest(
                                        ActivityResultContracts.PickVisualMedia.ImageOnly,
                                    ),
                                )
                            },
                            onTakePhoto = takePhoto,
                            onPickDocuments = {
                                // R-10：CSV / XLSX / PPTX 与既有文档共用同一个选择器；
                                // 列表见 DocumentPickerMimeTypes，必须与解析分支同步。
                                documentPicker.launch(DocumentPickerMimeTypes.values)
                            },
                            onPickFromLibrary = onOpenLibrary,
                            onRemoveAttachment = viewModel::removeDraftAttachment,
                            onSend = {
                                viewModel.send()
                                if (state.settings.keepKeyboardEnabled) {
                                    focusRequester.requestFocus()
                                    keyboard?.show()
                                } else {
                                    keyboard?.hide()
                                }
                            },
                            onStop = viewModel::stop,
                            focusRequester = focusRequester,
                            onFocusStateChanged = { composerFocused = it },
                            contextUsage = state.contextUsage,
                            isCompacting = state.isCompacting,
                            onOpenContextUsage = { contextUsageOpen = true },
                            buttonOpacity = state.settings.chatButtonOpacity,
                        )
                        }
                    }
                }
            }

            if (!nearBottom && messages.isNotEmpty()) {
                JumpToLatest(
                    count = unreadCount,
                    onClick = {
                        unreadCount = 0
                        scope.launch { listState.animateScrollToItem(latestIndex) }
                    },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .graphicsLayer { alpha = state.settings.chatButtonOpacity }
                        .padding(end = 22.dp, bottom = 10.dp),
                )
            }

            // R-16：回合导航覆盖在正文之上，贴着纸的右缘；双栏时天然只盖右栏。
            if (roundRailEnabled) {
                RoundRail(
                    rounds = rounds,
                    currentIndex = activeRoundIndex,
                    panelOpen = roundPanelOpen,
                    minRounds = state.settings.roundRailMinRounds,
                    historyOmitted = state.historyOmittedMessages,
                    onSelect = ::jumpToRound,
                    onLoadEarlier = viewModel::loadEarlierMessages,
                    onOpenPanel = {
                        // 展开面板前先收起目录，两个「跳转入口」不同时抢注意力。
                        expandedOutlineMessageId = null
                        roundPanelOpen = true
                    },
                    onClosePanel = { roundPanelOpen = false },
                    // 整块从顶栏下方开始：面板头部与刻度都不能压到顶栏按钮上。
                    modifier = Modifier.padding(top = topBarHeight),
                )
            }
        }

        PaperTopBar(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .onSizeChanged { topBarHeight = with(density) { it.height.toDp() } },
            start = {
                // FR-R11-03：宽屏下左栏常驻，不再显示左上角「纸页」菜单图标。
                if (showConversationMenu) {
                    PaperIcon(
                        icon = Icons.Rounded.Menu,
                        contentDescription = "纸页",
                        onClick = onOpenConversations,
                        glass = true,
                        opacity = state.settings.chatButtonOpacity,
                        enabled = !clarifyBusy,
                    )
                }
            },
            center = {
                ChatHeading(
                    title = state.title,
                    activeModelName = state.activeModel?.displayName ?: "",
                    activeModelId = state.activeModel?.id,
                    activeProviderName = state.activeProvider?.name,
                    activeModelApiName = state.activeModel?.apiName,
                    modelOptions = state.enabledModels,
                    onSelectModel = viewModel::selectModel,
                    reasoningEffort = state.generationOverrides?.reasoningEffort
                        ?: state.settings.generation.reasoningEffort,
                    supportsReasoningEffort = state.activeModel?.supportsReasoning == true &&
                        state.activeProvider?.protocol?.let(GenerationCapabilities::supportsReasoningEffort) == true,
                    onSelectReasoningEffort = { effort ->
                        val current = state.generationOverrides ?: GenerationOverrides()
                        viewModel.saveConversationGeneration(current.copy(reasoningEffort = effort))
                    },
                    activeExpert = state.activeExpert,
                    experts = state.experts,
                    onSelectExpert = viewModel::selectExpert,
                    onManageExperts = onOpenExperts,
                    onOpenConversationSettings = { conversationSettingsOpen = true },
                    enabled = !clarifyBusy,
                    opacity = state.settings.chatButtonOpacity,
                )
            },
            end = {
                ChatTopBarEnd(
                    findOpen = findOpen,
                    compact = LocalConfiguration.current.screenWidthDp < 420,
                    messageCount = messages.size,
                    insecure = state.activeProvider?.let { provider ->
                        NetworkSecurity.isInsecureConnection(
                            baseUrl = provider.baseUrl,
                            allowCleartext = provider.allowCleartext,
                            allowInsecureTls = provider.allowInsecureTls,
                        )
                    } == true,
                    mapPlaceCount = mapPlaceCount,
                    opacity = state.settings.chatButtonOpacity,
                    enabled = !clarifyBusy,
                    onOpenFind = {
                        // 查找栏与目录互斥：打开查找先收起正在展开的目录。
                        expandedOutlineMessageId = null
                        findOpen = true
                    },
                    onCloseFind = { closeFindBar() },
                    onOpenMap = {
                        if (state.settings.amapPrivacyAgreed) {
                            onOpenMap()
                        } else {
                            viewModel.requestMapPrivacy()
                        }
                    },
                    onNewChat = {
                        onNewChat()
                        focusRequester.requestFocus()
                        keyboard?.show()
                    },
                    onOpenSettings = onOpenSettings,
                )
            },
            hazeState = hazeState,
        )

        // FR-R03-02：查找栏固定在顶栏下方，进出走 inkDissolve，不参与页面转场。
        ConversationFindBar(
            visible = findOpen,
            query = findQuery,
            matchedCount = findHits.size,
            currentIndex = findIndex,
            searching = findSearching,
            historyOmitted = hasHistoryOmitted,
            notice = findNotice,
            onQueryChange = { findQuery = it },
            onPrevious = {
                if (findHits.isNotEmpty()) {
                    val target = previousFindIndex(findIndex, findHits.size)
                    findIndex = target
                    scope.launch { scrollToFindHit(findHits[target].messageId) }
                }
            },
            onNext = {
                if (findHits.isNotEmpty()) {
                    val target = nextFindIndex(findIndex, findHits.size)
                    findIndex = target
                    scope.launch { scrollToFindHit(findHits[target].messageId) }
                }
            },
            onClose = { closeFindBar() },
            focusRequester = findFocusRequester,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = topBarHeight),
        )
    }

    if (conversationSettingsOpen) {
        ConversationSettingsDialog(
            initialTitle = state.title,
            initial = state.generationOverrides,
            protocol = state.activeProvider?.protocol,
            modelSupportsReasoning = state.activeModel?.supportsReasoning == true,
            onDismiss = { conversationSettingsOpen = false },
            onSave = { title, overrides ->
                state.conversationId?.let { viewModel.renameConversation(it, title) }
                viewModel.saveConversationGeneration(overrides)
                conversationSettingsOpen = false
            },
        )
    }

    if (contextUsageOpen) {
        ContextUsageDialog(
            usage = state.contextUsage,
            conversationUsage = state.conversationUsage,
            messageCount = messages.size,
            compactedMessages = maxOf(
                state.compactedMessages,
                activeCapsules.values.maxOfOrNull { it.sourceMessageCount } ?: 0,
            ),
            compacting = state.isCompacting,
            compactEnabled = messages.size >= 2 &&
                !state.isCompacting &&
                !state.isStreaming &&
                !clarifyBusy,
            notice = state.compactNotice,
            onCompact = viewModel::compactNow,
            onClearNotice = viewModel::clearCompactNotice,
            onDismiss = { contextUsageOpen = false },
        )
    }

    // R-12：换模型对话框。列表与能力判定只读当前 enabledModels / 附件 / 上下文估算；
    // 取消与返回只关对话框，不改会话模型、不发请求。
    if (state.modelSwitchFor != null) {
        val switchMessages = state.messages
        val switchAttachments = state.attachments
        val historyHasImages = remember(switchMessages, switchAttachments) {
            ModelSwitchRules.historyHasImages(
                messageIds = switchMessages.map { it.id },
                attachments = switchAttachments,
            )
        }
        val estimatedTokens = ModelSwitchRules.estimatedTokens(
            usedTokens = state.contextUsage.usedTokens,
            historyTokens = state.contextUsage.historyTokens,
        )
        val searchActive = SearchMode.isOn(state.searchMode) && state.allowsSearch
        val switchOptions = remember(
            state.enabledModels,
            state.activeModel?.id,
            historyHasImages,
            searchActive,
            estimatedTokens,
        ) {
            ModelSwitchRules.planOptions(
                models = state.enabledModels,
                currentModelId = state.activeModel?.id,
                historyHasImages = historyHasImages,
                searchActive = searchActive,
                estimatedHistoryTokens = estimatedTokens,
            )
        }
        ModelSwitchDialog(
            options = switchOptions,
            loading = !state.modelsLoaded,
            error = state.modelSwitchError,
            onDismiss = viewModel::dismissModelSwitch,
            onSelect = viewModel::confirmModelSwitch,
            onOpenSettings = {
                viewModel.dismissModelSwitch()
                onOpenSettings()
            },
        )
    }

    if (state.showSearchPrivacyPrompt) {
        SearchPrivacyDialog(
            onConfirm = viewModel::acknowledgeSearchPrivacy,
            onCancel = viewModel::cancelSearchPrivacy,
            onDismiss = viewModel::dismissSearchPrivacyPrompt,
        )
    }

    if (state.showMapPrivacyPrompt) {
        MapPrivacyDialog(
            onAgree = { viewModel.answerMapPrivacy(true) },
            onDecline = { viewModel.answerMapPrivacy(false) },
        )
    }

    if (state.databaseRecoveryRequired) {
        if (state.databaseRecoveryComplete) {
            AlertDialog(
                onDismissRequest = {},
                title = { Text("本地数据已重置") },
                text = { Text("请重新打开应用。损坏的会话与附件已清除，其他设置保留。") },
                confirmButton = {
                    PaperTextButton(
                        text = "退出应用",
                        onClick = { kotlin.system.exitProcess(0) },
                        color = colors.accent,
                    )
                },
            )
        } else {
            AlertDialog(
                onDismissRequest = {},
                title = { Text("本地数据库无法读取") },
                text = {
                    Text(
                        "应用无法恢复已损坏的会话数据库。你可以清除损坏的会话和附件后重新打开应用；此操作无法撤销。" +
                            state.error?.let { "\n\n$it" }.orEmpty(),
                    )
                },
                confirmButton = {
                    PaperTextButton(
                        text = "清除并重置",
                        onClick = viewModel::recoverAfterDatabaseFailure,
                        color = colors.danger,
                    )
                },
            )
        }
    }

    viewerAttachment?.let { attachment ->
        AttachmentViewerDialog(
            attachment = attachment,
            onDismiss = { viewerAttachment = null },
            // R-13：PDF 附件才显示「阅读原文」；旧扫描件没有原始 PDF，这里自然不显示。
            onReadPdf = {
                viewerAttachment = null
                onOpenPdfAttachment(attachment)
            },
        )
    }

    viewerPlace?.let { place ->
        // 快照入口同样受专家「附件」「地图」两条规则门控；不满足时不显示「保存为附件」。
        val canSaveSnapshot = state.allowsAttachments && state.allowsMap
        if (place.isRoute) {
            val route = remember(place.routeJson) { place.decodeRoute() }
            RouteViewerDialog(
                citation = place,
                apiKey = com.paperchat.BuildConfig.AMAP_WEB_KEY,
                onDismiss = { viewerPlace = null },
                onSaveSnapshot = if (canSaveSnapshot && route != null) {
                    {
                        viewModel.attachMapSnapshot(
                            latitude = route.originLatitude,
                            longitude = route.originLongitude,
                            title = place.title,
                            route = route,
                        )
                        viewerPlace = null
                    }
                } else {
                    null
                },
            )
        } else {
            val latitude = place.latitude
            val longitude = place.longitude
            PlaceViewerDialog(
                title = place.title,
                address = place.address,
                latitude = latitude,
                longitude = longitude,
                distanceMeters = place.distanceMeters,
                apiKey = com.paperchat.BuildConfig.AMAP_WEB_KEY,
                onDismiss = { viewerPlace = null },
                onSaveSnapshot = if (canSaveSnapshot && latitude != null && longitude != null) {
                    {
                        viewModel.attachMapSnapshot(
                            latitude = latitude,
                            longitude = longitude,
                            title = place.title,
                        )
                        viewerPlace = null
                    }
                } else {
                    null
                },
            )
        }
    }

    // 正文 ```map 围栏地点卡：与来源区地点卡共用同一个全屏查看器，但没有实体，故不提供「保存为附件」。
    viewerInlinePlace?.let { place ->
        PlaceViewerDialog(
            title = place.name,
            address = place.address,
            latitude = place.latitude,
            longitude = place.longitude,
            distanceMeters = place.distanceMeters,
            apiKey = com.paperchat.BuildConfig.AMAP_WEB_KEY,
            onDismiss = { viewerInlinePlace = null },
        )
    }
}

@Composable
private fun ChatBackgroundImage(uri: String, blur: Float) {
    val colors = PaperTheme.colors
    Box(Modifier.fillMaxSize()) {
        coil3.compose.AsyncImage(
            model = uri,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (blur > 0f) {
                        Modifier.blur(blur.dp, BlurredEdgeTreatment.Rectangle)
                    } else {
                        Modifier
                    },
                ),
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(colors.paper.copy(alpha = if (colors.isDark) 0.32f else 0.18f)),
        )
    }
}

internal fun emptyComposerSpacing(
    availableHeight: Dp,
    topInset: Dp,
    headerHeight: Dp,
    composerHeight: Dp,
): Dp {
    if (availableHeight <= 0.dp || headerHeight <= 0.dp || composerHeight <= 0.dp) return 0.dp
    return (availableHeight - topInset - headerHeight - composerHeight - 18.dp)
        .coerceAtLeast(0.dp)
}

@Composable
private fun SearchPrivacyDialog(
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = PaperTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.paperElevated,
        titleContentColor = colors.ink,
        textContentColor = colors.inkSecondary,
        title = {
            Text(
                text = "搜索隐私提示",
                style = MaterialTheme.typography.titleMedium,
            )
        },
        text = {
            Text(
                text = "开启搜索后，你的问题会发送给所选的搜索服务商（DeepSeek / Bocha），用于检索公开网页。确认后不再提示。",
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            PaperTextButton(
                text = "同意，不再提示",
                onClick = onConfirm,
                color = colors.accent,
            )
        },
        dismissButton = {
            PaperTextButton(
                text = "暂不开启",
                onClick = onCancel,
                color = colors.inkTertiary,
            )
        },
    )
}

@Composable
private fun EmptyChatHeader(
    animateEntrance: Boolean,
    onSuggestion: (String) -> Unit,
) {
    val colors = PaperTheme.colors
    val shouldEmerge = remember { animateEntrance }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 26.dp, bottom = 6.dp)
            .then(if (shouldEmerge) Modifier.paperEmerge(delayMillis = 120) else Modifier),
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
                    .minimumInteractiveComponentSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = { onSuggestion(suggestion) },
                    )
                    .padding(vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun KeyPrompt(message: String, onClick: () -> Unit) {
    val colors = PaperTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 2.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = colors.accent,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
internal fun ErrorBanner(
    message: String,
    actionsEnabled: Boolean,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit,
    showSwitchModel: Boolean = false,
    onSwitchModel: () -> Unit = {},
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
            PaperTextButton(
                text = "重试",
                onClick = onRetry,
                color = colors.accent,
                style = MaterialTheme.typography.labelMedium,
                enabled = actionsEnabled,
            )
            // R-12：顺序为「重试 / 换模型 / 去设置」，同字号。点击只打开对话框，不直接发送。
            if (showSwitchModel) {
                PaperTextButton(
                    text = "换模型",
                    onClick = onSwitchModel,
                    color = colors.accent,
                    style = MaterialTheme.typography.labelMedium,
                    enabled = actionsEnabled,
                )
            }
            if (showSettings) {
                PaperTextButton(
                    text = "去设置",
                    onClick = onOpenSettings,
                    color = colors.accent,
                    style = MaterialTheme.typography.labelMedium,
                    enabled = actionsEnabled,
                )
            }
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
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(50))
            .background(colors.paperElevated)
            .clickable(role = Role.Button, onClick = onClick)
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

/**
 * R-01：按文档顺序生成助手 Markdown 正文的五个自定义选区动作（摘抄、引用、解释、翻译、接着写）。
 *
 * 菜单项只提交动作与选区原文，写输入框 / 写摘抄本由 ViewModel 负责；这里不做发送。
 */
private fun buildSelectionActions(
    onAction: (SelectionAction, String) -> Unit,
): List<MarkdownSelectionAction> = SelectionAction.entries.map { action ->
    MarkdownSelectionAction(
        key = action.key,
        label = action.label,
        onSelected = { text -> onAction(action, text) },
    )
}

@Composable
private fun SearchNotice(
    message: String,
    onDismiss: () -> Unit,
    onRetry: (() -> Unit)? = null,
) {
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
            // R-01：划词动作的结果（已摘入摘抄本 / 截断提示）用行内提示播报，焦点不跳走。
            modifier = Modifier
                .weight(1f)
                .semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (onRetry != null) {
            PaperTextButton(
                text = "重试",
                onClick = onRetry,
                color = colors.accent,
                style = MaterialTheme.typography.labelMedium,
            )
        }
        PaperTextButton(
            text = "知道了",
            onClick = onDismiss,
            color = colors.inkTertiary,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}
