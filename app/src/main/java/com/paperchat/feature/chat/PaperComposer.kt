package com.paperchat.feature.chat

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.paperchat.data.EnabledModel
import com.paperchat.data.SearchMode
import com.paperchat.data.attachments.DraftAttachment
import com.paperchat.network.search.SearchKind
import com.paperchat.ui.component.InkTextCursor
import com.paperchat.ui.theme.PaperTheme

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PaperComposer(
    value: String,
    onValueChange: (String) -> Unit,
    isStreaming: Boolean,
    hasHistory: Boolean,
    searchMode: String,
    searchProvider: SearchKind,
    searchCount: Int,
    bochaConfigured: Boolean,
    deepSeekSearchEnabled: Boolean,
    bochaSearchEnabled: Boolean,
    activeModelName: String,
    activeModelId: String?,
    modelOptions: List<EnabledModel>,
    supportsVision: Boolean,
    draftAttachments: List<DraftAttachment>,
    attachmentsBusy: Boolean,
    editing: Boolean,
    onToggleSearch: () -> Unit,
    onSelectProvider: (SearchKind) -> Unit,
    onSelectCount: (Int) -> Unit,
    onSelectModel: (String, String) -> Unit,
    onPickImages: () -> Unit,
    onTakePhoto: () -> Unit,
    onPickDocuments: () -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    focusRequester: FocusRequester,
    onFocusStateChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PaperTheme.colors
    var focused by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }

    if (isStreaming) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(top = 10.dp, bottom = 22.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            InkActionButton(
                isStreaming = true,
                enabled = true,
                onClick = onStop,
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = "停止生成",
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkTertiary,
            )
        }
        return
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 20.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ModelChip(
                    activeModelName = activeModelName,
                    activeModelId = activeModelId,
                    options = modelOptions,
                    onSelect = onSelectModel,
                )

                Box {
                    SearchChip(
                        mode = searchMode,
                        provider = searchProvider,
                        onClick = onToggleSearch,
                        onLongClick = { menuOpen = true },
                    )

                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    containerColor = colors.paperElevated,
                    shape = RoundedCornerShape(16.dp),
                ) {
                    MenuLabel("搜索服务")
                    SearchKind.entries.forEach { kind ->
                        val enabled = when (kind) {
                            SearchKind.DEEPSEEK -> deepSeekSearchEnabled
                            SearchKind.BOCHA -> bochaSearchEnabled && bochaConfigured
                        }
                        DropdownMenuItem(
                            enabled = enabled,
                            text = {
                                Text(
                                    text = when {
                                        !enabled && kind == SearchKind.BOCHA && !bochaConfigured ->
                                            "${kind.label} · 未配置"

                                        !enabled -> "${kind.label} · 已禁用"
                                        else -> kind.label
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = when {
                                        !enabled -> colors.inkTertiary
                                        kind == searchProvider -> colors.accent
                                        else -> colors.ink
                                    },
                                )
                            },
                            trailingIcon = {
                                if (kind == searchProvider) {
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
                    listOf(3, 5, 8, 10).forEach { count ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "$count 条",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (count == searchCount) colors.accent else colors.ink,
                                )
                            },
                            trailingIcon = {
                                if (count == searchCount) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = colors.accent,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            },
                            onClick = {
                                onSelectCount(count)
                                menuOpen = false
                            },
                        )
                    }
                }
            }
            }

            Spacer(Modifier.width(8.dp))
            Text(
                text = "$searchCount 条",
                style = MaterialTheme.typography.labelMedium,
                color = colors.inkTertiary,
            )
        }

        Spacer(Modifier.height(7.dp))

        DraftAttachmentStrip(
            drafts = draftAttachments,
            busy = attachmentsBusy,
            onRemove = onRemoveAttachment,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester)
                    .onFocusChanged {
                        focused = it.isFocused
                        onFocusStateChanged(it.isFocused)
                    }
                    .onPreviewKeyEvent { event ->
                        if (
                            event.type == KeyEventType.KeyDown &&
                            event.key == Key.Enter &&
                            !event.isShiftPressed
                        ) {
                            if (value.isNotBlank() || draftAttachments.isNotEmpty()) onSend()
                            true
                        } else {
                            false
                        }
                    },
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.ink),
                cursorBrush = SolidColor(colors.accent),
                maxLines = Int.MAX_VALUE,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { onSend() }),
                decorationBox = { innerTextField ->
                    Box(Modifier.fillMaxWidth()) {
                        if (value.isEmpty() && !focused) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                InkTextCursor(
                                    Modifier.size(width = 2.dp, height = 18.dp),
                                )
                                Text(
                                    text = when {
                                        editing -> "修改后重新发送…"
                                        hasHistory -> "继续写…"
                                        else -> "写下你的问题…"
                                    },
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = colors.inkTertiary,
                                )
                            }
                        }
                        innerTextField()
                    }
                },
            )

            if (!editing) {
                Spacer(Modifier.width(6.dp))
                AttachButton(
                    supportsVision = supportsVision,
                    enabled = !attachmentsBusy,
                    onPickImages = onPickImages,
                    onTakePhoto = onTakePhoto,
                    onPickDocuments = onPickDocuments,
                )
            }

            if ((value.isNotBlank() || draftAttachments.isNotEmpty()) && !attachmentsBusy) {
                Spacer(Modifier.width(10.dp))
                InkActionButton(
                    isStreaming = false,
                    enabled = true,
                    onClick = onSend,
                )
            }
        }
    }
}

@Composable
private fun AttachButton(
    supportsVision: Boolean,
    enabled: Boolean,
    onPickImages: () -> Unit,
    onTakePhoto: () -> Unit,
    onPickDocuments: () -> Unit,
) {
    val colors = PaperTheme.colors
    var open by remember { mutableStateOf(false) }

    Box {
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(36.dp)
                .clip(CircleShape)
                .border(1.dp, colors.rule, CircleShape)
                .semantics { contentDescription = "添加附件" }
                .clickable(enabled = enabled) { open = true },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.AttachFile,
                contentDescription = null,
                tint = if (enabled) colors.inkSecondary else colors.inkTertiary,
                modifier = Modifier.size(17.dp),
            )
        }

        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            containerColor = colors.paperElevated,
            shape = RoundedCornerShape(16.dp),
        ) {
            if (supportsVision) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = "从相册选择",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.ink,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Image,
                            contentDescription = null,
                            tint = colors.inkSecondary,
                            modifier = Modifier.size(17.dp),
                        )
                    },
                    onClick = {
                        open = false
                        onPickImages()
                    },
                )
                DropdownMenuItem(
                    text = {
                        Text(
                            text = "拍照",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.ink,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.CameraAlt,
                            contentDescription = null,
                            tint = colors.inkSecondary,
                            modifier = Modifier.size(17.dp),
                        )
                    },
                    onClick = {
                        open = false
                        onTakePhoto()
                    },
                )
                HorizontalDivider(color = colors.rule.copy(alpha = 0.7f))
            }
            DropdownMenuItem(
                text = {
                    Text(
                        text = "选择文件",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.ink,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Description,
                        contentDescription = null,
                        tint = colors.inkSecondary,
                        modifier = Modifier.size(17.dp),
                    )
                },
                onClick = {
                    open = false
                    onPickDocuments()
                },
            )
        }
    }
}

@Composable
private fun ModelChip(
    activeModelName: String,
    activeModelId: String?,
    options: List<EnabledModel>,
    onSelect: (String, String) -> Unit,
) {
    val colors = PaperTheme.colors
    var open by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(50)

    Box {
        Row(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(shape)
                .border(1.dp, colors.rule, shape)
                .clickable(role = Role.Button) { open = true }
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Memory,
                contentDescription = null,
                tint = colors.inkSecondary.copy(alpha = 0.8f),
                modifier = Modifier.size(12.dp),
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = activeModelName.ifBlank { "选择模型" },
                style = MaterialTheme.typography.labelMedium,
                color = colors.inkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 150.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = "▾",
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 9.sp),
                color = colors.inkTertiary,
            )
        }

        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            containerColor = colors.paperElevated,
            shape = RoundedCornerShape(16.dp),
        ) {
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
                        onClick = {
                            onSelect(option.model.providerId, option.model.id)
                            open = false
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SearchChip(
    mode: String,
    provider: SearchKind,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val colors = PaperTheme.colors
    val shape = RoundedCornerShape(50)
    val searchOn = SearchMode.isOn(mode)
    val background = Color.Transparent
    val border = if (searchOn) colors.accent.copy(alpha = 0.7f) else colors.rule
    val textColor = if (searchOn) colors.accent else colors.inkTertiary
    val label = if (searchOn) provider.label else "不搜索"

    Row(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(shape)
            .background(background)
            .border(1.dp, border, shape)
            .combinedClickable(
                role = Role.Button,
                onLongClick = onLongClick,
                onClick = onClick,
            )
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = textColor,
            modifier = Modifier.size(12.dp),
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = textColor,
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = "▾",
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 9.sp),
            color = textColor.copy(alpha = 0.7f),
        )
    }
}

@Composable
private fun MenuLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = PaperTheme.colors.inkTertiary,
        modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 3.dp),
    )
}

@Composable
fun InkActionButton(
    isStreaming: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PaperTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.9f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 600f),
        label = "sendScale",
    )
    val background = when {
        !enabled -> colors.rule
        isStreaming -> colors.accentWarm
        else -> colors.ink
    }

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .size(36.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(background)
            .semantics {
                contentDescription = if (isStreaming) "停止" else "发送"
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (isStreaming) Icons.Rounded.Stop else Icons.Rounded.ArrowUpward,
            contentDescription = null,
            tint = if (enabled) colors.paper else colors.inkTertiary,
            modifier = Modifier.size(18.dp),
        )
    }
}
