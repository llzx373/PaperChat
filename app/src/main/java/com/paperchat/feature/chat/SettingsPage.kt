package com.paperchat.feature.chat

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.foundation.selection.selectable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.paperchat.BuildConfig
import com.paperchat.data.EnabledModel
import com.paperchat.data.backup.BackupRestoreMode
import com.paperchat.feature.backup.BackupOperation
import com.paperchat.feature.backup.BackupUiState
import com.paperchat.data.ModelEntity
import com.paperchat.data.ProviderEntity
import com.paperchat.data.SearchMode
import com.paperchat.data.StorageUsage
import com.paperchat.data.clarify.ClarifyMode
import com.paperchat.data.clarify.ClarifyProtocol
import com.paperchat.data.settings.DarkMode
import com.paperchat.data.settings.FontScale
import com.paperchat.data.settings.MemoryText
import com.paperchat.data.settings.MotionScale
import com.paperchat.data.settings.PageTransitionStyle
import com.paperchat.data.settings.PaperTone
import com.paperchat.network.search.SearchKind
import com.paperchat.ui.component.PaperChoiceChip
import com.paperchat.ui.component.PaperFieldLabel
import com.paperchat.ui.component.PaperSectionTitle
import com.paperchat.ui.component.PaperSwitch
import com.paperchat.ui.component.PaperTextField
import com.paperchat.ui.paper.PaperStockPreview
import com.paperchat.ui.theme.PaperTheme
import kotlinx.coroutines.delay
import java.util.Locale

private enum class SettingsDialog {
    Privacy,
    Licenses,
    Feedback,
    CompactModel,
    ClarifyModel,
}

@Composable
fun SettingsPage(
    initial: ChatSettings,
    activeProvider: ProviderEntity?,
    activeModel: ModelEntity?,
    enabledModels: List<EnabledModel> = emptyList(),
    storageUsage: StorageUsage,
    settingsNotice: String?,
    defaultExpertName: String?,
    onOpenProviders: () -> Unit,
    onOpenExperts: () -> Unit,
    onOpenSearchProviders: () -> Unit,
    onOpenUsage: () -> Unit = {},
    onOpenLibrary: () -> Unit = {},
    onOpenMemory: () -> Unit = {},
    onDismiss: () -> Unit,
    onSave: (ChatSettings) -> Unit,
    onRefreshStorage: () -> Unit,
    onClearCache: () -> Unit,
    onDeleteAllConversations: () -> Unit,
    onClearNotice: () -> Unit,
    backupState: BackupUiState,
    onBackup: (Uri) -> Unit,
    onInspectBackup: (Uri) -> Unit,
    onRestoreBackup: (BackupRestoreMode) -> Unit,
    onDismissBackupPreview: () -> Unit,
    onClearBackupNotice: () -> Unit,
) {
    val colors = PaperTheme.colors
    val context = LocalContext.current

    val simplifiedInitial = initial.copy(
        motionScale = MotionScale.REDUCED,
        pageTransitionStyle = PageTransitionStyle.PAGE_COVER,
    )
    var draft by remember(simplifiedInitial) { mutableStateOf(simplifiedInitial) }
    var dialog by remember { mutableStateOf<SettingsDialog?>(null) }
    var showMapPicker by remember { mutableStateOf(false) }
    var confirmDeleteAll by remember { mutableStateOf(false) }
    var confirmReplace by remember { mutableStateOf(false) }
    // R-14：首次开启历史检索的隐私确认。
    var confirmHistorySearch by remember { mutableStateOf(false) }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri -> uri?.let(onBackup) }
    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let(onInspectBackup) }
    val backgroundLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            draft = draft.copy(chatBackgroundUri = uri.toString())
        }
    }

    LaunchedEffect(Unit) { onRefreshStorage() }
    LaunchedEffect(draft) {
        delay(350)
        onSave(draft)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
    ) {
        PaperTopBar(
            start = {
                PaperIcon(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回",
                    onClick = onDismiss,
                )
            },
            center = {
                Text(
                    text = "设置",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                )
            },
            end = {
                Text(
                    text = "自动保存",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.inkTertiary,
                    modifier = Modifier.padding(end = 16.dp),
                )
            },
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(top = 10.dp, bottom = 30.dp),
        ) {
            PaperSectionTitle("AI 服务")

            NavigationRow(
                title = "服务商与模型",
                subtitle = buildString {
                    append(activeProvider?.name ?: "未配置供应商")
                    append(" · ")
                    append(activeModel?.displayName ?: "未选择模型")
                },
                onClick = onOpenProviders,
            )

            Spacer(Modifier.height(10.dp))

            NavigationRow(
                title = "专家",
                subtitle = defaultExpertName?.let { "默认：$it" } ?: "未设置默认专家",
                onClick = onOpenExperts,
            )

            Spacer(Modifier.height(34.dp))
            PaperSectionTitle("搜索服务")

            NavigationRow(
                title = "搜索提供商",
                subtitle = "DeepSeek / Bocha · 端点、Key、条目数与测试",
                onClick = onOpenSearchProviders,
            )

            Spacer(Modifier.height(22.dp))
            PaperFieldLabel("默认搜索提供商")
            Spacer(Modifier.height(9.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PaperChoiceChip(
                    label = when {
                        !draft.deepSeekSearchEnabled -> "DeepSeek · 已禁用"
                        !draft.isSearchProviderAvailable(SearchKind.DEEPSEEK) -> "DeepSeek · 未配置"
                        else -> "DeepSeek"
                    },
                    selected = draft.searchKind == SearchKind.DEEPSEEK,
                    enabled = draft.isSearchProviderAvailable(SearchKind.DEEPSEEK),
                    onClick = { draft = draft.copy(searchProvider = SearchKind.DEEPSEEK.id) },
                )
                PaperChoiceChip(
                    label = when {
                        !draft.bochaSearchEnabled -> "Bocha · 已禁用"
                        draft.bochaApiKey.isBlank() -> "Bocha · 未配置"
                        else -> "Bocha"
                    },
                    selected = draft.searchKind == SearchKind.BOCHA,
                    enabled = draft.bochaSearchEnabled && draft.bochaApiKey.isNotBlank(),
                    onClick = { draft = draft.copy(searchProvider = SearchKind.BOCHA.id) },
                )
            }
            if (draft.resolveSearchProvider() == null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "当前没有启用的搜索提供商，搜索开关将无法开启。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.danger,
                )
            }

            Spacer(Modifier.height(22.dp))
            PaperFieldLabel("返回条目数")
            Spacer(Modifier.height(7.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StepButton(
                    label = "−",
                    enabled = draft.searchCount > 3,
                    onClick = {
                        draft = draft.copy(searchCount = (draft.searchCount - 1).coerceIn(3, 10))
                    },
                )
                Text(
                    text = "${draft.searchCount}",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(44.dp),
                )
                StepButton(
                    label = "+",
                    enabled = draft.searchCount < 10,
                    onClick = {
                        draft = draft.copy(searchCount = (draft.searchCount + 1).coerceIn(3, 10))
                    },
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = "3–10 条",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkTertiary,
                )
            }

            Spacer(Modifier.height(24.dp))
            SwitchRow(
                title = "读取网页正文",
                subtitle = "对 DeepSeek 搜索结果的前 3 条抓取正文；关闭可降低费用与延迟",
                checked = draft.fetchContent,
                onCheckedChange = { draft = draft.copy(fetchContent = it) },
            )

            Spacer(Modifier.height(24.dp))
            PaperFieldLabel("新会话默认搜索")
            Spacer(Modifier.height(9.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PaperChoiceChip(
                    label = "搜索开",
                    selected = SearchMode.isOn(draft.defaultSearchMode),
                    onClick = { draft = draft.copy(defaultSearchMode = SearchMode.AUTO) },
                )
                PaperChoiceChip(
                    label = "搜索关",
                    selected = draft.defaultSearchMode == SearchMode.OFF,
                    onClick = { draft = draft.copy(defaultSearchMode = SearchMode.OFF) },
                )
            }

            Spacer(Modifier.height(22.dp))
            Text(
                text = "搜索会把你的问题发送给所选服务商。DeepSeek 搜索与正文抓取按次计费，每次搜索默认最多 2 条查询、抓取前 3 篇正文。",
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkTertiary,
            )

            Spacer(Modifier.height(26.dp))
            PaperFieldLabel("地理参照")
            Spacer(Modifier.height(9.dp))
            PaperTextField(
                value = draft.mapCity,
                onValueChange = { draft = draft.copy(mapCity = it) },
                placeholder = "城市名，例如 杭州",
                singleLine = true,
            )
            Spacer(Modifier.height(12.dp))
            NavigationRow(
                title = "在地图上选点",
                subtitle = pickerSubtitle(draft.mapLatitude, draft.mapLongitude),
                onClick = { showMapPicker = true },
            )
            if (draft.mapLatitude != null && draft.mapLongitude != null) {
                PaperTextButton(
                    text = "清除坐标",
                    onClick = { draft = draft.copy(mapLatitude = null, mapLongitude = null) },
                    color = colors.inkTertiary,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = "只用于让「附近」「这边」有参照：周边检索会把所选坐标当作圆心。不会申请定位权限，也不会上报真实位置。",
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkTertiary,
            )


            Spacer(Modifier.height(38.dp))
            PaperSectionTitle("外观")

            PaperFieldLabel("纸张背景")
            Spacer(Modifier.height(9.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(
                    "晨纸" to PaperTone.MORNING,
                    "米纸" to PaperTone.RICE,
                    "冷纸" to PaperTone.COOL,
                    "横线纸" to PaperTone.RULED,
                    "方格纸" to PaperTone.GRAPH,
                    "点阵纸" to PaperTone.DOT_GRID,
                    "牛皮纸" to PaperTone.KRAFT,
                    "羊皮纸" to PaperTone.PARCHMENT,
                    "柠檬便签" to PaperTone.STICKY_YELLOW,
                    "薄荷便签" to PaperTone.STICKY_GREEN,
                ).chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { (label, tone) ->
                            PaperBackgroundOption(
                                label = label,
                                paperTone = tone,
                                selected = draft.paperTone == tone,
                                onClick = { draft = draft.copy(paperTone = tone) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
            PaperFieldLabel("对话按钮")
            Spacer(Modifier.height(7.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "不透明度",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.ink,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "${(draft.chatButtonOpacity * 100).toInt()}%",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.inkSecondary,
                )
            }
            Slider(
                value = draft.chatButtonOpacity,
                onValueChange = { draft = draft.copy(chatButtonOpacity = it) },
                valueRange = 0f..1f,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = "对话按钮不透明度" },
            )
            Text(
                text = "作用于对话页顶栏、输入区与回到最新按钮",
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkTertiary,
            )

            Spacer(Modifier.height(24.dp))
            PaperFieldLabel("对话背景图片")
            Spacer(Modifier.height(7.dp))
            Text(
                text = "仅替换对话页背景，其他页面仍使用纸张背景",
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkTertiary,
            )
            Spacer(Modifier.height(12.dp))
            if (draft.chatBackgroundUri.isBlank()) {
                PaperChoiceChip(
                    label = "选择图片",
                    selected = false,
                    onClick = { backgroundLauncher.launch(arrayOf("image/*")) },
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    coil3.compose.AsyncImage(
                        model = draft.chatBackgroundUri,
                        contentDescription = "已选对话背景",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(width = 96.dp, height = 72.dp)
                            .clip(RoundedCornerShape(10.dp)),
                    )
                    Spacer(Modifier.width(14.dp))
                    Column {
                        PaperTextButton(
                            text = "更换图片",
                            onClick = { backgroundLauncher.launch(arrayOf("image/*")) },
                            color = colors.accent,
                        )
                        PaperTextButton(
                            text = "移除背景",
                            onClick = {
                                draft = draft.copy(
                                    chatBackgroundUri = "",
                                    chatBackgroundBlur = 0f,
                                )
                            },
                            color = colors.inkTertiary,
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "背景模糊度",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.ink,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${draft.chatBackgroundBlur.toInt()}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.inkSecondary,
                    )
                }
                Slider(
                    value = draft.chatBackgroundBlur,
                    onValueChange = { draft = draft.copy(chatBackgroundBlur = it) },
                    valueRange = 0f..30f,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "对话背景模糊度" },
                )
                Text(
                    text = "0 为清晰，30 为最强模糊",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkTertiary,
                )
            }

            Spacer(Modifier.height(22.dp))
            PaperFieldLabel("深色模式")
            Spacer(Modifier.height(9.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PaperChoiceChip(
                    label = "跟随系统",
                    selected = draft.darkMode == DarkMode.SYSTEM,
                    onClick = { draft = draft.copy(darkMode = DarkMode.SYSTEM) },
                )
                PaperChoiceChip(
                    label = "浅色",
                    selected = draft.darkMode == DarkMode.LIGHT,
                    onClick = { draft = draft.copy(darkMode = DarkMode.LIGHT) },
                )
                PaperChoiceChip(
                    label = "深色",
                    selected = draft.darkMode == DarkMode.DARK,
                    onClick = { draft = draft.copy(darkMode = DarkMode.DARK) },
                )
            }

            Spacer(Modifier.height(22.dp))
            PaperFieldLabel("字号")
            Spacer(Modifier.height(9.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    "小" to FontScale.SMALL,
                    "标准" to FontScale.STANDARD,
                    "大" to FontScale.LARGE,
                    "特大" to FontScale.EXTRA_LARGE,
                ).forEach { (label, scale) ->
                    PaperChoiceChip(
                        label = label,
                        selected = draft.fontScale == scale,
                        onClick = { draft = draft.copy(fontScale = scale) },
                    )
                }
            }

            Spacer(Modifier.height(38.dp))
            PaperSectionTitle("生成参数")

            GenerationParamsEditor(
                initial = draft.generation,
                protocol = activeProvider?.protocol,
                modelSupportsReasoning = activeModel?.supportsReasoning == true,
                onSave = { draft = draft.copy(generation = it) },
            )

            Spacer(Modifier.height(38.dp))
            PaperSectionTitle("对话")

            // R-09：长期记忆入口；副标题只显示开关与字数，不暴露记忆内容。
            NavigationRow(
                title = "长期记忆",
                subtitle = MemoryText.subtitle(
                    enabled = draft.memoryEnabled,
                    text = draft.memoryText,
                ),
                onClick = onOpenMemory,
            )
            Spacer(Modifier.height(20.dp))

            // R-14：历史会话检索。默认关闭；首次开启先弹隐私确认，确认后不再弹。
            SwitchRow(
                title = "检索历史会话",
                subtitle = "允许模型读取过往会话片段；默认关闭",
                checked = draft.historySearchEnabled,
                onCheckedChange = { checked ->
                    if (checked && !draft.historySearchAcknowledged) {
                        confirmHistorySearch = true
                    } else {
                        draft = draft.copy(historySearchEnabled = checked)
                    }
                },
            )
            if (draft.historySearchAcknowledged && !draft.historySearchEnabled) {
                Text(
                    text = "已关闭。模型不会再读取历史会话；已有引用仍可回看。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkTertiary,
                    modifier = Modifier.padding(top = 5.dp),
                )
            }
            Spacer(Modifier.height(20.dp))

            SwitchRow(
                title = "自动裁剪上下文",
                subtitle = "超出模型窗口时省略较早消息，并在消息流顶部提示省略条数",
                checked = draft.contextBudgetEnabled,
                onCheckedChange = { draft = draft.copy(contextBudgetEnabled = it) },
            )
            Spacer(Modifier.height(20.dp))
            SwitchRow(
                title = "自动压缩上下文",
                subtitle = "超预算时先生成摘要并保留原文；失败时仍使用普通裁剪",
                checked = draft.autoCompactEnabled,
                onCheckedChange = { draft = draft.copy(autoCompactEnabled = it) },
            )
            Spacer(Modifier.height(18.dp))
            PaperFieldLabel("压缩后保留原文")
            Spacer(Modifier.height(7.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StepButton(
                    label = "−",
                    enabled = draft.compactRecentMessages > 0,
                    onClick = {
                        draft = draft.copy(
                            compactRecentMessages = (draft.compactRecentMessages - 1).coerceAtLeast(0),
                        )
                    },
                )
                Text(
                    text = "${draft.compactRecentMessages} 条",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(64.dp),
                )
                StepButton(
                    label = "+",
                    enabled = draft.compactRecentMessages < 20,
                    onClick = {
                        draft = draft.copy(
                            compactRecentMessages = (draft.compactRecentMessages + 1).coerceAtMost(20),
                        )
                    },
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = "0–20 条",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkTertiary,
                )
            }
            Spacer(Modifier.height(18.dp))
            NavigationRow(
                title = "压缩模型",
                subtitle = if (draft.compactModelId.isBlank()) {
                    "跟随当前会话模型"
                } else {
                    enabledModels.firstOrNull { it.model.id == draft.compactModelId }
                        ?.let { "${it.providerName} · ${it.model.displayName}" }
                        ?: "专用模型不可用，恢复时将跟随当前会话"
                },
                onClick = { dialog = SettingsDialog.CompactModel },
            )
            Spacer(Modifier.height(18.dp))
            PaperFieldLabel("压缩提示词")
            Spacer(Modifier.height(7.dp))
            PaperTextField(
                value = draft.compactPrompt,
                onValueChange = { draft = draft.copy(compactPrompt = it) },
                singleLine = false,
                minLines = 3,
            )
            Spacer(Modifier.height(26.dp))
            PaperFieldLabel("澄清模式")
            Spacer(Modifier.height(9.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    "关闭" to ClarifyMode.OFF,
                    "智能判断" to ClarifyMode.SMART,
                    "每轮必问" to ClarifyMode.ALWAYS,
                ).forEach { (label, mode) ->
                    PaperChoiceChip(
                        label = label,
                        selected = ClarifyMode.normalize(draft.clarifyMode) == mode,
                        onClick = { draft = draft.copy(clarifyMode = mode) },
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "仅对开启澄清规则的专家生效；专家关闭后，这里无法覆盖。",
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkTertiary,
            )
            Spacer(Modifier.height(18.dp))
            PaperFieldLabel("每轮问题上限")
            Spacer(Modifier.height(7.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StepButton(
                    label = "−",
                    enabled = draft.clarifyMaxQuestions > ClarifyProtocol.MIN_QUESTIONS,
                    onClick = {
                        draft = draft.copy(
                            clarifyMaxQuestions = (draft.clarifyMaxQuestions - 1)
                                .coerceAtLeast(ClarifyProtocol.MIN_QUESTIONS),
                        )
                    },
                )
                Text(
                    text = "${draft.clarifyMaxQuestions} 题",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(64.dp),
                )
                StepButton(
                    label = "+",
                    enabled = draft.clarifyMaxQuestions < ClarifyProtocol.MAX_QUESTIONS,
                    onClick = {
                        draft = draft.copy(
                            clarifyMaxQuestions = (draft.clarifyMaxQuestions + 1)
                                .coerceAtMost(ClarifyProtocol.MAX_QUESTIONS),
                        )
                    },
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = "${ClarifyProtocol.MIN_QUESTIONS}–${ClarifyProtocol.MAX_QUESTIONS} 题",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkTertiary,
                )
            }
            Spacer(Modifier.height(18.dp))
            NavigationRow(
                title = "判定模型",
                subtitle = if (draft.clarifyModelId.isBlank()) {
                    "跟随当前会话"
                } else {
                    enabledModels.firstOrNull { it.model.id == draft.clarifyModelId }
                        ?.let { "${it.providerName} · ${it.model.displayName}" }
                        ?: "专用模型不可用，判定时将跟随当前会话"
                },
                onClick = { dialog = SettingsDialog.ClarifyModel },
            )
            Spacer(Modifier.height(18.dp))
            PaperFieldLabel("澄清提示词")
            Spacer(Modifier.height(7.dp))
            PaperTextField(
                value = draft.clarifyPrompt,
                onValueChange = { draft = draft.copy(clarifyPrompt = it) },
                singleLine = false,
                minLines = 4,
            )

            Spacer(Modifier.height(20.dp))
            SwitchRow(
                title = "自动生成标题",
                subtitle = "用首条用户消息生成会话标题",
                checked = draft.autoTitleEnabled,
                onCheckedChange = { draft = draft.copy(autoTitleEnabled = it) },
            )
            Spacer(Modifier.height(20.dp))
            SwitchRow(
                title = "发送后保持键盘",
                subtitle = "发送后保留输入焦点，便于连续提问",
                checked = draft.keepKeyboardEnabled,
                onCheckedChange = { draft = draft.copy(keepKeyboardEnabled = it) },
            )
            Spacer(Modifier.height(20.dp))
            SwitchRow(
                title = "流式渲染",
                subtitle = "关闭后等待完整回复再显示，适合较慢的网络或模型",
                checked = draft.streamingEnabled,
                onCheckedChange = { draft = draft.copy(streamingEnabled = it) },
            )

            Spacer(Modifier.height(38.dp))
            PaperSectionTitle("数据")

            NavigationRow(
                title = "资料架",
                subtitle = "本机文档资料，可在任意会话挂载复用 · 随备份导出",
                onClick = onOpenLibrary,
            )
            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = colors.rule.copy(alpha = 0.7f))
            Spacer(Modifier.height(14.dp))
            NavigationRow(
                title = "使用统计",
                subtitle = "请求、Token 与年度用量热力图 · 仅保存在本机",
                onClick = onOpenUsage,
            )
            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = colors.rule.copy(alpha = 0.7f))
            Spacer(Modifier.height(14.dp))
            ActionRow(
                title = "备份数据",
                subtitle = "会话、设置与附件打包为 .paperchat；不包含 API Key",
                onClick = {
                    val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmm", Locale.US)
                        .format(java.util.Date())
                    exportLauncher.launch("PaperChat-$stamp.paperchat")
                },
            )
            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = colors.rule.copy(alpha = 0.7f))
            Spacer(Modifier.height(14.dp))
            ActionRow(
                title = "恢复数据",
                subtitle = "先校验并预览备份，再选择合并或替换恢复",
                onClick = { restoreLauncher.launch(arrayOf("*/*")) },
            )
            backupState.operation?.let { operation ->
                Spacer(Modifier.height(12.dp))
                Text(
                    text = when (operation) {
                        BackupOperation.EXPORT -> "正在备份数据…"
                        BackupOperation.INSPECT -> "正在校验备份…"
                        BackupOperation.RESTORE -> "正在恢复数据…"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.accent,
                )
            }
            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = colors.rule.copy(alpha = 0.7f))
            Spacer(Modifier.height(14.dp))
            LabeledRow(
                title = "存储占用",
                subtitle = "会话数据 ${formatBytes(storageUsage.databaseBytes)} · " +
                    "附件与缓存 ${formatBytes(storageUsage.attachmentBytes)} · " +
                    "资料架 ${formatBytes(storageUsage.libraryBytes)}",
            )
            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = colors.rule.copy(alpha = 0.7f))
            Spacer(Modifier.height(14.dp))
            ActionRow(
                title = "清理缓存",
                subtitle = "删除临时图片与缓存文件，不影响会话与附件",
                onClick = onClearCache,
            )
            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = colors.rule.copy(alpha = 0.7f))
            Spacer(Modifier.height(14.dp))
            ActionRow(
                title = "删除全部会话",
                subtitle = "清空本地会话记录，操作不可撤销",
                danger = true,
                onClick = { confirmDeleteAll = true },
            )

            settingsNotice?.let { notice ->
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = notice,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkTertiary,
                        modifier = Modifier.weight(1f),
                    )
                    PaperTextButton(
                        text = "知道了",
                        onClick = onClearNotice,
                        color = colors.inkTertiary,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }

            backupState.notice?.let { notice ->
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = notice,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkTertiary,
                        modifier = Modifier.weight(1f),
                    )
                    PaperTextButton(
                        text = "知道了",
                        onClick = onClearBackupNotice,
                        color = colors.inkTertiary,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }

            Spacer(Modifier.height(38.dp))
            PaperSectionTitle("关于")

            LabeledRow(
                title = "PaperChat",
                subtitle = "版本 ${BuildConfig.VERSION_NAME} · ${if (BuildConfig.DEBUG) "Debug" else "Release"}",
            )
            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = colors.rule.copy(alpha = 0.7f))
            Spacer(Modifier.height(14.dp))
            ActionRow(
                title = "隐私说明",
                subtitle = "数据存储、密钥加密与搜索联网说明",
                onClick = { dialog = SettingsDialog.Privacy },
            )
            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = colors.rule.copy(alpha = 0.7f))
            Spacer(Modifier.height(14.dp))
            ActionRow(
                title = "开源许可",
                subtitle = "主要依赖与许可证",
                onClick = { dialog = SettingsDialog.Licenses },
            )
            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = colors.rule.copy(alpha = 0.7f))
            Spacer(Modifier.height(14.dp))
            ActionRow(
                title = "反馈",
                subtitle = "问题与建议",
                onClick = { dialog = SettingsDialog.Feedback },
            )

            Spacer(Modifier.height(26.dp))
        }
    }

    if (confirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { confirmDeleteAll = false },
            containerColor = colors.paperElevated,
            titleContentColor = colors.ink,
            textContentColor = colors.inkSecondary,
            title = { Text("删除全部会话？", style = MaterialTheme.typography.titleMedium) },
            text = {
                Text(
                    text = "所有会话与消息都会从本机删除，且无法恢复。",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                PaperTextButton(
                    text = "删除",
                    onClick = {
                        confirmDeleteAll = false
                        onDeleteAllConversations()
                    },
                    color = colors.danger,
                )
            },
            dismissButton = {
                PaperTextButton(
                    text = "取消",
                    onClick = { confirmDeleteAll = false },
                    color = colors.inkTertiary,
                )
            },
        )
    }

    com.paperchat.feature.backup.BackupRestoreDialog(
        preview = backupState.preview,
        busy = backupState.operation != null,
        onRestore = onRestoreBackup,
        onDismiss = onDismissBackupPreview,
    )

    if (confirmHistorySearch) {
        HistorySearchPrivacyDialog(
            onConfirm = {
                // 确认后同时写开关与确认标记；两者都随设置自动保存（350ms 防抖）。
                draft = draft.copy(
                    historySearchEnabled = true,
                    historySearchAcknowledged = true,
                )
                confirmHistorySearch = false
            },
            onCancel = { confirmHistorySearch = false },
            onDismiss = { confirmHistorySearch = false },
        )
    }

    // 选点结果只写回草稿，仍由顶部的 350ms 防抖自动保存落库。
    if (showMapPicker) {
        MapPickerDialog(
            initialCity = draft.mapCity,
            initialLatitude = draft.mapLatitude,
            initialLongitude = draft.mapLongitude,
            apiKey = BuildConfig.AMAP_WEB_KEY,
            onConfirm = { city, latitude, longitude ->
                draft = draft.copy(
                    mapCity = city,
                    mapLatitude = latitude,
                    mapLongitude = longitude,
                )
                showMapPicker = false
            },
            onDismiss = { showMapPicker = false },
        )
    }

    when (dialog) {
        SettingsDialog.CompactModel -> CompactModelDialog(
            title = "选择压缩模型",
            models = enabledModels,
            selectedProviderId = draft.compactProviderId,
            selectedModelId = draft.compactModelId,
            onSelect = { providerId, modelId ->
                draft = draft.copy(
                    compactProviderId = providerId,
                    compactModelId = modelId,
                )
                dialog = null
            },
            onDismiss = { dialog = null },
        )

        SettingsDialog.ClarifyModel -> CompactModelDialog(
            title = "选择判定模型",
            models = enabledModels,
            selectedProviderId = draft.clarifyProviderId,
            selectedModelId = draft.clarifyModelId,
            onSelect = { providerId, modelId ->
                draft = draft.copy(
                    clarifyProviderId = providerId,
                    clarifyModelId = modelId,
                )
                dialog = null
            },
            onDismiss = { dialog = null },
        )

        SettingsDialog.Privacy -> SettingsInfoDialog(
            title = "隐私说明",
            body = "会话、设置、附件与使用统计只保存在这台设备上。统计仅包含请求元数据和 Token 数量，不会上传到分析服务。\n\n" +
                "API Key 使用 Android Keystore 加密存储，不写入日志，也不会包含在 Markdown 或 .paperchat 备份中。\n\n" +
                "备份会包含会话、设置、附件与使用统计，导出后由你选择的存储位置负责保护；替换恢复会清除现有密钥。\n\n" +
                "开启搜索时，你的问题会发送给所选的搜索服务商（DeepSeek / Bocha）；对话内容会发送给所选模型服务商。\n\n" +
                "开启「检索历史会话」后，模型调用历史检索时，命中消息的会话标题、时间与片段会随本次请求发送给当前模型供应商；默认关闭，可随时关闭。\n\n" +
                "调用高德地图 Web 服务时会发送查询词与地理参照坐标，并取回地点信息；交互地图由高德 SDK 渲染。应用不申请定位权限。\n\n" +
                "AI 生成的内容可能不准确，请自行核实。",
            onDismiss = { dialog = null },
        )

        SettingsDialog.Licenses -> SettingsInfoDialog(
            title = "开源许可",
            body = "AndroidX / Jetpack Compose · Apache 2.0\n" +
                "Kotlin / kotlinx.coroutines · Apache 2.0\n" +
                "OkHttp · Apache 2.0\n" +
                "kotlinx.serialization · Apache 2.0\n" +
                "Room · Apache 2.0\n" +
                "Coil · Apache 2.0\n" +
                "commonmark-java · BSD 2-Clause\n" +
                "RaTeX · MIT（KaTeX 字体 · SIL OFL 1.1）\n" +
                "Merman · MIT / Apache 2.0（ELK · EPL 2.0）\n" +
                "AndroidSVG · Apache 2.0\n" +
                "Material Icons · Apache 2.0\n\n" +
                LocalContext.current.assets.open("licenses/RaTeX.txt").bufferedReader().use { it.readText() } +
                "\n\n" +
                LocalContext.current.assets.open("licenses/Merman.txt").bufferedReader().use { it.readText() },
            onDismiss = { dialog = null },
        )

        SettingsDialog.Feedback -> {
            val uriHandler = LocalUriHandler.current
            SettingsInfoDialog(
                title = "反馈",
                body = "在项目仓库提交 Issue 时，请附上问题描述、复现步骤、应用版本与设备信息。",
                onDismiss = { dialog = null },
                actionLabel = "打开 Issue",
                onAction = {
                    uriHandler.openUri("https://example.invalid/paperchat/issues")
                    dialog = null
                },
            )
        }

        null -> Unit
    }
}

@Composable
private fun CompactModelDialog(
    title: String,
    models: List<EnabledModel>,
    selectedProviderId: String,
    selectedModelId: String,
    onSelect: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = PaperTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.paperElevated,
        titleContentColor = colors.ink,
        textContentColor = colors.inkSecondary,
        title = { Text(title, style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                PaperChoiceChip(
                    label = "跟随当前会话模型",
                    selected = selectedModelId.isBlank(),
                    onClick = { onSelect("", "") },
                )
                models.forEach { enabled ->
                    PaperChoiceChip(
                        label = "${enabled.providerName} · ${enabled.model.displayName}",
                        selected = selectedProviderId == enabled.model.providerId &&
                            selectedModelId == enabled.model.id,
                        onClick = { onSelect(enabled.model.providerId, enabled.model.id) },
                    )
                }
            }
        },
        confirmButton = {
            PaperTextButton(
                text = "取消",
                onClick = onDismiss,
                color = colors.inkTertiary,
            )
        },
    )
}

/**
 * R-14：首次开启「检索历史会话」的隐私确认。
 *
 * 与搜索隐私提示同一套纸色样式：标题、正文、两个按钮；不使用红色警告块。
 */
@Composable
private fun HistorySearchPrivacyDialog(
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
                text = "允许模型检索历史会话？",
                style = MaterialTheme.typography.titleMedium,
            )
        },
        text = {
            Text(
                text = "检索只在本机数据库执行；命中的会话标题与消息片段会随本次请求发送给当前模型供应商；" +
                    "不会上传完整历史；随时可在设置中关闭。",
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            PaperTextButton(
                text = "允许并开启",
                onClick = onConfirm,
                color = colors.accent,
            )
        },
        dismissButton = {
            PaperTextButton(
                text = "取消",
                onClick = onCancel,
                color = colors.inkTertiary,
            )
        },
    )
}

@Composable
private fun SettingsInfoDialog(
    title: String,
    body: String,
    onDismiss: () -> Unit,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = PaperTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.paperElevated,
        titleContentColor = colors.ink,
        textContentColor = colors.inkSecondary,
        title = { Text(title, style = MaterialTheme.typography.titleMedium) },
        text = { Text(body, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = {
            PaperTextButton(
                text = actionLabel ?: "知道了",
                onClick = onAction ?: onDismiss,
                color = colors.accent,
            )
        },
        dismissButton = if (actionLabel != null) {
            {
                PaperTextButton(
                    text = "知道了",
                    onClick = onDismiss,
                    color = colors.inkTertiary,
                )
            }
        } else {
            null
        },
    )
}

@Composable
private fun PaperBackgroundOption(
    label: String,
    paperTone: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PaperTheme.colors
    Row(
        modifier = modifier
            .height(66.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) colors.washSelected else colors.washSubtle)
            .border(
                width = 1.dp,
                color = if (selected) colors.accent else colors.rule.copy(alpha = 0.7f),
                shape = RoundedCornerShape(12.dp),
            )
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(horizontal = 9.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PaperStockPreview(
            paperTone = paperTone,
            modifier = Modifier
                .size(width = 42.dp, height = 48.dp)
                .clip(RoundedCornerShape(5.dp)),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (selected) colors.accent else colors.inkSecondary,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun LabeledRow(title: String, subtitle: String) {
    val colors = PaperTheme.colors
    Column(Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.ink,
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = colors.inkTertiary,
            modifier = Modifier.padding(top = 3.dp),
        )
    }
}

@Composable
private fun ActionRow(
    title: String,
    subtitle: String,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = PaperTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = if (danger) colors.danger else colors.ink,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkTertiary,
                modifier = Modifier.padding(top = 3.dp),
            )
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = if (danger) colors.danger.copy(alpha = 0.7f) else colors.inkTertiary,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun StepButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = PaperTheme.colors
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(32.dp)
            .clip(CircleShape)
            .border(1.dp, colors.rule, CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            color = if (enabled) colors.inkSecondary else colors.inkTertiary.copy(alpha = 0.5f),
        )
    }
}

@Composable
internal fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = PaperTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.ink,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkTertiary,
                modifier = Modifier.padding(top = 3.dp, end = 12.dp),
            )
        }
        PaperSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            contentDescription = title,
        )
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> String.format(Locale.CHINA, "%.1f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024 -> "${bytes / 1024} KB"
    else -> "$bytes B"
}
