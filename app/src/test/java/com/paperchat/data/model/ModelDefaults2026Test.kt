package com.paperchat.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelDefaults2026Test {

    @Test
    fun resolvesDeepSeekV4Flash() {
        val defaults = ModelDefaults2026.resolve("deepseek-ai/DeepSeek-V4.1-Flash")

        assertTrue(defaults.curated)
        assertEquals(1_048_576, defaults.contextWindow)
        assertEquals(65_536, defaults.maxOutputTokens)
        assertTrue(defaults.supportsVision)
        assertTrue(defaults.supportsTools)
        assertTrue(defaults.supportsReasoning)
    }

    @Test
    fun resolvesQwen35() {
        val defaults = ModelDefaults2026.resolve("Qwen/Qwen3.5-27B")

        assertTrue(defaults.curated)
        assertEquals(262_144, defaults.contextWindow)
        assertEquals(32_768, defaults.maxOutputTokens)
        assertTrue(defaults.supportsReasoning)
    }

    @Test
    fun unknownModelUsesGenericDefaults() {
        val defaults = ModelDefaults2026.resolve("SomeOrg/Mystery-Chat-7B")

        assertFalse(defaults.curated)
        assertEquals(128_000, defaults.contextWindow)
        assertEquals(8_192, defaults.maxOutputTokens)
        assertTrue(defaults.supportsTools)
        assertFalse(defaults.supportsVision)
    }

    @Test
    fun filtersNonChatModels() {
        assertFalse(ModelDefaults2026.isChatModel("BAAI/bge-m3"))
        assertFalse(ModelDefaults2026.isChatModel("Qwen/Qwen3-Embedding-8B"))
        assertFalse(ModelDefaults2026.isChatModel("Qwen/Qwen3-Reranker-4B"))
        assertFalse(ModelDefaults2026.isChatModel("OpenMOSS-Team/MOSS-Image"))
        assertFalse(ModelDefaults2026.isChatModel("FunAudioLLM/CosyVoice2-0.5B"))
        assertFalse(ModelDefaults2026.isChatModel("Qwen/Qwen3-ASR-1.7B"))
        assertTrue(ModelDefaults2026.isChatModel("deepseek-ai/DeepSeek-V4-Flash"))
        assertTrue(ModelDefaults2026.isChatModel("Qwen/Qwen3.5-27B"))
        assertTrue(ModelDefaults2026.isChatModel("Pro/moonshotai/Kimi-K2.6"))
    }

    @Test
    fun displayNameFallsBackToLastSegment() {
        assertEquals("Qwen3.5-27B", ModelDefaults2026.displayName("Qwen/Qwen3.5-27B"))
        assertEquals("DeepSeek V4 Flash", ModelDefaults2026.displayName("deepseek-ai/DeepSeek-V4-Flash"))
    }
}
