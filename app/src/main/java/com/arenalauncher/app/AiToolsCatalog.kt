package com.arenalauncher.app

object AiToolsCatalog {

    data class AiTool(
        val id: String,
        val name: String,
        val subtitle: String,
        val url: String,
        val hostMatch: String,
        val badge: String,
        val badgeColorHex: String
    )

    val tools: List<AiTool> = listOf(
        AiTool(
            id = "arena",
            name = "Arena.ai",
            subtitle = "Compare AI models",
            url = "https://arena.ai",
            hostMatch = "arena.ai",
            badge = "A",
            badgeColorHex = "#EF4444"
        ),
        AiTool(
            id = "gemini",
            name = "Gemini",
            subtitle = "Google AI",
            url = "https://gemini.google.com",
            hostMatch = "gemini.google.com",
            badge = "G",
            badgeColorHex = "#3B82F6"
        ),
        AiTool(
            id = "aistudio",
            name = "AI Studio",
            subtitle = "Google Studio",
            url = "https://aistudio.google.com",
            hostMatch = "aistudio.google.com",
            badge = "S",
            badgeColorHex = "#6366F1"
        ),
        AiTool(
            id = "chatgpt",
            name = "ChatGPT",
            subtitle = "OpenAI",
            url = "https://chatgpt.com",
            hostMatch = "chatgpt.com",
            badge = "O",
            badgeColorHex = "#10A37F"
        ),
        AiTool(
            id = "claude",
            name = "Claude",
            subtitle = "Anthropic",
            url = "https://claude.ai",
            hostMatch = "claude.ai",
            badge = "C",
            badgeColorHex = "#D97757"
        ),
        AiTool(
            id = "perplexity",
            name = "Perplexity",
            subtitle = "AI Search",
            url = "https://www.perplexity.ai",
            hostMatch = "perplexity.ai",
            badge = "P",
            badgeColorHex = "#20B2AA"
        ),
        AiTool(
            id = "grok",
            name = "Grok",
            subtitle = "xAI",
            url = "https://grok.com",
            hostMatch = "grok.com",
            badge = "X",
            badgeColorHex = "#475569"
        ),
        AiTool(
            id = "deepseek",
            name = "DeepSeek",
            subtitle = "DeepSeek AI",
            url = "https://chat.deepseek.com",
            hostMatch = "deepseek.com",
            badge = "D",
            badgeColorHex = "#4D6BFE"
        ),
        AiTool(
            id = "mistral",
            name = "Le Chat",
            subtitle = "Mistral AI",
            url = "https://chat.mistral.ai",
            hostMatch = "mistral.ai",
            badge = "M",
            badgeColorHex = "#F97316"
        ),
        AiTool(
            id = "poe",
            name = "Poe",
            subtitle = "Multi-bot hub",
            url = "https://poe.com",
            hostMatch = "poe.com",
            badge = "E",
            badgeColorHex = "#8B5CF6"
        )
    )

    fun isArenaUrl(url: String?): Boolean {
        val lower = url?.lowercase().orEmpty()
        return lower.contains("://arena.ai") ||
            lower.contains(".arena.ai") ||
            lower.contains("lmarena.ai")
    }
}
