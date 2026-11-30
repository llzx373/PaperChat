package com.paperchat.feature.providers

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.paperchat.data.ModelEntity
import com.paperchat.data.ModelSource
import com.paperchat.data.ProviderEntity
import com.paperchat.feature.chat.PaperIcon
import com.paperchat.feature.chat.PaperTextButton
import com.paperchat.feature.chat.PaperTopBar
import com.paperchat.network.ConnectionTestResult
import com.paperchat.network.ProviderProtocol
import com.paperchat.ui.component.PaperChoiceChip
import com.paperchat.ui.component.PaperFieldLabel
import com.paperchat.ui.component.PaperSwitch
import com.paperchat.ui.component.PaperTextField
import com.paperchat.ui.component.ThinkingDots
import com.paperchat.ui.theme.PaperTheme

@Composable
fun ProviderDetailPage(
    providerId: String,
    provider: ProviderEntity?,
    selectedKey: String,
    models: List<ModelEntity>,
    loadingModels: Boolean,
    modelError: String?,
    connectionTest: ConnectionTestState,
    saving: Boolean,
    error: String?,
    onOpen: (String) -> Unit,
    onBack: () -> Unit,
    onSave: (ProviderEntity, String) -> Unit,
    onTest: (ProviderEntity, String) -> Unit,
    onRefreshModels: (ProviderProtocol, String, String, Boolean, Boolean) -> Unit,
    onSetProviderEnabled: (Boolean) -> Unit,
    onAddCustomModel: (String, String) -> Unit,
    onUpdateModel: (ModelEntity) -> Unit,
    onDeleteModel: (String) -> Unit,
    onRestoreModel: (String) -> Unit,
    onSetDefaultModel: (String) -> Unit,
    onSetModelEnabled: (String, Boolean) -> Unit,
    onSetDefaultProvider: () -> Unit,
    onDeleteProvider: () -> Unit,
) {
    val colors = PaperTheme.colors

    var name by remember(providerId) { mutableStateOf("") }
    var protocol by remember(providerId) { mutableStateOf(ProviderProtocol.OPENAI) }
    var baseUrl by remember(providerId) { mutableStateOf("") }
    var key by remember(providerId) { mutableStateOf("") }
    var keyEdited by remember(providerId) { mutableStateOf(false) }
    var revealKey by remember { mutableStateOf(false) }
    var allowCleartext by remember(providerId) { mutableStateOf(false) }
    var allowInsecureTls by remember(providerId) { mutableStateOf(false) }
    var initialized by remember(providerId) { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var showHidden by remember { mutableStateOf(false) }
    var showAddModel by remember { mutableStateOf(false) }
    var editingModel by remember { mutableStateOf<ModelEntity?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(providerId) { onOpen(providerId) }

    LaunchedEffect(provider, providerId, selectedKey) {
        val current = provider ?: return@LaunchedEffect
        if (current.id != providerId) return@LaunchedEffect
        if (!initialized) {
            name = current.name
            protocol = ProviderProtocol.fromId(current.protocol)
            baseUrl = current.baseUrl
            key = selectedKey
            allowCleartext = current.allowCleartext
            allowInsecureTls = current.allowInsecureTls
            initialized = true
        } else if (!keyEdited) {
            key = selectedKey
        }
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
                    onClick = onBack,
                )
            },
            end = {
                if (provider != null) {
                    if (!provider.isLocked) {
                        PaperIcon(
                            icon = Icons.Rounded.DeleteOutline,
                            contentDescription = "删除供应商",
                            onClick = { confirmDelete = true },
                            tint = colors.danger.copy(alpha = 0.8f),
                        )
                    }
                    PaperTextButton(
                        text = if (saving) "保存中…" else "保存",
                        onClick = {
                            if (!saving) {
                                onSave(
                                    provider.copy(
                                        name = name.trim(),
                                        protocol = protocol.id,
                                        baseUrl = baseUrl.trim(),
                                        allowCleartext = allowCleartext,
                                        allowInsecureTls = allowInsecureTls,
                                    ),
                                    key,
                                )
                            }
                        },
                        color = colors.accent,
                    )
                }
            },
        )

        if (provider == null) {
            Row(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ThinkingDots(Modifier.size(42.dp, 16.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "正在展开供应商…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.inkTertiary,
                )
            }
            return@Column
        }

        val visibleModels = models
            .filter { if (showHidden) it.hidden || !it.hidden else !it.hidden }
            .filter {
                query.isBlank() ||
                    it.displayName.contains(query, ignoreCase = true) ||
                    it.apiName.contains(query, ignoreCase = true)
            }
        val hiddenCount = models.count { it.hidden }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 30.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "provider-form") {
                Column {
                    PaperFieldLabel("名称")
                    Spacer(Modifier.height(7.dp))
                    PaperTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = "名称",
                    )

                    Spacer(Modifier.height(20.dp))
                    PaperFieldLabel("协议")
                    Spacer(Modifier.height(9.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ProviderProtocol.entries.forEach { item ->
                            PaperChoiceChip(
                                label = item.label,
                                selected = protocol == item,
                                enabled = !provider.isLocked,
                                onClick = { protocol = item },
                            )
                        }
                    }
                    if (provider.isLocked) {
                        Text(
                            text = "DeepSeek 固定使用 Responses API，不可切换协议。",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.inkTertiary,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    } else if (protocol.id != provider.protocol) {
                        Text(
                            text = "协议已修改，保存后建议刷新模型列表。",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.accentWarm,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }

                    Spacer(Modifier.height(20.dp))
                    PaperFieldLabel("接入端点")
                    Spacer(Modifier.height(7.dp))
                    PaperTextField(
                        value = baseUrl,
                        onValueChange = { baseUrl = it },
                        placeholder = protocol.endpointHint,
                        label = "接入端点",
                    )
                    Text(
                        text = "模型列表：${protocol.modelListHint}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkTertiary,
                        modifier = Modifier.padding(top = 4.dp),
                    )

                    Spacer(Modifier.height(20.dp))
                    PaperFieldLabel("API Key")
                    Spacer(Modifier.height(7.dp))
                    PaperTextField(
                        value = key,
                        onValueChange = {
                            key = it
                            keyEdited = true
                        },
                        placeholder = "sk-…",
                        label = "API Key",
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

                    Spacer(Modifier.height(20.dp))
                    NetworkSecuritySection(
                        allowCleartext = allowCleartext,
                        allowInsecureTls = allowInsecureTls,
                        onAllowCleartextChange = { allowCleartext = it },
                        onAllowInsecureTlsChange = { allowInsecureTls = it },
                    )

                    Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "启用供应商",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.ink,
                            )
                            Text(
                                text = if (provider.isLocked) {
                                    "DeepSeek 供应商始终启用"
                                } else {
                                    "禁用后不会出现在模型选择与会话默认中"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.inkTertiary,
                            )
                        }
                        if (provider.isLocked) {
                            Text(
                                text = "始终启用",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.inkTertiary,
                            )
                        } else {
                            PaperSwitch(
                                checked = provider.enabled,
                                onCheckedChange = onSetProviderEnabled,
                                contentDescription = "启用供应商",
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (provider.isDefault) {
                            Text(
                                text = "默认供应商",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.accent,
                            )
                        } else {
                            PaperTextButton(
                                text = "设为默认供应商",
                                onClick = onSetDefaultProvider,
                                color = colors.accent,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        PaperTextButton(
                            text = if (connectionTest is ConnectionTestState.Testing) {
                                "正在测试…"
                            } else {
                                "测试连接"
                            },
                            onClick = {
                                onTest(
                                    provider.copy(
                                        name = name.trim(),
                                        protocol = protocol.id,
                                        baseUrl = baseUrl.trim(),
                                        allowCleartext = allowCleartext,
                                        allowInsecureTls = allowInsecureTls,
                                    ),
                                    key,
                                )
                            },
                            color = colors.accent,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }

                    if (connectionTest is ConnectionTestState.Finished) {
                        Text(
                            text = connectionTest.result.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (connectionTest.result.ok) colors.success else colors.danger,
                        )
                    }

                    if (error != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.danger,
                        )
                    }

                    Spacer(Modifier.height(24.dp))
                    HorizontalDivider(color = colors.rule.copy(alpha = 0.8f))
                    Spacer(Modifier.height(18.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "模型 · ${models.count { !it.hidden }}",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.ink,
                        )
                        Spacer(Modifier.weight(1f))
                        PaperTextButton(
                            text = "刷新",
                            onClick = {
                                onRefreshModels(
                                    protocol,
                                    baseUrl.trim(),
                                    key,
                                    allowCleartext,
                                    allowInsecureTls,
                                )
                            },
                            color = colors.accent,
                            style = MaterialTheme.typography.labelMedium,
                        )
                        PaperTextButton(
                            text = "添加自定义",
                            onClick = { showAddModel = true },
                            color = colors.accent,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }

                    Spacer(Modifier.height(8.dp))
                    PaperTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = "搜索模型…",
                        label = "搜索模型",
                    )

                    if (hiddenCount > 0) {
                        PaperTextButton(
                            text = if (showHidden) "隐藏已删除的模型" else "显示已隐藏的模型（$hiddenCount）",
                            onClick = { showHidden = !showHidden },
                            color = colors.inkTertiary,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }

                    if (loadingModels) {
                        Row(
                            modifier = Modifier.padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ThinkingDots(Modifier.size(42.dp, 16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "正在读取模型列表…",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.inkTertiary,
                            )
                        }
                    }

                    if (modelError != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = modelError,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.danger,
                                modifier = Modifier.weight(1f),
                            )
                            PaperTextButton(
                                text = "重试",
                                onClick = {
                                onRefreshModels(
                                    protocol,
                                    baseUrl.trim(),
                                    key,
                                    allowCleartext,
                                    allowInsecureTls,
                                )
                            },
                                color = colors.accent,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }

                    if (models.isEmpty() && !loadingModels) {
                        Text(
                            text = "还没有模型。刷新自动获取，或手动添加一个模型名称。",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.inkTertiary,
                            modifier = Modifier.padding(vertical = 10.dp),
                        )
                    }
                }
            }

            items(visibleModels, key = { it.id }) { model ->
                ModelRow(
                    model = model,
                    onEdit = { editingModel = model },
                    onToggleEnabled = { enabled -> onSetModelEnabled(model.id, enabled) },
                    onSetDefault = { onSetDefaultModel(model.id) },
                    onDelete = { onDeleteModel(model.id) },
                    onRestore = { onRestoreModel(model.id) },
                )
            }

            if (!provider.isLocked) {
                item(key = "delete-provider") {
                    Spacer(Modifier.height(20.dp))
                    HorizontalDivider(color = colors.rule.copy(alpha = 0.8f))
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "删除供应商",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.danger,
                        modifier = Modifier
                            .clickable { confirmDelete = true }
                            .padding(vertical = 10.dp),
                    )
                }
            }

            item(key = "bottom-space") {
                Spacer(Modifier.navigationBarsPadding())
            }
        }
    }

    if (showAddModel) {
        AddModelDialog(
            onDismiss = { showAddModel = false },
            onConfirm = { apiName, displayName ->
                onAddCustomModel(apiName, displayName)
                showAddModel = false
            },
        )
    }

    editingModel?.let { model ->
        EditModelDialog(
            model = model,
            onDismiss = { editingModel = null },
            onConfirm = { updated ->
                onUpdateModel(updated)
                editingModel = null
            },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = colors.paperElevated,
            titleContentColor = colors.ink,
            textContentColor = colors.inkSecondary,
            title = { Text("删除供应商？") },
            text = {
                Text("会同时删除它的模型和密钥；正在使用它的会话会回退到默认模型。")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onDeleteProvider()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.danger),
                ) {
                    Text("删除")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text("取消", color = colors.inkTertiary)
                }
            },
        )
    }
}

@Composable
private fun ModelRow(
    model: ModelEntity,
    onEdit: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onSetDefault: () -> Unit,
    onDelete: () -> Unit,
    onRestore: () -> Unit,
) {
    val colors = PaperTheme.colors
    var confirmDelete by remember(model.id) { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (model.isDefault) {
                    colors.washSelected
                } else {
                    Color.Transparent
                },
            )
            .clickable(enabled = !model.hidden, onClick = onEdit)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = model.displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (model.hidden) colors.inkTertiary else colors.ink,
                )
                if (model.curated) {
                    Spacer(Modifier.width(6.dp))
                    Badge("2026 预设", colors.accent)
                }
                if (model.hidden) {
                    Spacer(Modifier.width(5.dp))
                    Badge("已隐藏", colors.inkTertiary)
                }
                if (!model.available) {
                    Spacer(Modifier.width(5.dp))
                    Badge("不可用", colors.danger)
                }
            }
            Text(
                text = model.apiName,
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkTertiary,
            )
            Text(
                text = buildString {
                    append(formatContext(model.contextWindow))
                    append(" 上下文 · ")
                    append(formatContext(model.maxOutputTokens))
                    append(" 输出")
                    if (model.supportsVision) append(" · 视觉")
                    if (model.supportsTools) append(" · 工具")
                    if (model.supportsReasoning) append(" · 推理")
                },
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkTertiary,
            )
        }

        if (model.hidden) {
            SmallIconButton(
                icon = Icons.Rounded.Restore,
                contentDescription = "恢复模型",
                tint = colors.accent,
                onClick = onRestore,
            )
        } else {
            SmallIconButton(
                icon = if (model.isDefault) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                contentDescription = "设为默认模型",
                tint = if (model.isDefault) colors.accent else colors.inkTertiary,
                onClick = onSetDefault,
            )
            PaperSwitch(
                checked = model.enabled,
                onCheckedChange = onToggleEnabled,
                contentDescription = "启用模型 ${model.displayName}",
            )
            SmallIconButton(
                icon = Icons.Rounded.DeleteOutline,
                contentDescription = "删除模型",
                tint = colors.inkTertiary,
                onClick = {
                    // 拉取来的模型只是隐藏，可恢复；自定义模型会永久删除并清空会话绑定。
                    if (model.source == ModelSource.FETCHED) {
                        onDelete()
                    } else {
                        confirmDelete = true
                    }
                },
            )
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = colors.paperElevated,
            titleContentColor = colors.ink,
            textContentColor = colors.inkSecondary,
            title = { Text("删除模型？", style = MaterialTheme.typography.titleMedium) },
            text = {
                Text(
                    "“${model.displayName}”会被永久删除，历史会话中对它的模型选择也会被清空。",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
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
private fun Badge(text: String, color: Color) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = color,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.1f))
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

@Composable
private fun SmallIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(34.dp)
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun AddModelDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit,
) {
    val colors = PaperTheme.colors
    var apiName by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.paperElevated,
        titleContentColor = colors.ink,
        textContentColor = colors.inkSecondary,
        title = { Text("添加自定义模型") },
        text = {
            Column {
                PaperFieldLabel("模型 API 名称")
                Spacer(Modifier.height(6.dp))
                PaperTextField(
                    value = apiName,
                    onValueChange = { apiName = it },
                    placeholder = "例如 deepseek-ai/DeepSeek-V4-Flash",
                )
                Spacer(Modifier.height(14.dp))
                PaperFieldLabel("显示名称（可选）")
                Spacer(Modifier.height(6.dp))
                PaperTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    placeholder = "默认使用模型名",
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "能力值会自动套用 2026 预设或通用默认值，保存后可以继续编辑。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkTertiary,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = apiName.isNotBlank(),
                onClick = { onConfirm(apiName.trim(), displayName.trim()) },
            ) {
                Text("添加", color = if (apiName.isNotBlank()) colors.accent else colors.inkTertiary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = colors.inkTertiary)
            }
        },
    )
}

@Composable
private fun EditModelDialog(
    model: ModelEntity,
    onDismiss: () -> Unit,
    onConfirm: (ModelEntity) -> Unit,
) {
    val colors = PaperTheme.colors
    var displayName by remember(model.id) { mutableStateOf(model.displayName) }
    var contextWindow by remember(model.id) { mutableStateOf(model.contextWindow.toString()) }
    var maxOutput by remember(model.id) { mutableStateOf(model.maxOutputTokens.toString()) }
    var vision by remember(model.id) { mutableStateOf(model.supportsVision) }
    var tools by remember(model.id) { mutableStateOf(model.supportsTools) }
    var reasoning by remember(model.id) { mutableStateOf(model.supportsReasoning) }
    val contextValue = contextWindow.toIntOrNull()
    val outputValue = maxOutput.toIntOrNull()
    val valid = displayName.isNotBlank() &&
        contextValue != null && contextValue > 0 &&
        outputValue != null && outputValue > 0

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.paperElevated,
        titleContentColor = colors.ink,
        textContentColor = colors.inkSecondary,
        title = { Text("编辑模型") },
        text = {
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(top = 2.dp),
            ) {
                Text(
                    text = model.apiName,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkTertiary,
                )
                Spacer(Modifier.height(12.dp))
                PaperFieldLabel("显示名称")
                Spacer(Modifier.height(6.dp))
                PaperTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        PaperFieldLabel("上下文窗口")
                        Spacer(Modifier.height(6.dp))
                        PaperTextField(
                            value = contextWindow,
                            onValueChange = { contextWindow = it.filter(Char::isDigit) },
                            placeholder = "128000",
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        PaperFieldLabel("最大输出")
                        Spacer(Modifier.height(6.dp))
                        PaperTextField(
                            value = maxOutput,
                            onValueChange = { maxOutput = it.filter(Char::isDigit) },
                            placeholder = "8192",
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                ToggleRow("视觉输入", vision) { vision = it }
                ToggleRow("工具调用", tools) { tools = it }
                ToggleRow("推理模式", reasoning) { reasoning = it }
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = {
                    onConfirm(
                        model.copy(
                            displayName = displayName.trim(),
                            contextWindow = contextValue ?: model.contextWindow,
                            maxOutputTokens = outputValue ?: model.maxOutputTokens,
                            supportsVision = vision,
                            supportsTools = tools,
                            supportsReasoning = reasoning,
                        ),
                    )
                },
            ) {
                Text("保存", color = colors.accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = colors.inkTertiary)
            }
        },
    )
}

@Composable
private fun ToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = PaperTheme.colors.ink,
            modifier = Modifier.weight(1f),
        )
        PaperSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            contentDescription = label,
        )
    }
}

private fun formatContext(tokens: Int): String = when {
    tokens >= 1_000_000 -> "${tokens / 1_000_000}M"
    tokens >= 1_000 -> "${tokens / 1_000}k"
    else -> tokens.toString()
}
