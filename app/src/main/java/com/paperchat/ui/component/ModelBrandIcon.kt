// Brand marks adapted from @lobehub/icons (MIT License, Copyright 2023 LobeHub);
// all trademarks belong to their respective owners.

package com.paperchat.ui.component

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.sp
import com.paperchat.R

@Composable
fun ModelBrandIcon(
    brand: ModelBrand,
    label: String,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    val iconRes = brand.iconRes()
    if (iconRes != null) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = tint,
            modifier = modifier,
        )
        return
    }

    val initial = label.firstOrNull { it.isLetterOrDigit() }
    if (initial == null) {
        Icon(
            imageVector = Icons.Rounded.Memory,
            contentDescription = null,
            tint = tint,
            modifier = modifier,
        )
        return
    }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Text(
            text = initial.uppercaseChar().toString(),
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp / LocalDensity.current.fontScale,
            ),
            color = tint,
            maxLines = 1,
        )
    }
}

@DrawableRes
private fun ModelBrand.iconRes(): Int? = when (this) {
    ModelBrand.DEEPSEEK -> R.drawable.ic_model_deepseek
    ModelBrand.OPENAI -> R.drawable.ic_model_openai
    ModelBrand.ANTHROPIC -> R.drawable.ic_model_anthropic
    ModelBrand.GEMINI -> R.drawable.ic_model_gemini
    ModelBrand.GEMMA -> R.drawable.ic_model_gemma
    ModelBrand.QWEN -> R.drawable.ic_model_qwen
    ModelBrand.KIMI -> R.drawable.ic_model_kimi
    ModelBrand.ZHIPU -> R.drawable.ic_model_zhipu
    ModelBrand.GROK -> R.drawable.ic_model_grok
    ModelBrand.META -> R.drawable.ic_model_meta
    ModelBrand.MISTRAL -> R.drawable.ic_model_mistral
    ModelBrand.DOUBAO -> R.drawable.ic_model_doubao
    ModelBrand.MINIMAX -> R.drawable.ic_model_minimax
    ModelBrand.HUNYUAN -> R.drawable.ic_model_hunyuan
    ModelBrand.YI -> R.drawable.ic_model_yi
    ModelBrand.BAICHUAN -> R.drawable.ic_model_baichuan
    ModelBrand.COHERE -> R.drawable.ic_model_cohere
    ModelBrand.OLLAMA -> R.drawable.ic_model_ollama
    ModelBrand.UNKNOWN -> null
}
