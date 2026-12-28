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
)

class AiAssistantPrefs(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var floatingEnabled: Boolean
        get() = prefs.getBoolean(KEY_FLOATING, true)
        set(value) { prefs.edit().putBoolean(KEY_FLOATING, value).apply() }

    var bubbleXFraction: Float
        get() = prefs.getFloat(KEY_BUBBLE_X, 0.96f)
        set(value) { prefs.edit().putFloat(KEY_BUBBLE_X, value.coerceIn(0f, 1f)).apply() }

    var bubbleYFraction: Float
        get() = prefs.getFloat(KEY_BUBBLE_Y, 0.62f)
        set(value) { prefs.edit().putFloat(KEY_BUBBLE_Y, value.coerceIn(0.08f, 0.9f)).apply() }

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
                    .put("time", entry.timeLabel),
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
        const val KEY_BUBBLE_X = "bubble_x_frac"
        const val KEY_BUBBLE_Y = "bubble_y_frac"
        const val KEY_HISTORY = "chat_history_json"
        const val MAX_HISTORY = 80
    }
}
