package app.absentmotion.aiassistant

import android.content.Context

data class ToolStepResult(
    val success: Boolean,
    val message: String,
)

enum class ToolRisk {
    READ_ONLY,
    REVERSIBLE_EDIT,
    DESTRUCTIVE,
    EXTERNAL_ACTION,
}

data class AiToolDefinition(
    val name: String,
    val description: String,
    val risk: ToolRisk,
    val parametersJson: org.json.JSONObject,
    val confirmTitle: String = "Confirm Action",
    val execute: (Map<String, String>) -> ToolStepResult,
)

interface AiAssistantHost {
    val appContext: Context
    val prefs: AiAssistantPrefs
    val credentials: AiCredentialStore

    fun currentScreenName(): String
    fun appStateSummary(): String

    fun listProjects(): ToolStepResult
    fun createProject(title: String, width: Int, height: Int, fps: Int, bgHex: String, openAfter: Boolean): ToolStepResult
    fun openProject(idOrTitle: String): ToolStepResult
    fun duplicateProject(idOrTitle: String?): ToolStepResult
    fun deleteProject(idOrTitle: String): ToolStepResult
    fun closeEditor(): ToolStepResult

    fun openScreen(screen: String): ToolStepResult
    fun openMediaPicker(): ToolStepResult
    fun openProjectImportPicker(): ToolStepResult
    fun shareMessage(message: String): ToolStepResult

    fun updateAppSetting(key: String, value: String): ToolStepResult

    fun editorSummary(): ToolStepResult
    fun renameProject(title: String): ToolStepResult
    fun updateCanvas(width: Int?, height: Int?, fps: Int?, bgHex: String?): ToolStepResult
    fun addTextLayer(text: String, size: Float?, colorHex: String?, align: String?): ToolStepResult
    fun editSelectedText(text: String?, size: Float?, colorHex: String?, align: String?): ToolStepResult
    fun addShapeLayer(shapeQuery: String, colorHex: String?): ToolStepResult
    fun listEffects(query: String?): ToolStepResult
    fun applyEffectToSelected(effectIdOrName: String): ToolStepResult
    fun selectLayer(idOrName: String): ToolStepResult
    fun renameSelectedLayer(label: String): ToolStepResult
    fun transformSelected(dx: Float?, dy: Float?, scale: Float?, rotation: Float?, opacity: Float?): ToolStepResult
    fun setSelectedFillColor(colorHex: String): ToolStepResult
    fun toggleSelectedVisibility(action: String): ToolStepResult
    fun flipSelected(horizontal: Boolean): ToolStepResult
    fun duplicateSelectedLayer(): ToolStepResult
    fun deleteSelectedLayer(): ToolStepResult
    fun trimSelected(side: String): ToolStepResult
    fun splitSelected(): ToolStepResult
    fun toggleBookmark(): ToolStepResult
    fun seekFrame(frame: Int): ToolStepResult
    fun setPlayback(playing: Boolean?): ToolStepResult
    fun undo(): ToolStepResult
    fun redo(): ToolStepResult
    fun openEditorPanel(panel: String): ToolStepResult

    fun onUiChanged()
}
