package com.paperchat.feature.experts

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.paperchat.data.ExpertEntity
import com.paperchat.data.ExpertRule
import com.paperchat.feature.chat.PaperIcon
import com.paperchat.feature.chat.PaperTopBar
import com.paperchat.ui.theme.PaperTheme

@Composable
fun ExpertsPage(
    experts: List<ExpertEntity>,
    defaultExpertId: String?,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onOpen: (String) -> Unit,
) {
    val colors = PaperTheme.colors

    Column(Modifier.fillMaxSize()) {
        PaperTopBar(
            start = {
                PaperIcon(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回",
                    onClick = onBack,
                )
            },
            center = {
                Text(
                    text = "专家",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                )
            },
            end = {
                PaperIcon(
                    icon = Icons.Rounded.Add,
                    contentDescription = "新增专家",
                    onClick = onAdd,
                )
            },
        )

        if (experts.isEmpty()) {
            Text(
                text = "还没有专家",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.inkTertiary,
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 28.dp),
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(start = 22.dp, end = 22.dp, top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(experts, key = { it.id }) { expert ->
                    ExpertCardRow(
                        expert = expert,
                        isDefault = expert.id == defaultExpertId,
                        onClick = { onOpen(expert.id) },
                    )
                }
            }
        }

        Spacer(Modifier.navigationBarsPadding())
    }
}

@Composable
private fun ExpertCardRow(
    expert: ExpertEntity,
    isDefault: Boolean,
    onClick: () -> Unit,
) {
    val colors = PaperTheme.colors

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.wash.copy(alpha = 0.55f))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = expert.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                )
                if (isDefault) {
                    Spacer(Modifier.width(8.dp))
                    Badge(text = "默认", color = colors.accent)
                }
                if (expert.builtIn) {
                    Spacer(Modifier.width(8.dp))
                    Badge(text = "内置", color = colors.inkTertiary)
                }
            }
            if (expert.description.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = expert.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkSecondary,
                    maxLines = 2,
                )
            }
            Spacer(Modifier.height(3.dp))
            Text(
                text = rulesSummary(expert.rules),
                style = MaterialTheme.typography.labelMedium,
                color = colors.inkTertiary,
            )
        }
        Spacer(Modifier.width(10.dp))
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = colors.inkTertiary,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun Badge(text: String, color: androidx.compose.ui.graphics.Color) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = color,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.1f))
            .padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

private fun rulesSummary(rules: String): String {
    val labels = ExpertRule.all.mapNotNull { rule ->
        if (!ExpertRule.isEnabled(rules, rule)) return@mapNotNull null
        when (rule) {
            ExpertRule.FORMAT -> "排版"
            ExpertRule.ACCURACY -> "事实"
            ExpertRule.ATTACHMENTS -> "附件"
            else -> "搜索"
        }
    }
    return if (labels.isEmpty()) "仅专家提示词" else labels.joinToString(" · ")
}
