package com.paperchat.ui.component

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ModelBrandTest {

    @Test
    fun detectsBrandFromModelNameOrApiName() {
        assertThat(modelBrandOf(null, "DeepSeek Flash", "deepseek-chat"))
            .isEqualTo(ModelBrand.DEEPSEEK)
        assertThat(modelBrandOf(null, "GPT-4o", "gpt-4o"))
            .isEqualTo(ModelBrand.OPENAI)
        assertThat(modelBrandOf(null, "Claude Sonnet", "claude-sonnet-4"))
            .isEqualTo(ModelBrand.ANTHROPIC)
        assertThat(modelBrandOf(null, "Gemini 2.5 Pro", "gemini-2.5-pro"))
            .isEqualTo(ModelBrand.GEMINI)
        assertThat(modelBrandOf(null, "Gemma 3", "gemma-3-27b"))
            .isEqualTo(ModelBrand.GEMMA)
        assertThat(modelBrandOf(null, "Qwen3 32B", "Qwen/Qwen3-32B"))
            .isEqualTo(ModelBrand.QWEN)
        assertThat(modelBrandOf(null, "Kimi K2", "kimi-k2"))
            .isEqualTo(ModelBrand.KIMI)
        assertThat(modelBrandOf(null, "GLM 4.5", "glm-4.5"))
            .isEqualTo(ModelBrand.ZHIPU)
        assertThat(modelBrandOf(null, "Grok 4", "grok-4"))
            .isEqualTo(ModelBrand.GROK)
        assertThat(modelBrandOf(null, "Llama 3.3", "llama-3.3-70b"))
            .isEqualTo(ModelBrand.META)
        assertThat(modelBrandOf(null, "Mistral Large", "mistral-large"))
            .isEqualTo(ModelBrand.MISTRAL)
        assertThat(modelBrandOf(null, "豆包 Seed", "doubao-seed-1.6"))
            .isEqualTo(ModelBrand.DOUBAO)
        assertThat(modelBrandOf(null, "MiniMax M2", "MiniMax-M2"))
            .isEqualTo(ModelBrand.MINIMAX)
        assertThat(modelBrandOf(null, "混元 T1", "hunyuan-t1"))
            .isEqualTo(ModelBrand.HUNYUAN)
        assertThat(modelBrandOf(null, "Yi Large", "yi-large"))
            .isEqualTo(ModelBrand.YI)
        assertThat(modelBrandOf(null, "Baichuan 4", "baichuan4"))
            .isEqualTo(ModelBrand.BAICHUAN)
        assertThat(modelBrandOf(null, "Command R+", "command-r-plus"))
            .isEqualTo(ModelBrand.COHERE)
    }

    @Test
    fun modelBrandWinsOverProviderName() {
        assertThat(
            modelBrandOf(
                providerName = "SiliconFlow",
                modelName = "DeepSeek V3",
                apiName = "deepseek-ai/DeepSeek-V3",
            ),
        ).isEqualTo(ModelBrand.DEEPSEEK)
    }

    @Test
    fun fallsBackToProviderBrand() {
        assertThat(modelBrandOf("Moonshot AI", "custom-model", "custom-model"))
            .isEqualTo(ModelBrand.KIMI)
        assertThat(modelBrandOf("Ollama", "phi4", "phi4"))
            .isEqualTo(ModelBrand.OLLAMA)
    }

    @Test
    fun unrecognizedModelHasNoBrand() {
        assertThat(modelBrandOf("SiliconFlow", "my-private-model", "my-private-model"))
            .isEqualTo(ModelBrand.UNKNOWN)
    }

    @Test
    fun badgeLabelUsesFirstLetterOrHanCharacter() {
        assertThat(modelBadgeLabel("Qwen3", null)).isEqualTo("Q")
        assertThat(modelBadgeLabel("智谱 GLM", null)).isEqualTo("智")
        assertThat(modelBadgeLabel(null, " deepseek-chat")).isEqualTo("D")
        assertThat(modelBadgeLabel(null, null)).isEmpty()
    }
}
