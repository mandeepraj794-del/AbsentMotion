package app.automotion.mcp

import android.os.Looper
import app.automotion.BuildConfig
import app.automotion.adminstudio.BrandStudioStore
import app.automotion.aiassistant.AiAssistantController
import app.automotion.aiassistant.AiMessage
import app.automotion.aiassistant.AiProviderClient
import app.automotion.aiassistant.AiProviderKind
import app.automotion.aiassistant.AutoMotionToolBox
import app.automotion.aiassistant.FirebaseAuthConfig
import app.automotion.aiassistant.ToolRisk
import app.automotion.aiassistant.ToolStepResult
import app.automotion.ui.home.AutoMotionUiSlots
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class McpToolCatalogItem(
    val name: String,
    val description: String,
    val inputSchema: JSONObject,
    val isAdminOnly: Boolean,
    val requiresConfirm: Boolean,
)

class AutoMotionMcpEngine(
    val controller: AiAssistantController,
    val configStore: McpConfigStore,
) {
    private val toolBox = AutoMotionToolBox(controller.host)
    private val clock = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    fun isAdminSession(): Boolean = controller.session?.isServerVerifiedAdmin == true

    fun catalog(includeAdmin: Boolean = isAdminSession()): List<McpToolCatalogItem> {
        val list = ArrayList<McpToolCatalogItem>(40)
        toolBox.declarations().forEach { decl ->
            val def = toolBox.find(decl.name)
            val confirm = def?.risk == ToolRisk.DESTRUCTIVE || def?.risk == ToolRisk.EXTERNAL_ACTION
            list += McpToolCatalogItem(
                name = decl.name,
                description = if (confirm) "${decl.description} Pass confirm=true to execute without UI hang." else decl.description,
                inputSchema = normalizeSchema(decl.parametersJson, confirm),
                isAdminOnly = false,
                requiresConfirm = confirm,
            )
        }
        list += McpToolCatalogItem(
            name = "get_mcp_status",
            description = "Inspect AutoMotion MCP server endpoints, protocol versions, TLS SPKI SHA-256 pins, active SSE clients, and Cloud Bridge status.",
            inputSchema = objSchema(emptyMap(), emptyList()),
            isAdminOnly = false,
            requiresConfirm = false,
        )
        list += McpToolCatalogItem(
            name = "cloud_get_app_config",
            description = "Fetch live public branding, app name, and OTA update manifest from AutoMotion Cloud backend.",
            inputSchema = objSchema(emptyMap(), emptyList()),
            isAdminOnly = false,
            requiresConfirm = false,
        )
        list += McpToolCatalogItem(
            name = "cloud_ai_list_models",
            description = "List live models available for gemini, openai, claude, or custom provider.",
            inputSchema = objSchema(
                mapOf("provider" to strProp("gemini, openai, claude, or custom.")),
                emptyList(),
            ),
            isAdminOnly = false,
            requiresConfirm = false,
        )
        list += McpToolCatalogItem(
            name = "cloud_ai_generate",
            description = "Generate creative text, hooks, or motion prompts via configured AI provider or account default proxy.",
            inputSchema = objSchema(
                mapOf(
                    "prompt" to strProp("User prompt to answer."),
                    "provider" to strProp("gemini, openai, claude, or custom."),
                    "model" to strProp("Optional explicit model id."),
                    "system_instruction" to strProp("Optional system prompt."),
                ),
                listOf("prompt"),
            ),
            isAdminOnly = false,
            requiresConfirm = false,
        )
        if (includeAdmin) {
            list += McpToolCatalogItem(
                name = "admin_get_overview",
                description = "[Admin] Fetch live server overview, AI provider readiness, OTA version, brand profile, and user count.",
                inputSchema = objSchema(emptyMap(), emptyList()),
                isAdminOnly = true,
                requiresConfirm = false,
            )
            list += McpToolCatalogItem(
                name = "admin_set_version",
                description = "[Admin] Update live appName, versionCode, versionName, download_url, and force_update across all devices.",
                inputSchema = objSchema(
                    mapOf(
                        "app_name" to strProp("Display app name (2-32 chars)."),
                        "latest_version_code" to intProp("Positive version code integer."),
                        "latest_version_name" to strProp("Version string e.g. 6.2.0."),
                        "download_url" to strProp("HTTPS APK download URL."),
                        "force_update" to boolProp("Force update prompt on app launch."),
                    ),
                    emptyList(),
                ),
                isAdminOnly = true,
                requiresConfirm = false,
            )
            list += McpToolCatalogItem(
                name = "admin_customize_brand",
                description = "[Admin] Update branding profile (appName, versionLabelOverride, brandCredit, aboutHeadline, links, accentColorHex).",
                inputSchema = objSchema(
                    mapOf(
                        "appName" to strProp("App Display Name."),
                        "versionLabelOverride" to strProp("Displayed version label."),
                        "brandCredit" to strProp("Attribution tagline."),
                        "aboutHeadline" to strProp("About headline paragraph."),
                        "aboutSubtext" to strProp("About secondary paragraph."),
                        "supportEmail" to strProp("Support email address."),
                        "youtubeUrl" to strProp("YouTube URL."),
                        "telegramGroupUrl" to strProp("Telegram group invite URL."),
                        "telegramDirectUrl" to strProp("Direct Telegram URL."),
                        "instagramUrl" to strProp("Instagram URL."),
                        "accentColorHex" to strProp("Hex accent e.g. #F97316 or empty."),
                        "syncOtaVersion" to boolProp("Sync OTA version manifest simultaneously."),
                    ),
                    emptyList(),
                ),
                isAdminOnly = true,
                requiresConfirm = false,
            )
            list += McpToolCatalogItem(
                name = "admin_reset_brand",
                description = "[Admin] Restore default AutoMotion branding & links. Pass confirm=true.",
                inputSchema = objSchema(
                    mapOf("confirm" to boolProp("Must be true to reset branding.")),
                    listOf("confirm"),
                ),
                isAdminOnly = true,
                requiresConfirm = true,
            )
        }
        return list
    }

    fun visibleToolCount(): Int = catalog(isAdminSession()).size

    fun isReadOnlyTool(toolName: String): Boolean {
        if (toolName in setOf("get_mcp_status", "cloud_get_app_config", "cloud_ai_list_models", "admin_get_overview")) {
            return true
        }
        return toolBox.find(toolName)?.risk == ToolRisk.READ_ONLY
    }

    fun handlePayload(
        rawBody: String,
        agentAccessMode: String = ConnectedAgentRecord.MODE_FULL,
        onAgentActivity: ((method: String, clientName: String, clientVersion: String, protocolVersion: String, toolName: String) -> Unit)? = null,
    ): String? {
        val trimmed = rawBody.trim()
        if (trimmed.isEmpty()) {
            return rpcError(JSONObject.NULL, -32700, "Empty JSON-RPC payload.").toString()
        }
        if (trimmed.startsWith("[")) {
            val arr = runCatching { JSONArray(trimmed) }.getOrNull()
                ?: return rpcError(JSONObject.NULL, -32700, "Invalid JSON batch.").toString()
            if (arr.length() == 0) {
                return rpcError(JSONObject.NULL, -32600, "Invalid empty batch.").toString()
            }
            val replies = JSONArray()
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i)
                if (item == null) {
                    replies.put(rpcError(JSONObject.NULL, -32600, "Invalid Request"))
                } else {
                    handleSingle(item, agentAccessMode, onAgentActivity)?.let { replies.put(it) }
                }
            }
            return if (replies.length() == 0) null else replies.toString()
        }
        val obj = runCatching { JSONObject(trimmed) }.getOrNull()
            ?: return rpcError(JSONObject.NULL, -32700, "Parse error: invalid JSON.").toString()
        return handleSingle(obj, agentAccessMode, onAgentActivity)?.toString()
    }

    private fun handleSingle(
        req: JSONObject,
        agentAccessMode: String = ConnectedAgentRecord.MODE_FULL,
        onAgentActivity: ((method: String, clientName: String, clientVersion: String, protocolVersion: String, toolName: String) -> Unit)? = null,
    ): JSONObject? {
        val rawId = if (req.has("id")) req.get("id") else null
        val isNotification = rawId == null || rawId === JSONObject.NULL
        val safeId: Any = rawId ?: JSONObject.NULL
        val method = req.optString("method", "")
        val params = req.optJSONObject("params") ?: JSONObject()

        if (req.optString("jsonrpc") != "2.0" || method.isBlank()) {
            return if (isNotification) null else rpcError(safeId, -32600, "Invalid JSON-RPC 2.0 request.")
        }
        if (method.startsWith("notifications/")) {
            return null
        }

        val cInfo = params.optJSONObject("clientInfo")
        val cName = cInfo?.optString("name", "")?.trim().orEmpty()
        val cVer = cInfo?.optString("version", "")?.trim().orEmpty()
        val pVer = if (method == "initialize") params.optString("protocolVersion", McpConfigStore.MCP_PROTOCOL_LATEST) else ""
        val calledTool = if (method == "tools/call") params.optString("name", "").trim() else ""
        onAgentActivity?.invoke(method, cName, cVer, pVer, calledTool)

        if (agentAccessMode == ConnectedAgentRecord.MODE_REVOKED) {
            return if (isNotification) null else rpcError(safeId, -32003, "This AI agent was disconnected in AutoMotion Account Settings.")
        }
        if (agentAccessMode == ConnectedAgentRecord.MODE_PAUSED) {
            return if (isNotification) null else rpcError(safeId, -32003, "This AI agent is paused in AutoMotion Account Settings.")
        }

        val outcome = when (method) {
            "initialize" -> {
                val requested = params.optString("protocolVersion", McpConfigStore.MCP_PROTOCOL_LATEST)
                val chosen = if (requested == McpConfigStore.MCP_PROTOCOL_LEGACY) {
                    McpConfigStore.MCP_PROTOCOL_LEGACY
                } else {
                    McpConfigStore.MCP_PROTOCOL_LATEST
                }
                val serverName = AutoMotionUiSlots.liveBrand.appName.trim().ifBlank { "AutoMotion" }
                JSONObject()
                    .put("protocolVersion", chosen)
                    .put(
                        "serverInfo",
                        JSONObject()
                            .put("name", "automotion-device-mcp")
                            .put("title", "$serverName On-Device MCP")
                            .put("version", BuildConfig.VERSION_NAME),
                    )
                    .put(
                        "capabilities",
                        JSONObject()
                            .put("tools", JSONObject().put("listChanged", false))
                            .put("resources", JSONObject().put("subscribe", false).put("listChanged", false))
                            .put("prompts", JSONObject().put("listChanged", false)),
                    )
                    .put(
                        "instructions",
                        "AutoMotion On-Device MCP controls real motion timelines, projects, settings, AI tools, and (when signed in as verified Admin) release branding & OTA config. Destructive/share tools require confirm=true.",
                    )
            }
            "ping" -> JSONObject()
            "tools/list" -> {
                val arr = JSONArray()
                catalog(isAdminSession()).forEach { item ->
                    arr.put(
                        JSONObject()
                            .put("name", item.name)
                            .put("description", item.description)
                            .put("inputSchema", item.inputSchema),
                    )
                }
                JSONObject().put("tools", arr)
            }
            "tools/call" -> {
                val name = params.optString("name", "").trim()
                val argsObj = params.optJSONObject("arguments") ?: JSONObject()
                if (name.isEmpty()) {
                    return if (isNotification) null else rpcError(safeId, -32602, "Tool name is required.")
                }
                if (agentAccessMode == ConnectedAgentRecord.MODE_READ_ONLY && !isReadOnlyTool(name)) {
                    return if (isNotification) null else rpcError(safeId, -32003, "Read-Only restriction enabled for this AI agent in Account Settings.")
                }
                runBlocking {
                    executeToolRaw(name, argsObj)
                }
            }
            "resources/list" -> {
                JSONObject().put(
                    "resources",
                    JSONArray()
                        .put(
                            JSONObject()
                                .put("uri", "automotion://app/state")
                                .put("name", "Live App State")
                                .put("description", "Active screen, projects, AI provider & MCP status.")
                                .put("mimeType", "application/json"),
                        )
                        .put(
                            JSONObject()
                                .put("uri", "automotion://app/brand")
                                .put("name", "Live Brand Profile")
                                .put("description", "Active App Name, version label, contact links.")
                                .put("mimeType", "application/json"),
                        )
                        .put(
                            JSONObject()
                                .put("uri", "automotion://mcp/docs")
                                .put("name", "MCP Integration Documentation")
                                .put("description", "URLs, protocols, TLS SPKI SHA-256 pins, auth & tools guide.")
                                .put("mimeType", "text/markdown"),
                        ),
                )
            }
            "resources/read" -> {
                val uri = params.optString("uri", "").trim()
                when (uri) {
                    "automotion://app/state" -> JSONObject().put(
                        "contents",
                        JSONArray().put(
                            JSONObject()
                                .put("uri", uri)
                                .put("mimeType", "application/json")
                                .put("text", buildStatusJson().toString(2)),
                        ),
                    )
                    "automotion://app/brand" -> JSONObject().put(
                        "contents",
                        JSONArray().put(
                            JSONObject()
                                .put("uri", uri)
                                .put("mimeType", "application/json")
                                .put("text", buildBrandJson().toString(2)),
                        ),
                    )
                    "automotion://mcp/docs" -> JSONObject().put(
                        "contents",
                        JSONArray().put(
                            JSONObject()
                                .put("uri", uri)
                                .put("mimeType", "text/markdown")
                                .put("text", buildDocsMarkdown()),
                        ),
                    )
                    else -> return if (isNotification) null else rpcError(safeId, -32002, "Unknown resource URI: $uri")
                }
            }
            "prompts/list" -> {
                val arr = JSONArray()
                    .put(
                        JSONObject()
                            .put("name", "create_reel_scene")
                            .put("description", "Build a vertical 1080x1920 60fps reel scene with headline and styling."),
                    )
                    .put(
                        JSONObject()
                            .put("name", "motion_design_critique")
                            .put("description", "Review open project canvas and recommend creative enhancements."),
                    )
                if (isAdminSession()) {
                    arr.put(
                        JSONObject()
                            .put("name", "admin_release_audit")
                            .put("description", "Inspect live Admin branding, OTA manifest, and sync telemetry."),
                    )
                }
                JSONObject().put("prompts", arr)
            }
            "prompts/get" -> {
                val pname = params.optString("name", "").trim()
                val text = when (pname) {
                    "create_reel_scene" -> "Call create_project (1080x1920, 60fps), add bold headline text via add_text_layer, add accent shape via add_shape_layer, and polish motion."
                    "motion_design_critique" -> "Call get_editor_summary first, analyze canvas balance/contrast/typography/effects, and suggest 3 creative options."
                    "admin_release_audit" -> "Call admin_get_overview to audit active appName, version manifest, provider readiness, and recent synced users."
                    else -> return if (isNotification) null else rpcError(safeId, -32602, "Unknown prompt '$pname'.")
                }
                JSONObject()
                    .put("description", pname)
                    .put(
                        "messages",
                        JSONArray().put(
                            JSONObject()
                                .put("role", "user")
                                .put("content", JSONObject().put("type", "text").put("text", text)),
                        ),
                    )
            }
            else -> return if (isNotification) null else rpcError(safeId, -32601, "Method not found: $method")
        }

        if (isNotification) return null
        return JSONObject()
            .put("jsonrpc", "2.0")
            .put("id", safeId)
            .put("result", outcome)
    }

    suspend fun executeBridgeTool(toolName: String, argsObj: JSONObject): ToolStepResult {
        val raw = executeToolRaw(toolName, argsObj)
        val isErr = raw.optBoolean("isError", false)
        val text = raw.optJSONArray("content")?.optJSONObject(0)?.optString("text", "").orEmpty()
        return ToolStepResult(!isErr, text)
    }

    private suspend fun executeToolRaw(toolName: String, argsObj: JSONObject): JSONObject {
        val argsMap = jsonToStringMap(argsObj)
        val stepResult: ToolStepResult = runCatching {
            withTimeout(15_000L) {
                when (toolName) {
                    "get_mcp_status" -> ToolStepResult(true, buildStatusJson().toString(2))
                    "cloud_get_app_config" -> withContext(Dispatchers.IO) { fetchPublicConfig() }
                    "cloud_ai_list_models" -> withContext(Dispatchers.IO) {
                        val prov = AiProviderKind.fromId(argsMap["provider"].orEmpty().ifBlank { controller.selectedProvider.id })
                        val client = buildClientForProvider(prov)
                        client.listModels().fold(
                            onSuccess = { models ->
                                ToolStepResult(true, JSONObject().put("provider", prov.id).put("models", JSONArray(models)).toString(2))
                            },
                            onFailure = { ToolStepResult(false, it.message ?: "Failed to list models.") },
                        )
                    }
                    "cloud_ai_generate" -> withContext(Dispatchers.IO) {
                        val prompt = argsMap["prompt"].orEmpty().trim()
                        if (prompt.isEmpty()) {
                            ToolStepResult(false, "prompt is required.")
                        } else {
                            val prov = AiProviderKind.fromId(argsMap["provider"].orEmpty().ifBlank { controller.selectedProvider.id })
                            val client = buildClientForProvider(prov)
                            val model = argsMap["model"].orEmpty().trim().ifBlank { controller.activeModelId(prov) }
                            val sys = argsMap["system_instruction"].orEmpty().ifBlank {
                                "You are AutoMotion AI creative motion director."
                            }
                            client.callTurn(
                                model = model,
                                messages = listOf(AiMessage(role = "user", text = prompt)),
                                systemInstruction = sys,
                                tools = emptyList(),
                            ).fold(
                                onSuccess = { turn -> ToolStepResult(true, turn.text.ifBlank { "(empty response)" }) },
                                onFailure = { ToolStepResult(false, it.message ?: "AI generation failed.") },
                            )
                        }
                    }
                    "admin_get_overview" -> {
                        if (!isAdminSession()) {
                            ToolStepResult(false, "Server-verified Admin session required.")
                        } else {
                            controller.authClient.fetchAdminOverview().fold(
                                onSuccess = { ov ->
                                    val json = JSONObject()
                                        .put("appName", ov.appName)
                                        .put("versionCode", ov.versionCode)
                                        .put("versionName", ov.versionName)
                                        .put("releaseDate", ov.releaseDate)
                                        .put("downloadUrl", ov.downloadUrl)
                                        .put("forceUpdate", ov.forceUpdate)
                                        .put("userCount", ov.userCount)
                                        .put("geminiReady", ov.geminiReady)
                                        .put("openaiReady", ov.openaiReady)
                                        .put("claudeReady", ov.claudeReady)
                                    ToolStepResult(true, json.toString(2))
                                },
                                onFailure = { ToolStepResult(false, it.message ?: "Admin overview failed.") },
                            )
                        }
                    }
                    "admin_set_version" -> {
                        if (!isAdminSession()) {
                            ToolStepResult(false, "Server-verified Admin session required.")
                        } else {
                            val code = argsObj.optInt("latest_version_code", BuildConfig.VERSION_CODE)
                            val name = argsMap["latest_version_name"].orEmpty().ifBlank {
                                AutoMotionUiSlots.liveBrand.versionLabelOverride.ifBlank { BuildConfig.VERSION_NAME }
                            }
                            val url = argsMap["download_url"].orEmpty()
                            val force = argsObj.optBoolean("force_update", false)
                            val appName = argsMap["app_name"].orEmpty()
                            controller.authClient.updateServerVersionConfig(
                                versionCode = code,
                                versionName = name,
                                downloadUrl = url,
                                forceUpdate = force,
                                appName = appName,
                            ).fold(
                                onSuccess = { ToolStepResult(true, it) },
                                onFailure = { ToolStepResult(false, it.message ?: "Version update failed.") },
                            )
                        }
                    }
                    "admin_customize_brand" -> {
                        if (!isAdminSession()) {
                            ToolStepResult(false, "Server-verified Admin session required.")
                        } else {
                            val ctx = controller.host.appContext
                            val loaded = BrandStudioStore.fetchAdminBrand(ctx, controller.authStore)
                                .getOrElse { BrandStudioStore.loadLocal(ctx) }
                            var next = loaded
                            if (argsObj.has("appName")) next = next.copy(appName = argsObj.optString("appName", next.appName))
                            if (argsObj.has("versionLabelOverride")) next = next.copy(versionLabelOverride = argsObj.optString("versionLabelOverride", next.versionLabelOverride))
                            if (argsObj.has("brandCredit")) next = next.copy(brandCredit = argsObj.optString("brandCredit", next.brandCredit))
                            if (argsObj.has("aboutHeadline")) next = next.copy(aboutHeadline = argsObj.optString("aboutHeadline", next.aboutHeadline))
                            if (argsObj.has("aboutSubtext")) next = next.copy(aboutSubtext = argsObj.optString("aboutSubtext", next.aboutSubtext))
                            if (argsObj.has("supportEmail")) next = next.copy(supportEmail = argsObj.optString("supportEmail", next.supportEmail))
                            if (argsObj.has("youtubeUrl")) next = next.copy(youtubeUrl = argsObj.optString("youtubeUrl", next.youtubeUrl))
                            if (argsObj.has("telegramGroupUrl")) next = next.copy(telegramGroupUrl = argsObj.optString("telegramGroupUrl", next.telegramGroupUrl))
                            if (argsObj.has("telegramDirectUrl")) next = next.copy(telegramDirectUrl = argsObj.optString("telegramDirectUrl", next.telegramDirectUrl))
                            if (argsObj.has("instagramUrl")) next = next.copy(instagramUrl = argsObj.optString("instagramUrl", next.instagramUrl))
                            if (argsObj.has("accentColorHex")) next = next.copy(accentColorHex = argsObj.optString("accentColorHex", next.accentColorHex))
                            val syncOta = argsObj.optBoolean("syncOtaVersion", false)
                            BrandStudioStore.publishAdminBrand(ctx, controller.authStore, next, syncOta).fold(
                                onSuccess = { saved -> ToolStepResult(true, "Brand updated live for ${saved.appName}.") },
                                onFailure = { ToolStepResult(false, it.message ?: "Brand publish failed.") },
                            )
                        }
                    }
                    "admin_reset_brand" -> {
                        if (!isAdminSession()) {
                            ToolStepResult(false, "Server-verified Admin session required.")
                        } else if (!argsMap["confirm"].equals("true", ignoreCase = true)) {
                            ToolStepResult(false, "Confirmation required for admin_reset_brand. Pass confirm=true.")
                        } else {
                            BrandStudioStore.resetAdminBrand(controller.host.appContext, controller.authStore).fold(
                                onSuccess = { ToolStepResult(true, "Default branding restored across app & server.") },
                                onFailure = { ToolStepResult(false, it.message ?: "Brand reset failed.") },
                            )
                        }
                    }
                    else -> {
                        val def = toolBox.find(toolName)
                            ?: return@withTimeout ToolStepResult(false, "Unknown tool '$toolName'. Call tools/list to inspect tools.")
                        val needsConfirm = def.risk == ToolRisk.DESTRUCTIVE || def.risk == ToolRisk.EXTERNAL_ACTION
                        if (needsConfirm && !argsMap["confirm"].equals("true", ignoreCase = true)) {
                            ToolStepResult(false, "Confirmation required for $toolName (${def.confirmTitle}). Re-run with confirm=true.")
                        } else if (Looper.myLooper() == Looper.getMainLooper()) {
                            def.execute(argsMap)
                        } else {
                            withContext(Dispatchers.Main.immediate) {
                                def.execute(argsMap)
                            }
                        }
                    }
                }
            }
        }.getOrElse { err ->
            ToolStepResult(false, err.message ?: "Tool execution failed or timed out.")
        }

        val nowStr = clock.format(Date())
        McpRuntime.snapshot = McpRuntime.snapshot.copy(
            requestsServed = McpRuntime.snapshot.requestsServed + 1,
            lastToolName = toolName,
            lastToolTime = nowStr,
        )

        return JSONObject()
            .put(
                "content",
                JSONArray().put(
                    JSONObject()
                        .put("type", "text")
                        .put("text", stepResult.message),
                ),
            )
            .put("isError", !stepResult.success)
    }

    private fun buildClientForProvider(provider: AiProviderKind): AiProviderClient {
        val personal = controller.host.credentials.activeSlots(provider).firstOrNull()?.let { slot ->
            val chars = controller.host.credentials.readKey(provider, slot) ?: return@let null
            val keyStr = chars.concatToString()
            chars.fill('\u0000')
            keyStr
        }.orEmpty()
        val proxyTok = controller.effectiveProxyToken().orEmpty()
        val useProxy = personal.isBlank() && provider != AiProviderKind.CUSTOM && proxyTok.isNotBlank()
        return AiProviderClient(
            provider = provider,
            apiKey = if (useProxy) proxyTok else personal,
            customEndpoint = controller.customEndpoint,
            useAutoProxy = useProxy,
            proxyBaseUrl = FirebaseAuthConfig.PROXY_BASE_URL,
        )
    }

    private fun fetchPublicConfig(): ToolStepResult = runCatching {
        val conn = (URI("${configStore.cloudBaseUrl()}/api/app/config").toURL().openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 6_000
            readTimeout = 8_000
            setRequestProperty("Accept", "application/json")
        }
        try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use(BufferedReader::readText) }.orEmpty()
            ToolStepResult(code in 200..299, text)
        } finally {
            conn.disconnect()
        }
    }.getOrElse { ToolStepResult(false, it.message ?: "Failed to fetch cloud config.") }

    private fun buildStatusJson(): JSONObject {
        val rt = McpRuntime.snapshot
        return JSONObject()
            .put("appName", AutoMotionUiSlots.liveBrand.appName)
            .put("versionLabel", AutoMotionUiSlots.liveBrand.versionLabelOverride.ifBlank { BuildConfig.VERSION_NAME })
            .put("activeScreen", controller.host.currentScreenName())
            .put("role", if (isAdminSession()) "admin" else "user")
            .put("localRunning", rt.localRunning)
            .put("loopbackMcpUrl", configStore.loopbackMcpUrl())
            .put("loopbackSseUrl", configStore.loopbackSseUrl())
            .put("lanMcpUrl", if (configStore.lanExposed) configStore.lanMcpUrl() else "")
            .put("cloudMcpUrl", configStore.cloudMcpUrl())
            .put("cloudSseUrl", configStore.cloudSseUrl())
            .put("bridgeEnabled", configStore.remoteBridgeEnabled)
            .put("bridgeOnline", rt.bridgeOnline)
            .put("activeSseClients", rt.activeSseClients)
            .put("requestsServed", rt.requestsServed)
            .put("toolCount", visibleToolCount())
            .put("protocols", JSONArray().put(McpConfigStore.MCP_PROTOCOL_LATEST).put(McpConfigStore.MCP_PROTOCOL_LEGACY))
            .put("releaseCertSha256", McpConfigStore.RELEASE_CERT_SHA256)
            .put("tlsSpkiSha256Pins", JSONArray(McpConfigStore.TLS_SPKI_PINS))
    }

    private fun buildBrandJson(): JSONObject {
        val b = AutoMotionUiSlots.liveBrand
        return JSONObject()
            .put("appName", b.appName)
            .put("versionLabelOverride", b.versionLabelOverride)
            .put("brandCredit", b.brandCredit)
            .put("aboutHeadline", b.aboutHeadline)
            .put("aboutSubtext", b.aboutSubtext)
            .put("supportEmail", b.supportEmail)
            .put("youtubeUrl", b.youtubeUrl)
            .put("telegramGroupUrl", b.telegramGroupUrl)
            .put("telegramDirectUrl", b.telegramDirectUrl)
            .put("instagramUrl", b.instagramUrl)
    }

    private fun buildDocsMarkdown(): String = buildString {
        appendLine("# AutoMotion MCP Server Integration Guide")
        appendLine()
        appendLine("## Endpoints")
        appendLine("- Cloud Streamable HTTP (2025-03-26): `${configStore.cloudMcpUrl()}`")
        appendLine("- Cloud Legacy SSE (2024-11-05): `${configStore.cloudSseUrl()}` / `${configStore.cloudMessagesUrl()}`")
        appendLine("- Local Loopback HTTP (2025-03-26): `${configStore.loopbackMcpUrl()}`")
        appendLine("- Local LAN HTTP: `${configStore.lanMcpUrl()}` (when LAN access enabled)")
        appendLine()
        appendLine("## Security & SHA-256")
        appendLine("- Auth Header: `Authorization: Bearer <token>`")
        appendLine("- APK Release Cert SHA-256: `${McpConfigStore.RELEASE_CERT_SHA256}`")
        appendLine("- Cloud TLS SPKI Pins: `${McpConfigStore.TLS_SPKI_PINS.joinToString(", ")}`")
        appendLine()
        appendLine("## Current State")
        appendLine(toolBox.appStateSnapshot())
    }

    private fun jsonToStringMap(obj: JSONObject): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = obj.opt(k)
            if (v != null && v !== JSONObject.NULL) {
                out[k] = v.toString()
            }
        }
        return out
    }

    private fun normalizeSchema(src: JSONObject, injectConfirm: Boolean): JSONObject {
        val out = JSONObject()
        val rawType = src.optString("type", "OBJECT").lowercase()
        out.put("type", if (rawType.isBlank()) "object" else rawType)
        val propsOut = JSONObject()
        val propsIn = src.optJSONObject("properties")
        if (propsIn != null) {
            val keys = propsIn.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val child = propsIn.optJSONObject(key)
                if (child != null) {
                    val cOut = JSONObject()
                    cOut.put("type", child.optString("type", "STRING").lowercase())
                    val desc = child.optString("description", "")
                    if (desc.isNotBlank()) cOut.put("description", desc)
                    propsOut.put(key, cOut)
                }
            }
        }
        if (injectConfirm && !propsOut.has("confirm")) {
            propsOut.put(
                "confirm",
                JSONObject()
                    .put("type", "boolean")
                    .put("description", "Pass true to confirm destructive/external action without waiting on UI."),
            )
        }
        out.put("properties", propsOut)
        val reqIn = src.optJSONArray("required")
        val reqOut = JSONArray()
        if (reqIn != null) {
            for (i in 0 until reqIn.length()) {
                reqOut.put(reqIn.optString(i))
            }
        }
        out.put("required", reqOut)
        return out
    }

    private fun objSchema(props: Map<String, JSONObject>, required: List<String>): JSONObject {
        val propsObj = JSONObject()
        props.forEach { (k, v) -> propsObj.put(k, v) }
        val reqArr = JSONArray()
        required.forEach { reqArr.put(it) }
        return JSONObject()
            .put("type", "object")
            .put("properties", propsObj)
            .put("required", reqArr)
    }

    private fun strProp(desc: String) = JSONObject().put("type", "string").put("description", desc)
    private fun intProp(desc: String) = JSONObject().put("type", "integer").put("description", desc)
    private fun boolProp(desc: String) = JSONObject().put("type", "boolean").put("description", desc)

    private fun rpcError(id: Any, code: Int, msg: String): JSONObject = JSONObject()
        .put("jsonrpc", "2.0")
        .put("id", id)
        .put("error", JSONObject().put("code", code).put("message", msg))
}
