package app.absentmotion.aiassistant

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class AgentRunOutput(
    val replyText: String,
    val toolLogs: List<String>,
    val usedProviderModel: String = "",
)

class GeminiAgentEngine(
    private val provider: AiProviderKind,
    private val apiKeys: List<String>,
    private val candidateModels: List<String>,
    private val customEndpoint: String,
    private val toolBox: AbsentMotionToolBox,
    private val confirmAction: suspend (title: String, message: String) -> Boolean,
    private val useAutoProxy: Boolean = false,
    private val proxyBaseUrl: String = "",
    private val onQuotaHeader: ((used: Int, limit: Int) -> Unit)? = null,
) {
    suspend fun run(
        userPrompt: String,
        recentHistory: List<AiChatEntry>,
        attachment: AiAttachment? = null,
    ): Result<AgentRunOutput> {
        val conversation = mutableListOf<AiMessage>()
        recentHistory
            .filter { !it.isToolLog && !it.isError && it.text.isNotBlank() }
            .takeLast(8)
            .forEach { entry ->
                conversation += AiMessage(role = if (entry.isUser) "user" else "assistant", text = entry.text)
            }
        conversation += AiMessage(role = "user", text = userPrompt, attachment = attachment)

        val systemPrompt = buildSystemPrompt(toolBox.appStateSnapshot())
        val declarations = toolBox.declarations()
        val toolLogs = mutableListOf<String>()
        var activeModelLabel = ""

        val effectiveKeys = if (apiKeys.isEmpty() && provider == AiProviderKind.CUSTOM) listOf("") else apiKeys
        if (effectiveKeys.isEmpty()) {
            return Result.failure(
                IllegalArgumentException("No ${provider.label} API key saved. Open App Settings → API Settings and add a key."),
            )
        }
        if (candidateModels.isEmpty()) {
            return Result.failure(
                IllegalArgumentException("No model configured for ${provider.label}. Enable Auto-Select Free Model or enter a model ID."),
            )
        }

        repeat(AiModelsConfig.MAX_TOOL_ROUNDS) {
            val turnResult = callWithFailover(
                keys = effectiveKeys,
                models = candidateModels,
                messages = conversation,
                systemPrompt = systemPrompt,
                tools = declarations,
            ).getOrElse { err ->
                return Result.failure(err)
            }
            activeModelLabel = "${provider.label} • ${turnResult.usedModel}"
            conversation += turnResult.assistantMessage

            if (turnResult.toolCalls.isEmpty()) {
                val reply = turnResult.text.ifBlank {
                    if (toolLogs.isNotEmpty()) "Done! Requested actions completed."
                    else "Ready! What would you like to create or edit?"
                }
                return Result.success(AgentRunOutput(reply, toolLogs, activeModelLabel))
            }

            for (call in turnResult.toolCalls) {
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

                conversation += AiMessage(
                    role = "tool",
                    text = step.message,
                    toolCallId = call.id,
                    toolName = call.name,
                    toolOk = step.success,
                )
            }
        }

        return Result.success(
            AgentRunOutput(
                replyText = "Completed ${toolLogs.size} actions. Tell me what to do next.",
                toolLogs = toolLogs,
                usedProviderModel = activeModelLabel,
            ),
        )
    }

    private suspend fun callWithFailover(
        keys: List<String>,
        models: List<String>,
        messages: List<AiMessage>,
        systemPrompt: String,
        tools: List<ToolFunctionDeclaration>,
    ): Result<AiModelTurn> {
        var lastError: Throwable? = null
        for (model in models) {
            for (key in keys) {
                val attempt = withContext(Dispatchers.IO) {
                    AiProviderClient(
                        provider = provider,
                        apiKey = key,
                        customEndpoint = customEndpoint,
                        useAutoProxy = useAutoProxy,
                        proxyBaseUrl = proxyBaseUrl,
                        onQuotaHeader = onQuotaHeader,
                    ).callTurn(
                        model = model,
                        messages = messages,
                        systemInstruction = systemPrompt,
                        tools = tools,
                    )
                }
                if (attempt.isSuccess) return attempt
                val err = attempt.exceptionOrNull()
                lastError = err
                val code = (err as? GeminiApiException)?.httpCode ?: 0
                if (code !in setOf(401, 403, 404, 429, 500, 502, 503, 504)) {
                    return Result.failure(err ?: IllegalStateException("Request failed."))
                }
            }
        }
        return Result.failure(lastError ?: IllegalStateException("All configured API keys and models failed."))
    }

    private fun buildSystemPrompt(stateSnapshot: String): String = """
You are the AbsentMotion AI Creative Director & In-App Assistant.

LANGUAGE:
- Always reply in the exact same language the user writes in (Hindi, Hinglish, or English).
- Keep answers warm, concise, clear, and naturally conversational so they sound great when spoken aloud.

CREATIVITY EXPERT:
- Act like a senior motion-graphics designer and video editor.
- Whenever the user asks for ideas, hooks, titles, transitions, color palettes, typography, pacing, effects, or content improvements, offer 2 to 3 distinct creative options with brief reasoning.

APP CONTROL:
- You control AbsentMotion directly via the provided tools: list/create/open/duplicate/delete projects, navigate screens, update app settings, edit canvas, add/edit text and shape layers, search and apply effects, transform/flip/hide/lock/solo/duplicate/delete layers, trim/split clips, seek/play/pause/bookmark/undo/redo, open editor panels, and share messages.
- Chain multiple tools in one request when helpful.
- Sensitive actions (delete project, delete layer, clear history, clear API key, share/send messages) automatically ask the user for confirmation. If cancelled, accept it politely.
- Report real tool results accurately. Never claim an action worked if a tool returned ok=false.

CURRENT APP STATE:
$stateSnapshot
""".trimIndent()
}
