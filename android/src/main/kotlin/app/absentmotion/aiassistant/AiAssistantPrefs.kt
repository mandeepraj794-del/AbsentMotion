package app.absentmotion.aiassistant

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class AiChatEntry(
    val text: String,
    val isUser: Boolean,
    val isError: Boolean = false,
    val isToolLog: Boolean = false,
    val timeLabel: String = "",
    val attachmentLabel: String = "",
)

class AiAssistantPrefs(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var floatingEnabled: Boolean
        get() = prefs.getBoolean(KEY_FLOATING, true)
        set(value) { prefs.edit().putBoolean(KEY_FLOATING, value).apply() }

    var selectedProvider: AiProviderKind
        get() = AiProviderKind.fromId(prefs.getString(KEY_PROVIDER, AiProviderKind.GEMINI.id))
        set(value) { prefs.edit().putString(KEY_PROVIDER, value.id).apply() }

    var autoFreeModel: Boolean
        get() = prefs.getBoolean(KEY_AUTO_FREE, true)
        set(value) { prefs.edit().putBoolean(KEY_AUTO_FREE, value).apply() }

    var useAccountDefault: Boolean
        get() = prefs.getBoolean(KEY_ACCOUNT_DEFAULT, true)
        set(value) { prefs.edit().putBoolean(KEY_ACCOUNT_DEFAULT, value).apply() }

    var customEndpoint: String
        get() = prefs.getString(KEY_CUSTOM_ENDPOINT, "").orEmpty()
        set(value) { prefs.edit().putString(KEY_CUSTOM_ENDPOINT, value.trim()).apply() }

    var voiceRepliesEnabled: Boolean
        get() = prefs.getBoolean(KEY_VOICE_REPLIES, true)
        set(value) { prefs.edit().putBoolean(KEY_VOICE_REPLIES, value).apply() }

    var useGeminiNeuralVoice: Boolean
        get() = prefs.getBoolean(KEY_GEMINI_VOICE, true)
        set(value) { prefs.edit().putBoolean(KEY_GEMINI_VOICE, value).apply() }

    var voiceName: String
        get() = prefs.getString(KEY_VOICE_NAME, AiModelsConfig.NATURAL_VOICES.first()).orEmpty()
            .ifBlank { AiModelsConfig.NATURAL_VOICES.first() }
        set(value) { prefs.edit().putString(KEY_VOICE_NAME, value.trim()).apply() }

    var bubbleXFraction: Float
        get() = prefs.getFloat(KEY_BUBBLE_X, 0.96f)
        set(value) { prefs.edit().putFloat(KEY_BUBBLE_X, value.coerceIn(0f, 1f)).apply() }

    var bubbleYFraction: Float
        get() = prefs.getFloat(KEY_BUBBLE_Y, 0.62f)
        set(value) { prefs.edit().putFloat(KEY_BUBBLE_Y, value.coerceIn(0.08f, 0.9f)).apply() }

    fun manualModel(provider: AiProviderKind): String =
        prefs.getString("model_${provider.id}", "").orEmpty()

    fun setManualModel(provider: AiProviderKind, model: String) {
        prefs.edit().putString("model_${provider.id}", model.trim()).apply()
    }

    fun detectedFreeModel(provider: AiProviderKind): String =
        prefs.getString("detected_model_${provider.id}", "").orEmpty()

    fun setDetectedFreeModel(provider: AiProviderKind, model: String) {
        prefs.edit().putString("detected_model_${provider.id}", model.trim()).apply()
    }

    fun fetchedModels(provider: AiProviderKind): List<String> {
        val raw = prefs.getString("fetched_models_${provider.id}", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }
        }.getOrDefault(emptyList())
    }

    fun setFetchedModels(provider: AiProviderKind, models: List<String>) {
        val arr = JSONArray()
        models.distinct().filter { it.isNotBlank() }.forEach { arr.put(it) }
        prefs.edit().putString("fetched_models_${provider.id}", arr.toString()).apply()
    }

    fun loadHistory(): List<AiChatEntry> {
        val raw = prefs.getString(KEY_HISTORY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(
                        AiChatEntry(
                            text = obj.optString("text", ""),
                            isUser = obj.optBoolean("isUser", false),
                            isError = obj.optBoolean("isError", false),
                            isToolLog = obj.optBoolean("isToolLog", false),
                            timeLabel = obj.optString("time", ""),
                            attachmentLabel = obj.optString("attachment", ""),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveHistory(entries: List<AiChatEntry>) {
        val trimmed = if (entries.size > MAX_HISTORY) entries.takeLast(MAX_HISTORY) else entries
        val arr = JSONArray()
        trimmed.forEach { entry ->
            arr.put(
                JSONObject()
                    .put("text", entry.text)
                    .put("isUser", entry.isUser)
                    .put("isError", entry.isError)
                    .put("isToolLog", entry.isToolLog)
                    .put("time", entry.timeLabel)
                    .put("attachment", entry.attachmentLabel),
            )
        }
        prefs.edit().putString(KEY_HISTORY, arr.toString()).apply()
    }

    fun clearHistory() {
        prefs.edit().remove(KEY_HISTORY).apply()
    }

    private companion object {
        const val PREFS_NAME = "am_ai_assistant_prefs"
        const val KEY_FLOATING = "floating_enabled"
        const val KEY_PROVIDER = "selected_provider"
        const val KEY_AUTO_FREE = "auto_free_model"
        const val KEY_ACCOUNT_DEFAULT = "use_account_default"
        const val KEY_CUSTOM_ENDPOINT = "custom_endpoint"
        const val KEY_VOICE_REPLIES = "voice_replies_enabled"
        const val KEY_GEMINI_VOICE = "use_gemini_neural_voice"
        const val KEY_VOICE_NAME = "voice_name"
        const val KEY_BUBBLE_X = "bubble_x_frac"
        const val KEY_BUBBLE_Y = "bubble_y_frac"
        const val KEY_HISTORY = "chat_history_json"
        const val MAX_HISTORY = 80
    }
}
