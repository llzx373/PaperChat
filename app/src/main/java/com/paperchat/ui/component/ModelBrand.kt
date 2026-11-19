package com.paperchat.ui.component

enum class ModelBrand {
    DEEPSEEK,
    OPENAI,
    ANTHROPIC,
    GEMINI,
    GEMMA,
    QWEN,
    KIMI,
    ZHIPU,
    GROK,
    META,
    MISTRAL,
    DOUBAO,
    MINIMAX,
    HUNYUAN,
    YI,
    BAICHUAN,
    COHERE,
    OLLAMA,
    UNKNOWN,
}

fun modelBrandOf(
    providerName: String?,
    modelName: String?,
    apiName: String?,
): ModelBrand {
    val modelKey = brandKey("${apiName.orEmpty()} ${modelName.orEmpty()}")
    detectModelBrand(modelKey)?.let { return it }
    return detectModelBrand(brandKey(providerName.orEmpty())) ?: ModelBrand.UNKNOWN
}

fun modelBadgeLabel(modelName: String?, apiName: String?): String =
    (modelName.orEmpty() + apiName.orEmpty())
        .firstOrNull { it.isLetterOrDigit() }
        ?.uppercaseChar()
        ?.toString()
        .orEmpty()

private fun brandKey(value: String): String =
    value.lowercase().filter { it.isLetterOrDigit() }

private fun detectModelBrand(key: String): ModelBrand? {
    if (key.isBlank()) return null
    return when {
        key.contains("deepseek") -> ModelBrand.DEEPSEEK
        key.contains("claude") || key.contains("anthropic") -> ModelBrand.ANTHROPIC
        key.contains("gemini") -> ModelBrand.GEMINI
        key.contains("gemma") -> ModelBrand.GEMMA
        key.contains("qwen") || key.contains("tongyi") ||
            key.contains("通义") || key.contains("千问") -> ModelBrand.QWEN
        key.contains("kimi") || key.contains("moonshot") ||
            key.contains("月之暗面") -> ModelBrand.KIMI
        key.contains("glm") || key.contains("zhipu") ||
            key.contains("chatglm") || key.contains("智谱") -> ModelBrand.ZHIPU
        key.contains("grok") || key.contains("xai") -> ModelBrand.GROK
        key.contains("mistral") || key.contains("mixtral") ||
            key.contains("codestral") -> ModelBrand.MISTRAL
        key.contains("ollama") || key.contains("lmstudio") -> ModelBrand.OLLAMA
        key.contains("llama") || key.contains("meta") -> ModelBrand.META
        key.contains("doubao") || key.contains("豆包") -> ModelBrand.DOUBAO
        key.contains("minimax") || key.contains("abab") ||
            key.contains("hailuo") || key.contains("海螺") -> ModelBrand.MINIMAX
        key.contains("hunyuan") || key.contains("混元") -> ModelBrand.HUNYUAN
        key.contains("baichuan") || key.contains("百川") -> ModelBrand.BAICHUAN
        key.startsWith("yi") ||
            key.contains("01ai") || key.contains("零一") -> ModelBrand.YI
        key.contains("cohere") || key.contains("command") -> ModelBrand.COHERE
        key.contains("openai") || key.contains("chatgpt") || key.contains("gpt") ||
            key.startsWith("o1") || key.startsWith("o3") || key.startsWith("o4") -> ModelBrand.OPENAI
        else -> null
    }
}
