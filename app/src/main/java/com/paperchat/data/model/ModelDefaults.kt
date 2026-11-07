package com.paperchat.data.model

data class ModelDefaults(
    val displayName: String? = null,
    val contextWindow: Int = 128_000,
    val maxOutputTokens: Int = 8_192,
    val supportsVision: Boolean = false,
    val supportsTools: Boolean = true,
    val supportsStreaming: Boolean = true,
    val supportsReasoning: Boolean = false,
    val curated: Boolean = false,
)

object ModelDefaults2026 {
    private data class Rule(
        val regex: Regex,
        val defaults: ModelDefaults,
    )

    private val rules = listOf(
        rule(
            "deepseek.*v4\\.1.*flash",
            ModelDefaults(
                displayName = "DeepSeek V4.1 Flash",
                contextWindow = 1_048_576,
                maxOutputTokens = 65_536,
                supportsVision = true,
                supportsReasoning = true,
                curated = true,
            ),
        ),
        rule(
            "deepseek.*v4.*flash",
            ModelDefaults(
                displayName = "DeepSeek V4 Flash",
                contextWindow = 1_048_576,
                maxOutputTokens = 65_536,
                supportsVision = true,
                supportsReasoning = true,
                curated = true,
            ),
        ),
        rule(
            "deepseek.*v4.*pro",
            ModelDefaults(
                displayName = "DeepSeek V4 Pro",
                contextWindow = 1_048_576,
                maxOutputTokens = 65_536,
                supportsReasoning = true,
                curated = true,
            ),
        ),
        rule(
            "deepseek.*flash",
            ModelDefaults(
                displayName = "DeepSeek Flash",
                contextWindow = 1_048_576,
                maxOutputTokens = 65_536,
                supportsVision = true,
                supportsReasoning = true,
                curated = true,
            ),
        ),
        rule(
            "deepseek.*v4",
            ModelDefaults(
                displayName = "DeepSeek V4",
                contextWindow = 1_048_576,
                maxOutputTokens = 65_536,
                supportsReasoning = true,
                curated = true,
            ),
        ),
        rule(
            "qwen3\\.8",
            ModelDefaults(
                contextWindow = 262_144,
                maxOutputTokens = 32_768,
                supportsReasoning = true,
                curated = true,
            ),
        ),
        rule(
            "qwen3\\.6",
            ModelDefaults(
                contextWindow = 262_144,
                maxOutputTokens = 32_768,
                supportsReasoning = true,
                curated = true,
            ),
        ),
        rule(
            "qwen3\\.5",
            ModelDefaults(
                contextWindow = 262_144,
                maxOutputTokens = 32_768,
                supportsReasoning = true,
                curated = true,
            ),
        ),
        rule(
            "glm-?5\\.3",
            ModelDefaults(
                contextWindow = 204_800,
                maxOutputTokens = 32_768,
                supportsReasoning = true,
                curated = true,
            ),
        ),
        rule(
            "glm-?5\\.2",
            ModelDefaults(
                contextWindow = 204_800,
                maxOutputTokens = 32_768,
                supportsReasoning = true,
                curated = true,
            ),
        ),
        rule(
            "glm-?5\\.1",
            ModelDefaults(
                contextWindow = 204_800,
                maxOutputTokens = 32_768,
                supportsReasoning = true,
                curated = true,
            ),
        ),
        rule(
            "kimi-k2\\.7",
            ModelDefaults(
                contextWindow = 262_144,
                maxOutputTokens = 32_768,
                supportsReasoning = true,
                curated = true,
            ),
        ),
        rule(
            "kimi-k2\\.6",
            ModelDefaults(
                contextWindow = 262_144,
                maxOutputTokens = 32_768,
                supportsReasoning = true,
                curated = true,
            ),
        ),
        rule(
            "longcat-2\\.0",
            ModelDefaults(
                contextWindow = 131_072,
                maxOutputTokens = 32_768,
                supportsReasoning = true,
                curated = true,
            ),
        ),
        rule(
            "step-3\\.5",
            ModelDefaults(
                contextWindow = 262_144,
                maxOutputTokens = 32_768,
                supportsReasoning = true,
                curated = true,
            ),
        ),
        rule(
            "hy4",
            ModelDefaults(
                contextWindow = 262_144,
                maxOutputTokens = 32_768,
                supportsVision = true,
                supportsReasoning = true,
                curated = true,
            ),
        ),
        rule(
            "xing4\\.0",
            ModelDefaults(
                contextWindow = 131_072,
                maxOutputTokens = 32_768,
                supportsReasoning = true,
                curated = true,
            ),
        ),
        rule(
            "gpt-6",
            ModelDefaults(
                displayName = "GPT-6",
                contextWindow = 1_048_576,
                maxOutputTokens = 128_000,
                supportsVision = true,
                supportsReasoning = true,
                curated = true,
            ),
        ),
        rule(
            "claude-5",
            ModelDefaults(
                displayName = "Claude 5",
                contextWindow = 1_000_000,
                maxOutputTokens = 64_000,
                supportsVision = true,
                supportsReasoning = true,
                curated = true,
            ),
        ),
    )

    private val nonChatKeywords = listOf(
        "embedding",
        "-embed",
        "bge-",
        "gte-",
        "jina-embed",
        "reranker",
        "rerank",
        "image",
        "flux",
        "kolors",
        "stable-diffusion",
        "z-image",
        "wan2",
        "t2v",
        "i2v",
        "v2v",
        "asr",
        "tts",
        "ttsd",
        "speech",
        "cosyvoice",
        "sensevoice",
        "whisper",
        "diarize",
        "gsr",
        "ocr",
        "captioner",
        "moss-image",
    )

    fun resolve(apiName: String): ModelDefaults {
        rules.firstOrNull { it.regex.containsMatchIn(apiName) }?.let { return it.defaults }

        val lower = apiName.lowercase()
        return ModelDefaults(
            contextWindow = 128_000,
            maxOutputTokens = 8_192,
            supportsVision = lower.contains("vl") || lower.contains("vision") || lower.contains("omni"),
            supportsTools = true,
            supportsReasoning = lower.contains("thinking") || lower.contains("reason") ||
                lower.contains("r1") || lower.contains("k2"),
        )
    }

    fun isChatModel(apiName: String): Boolean {
        val lower = apiName.lowercase()
        return nonChatKeywords.none { lower.contains(it) }
    }

    fun displayName(apiName: String): String =
        resolve(apiName).displayName ?: apiName.substringAfterLast('/')

    private fun rule(pattern: String, defaults: ModelDefaults) = Rule(
        regex = Regex(pattern, RegexOption.IGNORE_CASE),
        defaults = defaults,
    )
}
