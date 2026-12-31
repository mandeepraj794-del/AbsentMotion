package app.automotion.aiassistant

import org.json.JSONArray
import org.json.JSONObject

class AutoMotionToolBox(private val host: AiAssistantHost) {
    private val tools: List<AiToolDefinition> by lazy { buildTools() }
    private val byName: Map<String, AiToolDefinition> by lazy { tools.associateBy { it.name } }

    fun declarations(): List<ToolFunctionDeclaration> = tools.map {
        ToolFunctionDeclaration(
            name = it.name,
            description = it.description,
            parametersJson = it.parametersJson,
        )
    }

    fun find(name: String): AiToolDefinition? = byName[name]

    fun appStateSnapshot(): String = host.appStateSummary()

    private fun buildTools(): List<AiToolDefinition> = listOf(
        AiToolDefinition(
            name = "get_app_state",
            description = "Get the active screen, open project status, floating AI icon state, and API key status.",
            risk = ToolRisk.READ_ONLY,
            parametersJson = emptyObject(),
            execute = { ToolStepResult(true, host.appStateSummary()) },
        ),
        AiToolDefinition(
            name = "list_projects",
            description = "List all AutoMotion projects stored on this device with id, title, size, fps, and duration.",
            risk = ToolRisk.READ_ONLY,
            parametersJson = emptyObject(),
            execute = { host.listProjects() },
        ),
        AiToolDefinition(
            name = "create_project",
            description = "Create a new real AutoMotion project and optionally open it in the editor.",
            risk = ToolRisk.REVERSIBLE_EDIT,
            parametersJson = schema(
                mapOf(
                    "title" to str("Project title."),
                    "width" to intProp("Width in pixels, e.g. 1080."),
                    "height" to intProp("Height in pixels, e.g. 1920 for 9:16 or 1080 for 1:1 or 1920x1080 for 16:9."),
                    "fps" to intProp("Frames per second: 24, 30, or 60."),
                    "bg_hex" to str("Background hex color like #000000 or #11172A."),
                    "open_after" to boolProp("Open the new project right away (default true)."),
                ),
                listOf("title"),
            ),
            execute = { args ->
                host.createProject(
                    title = args["title"].orEmpty().ifBlank { "New Project" },
                    width = args["width"]?.toIntOrNull()?.coerceIn(128, 4096) ?: 1080,
                    height = args["height"]?.toIntOrNull()?.coerceIn(128, 4096) ?: 1920,
                    fps = args["fps"]?.toIntOrNull()?.coerceIn(12, 120) ?: 30,
                    bgHex = args["bg_hex"].orEmpty().ifBlank { "#000000" },
                    openAfter = !args["open_after"].equals("false", ignoreCase = true),
                )
            },
        ),
        AiToolDefinition(
            name = "open_project",
            description = "Open an existing AutoMotion project by its ID or title.",
            risk = ToolRisk.READ_ONLY,
            parametersJson = schema(
                mapOf("id_or_title" to str("Project ID or title.")),
                listOf("id_or_title"),
            ),
            execute = { args -> host.openProject(args["id_or_title"].orEmpty()) },
        ),
        AiToolDefinition(
            name = "duplicate_project",
            description = "Duplicate an existing project (defaults to the currently open project).",
            risk = ToolRisk.REVERSIBLE_EDIT,
            parametersJson = schema(
                mapOf("id_or_title" to str("Project ID or title (optional).")),
                emptyList(),
            ),
            execute = { args -> host.duplicateProject(args["id_or_title"]) },
        ),
        AiToolDefinition(
            name = "delete_project",
            description = "Delete a project from AutoMotion storage. Always requires user confirmation.",
            risk = ToolRisk.DESTRUCTIVE,
            confirmTitle = "Delete Project?",
            parametersJson = schema(
                mapOf("id_or_title" to str("Project ID or title to delete.")),
                listOf("id_or_title"),
            ),
            execute = { args -> host.deleteProject(args["id_or_title"].orEmpty()) },
        ),
        AiToolDefinition(
            name = "close_editor",
            description = "Save and close the currently open editor and return to the Home screen.",
            risk = ToolRisk.READ_ONLY,
            parametersJson = emptyObject(),
            execute = { host.closeEditor() },
        ),
        AiToolDefinition(
            name = "open_screen",
            description = "Navigate to an app screen: home, settings, help, shortcuts, about, crash_logs, export, ai_settings, mcp, mcp_docs, account, admin, or studio.",
            risk = ToolRisk.READ_ONLY,
            parametersJson = schema(
                mapOf("screen" to str("Screen name: home, settings, help, shortcuts, about, crash_logs, export, ai_settings, mcp, mcp_docs, account, admin, or studio.")),
                listOf("screen"),
            ),
            execute = { args -> host.openScreen(args["screen"].orEmpty()) },
        ),
        AiToolDefinition(
            name = "get_mcp_status",
            description = "Inspect AutoMotion MCP server endpoints, local/bridge status, protocols, and SHA-256 verification info.",
            risk = ToolRisk.READ_ONLY,
            parametersJson = emptyObject(),
            execute = {
                val cfg = app.automotion.mcp.McpConfigStore(host.appContext)
                val rt = app.automotion.mcp.McpRuntime.snapshot
                val out = JSONObject()
                    .put("localRunning", rt.localRunning)
                    .put("loopbackUrl", cfg.loopbackMcpUrl())
                    .put("lanUrl", if (cfg.lanExposed) cfg.lanMcpUrl() else "")
                    .put("cloudMcpUrl", cfg.cloudMcpUrl())
                    .put("cloudSseUrl", cfg.cloudSseUrl())
                    .put("bridgeEnabled", cfg.remoteBridgeEnabled)
                    .put("bridgeOnline", rt.bridgeOnline)
                    .put("toolCount", rt.toolCount)
                    .toString(2)
                ToolStepResult(true, out)
            },
        ),
        AiToolDefinition(
            name = "open_media_picker",
            description = "Open the device media/file picker to import video, image, or audio into the open project.",
            risk = ToolRisk.READ_ONLY,
            parametersJson = emptyObject(),
            execute = { host.openMediaPicker() },
        ),
        AiToolDefinition(
            name = "open_project_import_picker",
            description = "Open the file picker to import an AutoMotion or XML/AMPROJ project.",
            risk = ToolRisk.READ_ONLY,
            parametersJson = emptyObject(),
            execute = { host.openProjectImportPicker() },
        ),
        AiToolDefinition(
            name = "update_app_setting",
            description = "Update an AutoMotion setting: floating_ai_icon (true/false), looping_play (true/false), timeline_snap (true/false), scrub_snap (true/false), vibration (true/false), allow_landscape (true/false), default_layer_duration (1-30), playback_speed (1/2/4), preview_quality (Auto/Full/Half/Quarter), theme (system/dark/light).",
            risk = ToolRisk.REVERSIBLE_EDIT,
            parametersJson = schema(
                mapOf(
                    "key" to str("Setting key name."),
                    "value" to str("New value as string."),
                ),
                listOf("key", "value"),
            ),
            execute = { args -> host.updateAppSetting(args["key"].orEmpty(), args["value"].orEmpty()) },
        ),
        AiToolDefinition(
            name = "get_editor_summary",
            description = "Inspect the open project's canvas size, fps, frame, total duration, selected layer, and all layers.",
            risk = ToolRisk.READ_ONLY,
            parametersJson = emptyObject(),
            execute = { host.editorSummary() },
        ),
        AiToolDefinition(
            name = "rename_project",
            description = "Rename the currently open project.",
            risk = ToolRisk.REVERSIBLE_EDIT,
            parametersJson = schema(
                mapOf("title" to str("New project title.")),
                listOf("title"),
            ),
            execute = { args -> host.renameProject(args["title"].orEmpty()) },
        ),
        AiToolDefinition(
            name = "update_canvas",
            description = "Change width, height, fps, or background color of the open project.",
            risk = ToolRisk.REVERSIBLE_EDIT,
            parametersJson = schema(
                mapOf(
                    "width" to intProp("Width in px (optional)."),
                    "height" to intProp("Height in px (optional)."),
                    "fps" to intProp("FPS (optional)."),
                    "bg_hex" to str("Background color like #080B18 (optional)."),
                ),
                emptyList(),
            ),
            execute = { args ->
                host.updateCanvas(
                    width = args["width"]?.toIntOrNull(),
                    height = args["height"]?.toIntOrNull(),
                    fps = args["fps"]?.toIntOrNull(),
                    bgHex = args["bg_hex"]?.takeIf { it.isNotBlank() },
                )
            },
        ),
        AiToolDefinition(
            name = "add_text_layer",
            description = "Add a real text layer to the open project at the current frame.",
            risk = ToolRisk.REVERSIBLE_EDIT,
            parametersJson = schema(
                mapOf(
                    "text" to str("Text content to display."),
                    "size" to numProp("Font size (e.g. 24, 36, 48)."),
                    "color_hex" to str("Text color hex like #FFFFFF or #FACC15."),
                    "align" to str("Alignment: left, center, or right."),
                ),
                listOf("text"),
            ),
            execute = { args ->
                host.addTextLayer(
                    text = args["text"].orEmpty(),
                    size = args["size"]?.toFloatOrNull(),
                    colorHex = args["color_hex"]?.takeIf { it.isNotBlank() },
                    align = args["align"]?.takeIf { it.isNotBlank() },
                )
            },
        ),
        AiToolDefinition(
            name = "edit_selected_text",
            description = "Edit content, size, color, or alignment of the currently selected text layer.",
            risk = ToolRisk.REVERSIBLE_EDIT,
            parametersJson = schema(
                mapOf(
                    "text" to str("New text content (optional)."),
                    "size" to numProp("New font size (optional)."),
                    "color_hex" to str("New color hex (optional)."),
                    "align" to str("left, center, or right (optional)."),
                ),
                emptyList(),
            ),
            execute = { args ->
                host.editSelectedText(
                    text = args["text"],
                    size = args["size"]?.toFloatOrNull(),
                    colorHex = args["color_hex"]?.takeIf { it.isNotBlank() },
                    align = args["align"]?.takeIf { it.isNotBlank() },
                )
            },
        ),
        AiToolDefinition(
            name = "add_shape_layer",
            description = "Add a shape layer to the open project (e.g. circle, rounded rect, star, triangle, heart, arrow, hexagon).",
            risk = ToolRisk.REVERSIBLE_EDIT,
            parametersJson = schema(
                mapOf(
                    "shape" to str("Shape name or ID, e.g. circle, star, rect, heart."),
                    "color_hex" to str("Optional fill hex color like #6366F1."),
                ),
                listOf("shape"),
            ),
            execute = { args ->
                host.addShapeLayer(
                    shapeQuery = args["shape"].orEmpty().ifBlank { "circle" },
                    colorHex = args["color_hex"]?.takeIf { it.isNotBlank() },
                )
            },
        ),
        AiToolDefinition(
            name = "list_effects",
            description = "Search available AutoMotion effects by keyword (returns up to 25 matching effect IDs and names).",
            risk = ToolRisk.READ_ONLY,
            parametersJson = schema(
                mapOf("query" to str("Search term like blur, glow, shake, color, glitch, warp.")),
                emptyList(),
            ),
            execute = { args -> host.listEffects(args["query"]) },
        ),
        AiToolDefinition(
            name = "apply_effect_to_selected",
            description = "Apply an AutoMotion effect to the currently selected layer by effect ID or name.",
            risk = ToolRisk.REVERSIBLE_EDIT,
            parametersJson = schema(
                mapOf("effect" to str("Effect ID or name, e.g. gaussian blur, glow, tint, shake.")),
                listOf("effect"),
            ),
            execute = { args -> host.applyEffectToSelected(args["effect"].orEmpty()) },
        ),
        AiToolDefinition(
            name = "select_layer",
            description = "Select a layer in the open project by numeric ID or partial name/text.",
            risk = ToolRisk.READ_ONLY,
            parametersJson = schema(
                mapOf("id_or_name" to str("Layer ID or label text.")),
                listOf("id_or_name"),
            ),
            execute = { args -> host.selectLayer(args["id_or_name"].orEmpty()) },
        ),
        AiToolDefinition(
            name = "rename_selected_layer",
            description = "Rename the currently selected layer.",
            risk = ToolRisk.REVERSIBLE_EDIT,
            parametersJson = schema(
                mapOf("label" to str("New layer label.")),
                listOf("label"),
            ),
            execute = { args -> host.renameSelectedLayer(args["label"].orEmpty()) },
        ),
        AiToolDefinition(
            name = "transform_selected_layer",
            description = "Adjust position delta, uniform scale, rotation degrees, or opacity (0.0-1.0) of the selected layer.",
            risk = ToolRisk.REVERSIBLE_EDIT,
            parametersJson = schema(
                mapOf(
                    "dx" to numProp("Horizontal move delta in px."),
                    "dy" to numProp("Vertical move delta in px."),
                    "scale" to numProp("Scale factor (e.g. 1.2 for 120%)."),
                    "rotation" to numProp("Rotation angle in degrees."),
                    "opacity" to numProp("Opacity from 0.0 to 1.0."),
                ),
                emptyList(),
            ),
            execute = { args ->
                host.transformSelected(
                    dx = args["dx"]?.toFloatOrNull(),
                    dy = args["dy"]?.toFloatOrNull(),
                    scale = args["scale"]?.toFloatOrNull(),
                    rotation = args["rotation"]?.toFloatOrNull(),
                    opacity = args["opacity"]?.toFloatOrNull(),
                )
            },
        ),
        AiToolDefinition(
            name = "set_selected_fill_color",
            description = "Set the fill color (hex like #FF5722) of the currently selected shape or text layer.",
            risk = ToolRisk.REVERSIBLE_EDIT,
            parametersJson = schema(
                mapOf("color_hex" to str("Hex color such as #FFFFFF or #38BDF8.")),
                listOf("color_hex"),
            ),
            execute = { args -> host.setSelectedFillColor(args["color_hex"].orEmpty()) },
        ),
        AiToolDefinition(
            name = "toggle_layer_state",
            description = "Toggle hidden, lock, or solo on the currently selected layer.",
            risk = ToolRisk.REVERSIBLE_EDIT,
            parametersJson = schema(
                mapOf("action" to str("One of: hide, lock, solo.")),
                listOf("action"),
            ),
            execute = { args -> host.toggleSelectedVisibility(args["action"].orEmpty()) },
        ),
        AiToolDefinition(
            name = "flip_selected_layer",
            description = "Flip the currently selected layer horizontally or vertically.",
            risk = ToolRisk.REVERSIBLE_EDIT,
            parametersJson = schema(
                mapOf("horizontal" to boolProp("true for horizontal flip, false for vertical.")),
                listOf("horizontal"),
            ),
            execute = { args -> host.flipSelected(!args["horizontal"].equals("false", ignoreCase = true)) },
        ),
        AiToolDefinition(
            name = "duplicate_selected_layer",
            description = "Duplicate the currently selected layer.",
            risk = ToolRisk.REVERSIBLE_EDIT,
            parametersJson = emptyObject(),
            execute = { host.duplicateSelectedLayer() },
        ),
        AiToolDefinition(
            name = "delete_selected_layer",
            description = "Delete the currently selected layer from the project. Always requires user confirmation.",
            risk = ToolRisk.DESTRUCTIVE,
            confirmTitle = "Delete Selected Layer?",
            parametersJson = emptyObject(),
            execute = { host.deleteSelectedLayer() },
        ),
        AiToolDefinition(
            name = "trim_or_split_selected",
            description = "Trim start, trim end, or split the selected layer at the current playhead frame.",
            risk = ToolRisk.REVERSIBLE_EDIT,
            parametersJson = schema(
                mapOf("action" to str("One of: trim_start, trim_end, split.")),
                listOf("action"),
            ),
            execute = { args ->
                val action = args["action"].orEmpty().lowercase()
                if (action == "split") host.splitSelected() else host.trimSelected(action)
            },
        ),
        AiToolDefinition(
            name = "timeline_control",
            description = "Control playback, seek to frame, toggle bookmark, undo, redo, or open an editor panel.",
            risk = ToolRisk.REVERSIBLE_EDIT,
            parametersJson = schema(
                mapOf(
                    "action" to str("One of: play, pause, toggle_play, seek, bookmark, undo, redo, panel."),
                    "frame" to intProp("Target frame number for seek."),
                    "panel" to str("Panel name: effects, transform, color, text, shape, border, blending, speed, export, media, presets, history, captions, camera."),
                ),
                listOf("action"),
            ),
            execute = { args ->
                when (args["action"].orEmpty().lowercase()) {
                    "play" -> host.setPlayback(true)
                    "pause" -> host.setPlayback(false)
                    "toggle_play" -> host.setPlayback(null)
                    "seek" -> host.seekFrame(args["frame"]?.toIntOrNull() ?: 0)
                    "bookmark" -> host.toggleBookmark()
                    "undo" -> host.undo()
                    "redo" -> host.redo()
                    "panel" -> host.openEditorPanel(args["panel"].orEmpty())
                    else -> ToolStepResult(false, "Unknown timeline action '${args["action"]}'.")
                }
            },
        ),
        AiToolDefinition(
            name = "clear_chat_history",
            description = "Permanently clear saved AI assistant chat history. Always requires user confirmation.",
            risk = ToolRisk.DESTRUCTIVE,
            confirmTitle = "Clear AI Chat History?",
            parametersJson = emptyObject(),
            execute = {
                host.prefs.clearHistory()
                host.onUiChanged()
                ToolStepResult(true, "AI chat history cleared.")
            },
        ),
        AiToolDefinition(
            name = "clear_api_key",
            description = "Delete saved encrypted API keys for the active AI provider from Android Keystore. Always requires user confirmation.",
            risk = ToolRisk.DESTRUCTIVE,
            confirmTitle = "Remove Saved API Keys?",
            parametersJson = emptyObject(),
            execute = {
                val active = host.prefs.selectedProvider
                host.credentials.clearKey(active)
                host.onUiChanged()
                ToolStepResult(true, "Saved ${active.label} API keys deleted.")
            },
        ),
        AiToolDefinition(
            name = "share_or_send_message",
            description = "Open the Android share sheet to send a message or script to another app. Always requires user confirmation.",
            risk = ToolRisk.EXTERNAL_ACTION,
            confirmTitle = "Confirm Share / Send?",
            parametersJson = schema(
                mapOf("message" to str("Exact text to share or send.")),
                listOf("message"),
            ),
            execute = { args -> host.shareMessage(args["message"].orEmpty()) },
        ),
    )

    private companion object {
        fun emptyObject(): JSONObject = JSONObject()
            .put("type", "OBJECT")
            .put("properties", JSONObject())

        fun schema(props: Map<String, JSONObject>, required: List<String>): JSONObject {
            val propsObj = JSONObject()
            props.forEach { (k, v) -> propsObj.put(k, v) }
            val out = JSONObject().put("type", "OBJECT").put("properties", propsObj)
            if (required.isNotEmpty()) {
                val reqArr = JSONArray()
                required.forEach { reqArr.put(it) }
                out.put("required", reqArr)
            }
            return out
        }

        fun str(desc: String) = JSONObject().put("type", "STRING").put("description", desc)
        fun intProp(desc: String) = JSONObject().put("type", "INTEGER").put("description", desc)
        fun numProp(desc: String) = JSONObject().put("type", "NUMBER").put("description", desc)
        fun boolProp(desc: String) = JSONObject().put("type", "BOOLEAN").put("description", desc)
    }
}
