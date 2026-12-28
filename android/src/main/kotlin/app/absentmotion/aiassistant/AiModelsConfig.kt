package app.absentmotion.aiassistant

enum class AiProviderKind(val id: String, val label: String) {
    GEMINI("gemini", "Gemini"),
    OPENAI("openai", "GPT"),
    CLAUDE("claude", "Claude"),
    CUSTOM("custom", "Custom API");

    companion object {
        fun fromId(id: String?): AiProviderKind =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: GEMINI
    }
}

object AiModelsConfig {
    const val GEMINI_API_BASE = "https://generativelanguage.googleapis.com/v1beta/models"
    const val GEMINI_TTS_MODEL = "gemini-3.8-flash-lite-tts"
    const val OPENAI_CHAT_ENDPOINT = "https://api.openai.com/v1/chat/completions"
    const val OPENAI_MODELS_ENDPOINT = "https://api.openai.com/v1/models"
    const val CLAUDE_MESSAGES_ENDPOINT = "https://api.anthropic.com/v1/messages"
    const val CLAUDE_API_VERSION = "2023-06-01"

    const val CONNECT_TIMEOUT_MS = 15_000
    const val READ_TIMEOUT_MS = 45_000
    const val MAX_TOOL_ROUNDS = 6
    const val MAX_KEY_SLOTS = 3

    val GEMINI_FREE_MODELS = listOf(
        "gemini-3.5-flash-lite",
        "gemini-3.8-flash",
        "gemini-3.6-flash",
    )

    val OPENAI_ECONOMY_MODELS = listOf(
        "gpt-5-mini",
        "gpt-4.1-mini",
    )

    val CLAUDE_ECONOMY_MODELS = listOf(
        "claude-haiku-5-5",
        "claude-haiku-4-5",
    )

    val NATURAL_VOICES = listOf(
        "Kore",
        "Aoede",
        "Puck",
        "Charon",
        "Zephyr",
    )

    fun geminiGenerateEndpoint(model: String): String =
        "$GEMINI_API_BASE/${model.trim().ifEmpty { GEMINI_FREE_MODELS.first() }}:generateContent"

    fun defaultModelsFor(provider: AiProviderKind): List<String> = when (provider) {
        AiProviderKind.GEMINI -> GEMINI_FREE_MODELS
        AiProviderKind.OPENAI -> OPENAI_ECONOMY_MODELS
        AiProviderKind.CLAUDE -> CLAUDE_ECONOMY_MODELS
        AiProviderKind.CUSTOM -> emptyList()
    }
}
