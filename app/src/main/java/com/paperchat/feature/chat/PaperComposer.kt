package com.paperchat.feature.chat

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Image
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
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
import com.paperchat.data.ExpertEntity
import com.paperchat.data.attachments.DraftAttachment
import com.paperchat.network.search.SearchKind
import com.paperchat.ui.component.InkTextCursor
import com.paperchat.ui.theme.PaperTheme

@Composable
fun PaperComposer(
    value: String,
    onValueChange: (String) -> Unit,
    isStreaming: Boolean,
    hasHistory: Boolean,
    supportsVision: Boolean,
    supportsTools: Boolean = true,
    online: Boolean = true,
    draftAttachments: List<DraftAttachment>,
    attachmentsBusy: Boolean,
    editing: Boolean,
    experts: List<ExpertEntity>,
    activeExpertId: String?,
    allowsAttachments: Boolean,
    allowsSearch: Boolean,
    onSelectExpert: (String?) -> Unit,
    onManageExperts: () -> Unit,
    searchMode: String,
    searchProvider: SearchKind,
    searchCount: Int,
    bochaConfigured: Boolean,
    deepSeekConfigured: Boolean = true,
    deepSeekSearchEnabled: Boolean,
    bochaSearchEnabled: Boolean,
    onToggleSearch: () -> Unit,
    onSelectProvider: (SearchKind) -> Unit,
    onSelectCount: (Int) -> Unit,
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
    val lineHeight = with(LocalDensity.current) {
        MaterialTheme.typography.bodyLarge.lineHeight.toDp()
    }
    val textTopPadding = (24.dp - lineHeight / 2).coerceAtLeast(0.dp)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 18.dp),
    ) {
        DraftAttachmentStrip(
            drafts = draftAttachments,
            busy = attachmentsBusy,
            onRemove = onRemoveAttachment,
        )
        if (!online) {
            Text(
                text = "当前无网络，可阅读历史消息",
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkTertiary,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }

        ExpertChip(
            experts = experts,
            activeExpertId = activeExpertId,
            enabled = !isStreaming,
            onSelect = onSelectExpert,
            onManage = onManageExperts,
        )
        Spacer(Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .weight(1f)
                    .padding(top = textTopPadding)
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
                if (allowsAttachments) {
                    Spacer(Modifier.width(6.dp))
                    AttachButton(
                        supportsVision = supportsVision,
                        enabled = !attachmentsBusy,
                        onPickImages = onPickImages,
                        onTakePhoto = onTakePhoto,
                        onPickDocuments = onPickDocuments,
                    )
                }
                if (supportsTools && allowsSearch) {
                    Spacer(Modifier.width(2.dp))
                    SearchAction(
                        searchMode = searchMode,
                        provider = searchProvider,
                        count = searchCount,
                        bochaConfigured = bochaConfigured,
                        deepSeekConfigured = deepSeekConfigured,
                        deepSeekSearchEnabled = deepSeekSearchEnabled,
                        bochaSearchEnabled = bochaSearchEnabled,
                        onToggleSearch = onToggleSearch,
                        onSelectProvider = onSelectProvider,
                        onSelectCount = onSelectCount,
                    )
                }
            }

            if (isStreaming) {
                Spacer(Modifier.width(10.dp))
                InkActionButton(
                    isStreaming = true,
                    enabled = true,
                    onClick = onStop,
                )
            } else if ((value.isNotBlank() || draftAttachments.isNotEmpty()) && !attachmentsBusy) {
                Spacer(Modifier.width(10.dp))
                InkActionButton(
                    isStreaming = false,
                    enabled = online,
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

@Composable
private fun ExpertChip(
    experts: List<ExpertEntity>,
    activeExpertId: String?,
    enabled: Boolean,
    onSelect: (String?) -> Unit,
    onManage: () -> Unit,
) {
    val colors = PaperTheme.colors
    val active = experts.firstOrNull { it.id == activeExpertId }
    var open by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(50)

    Box {
        Row(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(shape)
                .border(1.dp, colors.rule, shape)
                .semantics { contentDescription = "选择专家" }
                .clickable(enabled = enabled, role = Role.Button) { open = true }
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "专家",
                style = MaterialTheme.typography.labelMedium,
                color = colors.inkTertiary,
            )
            if (active != null) {
                Text(
                    text = " · ${active.name}",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (enabled) colors.ink else colors.inkTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 160.dp),
                )
            }
            Spacer(Modifier.width(3.dp))
            Text(
                text = "▾",
                style = MaterialTheme.typography.labelSmall,
                color = colors.inkTertiary,
            )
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
                        color = if (activeExpertId == null) colors.accent else colors.ink,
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
                                color = if (expert.id == activeExpertId) {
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
