package app.absentmotion.aiassistant

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URI

data class AiAttachment(
    val displayName: String,
    val mimeType: String,
    val base64Data: String?,
)

data class AiToolCall(
    val id: String,
    val name: String,
    val args: Map<String, String>,
)

data class AiMessage(
    val role: String,
    val text: String = "",
    val attachment: AiAttachment? = null,
    val toolCalls: List<AiToolCall> = emptyList(),
    val toolCallId: String = "",
    val toolName: String = "",
    val toolOk: Boolean = true,
    val rawGeminiContent: JSONObject? = null,
    val rawClaudeContent: JSONArray? = null,
)

data class AiModelTurn(
    val text: String,
    val toolCalls: List<AiToolCall>,
    val assistantMessage: AiMessage,
    val usedModel: String,
)

class AiProviderClient(
    private val provider: AiProviderKind,
    private val apiKey: String,
    private val customEndpoint: String = "",
) {
    fun discoverFreeModel(fallback: String): String {
        val fetched = listModels().getOrDefault(emptyList())
        if (fetched.isEmpty()) return fallback
        return when (provider) {
            AiProviderKind.GEMINI -> {
                AiModelsConfig.GEMINI_FREE_MODELS.firstOrNull { candidate ->
                    fetched.any { it.contains(candidate) }
                } ?: fetched.firstOrNull { it.contains("flash-lite") }
                    ?: fetched.firstOrNull { it.contains("flash") }
                    ?: fallback
            }
            AiProviderKind.OPENAI -> {
                AiModelsConfig.OPENAI_ECONOMY_MODELS.firstOrNull { it in fetched }
                    ?: fetched.firstOrNull { it.contains("mini") || it.contains("nano") }
                    ?: fallback
            }
            AiProviderKind.CLAUDE -> {
                AiModelsConfig.CLAUDE_ECONOMY_MODELS.firstOrNull { candidate ->
                    fetched.any { it.startsWith(candidate) }
                } ?: fetched.firstOrNull { it.contains("haiku") }
                    ?: fallback
            }
            AiProviderKind.CUSTOM -> {
                fetched.firstOrNull { it.contains(":free", ignoreCase = true) }
                    ?: fetched.firstOrNull { it.contains("free", ignoreCase = true) }
                    ?: fetched.firstOrNull()
                    ?: fallback
            }
        }
    }

    fun listModels(): Result<List<String>> = runCatching {
        when (provider) {
            AiProviderKind.GEMINI -> {
                val url = "${AiModelsConfig.GEMINI_API_BASE}?pageSize=100"
                val body = httpGet(url, mapOf("x-goog-api-key" to apiKey.trim()))
                val arr = JSONObject(body).optJSONArray("models") ?: return@runCatching emptyList()
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val methods = obj.optJSONArray("supportedGenerationMethods")
                        val supportsGen = methods == null || (0 until methods.length()).any {
                            methods.optString(it) == "generateContent"
                        }
                        if (supportsGen) {
                            val name = obj.optString("name", "").removePrefix("models/")
                            if (name.isNotBlank()) add(name)
                        }
                    }
                }
            }
            AiProviderKind.OPENAI -> {
                val headers = mapOf("Authorization" to "Bearer ${apiKey.trim()}")
                val body = httpGet(AiModelsConfig.OPENAI_MODELS_ENDPOINT, headers)
                val arr = JSONObject(body).optJSONArray("data") ?: return@runCatching emptyList()
                (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.optString("id")?.takeIf(String::isNotBlank) }
            }
            AiProviderKind.CLAUDE -> AiModelsConfig.CLAUDE_ECONOMY_MODELS
            AiProviderKind.CUSTOM -> {
                val base = normalizeCustomModelsUrl(customEndpoint)
                if (base.isBlank()) return@runCatching emptyList()
                val headers = if (apiKey.trim().isNotEmpty()) mapOf("Authorization" to "Bearer ${apiKey.trim()}") else emptyMap()
                val body = httpGet(base, headers)
                val arr = JSONObject(body).optJSONArray("data") ?: return@runCatching emptyList()
                (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.optString("id")?.takeIf(String::isNotBlank) }
            }
        }
    }

    data class FastTestResult(
        val model: String,
        val latencyMs: Long,
    )

    fun fastTestKey(preferredModel: String): Result<FastTestResult> {
        if (provider != AiProviderKind.CUSTOM && apiKey.trim().isEmpty()) {
            return Result.failure(
                IllegalArgumentException("Missing ${provider.label} API key. Paste a key first."),
            )
        }
        val started = android.os.SystemClock.elapsedRealtime()
        return runCatching {
            val chosen = when (provider) {
                AiProviderKind.GEMINI -> {
                    val url = "${AiModelsConfig.GEMINI_API_BASE}?pageSize=30"
                    val body = httpGetFast(url, mapOf("x-goog-api-key" to apiKey.trim()))
                    val arr = JSONObject(body).optJSONArray("models")
                    val names = buildList {
                        if (arr != null) {
                            for (i in 0 until arr.length()) {
                                val name = arr.optJSONObject(i)?.optString("name", "")?.removePrefix("models/").orEmpty()
                                if (name.isNotBlank()) add(name)
                            }
                        }
                    }
                    AiModelsConfig.GEMINI_FREE_MODELS.firstOrNull { cand -> names.any { it.contains(cand) } }
                        ?: names.firstOrNull { it.contains("flash-lite") }
                        ?: names.firstOrNull { it.contains("flash") }
                        ?: preferredModel.ifBlank { AiModelsConfig.GEMINI_FREE_MODELS.first() }
                }
                AiProviderKind.OPENAI -> {
                    val body = httpGetFast(AiModelsConfig.OPENAI_MODELS_ENDPOINT, mapOf("Authorization" to "Bearer ${apiKey.trim()}"))
                    val arr = JSONObject(body).optJSONArray("data")
                    val names = (0 until (arr?.length() ?: 0)).mapNotNull {
                        arr?.optJSONObject(it)?.optString("id")?.takeIf(String::isNotBlank)
                    }
                    AiModelsConfig.OPENAI_ECONOMY_MODELS.firstOrNull { it in names }
                        ?: names.firstOrNull { it.contains("mini") || it.contains("nano") }
                        ?: preferredModel.ifBlank { AiModelsConfig.OPENAI_ECONOMY_MODELS.first() }
                }
                AiProviderKind.CLAUDE -> {
                    val model = preferredModel.ifBlank { AiModelsConfig.CLAUDE_ECONOMY_MODELS.first() }
                    val payload = JSONObject()
                        .put("model", model)
                        .put("max_tokens", 1)
                        .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", "ok")))
                    httpPostFast(
                        AiModelsConfig.CLAUDE_MESSAGES_ENDPOINT,
                        mapOf(
                            "x-api-key" to apiKey.trim(),
                            "anthropic-version" to AiModelsConfig.CLAUDE_API_VERSION,
                        ),
                        payload.toString(),
                    )
                    model
                }
                AiProviderKind.CUSTOM -> {
                    val modelsUrl = normalizeCustomModelsUrl(customEndpoint)
                    require(modelsUrl.startsWith("https://") || modelsUrl.startsWith("http://")) {
                        "Enter a valid Custom API URL starting with https:// or http://."
                    }
                    val headers = if (apiKey.trim().isNotEmpty()) mapOf("Authorization" to "Bearer ${apiKey.trim()}") else emptyMap()
                    val listTry = runCatching { httpGetFast(modelsUrl, headers) }
                    if (listTry.isSuccess) {
                        val arr = JSONObject(listTry.getOrThrow()).optJSONArray("data")
                        val names = (0 until (arr?.length() ?: 0)).mapNotNull {
                            arr?.optJSONObject(it)?.optString("id")?.takeIf(String::isNotBlank)
                        }
                        names.firstOrNull { it.contains(":free", ignoreCase = true) }
                            ?: names.firstOrNull { it.contains("free", ignoreCase = true) }
                            ?: names.firstOrNull()
                            ?: preferredModel
                    } else {
                        val err = listTry.exceptionOrNull()
                        val code = (err as? GeminiApiException)?.httpCode ?: 0
                        if (err != null && code in setOf(401, 403)) throw err
                        val chatModel = preferredModel.ifBlank { "default" }
                        val payload = JSONObject()
                            .put("model", chatModel)
                            .put("max_tokens", 1)
                            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", "ok")))
                        httpPostFast(normalizeCustomChatUrl(customEndpoint), headers, payload.toString())
                        chatModel
                    }
                }
            }
            val elapsed = (android.os.SystemClock.elapsedRealtime() - started).coerceAtLeast(1L)
            FastTestResult(model = chosen, latencyMs = elapsed)
        }.recoverCatching { err ->
            val mapped = GeminiErrorMapper.fromThrowable(err)
            val code = (err as? GeminiApiException)?.httpCode ?: 0
            if (code != 0) throw GeminiApiException(code, mapped)
            throw IllegalStateException(mapped, err)
        }
    }

    fun testConnection(model: String): Result<String> {
        val msg = listOf(AiMessage(role = "user", text = "Reply with only: OK"))
        return callTurn(
            model = model,
            messages = msg,
            systemInstruction = "You are a connectivity check. Reply only with OK.",
            tools = emptyList(),
        ).map { it.text.ifBlank { "OK" } }
    }

    fun callTurn(
        model: String,
        messages: List<AiMessage>,
        systemInstruction: String,
        tools: List<ToolFunctionDeclaration>,
    ): Result<AiModelTurn> {
        if (provider != AiProviderKind.CUSTOM && apiKey.trim().isEmpty()) {
            return Result.failure(
                IllegalArgumentException("Missing ${provider.label} API key. Add it in App Settings → API Settings."),
            )
        }
        return runCatching {
            when (provider) {
                AiProviderKind.GEMINI -> callGemini(model, messages, systemInstruction, tools)
                AiProviderKind.OPENAI -> callOpenAiLike(
                    endpoint = AiModelsConfig.OPENAI_CHAT_ENDPOINT,
                    model = model,
                    messages = messages,
                    systemInstruction = systemInstruction,
                    tools = tools,
                )
                AiProviderKind.CUSTOM -> {
                    val endpoint = normalizeCustomChatUrl(customEndpoint)
                    require(endpoint.startsWith("https://") || endpoint.startsWith("http://")) {
                        "Enter a valid Custom API URL in API Settings (starting with https:// or http://)."
                    }
                    callOpenAiLike(
                        endpoint = endpoint,
                        model = model,
                        messages = messages,
                        systemInstruction = systemInstruction,
                        tools = tools,
                    )
                }
                AiProviderKind.CLAUDE -> callClaude(model, messages, systemInstruction, tools)
            }
        }.recoverCatching { err ->
            val mapped = GeminiErrorMapper.fromThrowable(err)
            val code = (err as? GeminiApiException)?.httpCode ?: 0
            if (code != 0) throw GeminiApiException(code, mapped)
            throw IllegalStateException(mapped, err)
        }
    }

    private fun callGemini(
        model: String,
        messages: List<AiMessage>,
        systemInstruction: String,
        tools: List<ToolFunctionDeclaration>,
    ): AiModelTurn {
        val contents = JSONArray()
        var i = 0
        while (i < messages.size) {
            val m = messages[i]
            when {
                m.rawGeminiContent != null -> {
                    contents.put(m.rawGeminiContent)
                    i++
                }
                m.role == "tool" -> {
                    val fnParts = JSONArray()
                    while (i < messages.size && messages[i].role == "tool") {
                        val t = messages[i]
                        fnParts.put(
                            JSONObject().put(
                                "functionResponse",
                                JSONObject()
                                    .put("name", t.toolName)
                                    .put("response", JSONObject().put("ok", t.toolOk).put("result", t.text)),
                            ),
                        )
                        i++
                    }
                    contents.put(JSONObject().put("role", "user").put("parts", fnParts))
                }
                else -> {
                    val parts = JSONArray()
                    if (m.text.isNotBlank()) parts.put(JSONObject().put("text", m.text))
                    if (m.attachment?.base64Data != null) {
                        parts.put(
                            JSONObject().put(
                                "inlineData",
                                JSONObject()
                                    .put("mimeType", m.attachment.mimeType)
                                    .put("data", m.attachment.base64Data),
                            ),
                        )
                    } else if (m.attachment != null) {
                        parts.put(JSONObject().put("text", "[Attached file: ${m.attachment.displayName} (${m.attachment.mimeType})]"))
                    }
                    if (parts.length() > 0) {
                        contents.put(JSONObject().put("role", if (m.role == "assistant") "model" else "user").put("parts", parts))
                    }
                    i++
                }
            }
        }
        val body = JSONObject().apply {
            if (systemInstruction.isNotBlank()) {
                put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemInstruction))))
            }
            put("contents", contents)
            if (tools.isNotEmpty()) {
                val decls = JSONArray()
                tools.forEach { d ->
                    decls.put(
                        JSONObject()
                            .put("name", d.name)
                            .put("description", d.description)
                            .put("parameters", d.parametersJson),
                    )
                }
                put("tools", JSONArray().put(JSONObject().put("functionDeclarations", decls)))
                put("toolConfig", JSONObject().put("functionCallingConfig", JSONObject().put("mode", "AUTO")))
            }
        }
        val raw = httpPost(
            url = AiModelsConfig.geminiGenerateEndpoint(model),
            headers = mapOf("x-goog-api-key" to apiKey.trim()),
            jsonBody = body.toString(),
        )
        val candidates = JSONObject(raw).optJSONArray("candidates")
            ?: throw IllegalStateException("Gemini returned no candidates.")
        if (candidates.length() == 0) throw IllegalStateException("Gemini returned an empty response.")
        val content = candidates.getJSONObject(0).optJSONObject("content")
            ?: JSONObject().put("role", "model").put("parts", JSONArray())
        val parts = content.optJSONArray("parts") ?: JSONArray()
        val textSb = StringBuilder()
        val calls = mutableListOf<AiToolCall>()
        for (idx in 0 until parts.length()) {
            val part = parts.optJSONObject(idx) ?: continue
            val isThought = part.optBoolean("thought", false)
            val txt = part.optString("text", "")
            if (!isThought && txt.isNotEmpty()) {
                if (textSb.isNotEmpty()) textSb.append("\n")
                textSb.append(txt)
            }
            val fn = part.optJSONObject("functionCall")
            if (fn != null) {
                val name = fn.optString("name", "")
                if (name.isNotBlank()) {
                    calls += AiToolCall(id = "gem_${idx}_$name", name = name, args = jsonArgsToMap(fn.optJSONObject("args")))
                }
            }
        }
        val rawContent = JSONObject(content.toString()).put("role", "model")
        val text = textSb.toString().trim()
        return AiModelTurn(
            text = text,
            toolCalls = calls,
            assistantMessage = AiMessage(role = "assistant", text = text, toolCalls = calls, rawGeminiContent = rawContent),
            usedModel = model,
        )
    }

    private fun callOpenAiLike(
        endpoint: String,
        model: String,
        messages: List<AiMessage>,
        systemInstruction: String,
        tools: List<ToolFunctionDeclaration>,
    ): AiModelTurn {
        val arr = JSONArray()
        if (systemInstruction.isNotBlank()) {
            arr.put(JSONObject().put("role", "system").put("content", systemInstruction))
        }
        messages.forEach { m ->
            when (m.role) {
                "assistant" -> {
                    val obj = JSONObject().put("role", "assistant")
                    if (m.text.isNotBlank()) obj.put("content", m.text)
                    else obj.put("content", JSONObject.NULL)
                    if (m.toolCalls.isNotEmpty()) {
                        val tcs = JSONArray()
                        m.toolCalls.forEach { tc ->
                            val argJson = JSONObject()
                            tc.args.forEach { (k, v) -> argJson.put(k, v) }
                            tcs.put(
                                JSONObject()
                                    .put("id", tc.id)
                                    .put("type", "function")
                                    .put("function", JSONObject().put("name", tc.name).put("arguments", argJson.toString())),
                            )
                        }
                        obj.put("tool_calls", tcs)
                    }
                    arr.put(obj)
                }
                "tool" -> {
                    arr.put(
                        JSONObject()
                            .put("role", "tool")
                            .put("tool_call_id", m.toolCallId)
                            .put("content", JSONObject().put("ok", m.toolOk).put("result", m.text).toString()),
                    )
                }
                else -> {
                    val att = m.attachment
                    if (att?.base64Data != null && att.mimeType.startsWith("image/")) {
                        val parts = JSONArray()
                        if (m.text.isNotBlank()) parts.put(JSONObject().put("type", "text").put("text", m.text))
                        parts.put(
                            JSONObject()
                                .put("type", "image_url")
                                .put("image_url", JSONObject().put("url", "data:${att.mimeType};base64,${att.base64Data}")),
                        )
                        arr.put(JSONObject().put("role", "user").put("content", parts))
                    } else {
                        val note = if (att != null) "\n[Attached: ${att.displayName} (${att.mimeType})]" else ""
                        arr.put(JSONObject().put("role", "user").put("content", m.text + note))
                    }
                }
            }
        }
        val body = JSONObject().put("model", model).put("messages", arr)
        if (tools.isNotEmpty()) {
            val tArr = JSONArray()
            tools.forEach { d ->
                tArr.put(
                    JSONObject()
                        .put("type", "function")
                        .put(
                            "function",
                            JSONObject()
                                .put("name", d.name)
                                .put("description", d.description)
                                .put("parameters", lowercaseSchemaTypes(d.parametersJson)),
                        ),
                )
            }
            body.put("tools", tArr)
        }
        val headers = mutableMapOf<String, String>()
        if (apiKey.trim().isNotEmpty()) headers["Authorization"] = "Bearer ${apiKey.trim()}"
        val raw = httpPost(endpoint, headers, body.toString())
        val choices = JSONObject(raw).optJSONArray("choices")
            ?: throw IllegalStateException("${provider.label} returned no choices.")
        if (choices.length() == 0) throw IllegalStateException("${provider.label} returned an empty response.")
        val msgObj = choices.getJSONObject(0).optJSONObject("message") ?: JSONObject()
        val text = msgObj.optString("content", "").takeIf { it != "null" }.orEmpty().trim()
        val calls = mutableListOf<AiToolCall>()
        val tcArr = msgObj.optJSONArray("tool_calls")
        if (tcArr != null) {
            for (i in 0 until tcArr.length()) {
                val tc = tcArr.optJSONObject(i) ?: continue
                val fn = tc.optJSONObject("function") ?: continue
                val name = fn.optString("name", "")
                val argObj = runCatching { JSONObject(fn.optString("arguments", "{}")) }.getOrDefault(JSONObject())
                if (name.isNotBlank()) {
                    calls += AiToolCall(id = tc.optString("id", "tc_$i"), name = name, args = jsonArgsToMap(argObj))
                }
            }
        }
        return AiModelTurn(
            text = text,
            toolCalls = calls,
            assistantMessage = AiMessage(role = "assistant", text = text, toolCalls = calls),
            usedModel = model,
        )
    }

    private fun callClaude(
        model: String,
        messages: List<AiMessage>,
        systemInstruction: String,
        tools: List<ToolFunctionDeclaration>,
    ): AiModelTurn {
        val arr = JSONArray()
        var i = 0
        while (i < messages.size) {
            val m = messages[i]
            when {
                m.rawClaudeContent != null -> {
                    arr.put(JSONObject().put("role", "assistant").put("content", m.rawClaudeContent))
                    i++
                }
                m.role == "tool" -> {
                    val blocks = JSONArray()
                    while (i < messages.size && messages[i].role == "tool") {
                        val t = messages[i]
                        blocks.put(
                            JSONObject()
                                .put("type", "tool_result")
                                .put("tool_use_id", t.toolCallId)
                                .put("content", JSONObject().put("ok", t.toolOk).put("result", t.text).toString()),
                        )
                        i++
                    }
                    arr.put(JSONObject().put("role", "user").put("content", blocks))
                }
                m.role == "assistant" -> {
                    arr.put(JSONObject().put("role", "assistant").put("content", m.text.ifBlank { "..." }))
                    i++
                }
                else -> {
                    val att = m.attachment
                    if (att?.base64Data != null && att.mimeType.startsWith("image/")) {
                        val blocks = JSONArray()
                        blocks.put(
                            JSONObject()
                                .put("type", "image")
                                .put(
                                    "source",
                                    JSONObject()
                                        .put("type", "base64")
                                        .put("media_type", att.mimeType)
                                        .put("data", att.base64Data),
                                ),
                        )
                        if (m.text.isNotBlank()) blocks.put(JSONObject().put("type", "text").put("text", m.text))
                        arr.put(JSONObject().put("role", "user").put("content", blocks))
                    } else {
                        val note = if (att != null) "\n[Attached: ${att.displayName} (${att.mimeType})]" else ""
                        arr.put(JSONObject().put("role", "user").put("content", m.text + note))
                    }
                    i++
                }
            }
        }
        val body = JSONObject()
            .put("model", model)
            .put("max_tokens", 2048)
            .put("messages", arr)
        if (systemInstruction.isNotBlank()) body.put("system", systemInstruction)
        if (tools.isNotEmpty()) {
            val tArr = JSONArray()
            tools.forEach { d ->
                tArr.put(
                    JSONObject()
                        .put("name", d.name)
                        .put("description", d.description)
                        .put("input_schema", lowercaseSchemaTypes(d.parametersJson)),
                )
            }
            body.put("tools", tArr)
        }
        val headers = mapOf(
            "x-api-key" to apiKey.trim(),
            "anthropic-version" to AiModelsConfig.CLAUDE_API_VERSION,
        )
        val raw = httpPost(AiModelsConfig.CLAUDE_MESSAGES_ENDPOINT, headers, body.toString())
        val contentArr = JSONObject(raw).optJSONArray("content") ?: JSONArray()
        val textSb = StringBuilder()
        val calls = mutableListOf<AiToolCall>()
        for (idx in 0 until contentArr.length()) {
            val block = contentArr.optJSONObject(idx) ?: continue
            when (block.optString("type")) {
                "text" -> {
                    val txt = block.optString("text", "")
                    if (txt.isNotEmpty()) {
                        if (textSb.isNotEmpty()) textSb.append("\n")
                        textSb.append(txt)
                    }
                }
                "tool_use" -> {
                    val name = block.optString("name", "")
                    val id = block.optString("id", "tu_$idx")
                    if (name.isNotBlank()) {
                        calls += AiToolCall(id = id, name = name, args = jsonArgsToMap(block.optJSONObject("input")))
                    }
                }
            }
        }
        val text = textSb.toString().trim()
        return AiModelTurn(
            text = text,
            toolCalls = calls,
            assistantMessage = AiMessage(role = "assistant", text = text, toolCalls = calls, rawClaudeContent = contentArr),
            usedModel = model,
        )
    }

    private fun normalizeCustomChatUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty()) return ""
        return if (trimmed.endsWith("/chat/completions")) trimmed
        else if (trimmed.endsWith("/v1")) "$trimmed/chat/completions"
        else "$trimmed/v1/chat/completions"
    }

    private fun normalizeCustomModelsUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty()) return ""
        return when {
            trimmed.endsWith("/chat/completions") -> trimmed.removeSuffix("/chat/completions") + "/models"
            trimmed.endsWith("/models") -> trimmed
            trimmed.endsWith("/v1") -> "$trimmed/models"
            else -> "$trimmed/v1/models"
        }
    }

    private fun lowercaseSchemaTypes(obj: JSONObject): JSONObject {
        val copy = JSONObject()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val v = obj.opt(key)
            copy.put(
                key,
                when {
                    key == "type" && v is String -> v.lowercase()
                    v is JSONObject -> lowercaseSchemaTypes(v)
                    else -> v
                },
            )
        }
        return copy
    }

    private fun jsonArgsToMap(rawArgs: JSONObject?): Map<String, String> {
        if (rawArgs == null) return emptyMap()
        val map = linkedMapOf<String, String>()
        val keys = rawArgs.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val value = rawArgs.opt(key)
            map[key] = if (value == null || value === JSONObject.NULL) "" else value.toString()
        }
        return map
    }

    private fun httpGetFast(url: String, headers: Map<String, String>): String {
        val conn = (URI(url).toURL().openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 5_000
            readTimeout = 8_000
            setRequestProperty("Accept", "application/json")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        return readResponse(conn)
    }

    private fun httpPostFast(url: String, headers: Map<String, String>, jsonBody: String): String {
        val conn = (URI(url).toURL().openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 5_000
            readTimeout = 8_000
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
            return readResponse(conn)
        } finally {
            conn.disconnect()
        }
    }

    private fun httpGet(url: String, headers: Map<String, String>): String {
        val conn = (URI(url).toURL().openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = AiModelsConfig.CONNECT_TIMEOUT_MS
            readTimeout = 20_000
            setRequestProperty("Accept", "application/json")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        return readResponse(conn)
    }

    private fun httpPost(url: String, headers: Map<String, String>, jsonBody: String): String {
        val conn = (URI(url).toURL().openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = AiModelsConfig.CONNECT_TIMEOUT_MS
            readTimeout = AiModelsConfig.READ_TIMEOUT_MS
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
            return readResponse(conn)
        } finally {
            conn.disconnect()
        }
    }

    private fun readResponse(conn: HttpURLConnection): String {
        try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.let {
                BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { reader -> reader.readText() }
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
