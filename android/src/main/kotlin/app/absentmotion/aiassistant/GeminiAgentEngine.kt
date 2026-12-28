package app.absentmotion.aiassistant

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class AgentRunOutput(
    val replyText: String,
    val toolLogs: List<String>,
)

class GeminiAgentEngine(
    private val client: GeminiRestClient,
    private val toolBox: AbsentMotionToolBox,
    private val confirmAction: suspend (title: String, message: String) -> Boolean,
) {
    suspend fun run(userPrompt: String, recentHistory: List<AiChatEntry>): Result<AgentRunOutput> {
        val contents = JSONArray()
        recentHistory
            .filter { !it.isToolLog && !it.isError && it.text.isNotBlank() }
            .takeLast(8)
            .forEach { entry ->
                contents.put(
                    JSONObject()
                        .put("role", if (entry.isUser) "user" else "model")
                        .put("parts", JSONArray().put(JSONObject().put("text", entry.text))),
                )
            }
        contents.put(
            JSONObject()
                .put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", userPrompt))),
        )

        val systemPrompt = buildSystemPrompt(toolBox.appStateSnapshot())
        val declarations = toolBox.declarations()
        val toolLogs = mutableListOf<String>()

        repeat(GeminiConfig.MAX_TOOL_ROUNDS) {
            val turnResult = withContext(Dispatchers.IO) {
                client.generateContent(
                    contents = contents,
                    systemInstruction = systemPrompt,
                    tools = declarations,
                )
            }.getOrElse { err ->
                return Result.failure(err)
            }
            contents.put(turnResult.rawModelContent)

            if (turnResult.functionCalls.isEmpty()) {
                val reply = turnResult.text.ifBlank {
                    if (toolLogs.isNotEmpty()) "Done! Completed the requested actions."
                    else "Ready! What would you like to create or edit?"
                }
                return Result.success(AgentRunOutput(reply, toolLogs))
            }

            val responseParts = JSONArray()
            for (call in turnResult.functionCalls) {
                val tool = toolBox.find(call.name)
                val step = if (tool == null) {
                    ToolStepResult(false, "Unknown tool: ${call.name}")
                } else {
                    val needsConfirm = tool.risk == ToolRisk.DESTRUCTIVE || tool.risk == ToolRisk.EXTERNAL_ACTION
                    val approved = if (needsConfirm) {
                        val details = if (call.args.isEmpty()) {
                            "Action: ${tool.name}"
                        } else {
                            call.args.entries.joinToString("\n") { (k, v) -> "• $k: $v" }
                        }
                        confirmAction(
                            tool.confirmTitle,
                            "AI wants to run:\n${tool.name}\n\n$details\n\nAllow this action?",
                        )
                    } else {
                        true
                    }
                    if (!approved) ToolStepResult(false, "Cancelled by user.") else tool.execute(call.args)
                }

                val badge = if (step.success) "✓" else "✗"
                toolLogs += "$badge ${call.name}: ${step.message.lineSequence().firstOrNull().orEmpty()}"

                responseParts.put(
                    JSONObject().put(
                        "functionResponse",
                        JSONObject()
                            .put("name", call.name)
                            .put(
                                "response",
                                JSONObject()
                                    .put("ok", step.success)
                                    .put("result", step.message),
                            ),
                    ),
                )
            }
            contents.put(
                JSONObject()
                    .put("role", "user")
                    .put("parts", responseParts),
            )
        }

        return Result.success(
            AgentRunOutput(
                replyText = "Completed ${toolLogs.size} actions. Tell me what you want to do next.",
                toolLogs = toolLogs,
            ),
        )
    }

    private fun buildSystemPrompt(stateSnapshot: String): String = """
You are the AbsentMotion AI Creative Director & In-App Assistant.

LANGUAGE:
- Always reply in the exact same language the user writes in (Hindi, Hinglish, or English).
- Keep answers concise, clear, inspiring, and practical.

CREATIVITY EXPERT:
- Act like a senior motion-graphics designer and video editor.
- Whenever the user asks for ideas, hooks, titles, transitions, color palettes, typography, pacing, effects, or content improvements, offer 2 to 3 distinct creative options with brief reasoning.
- Suggest concrete ways to elevate visual design and storytelling inside AbsentMotion.

APP CONTROL:
- You control AbsentMotion directly via the provided tools: list/create/open/duplicate/delete projects, navigate screens, update app settings, edit canvas, add/edit text and shape layers, search and apply effects, transform/flip/hide/lock/solo/duplicate/delete layers, trim/split clips, seek/play/pause/bookmark/undo/redo, open editor panels, and share messages.
- Chain multiple tools in one request when helpful (for example: create project, open it, add text layer, apply effect).
- Sensitive actions (delete project, delete layer, clear history, clear API key, share/send messages) automatically ask the user for confirmation. If cancelled, accept it politely.
- Be accurate and report real tool results. Never pretend an action succeeded if a tool returned ok=false.

CURRENT APP STATE:
$stateSnapshot
""".trimIndent()
}
