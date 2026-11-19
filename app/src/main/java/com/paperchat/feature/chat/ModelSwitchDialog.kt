package com.paperchat.feature.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.paperchat.ui.component.ModelBrandIcon
import com.paperchat.ui.component.modelBrandOf
import com.paperchat.ui.theme.PaperTheme

/**
 * R-12：换模型重答的模型选择对话框。
 *
 * 独立 `Dialog`（不复用顶栏下拉菜单），纸色背景、圆角 20dp、最大高度 70% 屏幕，内部 `LazyColumn`。
 * 行顺序直接沿用 `enabledModels` 的供应商分组与排序；不兼容模型置灰并说明原因，点击无效。
 */
@Composable
fun ModelSwitchDialog(
    options: List<ModelSwitchOption>,
    loading: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSelect: (String, String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val colors = PaperTheme.colors
    val maxHeight = LocalConfiguration.current.screenHeightDp.dp * 0.7f

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .widthIn(max = 520.dp)
                .heightIn(max = maxHeight)
                .testTag("model-switch-dialog"),
            shape = RoundedCornerShape(20.dp),
            color = colors.paperElevated,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
                    Text(
                        text = ModelSwitchRules.DIALOG_TITLE,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.ink,
                    )
                    error?.let { message ->
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.danger,
                            modifier = Modifier
                                .padding(top = 4.dp)
                                .testTag("model-switch-error"),
                        )
                    }
                }
                HorizontalDivider(color = colors.rule.copy(alpha = 0.7f))

                LazyColumn(modifier = Modifier.weight(1f, fill = false)) {
                    if (options.isEmpty()) {
                        item(key = "empty") {
                            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 20.dp)) {
                                Text(
                                    text = if (loading) "正在加载模型…" else "暂无可用模型",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.inkTertiary,
                                    modifier = Modifier.testTag("model-switch-empty"),
                                )
                                if (!loading) {
                                    Spacer(Modifier.height(6.dp))
                                    PaperTextButtonForDialog(
                                        text = "去设置",
                                        onClick = onOpenSettings,
                                    )
                                }
                            }
                        }
                    } else {
                        items(items = options, key = { it.modelId }) { option ->
                            ModelSwitchRow(
                                option = option,
                                onClick = { onSelect(option.providerId, option.modelId) },
                            )
                        }
                    }
                }

                HorizontalDivider(color = colors.rule.copy(alpha = 0.7f))
                Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                    Text(
                        text = ModelSwitchRules.DIALOG_FOOTNOTE,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkTertiary,
                    )
                    Spacer(Modifier.height(4.dp))
                    Box(modifier = Modifier.fillMaxWidth()) {
                        PaperTextButtonForDialog(
                            text = "取消",
                            onClick = onDismiss,
                            color = colors.inkTertiary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ModelSwitchRow(
    option: ModelSwitchOption,
    onClick: () -> Unit,
) {
    val colors = PaperTheme.colors
    val enabled = option.enabled
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("model-switch-row-${option.modelId}")
            .then(
                if (option.selected) {
                    Modifier.background(colors.washSubtle)
                } else {
                    Modifier
                },
            )
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = option.spokenLabel }
            .padding(horizontal = 20.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ModelBrandIcon(
                brand = modelBrandOf(
                    providerName = option.providerName,
                    modelName = option.displayName,
                    apiName = option.enabledModel.model.apiName,
                ),
                label = option.displayName,
                tint = when {
                    !enabled -> colors.inkTertiary
                    option.selected -> colors.accent
                    else -> colors.inkSecondary
                },
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = option.displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (enabled) colors.ink else colors.inkTertiary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = option.providerName,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.inkTertiary,
                )
                if (option.capabilities.isNotEmpty()) {
                    Row(
                        modifier = Modifier.padding(top = 3.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        option.capabilities.forEach { capability ->
                            CapabilityTag(text = capability)
                        }
                    }
                }
                option.blockReason?.let { reason ->
                    Text(
                        text = reason,
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.inkTertiary,
                        modifier = Modifier.padding(top = 3.dp),
                    )
                }
                if (enabled) {
                    option.notice?.let { notice ->
                        Text(
                            text = notice,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.inkTertiary,
                            modifier = Modifier.padding(top = 3.dp),
                        )
                    }
                    if (option.contextTight) {
                        Text(
                            text = ModelSwitchRules.NOTICE_CONTEXT_TIGHT,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.inkTertiary.copy(alpha = 0.55f),
                            modifier = Modifier.padding(top = 3.dp),
                        )
                    }
                }
            }
            if (option.selected) {
                Spacer(Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun CapabilityTag(text: String) {
    val colors = PaperTheme.colors
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium.copy(fontSize = 10.sp),
        color = colors.inkTertiary,
        maxLines = 1,
        modifier = Modifier
            .background(colors.washSubtle, RoundedCornerShape(4.dp))
            .padding(horizontal = 5.dp, vertical = 1.dp),
    )
}

@Composable
private fun PaperTextButtonForDialog(
    text: String,
    onClick: () -> Unit,
    color: androidx.compose.ui.graphics.Color = PaperTheme.colors.accent,
) {
    PaperTextButton(
        text = text,
        onClick = onClick,
        color = color,
        style = MaterialTheme.typography.labelMedium,
    )
}
