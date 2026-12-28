package app.absentmotion.aiassistant

object GeminiConfig {
    const val DEFAULT_MODEL = "gemini-3.8-flash"
    const val API_BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"
    const val CONNECT_TIMEOUT_MS = 15_000
    const val READ_TIMEOUT_MS = 45_000
    const val MAX_TOOL_ROUNDS = 6

    fun generateContentEndpoint(model: String = DEFAULT_MODEL): String =
        "$API_BASE_URL/${model.trim().ifEmpty { DEFAULT_MODEL }}:generateContent"
}
