package com.paperchat.feature.chat

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderOpen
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.paperchat.data.attachments.DraftAttachment
import com.paperchat.data.context.ContextUsage
import com.paperchat.network.search.SearchKind
import com.paperchat.ui.component.InkTextCursor
import com.paperchat.ui.paper.PaperGlassTokens
import com.paperchat.ui.paper.paperGlass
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
    allowsAttachments: Boolean,
    allowsSearch: Boolean,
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
    onNewChat: () -> Unit = {},
    onSend: () -> Unit,
    onStop: () -> Unit,
    focusRequester: FocusRequester,
    onFocusStateChanged: (Boolean) -> Unit,
    contextUsage: ContextUsage = ContextUsage(),
    isCompacting: Boolean = false,
    onOpenContextUsage: () -> Unit = {},
    buttonOpacity: Float = 1f,
    onPickFromLibrary: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = PaperTheme.colors
    var focused by remember { mutableStateOf(false) }
    var composerWidth by remember { mutableIntStateOf(0) }
    var newChatWidth by remember { mutableIntStateOf(0) }
    var secondaryActionsWidth by remember { mutableIntStateOf(0) }
    var primaryActionWidth by remember { mutableIntStateOf(0) }
    val lineHeight = with(LocalDensity.current) {
        MaterialTheme.typography.bodyLarge.lineHeight.toDp()
    }
    val textTopPadding = (24.dp - lineHeight / 2).coerceAtLeast(0.dp)
    val textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.ink)
    val textMeasurer = rememberTextMeasurer()
    val compactInputWidth = (
        composerWidth - newChatWidth - secondaryActionsWidth - primaryActionWidth
        ).coerceAtLeast(0)
    val stackSecondaryActions = remember(value, compactInputWidth, textStyle) {
        value.isNotEmpty() && compactInputWidth > 0 && textMeasurer.measure(
            text = AnnotatedString(value),
            style = textStyle,
            constraints = Constraints(maxWidth = compactInputWidth),
        ).lineCount > 1
    }

    val textInput: @Composable (Modifier) -> Unit = { inputModifier ->
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = inputModifier
                // 顶部留白放在 decorationBox 内层：padding 若留在最外层，
                // 这一截会落在 BasicTextField 的可点区域之外，玻璃壳上半截点不动。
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
            textStyle = textStyle,
            cursorBrush = SolidColor(colors.accent),
            maxLines = Int.MAX_VALUE,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { onSend() }),
            decorationBox = { innerTextField ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = textTopPadding),
                ) {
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
    }

    val secondaryActions: @Composable (Modifier) -> Unit = { actionsModifier ->
        Row(
            modifier = actionsModifier.onSizeChanged { secondaryActionsWidth = it.width },
            verticalAlignment = Alignment.Top,
        ) {
            if (!editing) {
                if (allowsAttachments) {
                    Spacer(Modifier.width(6.dp))
                    AttachButton(
                        supportsVision = supportsVision,
                        enabled = !attachmentsBusy,
                        onPickImages = onPickImages,
                        onTakePhoto = onTakePhoto,
                        onPickDocuments = onPickDocuments,
                        onPickFromLibrary = onPickFromLibrary,
                        // R-06：生成中不允许挂载资料，与图片 / 文件一致的禁用口径。
                        libraryEnabled = !isStreaming,
                        modifier = Modifier.graphicsLayer { alpha = buttonOpacity.coerceIn(0f, 1f) },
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
                        modifier = Modifier.graphicsLayer { alpha = buttonOpacity.coerceIn(0f, 1f) },
                    )
                }
                Spacer(Modifier.width(2.dp))
                ContextUsageRing(
                    usage = contextUsage,
                    compacting = isCompacting,
                    onClick = onOpenContextUsage,
                    modifier = Modifier.graphicsLayer { alpha = buttonOpacity.coerceIn(0f, 1f) },
                )
            }
        }
    }

    val primaryAction: @Composable () -> Unit = {
        Row(
            modifier = Modifier.onSizeChanged { primaryActionWidth = it.width },
            verticalAlignment = Alignment.Top,
        ) {
            if (isStreaming) {
                Spacer(Modifier.width(10.dp))
                InkActionButton(
                    isStreaming = true,
                    enabled = true,
                    onClick = onStop,
                    modifier = Modifier.graphicsLayer { alpha = buttonOpacity.coerceIn(0f, 1f) },
                )
            } else if ((value.isNotBlank() || draftAttachments.isNotEmpty()) && !attachmentsBusy) {
                Spacer(Modifier.width(10.dp))
                InkActionButton(
                    isStreaming = false,
                    enabled = online,
                    onClick = onSend,
                    modifier = Modifier.graphicsLayer { alpha = buttonOpacity.coerceIn(0f, 1f) },
                )
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { composerWidth = it.width }
            .padding(top = 2.dp),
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
        if (stackSecondaryActions) {
            secondaryActions(Modifier.align(Alignment.End))
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
        ) {
            NewChatButton(
                onClick = onNewChat,
                modifier = Modifier
                    .onSizeChanged { newChatWidth = it.width }
                    .graphicsLayer { alpha = buttonOpacity.coerceIn(0f, 1f) },
            )
            Spacer(Modifier.width(2.dp))
            textInput(Modifier.weight(1f))
            if (!stackSecondaryActions) {
                secondaryActions(Modifier)
            }
            primaryAction()
        }
    }
}

@Composable
private fun NewChatButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PaperTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .size(36.dp)
            .paperGlass(CircleShape, nested = true)
            .clip(CircleShape)
            .semantics { contentDescription = "新对话" }
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Outlined.AddComment,
            contentDescription = null,
            tint = colors.inkSecondary.copy(alpha = if (pressed) 0.55f else 1f),
            modifier = Modifier.size(17.dp),
        )
    }
}

@Composable
private fun AttachButton(
    supportsVision: Boolean,
    enabled: Boolean,
    onPickImages: () -> Unit,
    onTakePhoto: () -> Unit,
    onPickDocuments: () -> Unit,
    onPickFromLibrary: () -> Unit,
    libraryEnabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = PaperTheme.colors
    var open by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(36.dp)
                .paperGlass(CircleShape, nested = true)
                .clip(CircleShape)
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
            DropdownMenuItem(
                text = {
                    Text(
                        text = "从资料架选择",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (enabled && libraryEnabled) colors.ink else colors.inkTertiary,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        tint = if (enabled && libraryEnabled) {
                            colors.inkSecondary
                        } else {
                            colors.inkTertiary
                        },
                        modifier = Modifier.size(17.dp),
                    )
                },
                enabled = enabled && libraryEnabled,
                onClick = {
                    open = false
                    onPickFromLibrary()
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
    val shadowColor = Color.Black.copy(
        alpha = if (colors.isDark) {
            PaperGlassTokens.ShadowAlphaDark
        } else {
            PaperGlassTokens.ShadowAlphaLight
        },
    )

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .size(36.dp)
            .then(
                if (enabled) {
                    Modifier.shadow(
                        elevation = PaperGlassTokens.ThickShadowElevation,
                        shape = CircleShape,
                        clip = false,
                        ambientColor = shadowColor,
                        spotColor = shadowColor,
                    )
                } else {
                    Modifier
                },
            )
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

