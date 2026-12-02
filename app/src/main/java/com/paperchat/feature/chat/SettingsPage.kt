package com.paperchat.feature.chat

import android.content.Intent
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
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.paperchat.BuildConfig
import com.paperchat.data.EnabledModel
import com.paperchat.data.ModelEntity
import com.paperchat.data.ProviderEntity
import com.paperchat.data.StorageUsage
import com.paperchat.data.clarify.ClarifyMode
import com.paperchat.data.settings.DarkMode
import com.paperchat.data.settings.FontScale
import com.paperchat.data.settings.MemoryText
import com.paperchat.data.settings.MotionScale
import com.paperchat.data.settings.PageTransitionStyle
import com.paperchat.data.settings.PaperTone
import com.paperchat.data.settings.ROUND_RAIL_MIN_ROUNDS_MAX
import com.paperchat.data.settings.ROUND_RAIL_MIN_ROUNDS_MIN
import com.paperchat.data.settings.normalizeMinRounds
import com.paperchat.network.search.SearchKind
import com.paperchat.ui.component.PaperChoiceChip
import com.paperchat.ui.component.PaperCollapsibleSection
import com.paperchat.ui.component.PaperFieldLabel
import com.paperchat.ui.component.PaperSwitch
import com.paperchat.ui.paper.PaperStockPreview
import com.paperchat.ui.theme.PaperTheme
import kotlinx.coroutines.delay
import java.util.Locale

private enum class SettingsDialog {
    Privacy,
    Licenses,
    Feedback,
}

/** 设置页的可折叠分区，键用于 rememberSaveable 持久化展开状态。 */
private object SettingsSection {
    const val AI = "ai"
    const val APPEARANCE = "appearance"
    const val CONVERSATION = "conversation"
    const val SEARCH = "search"
    const val DATA = "data"
    const val ABOUT = "about"

    val defaultExpanded = listOf(AI, APPEARANCE, CONVERSATION)
}

/**
 * 设置页。
 *
 * 只保留高频项：模型入口、外观、对话开关与三个二级页入口；生成参数、上下文与澄清、
 * 存储与备份都已拆成独立页面（[GenerationParamsPage] / [ContextSettingsPage] /
 * [StorageSettingsPage]），搜索的详细配置统一在 [SearchProvidersPage]。
 * 分区可折叠，默认展开高频三组，折叠状态随 `rememberSaveable` 保留。
 */
@Composable
fun SettingsPage(
    initial: ChatSettings,
    activeProvider: ProviderEntity?,
    activeModel: ModelEntity?,
    storageUsage: StorageUsage,
    defaultExpertName: String?,
    onOpenProviders: () -> Unit,
    onOpenExperts: () -> Unit,
    onOpenGeneration: () -> Unit,
    onOpenContext: () -> Unit,
    onOpenSearchProviders: () -> Unit,
    onOpenUsage: () -> Unit = {},
    onOpenLibrary: () -> Unit = {},
    onOpenStorage: () -> Unit = {},
    onOpenMemory: () -> Unit = {},
    onDismiss: () -> Unit,
    onSave: (ChatSettings) -> Unit,
) {
    val colors = PaperTheme.colors
    val context = LocalContext.current

    val simplifiedInitial = initial.copy(
        motionScale = MotionScale.REDUCED,
        pageTransitionStyle = PageTransitionStyle.PAGE_COVER,
    )
    var draft by remember(simplifiedInitial) { mutableStateOf(simplifiedInitial) }
    var dialog by remember { mutableStateOf<SettingsDialog?>(null) }
    // R-14：首次开启历史检索的隐私确认。
    var confirmHistorySearch by remember { mutableStateOf(false) }
    val expandedSections = rememberSaveable(
        saver = listSaver<SnapshotStateList<String>, String>(
            save = { it.toList() },
            restore = { it.toMutableStateList() },
        ),
    ) { SettingsSection.defaultExpanded.toMutableStateList() }
    fun isExpanded(key: String) = expandedSections.contains(key)
    fun toggle(key: String) {
        if (!expandedSections.remove(key)) expandedSections.add(key)
    }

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
            PaperCollapsibleSection(
                title = "AI 服务",
                expanded = isExpanded(SettingsSection.AI),
                onToggle = { toggle(SettingsSection.AI) },
            ) {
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
                    title = "生成参数",
                    subtitle = GenerationSummary.subtitle(draft, activeProvider, activeModel),
                    onClick = onOpenGeneration,
                )
                Spacer(Modifier.height(10.dp))
                NavigationRow(
                    title = "专家",
                    subtitle = defaultExpertName?.let { "默认：$it" } ?: "未设置默认专家",
                    onClick = onOpenExperts,
                )
            }

            Spacer(Modifier.height(34.dp))

            PaperCollapsibleSection(
                title = "外观",
                expanded = isExpanded(SettingsSection.APPEARANCE),
                onToggle = { toggle(SettingsSection.APPEARANCE) },
            ) {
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
                    ).forEach { (label, tone) ->
                        PaperBackgroundOption(
                            label = label,
                            paperTone = tone,
                            selected = PaperTone.normalize(draft.paperTone) == tone,
                            onClick = { draft = draft.copy(paperTone = tone) },
                        )
                    }
                }

                Spacer(Modifier.height(26.dp))
                PaperFieldLabel("玻璃通透度")
                Spacer(Modifier.height(9.dp))
                Slider(
                    value = draft.chatButtonOpacity,
                    onValueChange = { draft = draft.copy(chatButtonOpacity = it) },
                    valueRange = 0f..1f,
                    modifier = Modifier.semantics {
                        contentDescription = "玻璃通透度"
                    },
                )

                Spacer(Modifier.height(26.dp))
                PaperFieldLabel("对话背景")
                Spacer(Modifier.height(9.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PaperChoiceChip(
                        label = if (draft.chatBackgroundUri.isBlank()) "选择图片" else "更换图片",
                        selected = false,
                        onClick = { backgroundLauncher.launch(arrayOf("image/*")) },
                    )
                    if (draft.chatBackgroundUri.isNotBlank()) {
                        PaperChoiceChip(
                            label = "移除背景",
                            selected = false,
                            onClick = {
                                draft = draft.copy(
                                    chatBackgroundUri = "",
                                    chatBackgroundBlur = 0f,
                                )
                            },
                        )
                    }
                }
                if (draft.chatBackgroundUri.isNotBlank()) {
                    Spacer(Modifier.height(18.dp))
                    PaperFieldLabel("背景模糊度")
                    Spacer(Modifier.height(9.dp))
                    Slider(
                        value = draft.chatBackgroundBlur,
                        onValueChange = { draft = draft.copy(chatBackgroundBlur = it) },
                        valueRange = 0f..30f,
                        modifier = Modifier.semantics {
                            contentDescription = "对话背景模糊度"
                        },
                    )
                }

                Spacer(Modifier.height(26.dp))
                PaperFieldLabel("深色模式")
                Spacer(Modifier.height(9.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        "跟随系统" to DarkMode.SYSTEM,
                        "浅色" to DarkMode.LIGHT,
                        "深色" to DarkMode.DARK,
                    ).forEach { (label, mode) ->
                        PaperChoiceChip(
                            label = label,
                            selected = DarkMode.normalize(draft.darkMode) == mode,
                            onClick = { draft = draft.copy(darkMode = mode) },
                        )
                    }
                }

                Spacer(Modifier.height(26.dp))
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
            }

            Spacer(Modifier.height(34.dp))

            PaperCollapsibleSection(
                title = "对话",
                expanded = isExpanded(SettingsSection.CONVERSATION),
                onToggle = { toggle(SettingsSection.CONVERSATION) },
            ) {
                // R-09：长期记忆入口；副标题只显示开关与字数，不暴露记忆内容。
                NavigationRow(
                    title = "长期记忆",
                    subtitle = MemoryText.subtitle(
                        enabled = draft.memoryEnabled,
                        text = draft.memoryText,
                    ),
                    onClick = onOpenMemory,
                )
                Spacer(Modifier.height(10.dp))
                NavigationRow(
                    title = "上下文与澄清",
                    subtitle = ContextSummary.subtitle(draft),
                    onClick = onOpenContext,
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
                Spacer(Modifier.height(20.dp))
                // R-16：右缘回合导航。关掉后刻度与横条面板都不出现，正文与滚动不受影响。
                SwitchRow(
                    title = "回合导航",
                    subtitle = "在纸的右缘用刻度标出每一轮，点开可按轮跳转",
                    checked = draft.roundRailEnabled,
                    onCheckedChange = { draft = draft.copy(roundRailEnabled = it) },
                )
                if (draft.roundRailEnabled) {
                    Spacer(Modifier.height(18.dp))
                    // R-16：门槛按轮数配置，默认 1 即两轮及以上就出现刻度。
                    PaperFieldLabel("最少的轮数才显示刻度")
                    Spacer(Modifier.height(7.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StepButton(
                            label = "−",
                            enabled = draft.roundRailMinRounds > ROUND_RAIL_MIN_ROUNDS_MIN,
                            onClick = {
                                draft = draft.copy(
                                    roundRailMinRounds = normalizeMinRounds(
                                        draft.roundRailMinRounds - 1,
                                    ),
                                )
                            },
                        )
                        Text(
                            text = "${draft.roundRailMinRounds} 轮",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.ink,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.width(64.dp),
                        )
                        StepButton(
                            label = "+",
                            enabled = draft.roundRailMinRounds < ROUND_RAIL_MIN_ROUNDS_MAX,
                            onClick = {
                                draft = draft.copy(
                                    roundRailMinRounds = normalizeMinRounds(
                                        draft.roundRailMinRounds + 1,
                                    ),
                                )
                            },
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = "${ROUND_RAIL_MIN_ROUNDS_MIN}–${ROUND_RAIL_MIN_ROUNDS_MAX} 轮",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.inkTertiary,
                        )
                    }
                }
            }

            Spacer(Modifier.height(34.dp))

            PaperCollapsibleSection(
                title = "搜索服务",
                expanded = isExpanded(SettingsSection.SEARCH),
                onToggle = { toggle(SettingsSection.SEARCH) },
            ) {
                NavigationRow(
                    title = "搜索服务",
                    subtitle = SearchSummary.subtitle(draft),
                    onClick = onOpenSearchProviders,
                )
            }

            Spacer(Modifier.height(34.dp))

            PaperCollapsibleSection(
                title = "数据",
                expanded = isExpanded(SettingsSection.DATA),
                onToggle = { toggle(SettingsSection.DATA) },
            ) {
                NavigationRow(
                    title = "资料架",
                    subtitle = "本机文档资料，可在任意会话挂载复用 · 随备份导出",
                    onClick = onOpenLibrary,
                )
                Spacer(Modifier.height(10.dp))
                NavigationRow(
                    title = "使用统计",
                    subtitle = "请求、Token 与年度用量热力图 · 仅保存在本机",
                    onClick = onOpenUsage,
                )
                Spacer(Modifier.height(10.dp))
                NavigationRow(
                    title = "存储与备份",
                    subtitle = StorageSummary.subtitle(storageUsage),
                    onClick = onOpenStorage,
                )
            }

            Spacer(Modifier.height(34.dp))

            PaperCollapsibleSection(
                title = "关于",
                expanded = isExpanded(SettingsSection.ABOUT),
                onToggle = { toggle(SettingsSection.ABOUT) },
            ) {
                LabeledRow(
                    title = "PaperChat",
                    subtitle = "版本 ${BuildConfig.VERSION_NAME} · " +
                        (if (BuildConfig.DEBUG) "Debug" else "Release"),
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
            }

            Spacer(Modifier.height(26.dp))
        }
    }

    if (confirmHistorySearch) {
        HistorySearchPrivacyDialog(
            onConfirm = {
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

    when (dialog) {
        SettingsDialog.Privacy -> SettingsInfoDialog(
            title = "隐私说明",
            body = "会话、设置、附件与使用统计只保存在这台设备上。统计仅包含请求元数据和 Token 数量，不会上传到分析服务。\n\n" +
                "API Key 使用 Android Keystore 加密存储，不写入日志，也不会包含在 Markdown 或 .paperchat 备份中。\n\n" +
                "备份会包含会话、设置、附件与使用统计，导出后由你选择的存储位置负责保护；替换恢复会清除现有密钥。\n\n" +
                "开启搜索时，你的问题会发送给所选的搜索服务商（DeepSeek / Bocha）；对话内容会发送给所选模型服务商。\n\n" +
                "开启「检索历史会话」后，模型调用历史检索时，命中消息的会话标题、时间与片段会随本次请求发送给当前模型供应商；默认关闭，可随时关闭。\n\n" +
                (
                    if (MapCapability.isEnabled) {
                        "调用高德地图 Web 服务时会发送查询词与地理参照坐标，并取回地点信息；交互地图由高德 SDK 渲染。应用不申请定位权限。\n\n"
                    } else {
                        "当前版本未启用高德地图能力，不会向高德发送地点查询或地理参照。\n\n"
                    }
                ) +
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

/** 「AI 服务 → 生成参数」入口行副标题：只报已覆盖的项数，不展开具体数值。 */
private object GenerationSummary {
    fun subtitle(
        settings: ChatSettings,
        provider: ProviderEntity?,
        model: ModelEntity?,
    ): String {
        val overrides = settings.generation
        val fields = listOfNotNull(
            overrides.temperature,
            overrides.topP,
            overrides.topK,
            overrides.maxOutputTokens,
            overrides.frequencyPenalty,
            overrides.presencePenalty,
            overrides.thinkingBudget,
            overrides.reasoningEffort?.takeIf { it.isNotBlank() },
        )
        val scope = buildString {
            append(provider?.name ?: "未配置供应商")
            append(" · ")
            append(model?.displayName ?: "未选择模型")
        }
        return if (fields.isEmpty()) {
            "$scope · 全部跟随模型默认"
        } else {
            "$scope · 已覆盖 ${fields.size} 项"
        }
    }
}

/** 「对话 → 上下文与澄清」入口行副标题。 */
private object ContextSummary {
    fun subtitle(settings: ChatSettings): String {
        val mode = ClarifyMode.normalize(settings.clarifyMode)
        return buildString {
            append(
                when {
                    settings.autoCompactEnabled -> "自动压缩"
                    settings.contextBudgetEnabled -> "自动裁剪"
                    else -> "不裁剪"
                },
            )
            append(" · ")
            append(
                when (mode) {
                    ClarifyMode.OFF -> "澄清关闭"
                    ClarifyMode.ALWAYS -> "每轮澄清"
                    else -> "智能澄清"
                },
            )
            if (mode != ClarifyMode.OFF) append(" ≤${settings.clarifyMaxQuestions} 题")
        }
    }
}

/** 「搜索服务」入口行副标题。 */
private object SearchSummary {
    fun subtitle(settings: ChatSettings): String = buildString {
        val provider = settings.resolveSearchProvider()
        append(
            when (provider) {
                SearchKind.DEEPSEEK -> "DeepSeek"
                SearchKind.BOCHA -> "Bocha"
                else -> "未配置提供商"
            },
        )
        append(" · 每次 ${settings.searchCount} 条")
        if (settings.fetchContent) append(" · 读正文")
        if (MapCapability.isEnabled) {
            append(" · ")
            append(settings.mapCity.ifBlank { "未设地理参照" })
        }
    }
}

/** 「数据 → 存储与备份」入口行副标题。 */
private object StorageSummary {
    fun subtitle(usage: StorageUsage): String =
        "会话 ${formatBytes(usage.databaseBytes)} · " +
            "附件 ${formatBytes(usage.attachmentBytes)} · " +
            "资料架 ${formatBytes(usage.libraryBytes)}"
}

@Composable
internal fun CompactModelDialog(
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
internal fun StepButton(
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
