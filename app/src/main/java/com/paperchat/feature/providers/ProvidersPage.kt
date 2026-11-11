package com.paperchat.feature.providers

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
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.paperchat.feature.chat.PaperIcon
import com.paperchat.feature.chat.PaperTopBar
import com.paperchat.network.NetworkSecurity
import com.paperchat.network.ProviderProtocol
import com.paperchat.ui.theme.PaperTheme

@Composable
fun ProvidersPage(
    cards: List<ProviderCard>,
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
                    text = "服务商",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                )
            },
            end = {
                PaperIcon(
                    icon = Icons.Rounded.Add,
                    contentDescription = "新增供应商",
                    onClick = onAdd,
                )
            },
        )

        if (cards.isEmpty()) {
            Text(
                text = "还没有供应商",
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
                items(cards, key = { it.provider.id }) { card ->
                    ProviderCardRow(card = card, onClick = { onOpen(card.provider.id) })
                }
            }
        }

        Spacer(Modifier.navigationBarsPadding())
    }
}

@Composable
private fun ProviderCardRow(
    card: ProviderCard,
    onClick: () -> Unit,
) {
    val colors = PaperTheme.colors
    val provider = card.provider
    val protocol = ProviderProtocol.fromId(provider.protocol)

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
                    text = provider.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                )
                if (provider.isLocked) {
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = "不可删除",
                        tint = colors.inkTertiary,
                        modifier = Modifier.size(13.dp),
                    )
                }
                if (provider.isDefault) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "默认",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(colors.accent.copy(alpha = 0.1f))
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
                if (!provider.enabled) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "已停用",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.inkTertiary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(colors.inkTertiary.copy(alpha = 0.08f))
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
                if (
                    NetworkSecurity.isInsecureConnection(
                        provider.baseUrl,
                        provider.allowCleartext,
                        provider.allowInsecureTls,
                    )
                ) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "非安全连接",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.accentWarm,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(colors.accentWarm.copy(alpha = 0.1f))
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
            }
            Spacer(Modifier.height(3.dp))
            Text(
                text = "${protocol.label} · ${card.totalModels} 个模型 · ${card.enabledModels} 个启用",
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkTertiary,
            )
            if (provider.lastTestOk != null) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = if (provider.lastTestOk == true) "连接正常" else "连接失败",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (provider.lastTestOk == true) colors.success else colors.danger,
                )
            }
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = colors.inkTertiary,
            modifier = Modifier.size(18.dp),
        )
    }
}
