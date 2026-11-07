package com.paperchat.feature.chat

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.paperchat.data.SearchMode
import com.paperchat.network.ProviderConfig
import com.paperchat.network.ProviderKind
import com.paperchat.network.search.SearchKind
import com.paperchat.ui.theme.PaperTheme

@Composable
fun SettingsPage(
    initial: ChatSettings,
    connectionTest: ConnectionTestState,
    onTest: (ProviderConfig) -> Unit,
    onClearConnectionTest: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (ChatSettings) -> Unit,
) {
    val colors = PaperTheme.colors

    var draft by remember(initial) { mutableStateOf(initial) }
    var revealKey by remember { mutableStateOf(false) }
    var revealBochaKey by remember { mutableStateOf(false) }

    val active = draft.activeProvider

    fun updateActive(transform: (ProviderConfig) -> ProviderConfig) {
        val current = draft.activeProvider
        draft = draft.copy(providers = draft.providers + (current.kind to transform(current)))
        onClearConnectionTest()
    }

    fun switchProvider(kind: ProviderKind) {
        draft = draft.copy(providerKind = kind.id)
        onClearConnectionTest()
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
            end = {
                PaperTextButton(
                    text = "保存",
                    onClick = { onSave(draft) },
                    color = colors.accent,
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
            SectionTitle("AI 服务")

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ProviderKind.entries.forEach { kind ->
                    OptionChip(
                        label = kind.label,
                        selected = draft.providerKind == kind.id,
                        onClick = { switchProvider(kind) },
                    )
                }
            }

            Spacer(Modifier.height(20.dp))
            FieldLabel("${active.providerKind.label} API Key")
            Spacer(Modifier.height(7.dp))
            PaperTextField(
                value = active.apiKey,
                onValueChange = { value -> updateActive { it.copy(apiKey = value) } },
                placeholder = "sk-…",
                visualTransformation = if (revealKey) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                trailing = {
                    PaperIcon(
                        icon = if (revealKey) {
                            Icons.Rounded.VisibilityOff
                        } else {
                            Icons.Rounded.Visibility
                        },
                        contentDescription = if (revealKey) "隐藏密钥" else "显示密钥",
                        onClick = { revealKey = !revealKey },
                        tint = colors.inkTertiary,
                    )
                },
            )

            Spacer(Modifier.height(22.dp))
            FieldLabel("模型")
            Spacer(Modifier.height(7.dp))
            PaperTextField(
                value = active.model,
                onValueChange = { value -> updateActive { it.copy(model = value) } },
            )

            Spacer(Modifier.height(22.dp))
            FieldLabel("Base URL")
            Spacer(Modifier.height(7.dp))
            PaperTextField(
                value = active.baseUrl,
                onValueChange = { value -> updateActive { it.copy(baseUrl = value) } },
            )

            Spacer(Modifier.height(22.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PaperTextButton(
                    text = if (connectionTest is ConnectionTestState.Testing) "正在测试…" else "测试连接",
                    onClick = { onTest(draft.activeProvider) },
                    color = colors.accent,
                    style = MaterialTheme.typography.labelLarge,
                )
                Spacer(Modifier.weight(1f))
                if (connectionTest is ConnectionTestState.Testing) {
                    Text(
                        text = "请稍候",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkTertiary,
                    )
                }
            }

            if (connectionTest is ConnectionTestState.Finished) {
                Text(
                    text = connectionTest.result.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (connectionTest.result.ok) colors.success else colors.danger,
                    modifier = Modifier.padding(start = 2.dp, top = 2.dp),
                )
            }

            if (active.providerKind == ProviderKind.DEEPSEEK) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "DeepSeek 默认使用 Responses API，支持工具调用与网页搜索。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkTertiary,
                )
            }

            Spacer(Modifier.height(34.dp))
            SectionTitle("搜索服务")

            FieldLabel("搜索服务商")
            Spacer(Modifier.height(9.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OptionChip(
                    label = "DeepSeek",
                    selected = draft.searchKind == SearchKind.DEEPSEEK,
                    onClick = {
                        draft = draft.copy(searchProvider = SearchKind.DEEPSEEK.id)
                    },
                )
                OptionChip(
                    label = if (draft.bochaApiKey.isBlank()) "Bocha · 未配置" else "Bocha",
                    selected = draft.searchKind == SearchKind.BOCHA,
                    enabled = draft.bochaApiKey.isNotBlank(),
                    onClick = {
                        draft = draft.copy(searchProvider = SearchKind.BOCHA.id)
                    },
                )
            }

            Spacer(Modifier.height(20.dp))
            FieldLabel("Bocha API Key")
            Spacer(Modifier.height(7.dp))
            PaperTextField(
                value = draft.bochaApiKey,
                onValueChange = { draft = draft.copy(bochaApiKey = it) },
                placeholder = "选填，填写后可使用 Bocha 搜索",
                visualTransformation = if (revealBochaKey) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                trailing = {
                    PaperIcon(
                        icon = if (revealBochaKey) {
                            Icons.Rounded.VisibilityOff
                        } else {
                            Icons.Rounded.Visibility
                        },
                        contentDescription = if (revealBochaKey) "隐藏密钥" else "显示密钥",
                        onClick = { revealBochaKey = !revealBochaKey },
                        tint = colors.inkTertiary,
                    )
                },
            )

            Spacer(Modifier.height(22.dp))
            FieldLabel("返回条目数")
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
            FieldLabel("新会话默认搜索模式")
            Spacer(Modifier.height(9.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ModeChip(
                    label = "自动",
                    selected = draft.defaultSearchMode == SearchMode.AUTO,
                    onClick = { draft = draft.copy(defaultSearchMode = SearchMode.AUTO) },
                )
                ModeChip(
                    label = "强制",
                    selected = draft.defaultSearchMode == SearchMode.FORCE,
                    onClick = { draft = draft.copy(defaultSearchMode = SearchMode.FORCE) },
                )
                ModeChip(
                    label = "关闭",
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

            Spacer(Modifier.height(18.dp))
            Text(
                text = "Debug 构建会从仓库根目录 .env 读取 DEEPSEEK_API_KEY 与 BOCHA_API_KEY；其他服务商需要在这里手动填写。",
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkTertiary,
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge,
        color = PaperTheme.colors.ink.copy(alpha = 0.9f),
        modifier = Modifier.padding(bottom = 16.dp),
    )
}

@Composable
private fun OptionChip(
    label: String,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = PaperTheme.colors
    val shape = RoundedCornerShape(50)
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = when {
            !enabled -> colors.inkTertiary
            selected -> colors.paper
            else -> colors.inkSecondary
        },
        modifier = Modifier
            .clip(shape)
            .background(if (selected && enabled) colors.accent else Color.Transparent)
            .border(1.dp, if (selected && enabled) colors.accent else colors.rule, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 7.dp),
    )
}

@Composable
private fun ModeChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    OptionChip(label = label, selected = selected, onClick = onClick)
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
private fun SwitchRow(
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
        )
    }
}

@Composable
private fun PaperSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = PaperTheme.colors
    val offset by animateDpAsState(
        targetValue = if (checked) 18.dp else 0.dp,
        animationSpec = tween(180),
        label = "switchKnob",
    )

    Box(
        modifier = Modifier
            .size(width = 42.dp, height = 24.dp)
            .clip(CircleShape)
            .background(if (checked) colors.ink else colors.rule)
            .clickable(role = Role.Switch) { onCheckedChange(!checked) }
            .padding(3.dp),
    ) {
        Box(
            modifier = Modifier
                .offset(x = offset)
                .size(18.dp)
                .clip(CircleShape)
                .background(colors.paper),
        )
    }
}

@Composable
private fun PaperTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String? = null,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = PaperTheme.colors

    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.weight(1f),
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.ink),
                cursorBrush = SolidColor(colors.accent),
                singleLine = true,
                visualTransformation = visualTransformation,
                decorationBox = { innerTextField ->
                    Box(Modifier.padding(vertical = 10.dp)) {
                        if (value.isEmpty() && placeholder != null) {
                            Text(
                                text = placeholder,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.inkTertiary,
                            )
                        }
                        innerTextField()
                    }
                },
            )
            trailing?.invoke()
        }
        HorizontalDivider(color = colors.rule.copy(alpha = 0.7f))
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = PaperTheme.colors.inkSecondary,
    )
}
