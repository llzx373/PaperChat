package com.paperchat.feature.experts

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.paperchat.data.ExpertDraft
import com.paperchat.data.ExpertEntity
import com.paperchat.data.ExpertRepository
import com.paperchat.data.ExpertRule
import com.paperchat.feature.chat.PaperIcon
import com.paperchat.feature.chat.PaperTextButton
import com.paperchat.feature.chat.PaperTopBar
import com.paperchat.ui.component.PaperFieldLabel
import com.paperchat.ui.component.PaperSectionTitle
import com.paperchat.ui.component.PaperSwitch
import com.paperchat.ui.component.PaperTextField
import com.paperchat.ui.theme.PaperTheme

@Composable
fun ExpertDetailPage(
    expert: ExpertEntity?,
    isNew: Boolean,
    isDefault: Boolean,
    error: String?,
    onBack: () -> Unit,
    onSave: (ExpertDraft) -> Unit,
    onSetDefault: (Boolean) -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = PaperTheme.colors
    val builtIn = expert?.builtIn == true

    var name by remember(expert?.id) { mutableStateOf(expert?.name.orEmpty()) }
    var description by remember(expert?.id) { mutableStateOf(expert?.description.orEmpty()) }
    var prompt by remember(expert?.id) { mutableStateOf(expert?.prompt.orEmpty()) }
    var rules by remember(expert?.id) {
        mutableStateOf(expert?.rules ?: ExpertRule.DEFAULT_SET)
    }
    var confirmDelete by remember(expert?.id) { mutableStateOf(false) }

    val canSave = !builtIn && name.isNotBlank() && prompt.isNotBlank()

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
                    onClick = onBack,
                )
            },
            end = {
                if (!builtIn) {
                    PaperTextButton(
                        text = "保存",
                        onClick = {
                            onSave(
                                ExpertDraft(
                                    name = name,
                                    description = description,
                                    prompt = prompt,
                                    rules = rules,
                                ),
                            )
                        },
                        color = colors.accent,
                        enabled = canSave,
                    )
                }
            },
        )

        if (!isNew && expert == null) {
            Text(
                text = "专家不存在或已被删除",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.inkTertiary,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
            )
            return@Column
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(top = 10.dp, bottom = 30.dp),
        ) {
            error?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.danger,
                    modifier = Modifier.padding(bottom = 14.dp),
                )
            }

            if (builtIn) {
                ReadOnlyField("名称", expert.name)
                Spacer(Modifier.height(18.dp))
                ReadOnlyField("简介", expert.description.ifBlank { "—" })
                Spacer(Modifier.height(18.dp))
                ReadOnlyField("系统提示词", expert.prompt)
            } else {
                PaperFieldLabel("名称")
                Spacer(Modifier.height(2.dp))
                PaperTextField(
                    value = name,
                    onValueChange = { name = it.take(ExpertRepository.MAX_NAME_LENGTH) },
                    placeholder = "例如：论文审稿",
                )
                Spacer(Modifier.height(18.dp))

                PaperFieldLabel("简介")
                Spacer(Modifier.height(2.dp))
                PaperTextField(
                    value = description,
                    onValueChange = {
                        description = it.take(ExpertRepository.MAX_DESCRIPTION_LENGTH)
                    },
                    placeholder = "一句话说明这个专家擅长什么",
                )
                Spacer(Modifier.height(18.dp))

                PaperFieldLabel("系统提示词")
                Spacer(Modifier.height(2.dp))
                PaperTextField(
                    value = prompt,
                    onValueChange = {
                        prompt = it.take(ExpertRepository.MAX_PROMPT_LENGTH)
                    },
                    placeholder = "描述这个专家是谁、如何思考、如何回答…",
                    singleLine = false,
                    minLines = 8,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                ) {
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = "${prompt.length} / ${ExpertRepository.MAX_PROMPT_LENGTH}",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.inkTertiary,
                    )
                }
            }

            Spacer(Modifier.height(28.dp))
            PaperSectionTitle("规则")

            RuleRow(
                title = "排版规则",
                subtitle = "Markdown 结构与代码块标注",
                checked = ExpertRule.isEnabled(rules, ExpertRule.FORMAT),
                enabled = !builtIn,
                onCheckedChange = {
                    rules = ExpertRule.toggle(rules, ExpertRule.FORMAT, it)
                },
            )
            RuleRow(
                title = "事实规则",
                subtitle = "不编造事实，不确定时说明，回答语言跟随用户",
                checked = ExpertRule.isEnabled(rules, ExpertRule.ACCURACY),
                enabled = !builtIn,
                onCheckedChange = {
                    rules = ExpertRule.toggle(rules, ExpertRule.ACCURACY, it)
                },
            )
            RuleRow(
                title = "附件规则",
                subtitle = "允许添加图片与文件；关闭后对话页隐藏附件入口",
                checked = ExpertRule.isEnabled(rules, ExpertRule.ATTACHMENTS),
                enabled = !builtIn,
                onCheckedChange = {
                    rules = ExpertRule.toggle(rules, ExpertRule.ATTACHMENTS, it)
                },
            )
            RuleRow(
                title = "搜索规则",
                subtitle = "允许联网检索并标注引用；关闭后对话页隐藏搜索入口",
                checked = ExpertRule.isEnabled(rules, ExpertRule.SEARCH),
                enabled = !builtIn,
                onCheckedChange = {
                    rules = ExpertRule.toggle(rules, ExpertRule.SEARCH, it)
                },
            )
            RuleRow(
                title = "地图规则",
                subtitle = "允许检索真实地点并在回答中标注来源；关闭后不发起地图请求",
                checked = ExpertRule.isEnabled(rules, ExpertRule.MAP),
                enabled = !builtIn,
                onCheckedChange = {
                    rules = ExpertRule.toggle(rules, ExpertRule.MAP, it)
                },
            )
            RuleRow(
                title = "澄清规则",
                subtitle = "回答前先确认矛盾与歧义；关闭后该专家不会追问",
                checked = ExpertRule.isEnabled(rules, ExpertRule.CLARIFY),
                enabled = !builtIn,
                onCheckedChange = {
                    rules = ExpertRule.toggle(rules, ExpertRule.CLARIFY, it)
                },
            )

            Text(
                text = "全部关闭时，系统提示词只包含专家文本本身。",
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkTertiary,
                modifier = Modifier.padding(top = 12.dp),
            )

            if (!isNew) {
                Spacer(Modifier.height(28.dp))
                PaperSectionTitle("默认")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "设为默认专家",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.ink,
                        )
                        Text(
                            text = "新建会话默认使用该专家",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.inkTertiary,
                        )
                    }
                    PaperSwitch(
                        checked = isDefault,
                        onCheckedChange = onSetDefault,
                        contentDescription = "设为默认专家",
                    )
                }
            }

            if (builtIn) {
                Spacer(Modifier.height(28.dp))
                ActionRow(
                    title = "复制为自定义",
                    subtitle = "基于此内置专家创建可编辑副本",
                    onClick = onDuplicate,
                )
            }

            if (!builtIn && !isNew) {
                Spacer(Modifier.height(28.dp))
                ActionRow(
                    title = "删除专家",
                    subtitle = "使用该专家的会话将回退为无专家",
                    danger = true,
                    onClick = { confirmDelete = true },
                )
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = colors.paperElevated,
            titleContentColor = colors.ink,
            textContentColor = colors.inkSecondary,
            title = { Text("删除专家？") },
            text = { Text("删除后，使用该专家的会话将回退为无专家；此操作无法撤销。") },
            confirmButton = {
                PaperTextButton(
                    text = "删除",
                    onClick = {
                        confirmDelete = false
                        onDelete()
                    },
                    color = colors.danger,
                )
            },
            dismissButton = {
                PaperTextButton(
                    text = "取消",
                    onClick = { confirmDelete = false },
                    color = colors.inkTertiary,
                )
            },
        )
    }
}

@Composable
private fun ReadOnlyField(label: String, value: String) {
    val colors = PaperTheme.colors
    Column {
        PaperFieldLabel(label)
        Spacer(Modifier.height(6.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.ink,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.washSubtle)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        )
    }
}

@Composable
private fun RuleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = PaperTheme.colors

    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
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
                )
            }
            if (enabled) {
                PaperSwitch(
                    checked = checked,
                    onCheckedChange = onCheckedChange,
                    contentDescription = title,
                )
            } else {
                Text(
                    text = if (checked) "已启用" else "未启用",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (checked) colors.accent else colors.inkTertiary,
                )
            }
        }
        HorizontalDivider(color = colors.rule.copy(alpha = 0.7f))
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
    val color = if (danger) colors.danger else colors.ink

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 12.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = color,
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = colors.inkTertiary,
        )
    }
}
