package com.paperchat.feature.chat

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.paperchat.data.ModelEntity
import com.paperchat.data.ProviderEntity
import com.paperchat.data.settings.MotionScale
import com.paperchat.data.settings.PageTransitionStyle
import com.paperchat.ui.theme.PaperTheme

/**
 * 设置 → AI 服务 →「生成参数」二级页。
 *
 * 从设置页拆出：7 个数值输入是整页最重的输入块，单独成页后设置页主列表只剩入口行。
 * 编辑仍沿用 [GenerationParamsEditor] 自己的「保存参数」按钮，点按钮才落库。
 */
@Composable
fun GenerationParamsPage(
    initial: ChatSettings,
    activeProvider: ProviderEntity?,
    activeModel: ModelEntity?,
    onBack: () -> Unit,
    onSave: (ChatSettings) -> Unit,
) {
    val colors = PaperTheme.colors
    // 与设置页一致：动效两项强制为 REDUCED + PAGE_COVER，整份写回时不放开。
    val simplified = remember(initial) {
        initial.copy(
            motionScale = MotionScale.REDUCED,
            pageTransitionStyle = PageTransitionStyle.PAGE_COVER,
        )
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
            center = {
                Text(
                    text = "生成参数",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                )
            },
            end = {},
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(top = 10.dp, bottom = 30.dp),
        ) {
            Text(
                text = "留空表示跟随上层或模型默认值。只影响之后发出的请求，进行中的回复不变。",
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkTertiary,
                modifier = Modifier.padding(bottom = 16.dp),
            )

            GenerationParamsEditor(
                initial = simplified.generation,
                protocol = activeProvider?.protocol,
                autoSaveOnDispose = true,
                modelSupportsReasoning = activeModel?.supportsReasoning == true,
                onSave = { overrides -> onSave(simplified.copy(generation = overrides)) },
            )
        }
    }
}
