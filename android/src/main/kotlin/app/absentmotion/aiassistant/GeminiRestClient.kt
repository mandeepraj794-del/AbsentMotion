package app.absentmotion.aiassistant

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URI

data class ToolFunctionDeclaration(
    val name: String,
    val description: String,
    val parametersJson: JSONObject,
)

data class GeminiFunctionCall(
    val name: String,
    val args: Map<String, String>,
)

data class GeminiTurnResult(
    val text: String,
    val functionCalls: List<GeminiFunctionCall>,
    val rawModelContent: JSONObject,
)

class GeminiRestClient(
    private val apiKey: String,
    private val model: String = GeminiConfig.DEFAULT_MODEL,
) {
    fun testConnection(): Result<String> {
        if (apiKey.trim().isEmpty()) {
            return Result.failure(IllegalArgumentException("Please enter your Gemini API key first."))
        }
        val contents = JSONArray().put(
            JSONObject()
                .put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", "Reply with only: OK"))),
        )
        return generateContent(
            contents = contents,
            systemInstruction = "You are a connectivity check. Reply only with OK.",
            tools = emptyList(),
        ).map { it.text.ifBlank { "OK" } }
    }

    fun generateContent(
        contents: JSONArray,
        systemInstruction: String,
        tools: List<ToolFunctionDeclaration>,
    ): Result<GeminiTurnResult> {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isEmpty()) {
            return Result.failure(
                IllegalArgumentException("Missing Gemini API key. Open AI Settings and add your key."),
            )
        }
        return runCatching {
            val body = JSONObject().apply {
                if (systemInstruction.isNotBlank()) {
                    put(
                        "systemInstruction",
                        JSONObject().put(
                            "parts",
                            JSONArray().put(JSONObject().put("text", systemInstruction)),
                        ),
                    )
                }
                put("contents", contents)
                if (tools.isNotEmpty()) {
                    val declarations = JSONArray()
                    tools.forEach { decl ->
                        declarations.put(
                            JSONObject()
                                .put("name", decl.name)
                                .put("description", decl.description)
                                .put("parameters", decl.parametersJson),
                        )
                    }
                    put("tools", JSONArray().put(JSONObject().put("functionDeclarations", declarations)))
                    put(
                        "toolConfig",
                        JSONObject().put(
                            "functionCallingConfig",
                            JSONObject().put("mode", "AUTO"),
                        ),
                    )
                }
            }
            val responseText = postJson(
                url = GeminiConfig.generateContentEndpoint(model),
                headers = mapOf("x-goog-api-key" to trimmedKey),
                jsonBody = body.toString(),
            )
            parseTurnResult(responseText)
        }.recoverCatching { err ->
            throw IllegalStateException(GeminiErrorMapper.fromThrowable(err), err)
        }
    }

    private fun parseTurnResult(responseText: String): GeminiTurnResult {
        val json = JSONObject(responseText)
        val candidates = json.optJSONArray("candidates")
            ?: throw IllegalStateException("Gemini returned no candidates. Please try again.")
        if (candidates.length() == 0) {
            throw IllegalStateException("Gemini returned an empty response. Please try again.")
        }
        val candidate = candidates.getJSONObject(0)
        val content = candidate.optJSONObject("content")
            ?: JSONObject().put("role", "model").put("parts", JSONArray())
        val parts = content.optJSONArray("parts") ?: JSONArray()

        val textBuilder = StringBuilder()
        val calls = mutableListOf<GeminiFunctionCall>()
        for (i in 0 until parts.length()) {
            val part = parts.optJSONObject(i) ?: continue
            val isThought = part.optBoolean("thought", false)
            val text = part.optString("text", "")
            if (!isThought && text.isNotEmpty()) {
                if (textBuilder.isNotEmpty()) textBuilder.append("\n")
                textBuilder.append(text)
            }
            val fnCall = part.optJSONObject("functionCall")
            if (fnCall != null) {
                val name = fnCall.optString("name", "")
                val rawArgs = fnCall.optJSONObject("args") ?: JSONObject()
                val argsMap = linkedMapOf<String, String>()
                val keys = rawArgs.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val value = rawArgs.opt(key)
                    argsMap[key] = if (value == null || value === JSONObject.NULL) "" else value.toString()
                }
                if (name.isNotBlank()) {
                    calls += GeminiFunctionCall(name = name, args = argsMap)
                }
            }
        }
        val rawModelContent = JSONObject(content.toString()).apply {
            put("role", "model")
        }
        return GeminiTurnResult(
            text = textBuilder.toString().trim(),
            functionCalls = calls,
            rawModelContent = rawModelContent,
        )
    }

    private fun postJson(
        url: String,
        headers: Map<String, String>,
        jsonBody: String,
    ): String {
        val conn = (URI(url).toURL().openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = GeminiConfig.CONNECT_TIMEOUT_MS
            readTimeout = GeminiConfig.READ_TIMEOUT_MS
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Accept", "application/json")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        try {
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(jsonBody)
                writer.flush()
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.let {
                BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { reader ->
                    reader.readText()
                }
            }.orEmpty()
            if (code !in 200..299) {
                throw GeminiErrorMapper.fromHttp(code, body, conn.responseMessage)
            }
            return body
        } finally {
            conn.disconnect()
        }
    }
}
