package app.absentmotion.aiassistant

object GeminiConfig {
    val DEFAULT_MODEL: String get() = AiModelsConfig.GEMINI_FREE_MODELS.first()
    const val CONNECT_TIMEOUT_MS = AiModelsConfig.CONNECT_TIMEOUT_MS
    const val READ_TIMEOUT_MS = AiModelsConfig.READ_TIMEOUT_MS
    const val MAX_TOOL_ROUNDS = AiModelsConfig.MAX_TOOL_ROUNDS

    fun generateContentEndpoint(model: String = DEFAULT_MODEL): String =
        AiModelsConfig.geminiGenerateEndpoint(model)
}
