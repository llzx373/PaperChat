package com.paperchat.ui.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.paperchat.data.settings.MotionScale
import com.paperchat.ui.motion.LocalMotionScale
import com.paperchat.ui.theme.PaperTheme

@Composable
fun PaperSectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge,
        color = PaperTheme.colors.ink.copy(alpha = 0.9f),
        modifier = Modifier.padding(bottom = 16.dp),
    )
}

/**
 * 可折叠分区的标题行。
 *
 * 标题样式与 [PaperSectionTitle] 一致，右侧箭头随展开状态旋转 180°；
 * 折叠时内容不参与组合（与 `ModelPricesPage` 的行内手风琴一致，不用 AnimatedVisibility）。
 */
@Composable
fun PaperCollapsibleSection(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = PaperTheme.colors
    val motion = LocalMotionScale.current
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = if (motion <= MotionScale.OFF) {
            snap()
        } else {
            tween((140 * motion).toInt().coerceAtLeast(1))
        },
        label = "sectionChevron",
    )

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .clickable(role = Role.Button, onClick = onToggle)
                .padding(bottom = 16.dp)
                .semantics { contentDescription = title },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = colors.ink.copy(alpha = 0.9f),
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = if (expanded) "收起" else "展开",
                tint = colors.inkTertiary,
                modifier = Modifier
                    .size(20.dp)
                    .graphicsLayer { rotationZ = rotation },
            )
        }
        if (expanded) {
            Column(content = content)
        }
    }
}

@Composable
fun PaperFieldLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = PaperTheme.colors.inkSecondary,
    )
}

@Composable
fun PaperTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String? = null,
    /** 供 TalkBack 朗读的字段名；视觉标签仍由调用方绘制。 */
    label: String? = null,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    singleLine: Boolean = true,
    minLines: Int = 1,
    trailing: (@Composable () -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    modifier: Modifier = Modifier,
    /** 语义测试标记，挂在真正可编辑的输入节点上，而不是外层容器。 */
    testTag: String? = null,
) {
    val colors = PaperTheme.colors

    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .weight(1f)
                    .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
                    .then(
                        if (label != null) {
                            Modifier.semantics { contentDescription = label }
                        } else {
                            Modifier
                        },
                    ),
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.ink),
                cursorBrush = SolidColor(colors.accent),
                singleLine = singleLine,
                minLines = minLines,
                visualTransformation = visualTransformation,
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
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
fun PaperSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    contentDescription: String? = null,
) {
    val colors = PaperTheme.colors
    val offset by animateDpAsState(
        targetValue = if (checked) 18.dp else 0.dp,
        animationSpec = tween(180),
        label = "switchKnob",
    )

    val describedModifier = if (contentDescription != null) {
        Modifier.semantics { this.contentDescription = contentDescription }
    } else {
        Modifier
    }

    Box(
        modifier = describedModifier
            .minimumInteractiveComponentSize()
            .size(width = 42.dp, height = 24.dp)
            .clip(CircleShape)
            .background(if (checked) colors.ink else colors.rule)
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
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
fun PaperChoiceChip(
    label: String,
    selected: Boolean,
    enabled: Boolean = true,
    role: Role = Role.RadioButton,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = PaperTheme.colors
    val shape = RoundedCornerShape(50)
    val motion = LocalMotionScale.current
    val colorSpec = if (motion <= MotionScale.OFF) {
        snap<Color>()
    } else {
        tween<Color>((120 * motion).toInt().coerceAtLeast(1))
    }
    val background by animateColorAsState(
        targetValue = if (selected && enabled) colors.accent else Color.Transparent,
        animationSpec = colorSpec,
        label = "chipBackground",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) colors.accent else colors.rule,
        animationSpec = colorSpec,
        label = "chipBorder",
    )
    val textColor by animateColorAsState(
        targetValue = when {
            selected && enabled -> colors.paper
            selected -> colors.accent
            !enabled -> colors.inkTertiary
            else -> colors.inkSecondary
        },
        animationSpec = colorSpec,
        label = "chipText",
    )
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = textColor,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(shape)
            .background(background)
            .border(1.dp, borderColor, shape)
            .then(
                if (role == Role.Checkbox) {
                    Modifier.toggleable(
                        value = selected,
                        enabled = enabled,
                        role = role,
                        onValueChange = { onClick() },
                    )
                } else {
                    Modifier.selectable(
                        selected = selected,
                        enabled = enabled,
                        role = role,
                        onClick = onClick,
                    )
                },
            )
            .padding(horizontal = 13.dp, vertical = 7.dp),
    )
}
