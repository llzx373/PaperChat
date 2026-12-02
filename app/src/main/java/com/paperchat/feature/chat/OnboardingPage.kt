package com.paperchat.feature.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.paperchat.ui.theme.PaperTheme

@Composable
fun OnboardingPage(
    hasModel: Boolean,
    onStart: () -> Unit,
    onConfigure: () -> Unit,
) {
    val colors = PaperTheme.colors

    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 30.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "PaperChat",
            style = MaterialTheme.typography.headlineLarge,
            color = colors.ink,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "把 AI 对话放回纸上。",
            style = MaterialTheme.typography.titleMedium,
            color = colors.inkSecondary,
        )

        Spacer(Modifier.height(34.dp))
        IntroPoint(
            title = "AI 会出错",
            body = "生成的回答可能不准确，重要信息请自行核实。",
        )
        Spacer(Modifier.height(20.dp))
        IntroPoint(
            title = "只留在本机",
            body = "会话与设置保存在这台设备上，API Key 使用系统密钥库加密。",
        )
        Spacer(Modifier.height(20.dp))
        IntroPoint(
            title = if (MapCapability.isEnabled) "搜索与地图会联网" else "搜索会联网",
            body = if (MapCapability.isEnabled) {
                "开启搜索后，你的问题会发送给所选的搜索服务商；地图检索会把查询词与地理参照发送给高德。"
            } else {
                "开启搜索后，你的问题会发送给所选的搜索服务商。"
            },
        )

        if (!hasModel) {
            Spacer(Modifier.height(28.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.washSubtle)
                    .clickable(role = Role.Button, onClick = onConfigure)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "尚未配置可用的 AI 服务",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.inkSecondary,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "去配置",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.accent,
                )
            }
        }

        Spacer(Modifier.height(40.dp))
        Text(
            text = "开始使用",
            style = MaterialTheme.typography.titleMedium,
            color = colors.paper,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(50))
                .background(colors.accent)
                .clickable(role = Role.Button, onClick = onStart)
                .padding(vertical = 15.dp),
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = "继续即表示你了解以上说明",
            style = MaterialTheme.typography.bodySmall,
            color = colors.inkTertiary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun IntroPoint(title: String, body: String) {
    val colors = PaperTheme.colors
    Row(verticalAlignment = Alignment.Top) {
        Spacer(
            Modifier
                .padding(top = 7.dp)
                .size(4.dp)
                .background(colors.inkTertiary, CircleShape),
        )
        Spacer(Modifier.width(12.dp))
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.ink,
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.inkSecondary,
                modifier = Modifier.padding(top = 3.dp),
            )
        }
    }
}
