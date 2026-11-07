package com.paperchat.feature.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.paperchat.data.ModelEntity
import com.paperchat.data.ProviderEntity
import com.paperchat.data.SearchMode
import com.paperchat.network.search.SearchKind
import com.paperchat.ui.component.PaperChoiceChip
import com.paperchat.ui.component.PaperFieldLabel
import com.paperchat.ui.component.PaperSectionTitle
import com.paperchat.ui.component.PaperSwitch
import com.paperchat.ui.component.PaperTextField
import com.paperchat.ui.theme.PaperTheme

@Composable
fun SettingsPage(
    initial: ChatSettings,
    activeProvider: ProviderEntity?,
    activeModel: ModelEntity?,
    onOpenProviders: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (ChatSettings) -> Unit,
) {
    val colors = PaperTheme.colors

    var draft by remember(initial) { mutableStateOf(initial) }
    var revealBochaKey by remember { mutableStateOf(false) }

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
            PaperSectionTitle("AI 服务")

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.wash.copy(alpha = 0.55f))
                    .clickable(onClick = onOpenProviders)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "服务商与模型",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.ink,
                    )
                    Text(
                        text = buildString {
                            append(activeProvider?.name ?: "未配置供应商")
                            append(" · ")
                            append(activeModel?.displayName ?: "未选择模型")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkTertiary,
                        modifier = Modifier.padding(top = 3.dp),
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = colors.inkTertiary,
                    modifier = Modifier.size(18.dp),
                )
            }

            Spacer(Modifier.height(34.dp))
            PaperSectionTitle("搜索服务")

            PaperFieldLabel("搜索服务商")
            Spacer(Modifier.height(9.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PaperChoiceChip(
                    label = "DeepSeek",
                    selected = draft.searchKind == SearchKind.DEEPSEEK,
                    onClick = { draft = draft.copy(searchProvider = SearchKind.DEEPSEEK.id) },
                )
                PaperChoiceChip(
                    label = if (draft.bochaApiKey.isBlank()) "Bocha · 未配置" else "Bocha",
                    selected = draft.searchKind == SearchKind.BOCHA,
                    enabled = draft.bochaApiKey.isNotBlank(),
                    onClick = { draft = draft.copy(searchProvider = SearchKind.BOCHA.id) },
                )
            }

            Spacer(Modifier.height(20.dp))
            PaperFieldLabel("Bocha API Key")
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
            PaperFieldLabel("新会话默认搜索模式")
            Spacer(Modifier.height(9.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PaperChoiceChip(
                    label = "自动",
                    selected = draft.defaultSearchMode == SearchMode.AUTO,
                    onClick = { draft = draft.copy(defaultSearchMode = SearchMode.AUTO) },
                )
                PaperChoiceChip(
                    label = "强制",
                    selected = draft.defaultSearchMode == SearchMode.FORCE,
                    onClick = { draft = draft.copy(defaultSearchMode = SearchMode.FORCE) },
                )
                PaperChoiceChip(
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
                text = "Debug 构建会从仓库根目录 .env 读取 DEEPSEEK_API_KEY、BOCHA_API_KEY 与 SILICONFLOW_API_KEY；其他服务商需要在供应商页面手动填写。",
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkTertiary,
            )
        }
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
