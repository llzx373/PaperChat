package com.paperchat.feature.chat

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.paperchat.data.EnabledModel
import com.paperchat.data.ExpertEntity
import com.paperchat.data.SearchMode
import com.paperchat.network.search.SearchKind
import com.paperchat.ui.component.ModelBrandIcon
import com.paperchat.ui.component.PaperSwitch
import com.paperchat.ui.component.modelBrandOf
import com.paperchat.ui.paper.paperGlass
import com.paperchat.ui.theme.PaperTheme

private const val STACKED_FONT_SCALE = 1.9f
private val HEADING_CONTROL_HEIGHT = 36.dp

@Composable
fun ChatHeading(
    title: String,
    activeModelName: String,
    activeModelId: String?,
    modelOptions: List<EnabledModel>,
    onSelectModel: (String, String) -> Unit,
    activeProviderName: String? = null,
    activeModelApiName: String? = null,
    reasoningEffort: String? = null,
    supportsReasoningEffort: Boolean = false,
    onSelectReasoningEffort: (String?) -> Unit = {},
    activeExpert: ExpertEntity? = null,
    experts: List<ExpertEntity> = emptyList(),
    onSelectExpert: (String?) -> Unit = {},
    onManageExperts: () -> Unit = {},
    onOpenConversationSettings: () -> Unit = {},
    enabled: Boolean = true,
    opacity: Float = 1f,
    modifier: Modifier = Modifier,
) {
    val stacked = LocalDensity.current.fontScale >= STACKED_FONT_SCALE
    val surfaceAlpha = opacity.coerceIn(0f, 1f)

    if (stacked) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
        ) {
            HeadingTitle(
                title = title,
                onClick = onOpenConversationSettings,
                enabled = enabled,
                opacity = surfaceAlpha,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ExpertLabel(
                    activeExpert = activeExpert,
                    experts = experts,
                    onSelect = onSelectExpert,
                    onManage = onManageExperts,
                    enabled = enabled,
                    opacity = surfaceAlpha,
                )
                Spacer(Modifier.weight(1f))
                ModelLabel(
                    activeModelName = activeModelName,
                    activeModelId = activeModelId,
                    activeProviderName = activeProviderName,
                    activeModelApiName = activeModelApiName,
                    options = modelOptions,
                    onSelect = onSelectModel,
                    reasoningEffort = reasoningEffort,
                    supportsReasoningEffort = supportsReasoningEffort,
                    onSelectReasoningEffort = onSelectReasoningEffort,
                    enabled = enabled,
                    opacity = surfaceAlpha,
                )
            }
        }
    } else {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HeadingTitle(
                title = title,
                onClick = onOpenConversationSettings,
                enabled = enabled,
                opacity = surfaceAlpha,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(4.dp))
            ExpertLabel(
                activeExpert = activeExpert,
                experts = experts,
                onSelect = onSelectExpert,
                onManage = onManageExperts,
                enabled = enabled,
                opacity = surfaceAlpha,
            )
            Spacer(Modifier.width(2.dp))
            ModelLabel(
                activeModelName = activeModelName,
                activeModelId = activeModelId,
                activeProviderName = activeProviderName,
                activeModelApiName = activeModelApiName,
                options = modelOptions,
                onSelect = onSelectModel,
                reasoningEffort = reasoningEffort,
                supportsReasoningEffort = supportsReasoningEffort,
                onSelectReasoningEffort = onSelectReasoningEffort,
                enabled = enabled,
                opacity = surfaceAlpha,
            )
        }
    }
}

@Composable
private fun HeadingTitle(
    title: String,
    onClick: () -> Unit,
    enabled: Boolean,
    opacity: Float,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(50)
    val contentAlpha = opacity * if (enabled) 1f else 0.45f
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = "对话设置" },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = HEADING_CONTROL_HEIGHT)
                .paperGlass(shape, opacity)
                .padding(horizontal = 10.dp, vertical = 5.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                text = title.ifBlank { "新纸" },
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = 17.sp,
                    lineHeight = 22.sp,
                ),
                color = PaperTheme.colors.ink.copy(
                    alpha = 0.88f * contentAlpha * if (pressed) 0.55f else 1f,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ExpertLabel(
    activeExpert: ExpertEntity?,
    experts: List<ExpertEntity>,
    onSelect: (String?) -> Unit,
    onManage: () -> Unit,
    enabled: Boolean,
    opacity: Float,
) {
    val colors = PaperTheme.colors
    var open by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(50)
    val labelAlpha = opacity * if (enabled) 1f else 0.45f
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressedAlpha = if (pressed) 0.55f else 1f

    Box {
        Row(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .semantics { contentDescription = "选择专家" }
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    enabled = enabled,
                    role = Role.Button,
                ) { open = true },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .heightIn(min = HEADING_CONTROL_HEIGHT)
                    .paperGlass(shape, opacity)
                    .padding(horizontal = 7.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = activeExpert?.name ?: "专家",
                    style = MaterialTheme.typography.labelMedium,
                    color = (if (activeExpert == null) colors.inkTertiary else colors.inkSecondary)
                        .copy(alpha = labelAlpha * pressedAlpha),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(
                        max = if (LocalDensity.current.fontScale >= STACKED_FONT_SCALE) 104.dp else 88.dp,
                    ),
                )
                Spacer(Modifier.width(3.dp))
                Text(
                    text = "▾",
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 9.sp),
                    color = colors.inkTertiary.copy(alpha = labelAlpha * pressedAlpha),
                )
            }
        }

        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            containerColor = colors.paperElevated,
            shape = RoundedCornerShape(16.dp),
        ) {
            DropdownMenuItem(
                text = {
                    Text(
                        text = "不使用专家",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (activeExpert == null) colors.accent else colors.ink,
                    )
                },
                onClick = {
                    open = false
                    onSelect(null)
                },
            )
            if (experts.isNotEmpty()) {
                HorizontalDivider(color = colors.rule.copy(alpha = 0.7f))
            }
            experts.forEach { expert ->
                DropdownMenuItem(
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = expert.name,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (expert.id == activeExpert?.id) {
                                    colors.accent
                                } else {
                                    colors.ink
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 190.dp),
                            )
                            if (expert.builtIn) {
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "内置",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.inkTertiary,
                                )
                            }
                        }
                    },
                    onClick = {
                        open = false
                        onSelect(expert.id)
                    },
                )
            }
            HorizontalDivider(color = colors.rule.copy(alpha = 0.7f))
            DropdownMenuItem(
                text = {
                    Text(
                        text = "管理专家…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.inkSecondary,
                    )
                },
                onClick = {
                    open = false
                    onManage()
                },
            )
        }
    }
}

@Composable
private fun ModelLabel(
    activeModelName: String,
    activeModelId: String?,
    activeProviderName: String?,
    activeModelApiName: String?,
    options: List<EnabledModel>,
    onSelect: (String, String) -> Unit,
    reasoningEffort: String?,
    supportsReasoningEffort: Boolean,
    onSelectReasoningEffort: (String?) -> Unit,
    enabled: Boolean,
    opacity: Float,
) {
    val colors = PaperTheme.colors
    var open by remember { mutableStateOf(false) }
    var reasoningOpen by remember { mutableStateOf(false) }
    val labelAlpha = opacity * if (enabled) 1f else 0.45f
    val hasModel = activeModelName.isNotBlank()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressedAlpha = if (pressed) 0.55f else 1f

    Box {
        Box(
            modifier = Modifier
                .size(48.dp)
                .semantics {
                    contentDescription = if (hasModel) {
                        "选择模型，当前 $activeModelName"
                    } else {
                        "选择模型"
                    }
                }
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    enabled = enabled,
                    role = Role.Button,
                ) {
                    reasoningOpen = false
                    open = true
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(HEADING_CONTROL_HEIGHT)
                    .paperGlass(CircleShape, opacity),
                contentAlignment = Alignment.Center,
            ) {
                ModelBrandIcon(
                    brand = modelBrandOf(
                        providerName = activeProviderName,
                        modelName = activeModelName,
                        apiName = activeModelApiName,
                    ),
                    label = activeModelName,
                    tint = (if (hasModel) colors.inkSecondary else colors.inkTertiary)
                        .copy(alpha = labelAlpha * pressedAlpha),
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            containerColor = colors.paperElevated,
            shape = RoundedCornerShape(16.dp),
        ) {
            if (reasoningOpen) {
                ReasoningEffortMenu(
                    selected = reasoningEffort,
                    onBack = { reasoningOpen = false },
                    onSelect = {
                        onSelectReasoningEffort(it)
                        reasoningOpen = false
                        open = false
                    },
                )
            } else {
                if (options.isEmpty()) {
                    MenuLabel("还没有启用模型")
                } else {
                    var lastProvider = ""
                    options.forEach { option ->
                        if (option.providerName != lastProvider) {
                            MenuLabel(option.providerName)
                            lastProvider = option.providerName
                        }
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = option.model.displayName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (option.model.id == activeModelId) {
                                        colors.accent
                                    } else {
                                        colors.ink
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            trailingIcon = {
                                if (option.model.id == activeModelId) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = colors.accent,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            },
                            leadingIcon = {
                                ModelBrandIcon(
                                    brand = modelBrandOf(
                                        providerName = option.providerName,
                                        modelName = option.model.displayName,
                                        apiName = option.model.apiName,
                                    ),
                                    label = option.model.displayName,
                                    tint = if (option.model.id == activeModelId) {
                                        colors.accent
                                    } else {
                                        colors.inkSecondary
                                    },
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            onClick = {
                                onSelect(option.model.providerId, option.model.id)
                                open = false
                            },
                        )
                    }
                }
                if (supportsReasoningEffort) {
                    HorizontalDivider(color = colors.rule.copy(alpha = 0.7f))
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "思考级别",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.ink,
                            )
                        },
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = reasoningEffortLabel(reasoningEffort),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.inkTertiary,
                                )
                                Spacer(Modifier.width(5.dp))
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = null,
                                    tint = colors.inkTertiary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        },
                        onClick = { reasoningOpen = true },
                    )
                }
            }
        }
    }
}

private val reasoningEffortOptions: List<Pair<String?, String>> = listOf(
    null to "默认",
    "minimal" to "最低",
    "low" to "低",
    "medium" to "中",
    "high" to "高",
    "xhigh" to "极高",
    "max" to "最高",
)

private fun reasoningEffortLabel(value: String?): String =
    reasoningEffortOptions.firstOrNull { it.first == value }?.second ?: "默认"

@Composable
private fun ReasoningEffortMenu(
    selected: String?,
    onBack: () -> Unit,
    onSelect: (String?) -> Unit,
) {
    val colors = PaperTheme.colors
    DropdownMenuItem(
        text = {
            Text(
                text = "思考级别",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.ink,
            )
        },
        leadingIcon = {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "返回模型列表",
                tint = colors.inkSecondary,
                modifier = Modifier.size(17.dp),
            )
        },
        onClick = onBack,
    )
    MenuLabel("仅对当前对话生效")
    reasoningEffortOptions.forEach { (value, label) ->
        DropdownMenuItem(
            text = {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (value == selected) colors.accent else colors.ink,
                )
            },
            trailingIcon = {
                if (value == selected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(14.dp),
                    )
                }
            },
            onClick = { onSelect(value) },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SearchAction(
    searchMode: String,
    provider: SearchKind,
    count: Int,
    bochaConfigured: Boolean,
    deepSeekConfigured: Boolean = true,
    deepSeekSearchEnabled: Boolean,
    bochaSearchEnabled: Boolean,
    onToggleSearch: () -> Unit,
    onSelectProvider: (SearchKind) -> Unit,
    onSelectCount: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PaperTheme.colors
    val searchOn = SearchMode.isOn(searchMode)
    var menuOpen by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(36.dp)
                .paperGlass(CircleShape, nested = true)
                .clip(CircleShape)
                .then(
                    if (searchOn) Modifier.background(colors.washSubtle) else Modifier,
                )
                .semantics {
                    contentDescription = if (searchOn) "搜索设置，当前已开启" else "搜索设置，当前已关闭"
                }
                .combinedClickable(
                    role = Role.Button,
                    onClick = { menuOpen = true },
                    onLongClick = { menuOpen = true },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = if (searchOn) colors.accent else colors.inkTertiary,
                modifier = Modifier.size(17.dp),
            )
        }

        DropdownMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
            containerColor = colors.paperElevated,
            shape = RoundedCornerShape(16.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "搜索",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.ink,
                    modifier = Modifier.weight(1f),
                )
                PaperSwitch(
                    checked = searchOn,
                    onCheckedChange = { onToggleSearch() },
                    contentDescription = "搜索开关",
                )
            }
            HorizontalDivider(color = colors.rule.copy(alpha = 0.7f))
            MenuLabel("搜索服务")
            SearchKind.entries.forEach { kind ->
                val enabled = when (kind) {
                    SearchKind.DEEPSEEK -> deepSeekSearchEnabled && deepSeekConfigured
                    SearchKind.BOCHA -> bochaSearchEnabled && bochaConfigured
                }
                DropdownMenuItem(
                    enabled = enabled,
                    text = {
                        Text(
                            text = when {
                                !enabled && kind == SearchKind.BOCHA && !bochaConfigured ->
                                    "${kind.label} · 未配置"
                                !enabled && kind == SearchKind.DEEPSEEK && !deepSeekConfigured ->
                                    "${kind.label} · 未配置"

                                !enabled -> "${kind.label} · 已禁用"
                                else -> kind.label
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = when {
                                !enabled -> colors.inkTertiary
                                kind == provider -> colors.accent
                                else -> colors.ink
                            },
                        )
                    },
                    trailingIcon = {
                        if (kind == provider) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = colors.accent,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    },
                    onClick = {
                        onSelectProvider(kind)
                        menuOpen = false
                    },
                )
            }

            HorizontalDivider(color = colors.rule.copy(alpha = 0.7f))
            MenuLabel("返回条目")
            listOf(3, 5, 8, 10).forEach { option ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = "$option 条",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (option == count) colors.accent else colors.ink,
                        )
                    },
                    trailingIcon = {
                        if (option == count) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = colors.accent,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    },
                    onClick = {
                        onSelectCount(option)
                        menuOpen = false
                    },
                )
            }
        }
    }
}

@Composable
fun MenuLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = PaperTheme.colors.inkTertiary,
        modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 3.dp),
    )
}
