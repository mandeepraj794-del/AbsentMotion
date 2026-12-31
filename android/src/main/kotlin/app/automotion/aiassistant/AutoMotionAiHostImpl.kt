package app.automotion.aiassistant

import android.content.Context
import android.content.Intent
import app.automotion.editor.EditorPanel
import app.automotion.editor.EditorState
import app.automotion.editor.addShape
import app.automotion.editor.addText
import app.automotion.editor.changeSettings
import app.automotion.editor.deleteSelected
import app.automotion.editor.duplicateSelected
import app.automotion.editor.flip
import app.automotion.editor.moveChosen
import app.automotion.editor.rename
import app.automotion.editor.renameLayer
import app.automotion.editor.split
import app.automotion.editor.toggleBookmark
import app.automotion.editor.toggleHidden
import app.automotion.editor.toggleLock
import app.automotion.editor.toggleSolo
import app.automotion.editor.trimEnd
import app.automotion.editor.trimStart
import app.automotion.engine.EngineThread
import app.automotion.library.AppSettings
import app.automotion.library.PreviewQuality
import app.automotion.library.ProjectStore
import app.automotion.model.Scene
import app.automotion.model.ShapeCatalog
import app.automotion.model.addEffect
import app.automotion.model.content
import app.automotion.model.takesEffects
import app.automotion.model.withContent
import app.automotion.model.withTextAlign
import app.automotion.model.withTextSize
import app.automotion.ui.theme.Themes

class AutoMotionAiBridge(
    override val appContext: Context,
    private val store: () -> ProjectStore,
    private val settings: () -> AppSettings,
    private val engine: () -> EngineThread,
    private val editor: () -> EditorState?,
    private val screenLabel: () -> String,
    private val onOpenProject: (String) -> Unit,
    private val onCloseEditor: () -> Unit,
    private val onOpenSheet: (String) -> Boolean,
    private val onOpenMediaPicker: () -> Unit,
    private val onOpenImportPicker: () -> Unit,
    private val onProjectsChanged: () -> Unit,
    private val onOpenSettingsOverlay: () -> Unit,
    private val onStartActivity: (Intent) -> Unit,
    private val aiModelsDir: () -> java.io.File?,
    private val uiRefresh: () -> Unit,
) : AiAssistantHost {
    override val prefs = AiAssistantPrefs(appContext)
    override val credentials = AiCredentialStore(appContext)

    override fun currentScreenName(): String = screenLabel()

    override fun appStateSummary(): String = buildString {
        val activeProvider = prefs.selectedProvider
        val slotCount = credentials.activeSlots(activeProvider).size
        append("Current screen: ${screenLabel()}\n")
        append("AI Provider: ${activeProvider.label} | Auto-free model: ${prefs.autoFreeModel} | Saved keys: $slotCount/${AiModelsConfig.MAX_KEY_SLOTS}\n")
        append("Floating AI icon enabled: ${prefs.floatingEnabled} | Voice replies: ${prefs.voiceRepliesEnabled} (${prefs.voiceName})\n")
        val ed = editor()
        if (ed == null) {
            val count = runCatching { store().list().size }.getOrDefault(0)
            append("Open project: none (saved projects: $count)\n")
        } else {
            append(buildEditorSummaryText(ed))
        }
        val s = settings()
        append("Settings: loop=${s.loopingPlay}, snap=${s.timelineSnap}, vibration=${s.vibration}, quality=${s.previewQuality.name}, theme=${s.theme}, landscape=${s.allowLandscape}, defaultLayerSec=${s.defaultLayerDuration}")
    }

    override fun listProjects(): ToolStepResult = runCatching {
        val list = store().list()
        if (list.isEmpty()) {
            ToolStepResult(true, "No saved projects yet.")
        } else {
            val text = list.take(30).joinToString("\n") { p ->
                "- ${p.title} (id=${p.id}, ${p.width}x${p.height}@${p.fps}fps, ${p.durationMs}ms)"
            }
            ToolStepResult(true, text)
        }
    }.getOrElse { ToolStepResult(false, "Failed to list projects: ${it.message}") }

    override fun createProject(
        title: String,
        width: Int,
        height: Int,
        fps: Int,
        bgHex: String,
        openAfter: Boolean,
    ): ToolStepResult = runCatching {
        val bg = parseHexColor(bgHex, 0xFF000000.toInt())
        val scene = Scene.create(title.trim().ifEmpty { "New Project" }, width, height, fps, bg)
        val id = store().create(scene)
        onProjectsChanged()
        if (openAfter) {
            onOpenProject(id)
        }
        ToolStepResult(true, "Created project \"$title\" (id=$id, ${width}x${height}, ${fps}fps).")
    }.getOrElse { ToolStepResult(false, "Failed to create project: ${it.message}") }

    override fun openProject(idOrTitle: String): ToolStepResult {
        val found = findProjectId(idOrTitle)
            ?: return ToolStepResult(false, "Project not found: '$idOrTitle'.")
        onOpenProject(found.first)
        return ToolStepResult(true, "Opening project \"${found.second}\".")
    }

    override fun duplicateProject(idOrTitle: String?): ToolStepResult {
        val targetId = if (!idOrTitle.isNullOrBlank()) {
            findProjectId(idOrTitle)?.first ?: return ToolStepResult(false, "Project not found: '$idOrTitle'.")
        } else {
            editor()?.projectId ?: return ToolStepResult(false, "No open project and no project specified.")
        }
        val copyId = runCatching { store().duplicate(targetId) }.getOrNull()
            ?: return ToolStepResult(false, "Could not duplicate project.")
        onProjectsChanged()
        return ToolStepResult(true, "Duplicated project (new id=$copyId).")
    }

    override fun deleteProject(idOrTitle: String): ToolStepResult {
        val found = findProjectId(idOrTitle)
            ?: return ToolStepResult(false, "Project not found: '$idOrTitle'.")
        if (editor()?.projectId == found.first) {
            onCloseEditor()
        }
        runCatching { store().delete(found.first, aiModelsDir()) }
            .onFailure { return ToolStepResult(false, "Delete failed: ${it.message}") }
        onProjectsChanged()
        return ToolStepResult(true, "Deleted project \"${found.second}\".")
    }

    override fun closeEditor(): ToolStepResult {
        if (editor() == null) return ToolStepResult(true, "Already outside the editor.")
        onCloseEditor()
        return ToolStepResult(true, "Closing editor and returning home.")
    }

    override fun openScreen(screen: String): ToolStepResult {
        return when (screen.trim().lowercase()) {
            "home" -> {
                if (editor() != null) onCloseEditor()
                ToolStepResult(true, "Returned to Home screen.")
            }
            "ai_settings" -> {
                onOpenSettingsOverlay()
                ToolStepResult(true, "Opened AI Settings.")
            }
            "export" -> {
                val ed = editor()
                if (ed != null) {
                    ed.exportOpen = true
                    ToolStepResult(true, "Opened Export screen for \"${ed.project.title}\".")
                } else {
                    ToolStepResult(false, "Open a project first to export it.")
                }
            }
            "settings", "help", "shortcuts", "about", "crash_logs", "mcp", "mcp_docs", "account", "account_settings", "admin", "studio" -> {
                if (onOpenSheet(screen.trim().lowercase())) {
                    ToolStepResult(true, "Opened $screen screen.")
                } else {
                    ToolStepResult(false, "Screen '$screen' is unavailable in current session.")
                }
            }
            else -> ToolStepResult(false, "Unknown screen '$screen'. Use home, settings, help, shortcuts, about, crash_logs, export, ai_settings, mcp, mcp_docs, account, admin, or studio.")
        }
    }

    override fun openMediaPicker(): ToolStepResult {
        if (editor() == null) return ToolStepResult(false, "Open a project first to import media.")
        onOpenMediaPicker()
        return ToolStepResult(true, "Opened media picker.")
    }

    override fun openProjectImportPicker(): ToolStepResult {
        onOpenImportPicker()
        return ToolStepResult(true, "Opened project import picker.")
    }

    override fun shareMessage(message: String): ToolStepResult = runCatching {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, message)
        }
        onStartActivity(Intent.createChooser(intent, "Share via"))
        ToolStepResult(true, "Opened share sheet.")
    }.getOrElse { ToolStepResult(false, "Share failed: ${it.message}") }

    override fun updateAppSetting(key: String, value: String): ToolStepResult {
        val s = settings()
        val k = key.trim().lowercase()
        val v = value.trim()
        return when (k) {
            "floating_ai_icon" -> {
                val on = v.equals("true", ignoreCase = true)
                prefs.floatingEnabled = on
                uiRefresh()
                ToolStepResult(true, "Floating AI icon turned ${if (on) "ON" else "OFF"}.")
            }
            "voice_replies" -> {
                val on = v.equals("true", ignoreCase = true)
                prefs.voiceRepliesEnabled = on
                uiRefresh()
                ToolStepResult(true, "Voice replies turned ${if (on) "ON" else "OFF"}.")
            }
            "looping_play" -> {
                s.loopingPlay = v.equals("true", ignoreCase = true)
                ToolStepResult(true, "loopingPlay = ${s.loopingPlay}.")
            }
            "timeline_snap" -> {
                s.timelineSnap = v.equals("true", ignoreCase = true)
                ToolStepResult(true, "timelineSnap = ${s.timelineSnap}.")
            }
            "scrub_snap" -> {
                s.scrubSnap = v.equals("true", ignoreCase = true)
                ToolStepResult(true, "scrubSnap = ${s.scrubSnap}.")
            }
            "vibration" -> {
                s.vibration = v.equals("true", ignoreCase = true)
                ToolStepResult(true, "vibration = ${s.vibration}.")
            }
            "allow_landscape" -> {
                s.allowLandscape = v.equals("true", ignoreCase = true)
                ToolStepResult(true, "allowLandscape = ${s.allowLandscape}.")
            }
            "default_layer_duration" -> {
                val sec = v.toIntOrNull()?.coerceIn(1, 30)
                    ?: return ToolStepResult(false, "Expected integer seconds between 1 and 30.")
                s.defaultLayerDuration = sec
                ToolStepResult(true, "defaultLayerDuration = ${sec}s.")
            }
            "playback_speed" -> {
                val speed = v.toIntOrNull()?.takeIf { it in listOf(1, 2, 4) }
                    ?: return ToolStepResult(false, "Expected 1, 2, or 4.")
                s.playbackSpeed = speed
                ToolStepResult(true, "playbackSpeed = $speed.")
            }
            "preview_quality" -> {
                val q = PreviewQuality.entries.firstOrNull { it.name.equals(v, ignoreCase = true) }
                    ?: return ToolStepResult(false, "Use Auto, Full, Half, or Quarter.")
                s.previewQuality = q
                ToolStepResult(true, "previewQuality = ${q.name}.")
            }
            "theme" -> {
                val target = when (v.lowercase()) {
                    "system" -> Themes.SYSTEM
                    "dark" -> "Dark"
                    "light", "daylight" -> "Daylight"
                    "lightgreen" -> "LightGreen"
                    "automotion", "default" -> "AutoMotion"
                    else -> v
                }
                s.theme = target
                ToolStepResult(true, "theme = $target.")
            }
            else -> ToolStepResult(false, "Unknown setting '$key'.")
        }
    }

    override fun editorSummary(): ToolStepResult {
        val ed = editor() ?: return ToolStepResult(false, "No project is currently open.")
        return ToolStepResult(true, buildEditorSummaryText(ed))
    }

    override fun renameProject(title: String): ToolStepResult {
        val ed = editor() ?: return ToolStepResult(false, "No project is open.")
        val clean = title.trim()
        if (clean.isEmpty()) return ToolStepResult(false, "Title cannot be empty.")
        ed.rename(clean)
        onProjectsChanged()
        return ToolStepResult(true, "Renamed project to \"$clean\".")
    }

    override fun updateCanvas(width: Int?, height: Int?, fps: Int?, bgHex: String?): ToolStepResult {
        val ed = editor() ?: return ToolStepResult(false, "No project is open.")
        val sc = ed.scene
        val w = width?.coerceIn(128, 4096) ?: sc.width
        val h = height?.coerceIn(128, 4096) ?: sc.height
        val f = fps?.coerceIn(12, 120) ?: sc.fps
        val bg = bgHex?.let { parseHexColor(it, sc.bgColor) } ?: sc.bgColor
        ed.changeSettings(w, h, f, bg)
        return ToolStepResult(true, "Canvas updated to ${w}x${h} @ ${f}fps.")
    }

    override fun addTextLayer(text: String, size: Float?, colorHex: String?, align: String?): ToolStepResult {
        val ed = editor() ?: return ToolStepResult(false, "Open a project first to add a text layer.")
        ed.addText()
        ed.editSelected { layer ->
            var next = layer.withContent(text)
            if (size != null) next = next.withTextSize(size.coerceIn(4f, 400f))
            if (!colorHex.isNullOrBlank()) next = next.withFill("color", parseHexColor(colorHex, 0xFFFFFFFF.toInt()))
            if (!align.isNullOrBlank() && align.lowercase() in setOf("left", "center", "right")) {
                next = next.withTextAlign(align.lowercase())
            }
            next
        }
        ed.panel = EditorPanel.Tools
        return ToolStepResult(true, "Added text layer \"$text\" at frame ${ed.frame}.")
    }

    override fun editSelectedText(text: String?, size: Float?, colorHex: String?, align: String?): ToolStepResult {
        val ed = editor() ?: return ToolStepResult(false, "No project is open.")
        val sel = ed.selected ?: return ToolStepResult(false, "No layer is selected.")
        if (sel.kind != "text") return ToolStepResult(false, "Selected layer is '${sel.kind}', not text.")
        ed.editSelected { layer ->
            var next = layer
            if (text != null) next = next.withContent(text)
            if (size != null) next = next.withTextSize(size.coerceIn(4f, 400f))
            if (!colorHex.isNullOrBlank()) next = next.withFill("color", parseHexColor(colorHex, layer.fillColor))
            if (!align.isNullOrBlank() && align.lowercase() in setOf("left", "center", "right")) {
                next = next.withTextAlign(align.lowercase())
            }
            next
        }
        return ToolStepResult(true, "Updated selected text layer.")
    }

    override fun addShapeLayer(shapeQuery: String, colorHex: String?): ToolStepResult {
        val ed = editor() ?: return ToolStepResult(false, "Open a project first to add a shape.")
        ShapeCatalog.load(appContext)
        val q = shapeQuery.trim().lowercase()
        val def = ShapeCatalog.all.firstOrNull { it.id.equals(q, true) || it.name.equals(q, true) }
            ?: ShapeCatalog.all.firstOrNull { it.name.lowercase().contains(q) || it.id.lowercase().contains(q) }
            ?: ShapeCatalog.all.firstOrNull()
            ?: return ToolStepResult(false, "Shape catalog is empty.")
        ed.addShape(def)
        if (!colorHex.isNullOrBlank()) {
            val col = parseHexColor(colorHex, 0xFF6366F1.toInt())
            ed.editSelected { it.withFill("color", col) }
        }
        return ToolStepResult(true, "Added shape \"${def.name}\".")
    }

    override fun listEffects(query: String?): ToolStepResult {
        val defs = engine().effects.value.definitions
        if (defs.isEmpty()) return ToolStepResult(false, "Effect catalog is still loading; try again in a second.")
        val q = query.orEmpty().trim().lowercase()
        val matches = if (q.isEmpty()) defs else defs.filter {
            it.name.lowercase().contains(q) || it.id.lowercase().contains(q)
        }
        if (matches.isEmpty()) return ToolStepResult(true, "No effects matched '$query'.")
        val lines = matches.take(25).joinToString("\n") { "- ${it.name} (id=${it.id})" }
        return ToolStepResult(true, lines)
    }

    override fun applyEffectToSelected(effectIdOrName: String): ToolStepResult {
        val ed = editor() ?: return ToolStepResult(false, "No project is open.")
        val sel = ed.selected ?: return ToolStepResult(false, "Select a layer first.")
        if (!sel.takesEffects) return ToolStepResult(false, "Selected '${sel.kind}' layer does not accept effects.")
        val catalog = engine().effects.value
        val q = effectIdOrName.trim().lowercase()
        val def = catalog.find(effectIdOrName.trim())
            ?: catalog.definitions.firstOrNull { it.name.equals(q, true) }
            ?: catalog.definitions.firstOrNull { it.name.lowercase().contains(q) || it.id.lowercase().contains(q) }
            ?: return ToolStepResult(false, "Effect not found: '$effectIdOrName'. Try list_effects first.")
        ed.editSelected { it.addEffect(def.instance()) }
        return ToolStepResult(true, "Applied effect \"${def.name}\" to \"${sel.label}\".")
    }

    override fun selectLayer(idOrName: String): ToolStepResult {
        val ed = editor() ?: return ToolStepResult(false, "No project is open.")
        val q = idOrName.trim()
        val asId = q.toLongOrNull()
        val target = ed.scene.layers.firstOrNull { asId != null && it.id == asId }
            ?: ed.scene.layers.firstOrNull { it.label.contains(q, ignoreCase = true) || it.content.contains(q, ignoreCase = true) }
            ?: return ToolStepResult(false, "Layer not found: '$idOrName'.")
        ed.selectedId = target.id
        return ToolStepResult(true, "Selected layer \"${target.label}\" (id=${target.id}, kind=${target.kind}).")
    }

    override fun renameSelectedLayer(label: String): ToolStepResult {
        val ed = editor() ?: return ToolStepResult(false, "No project is open.")
        val id = ed.selectedId ?: return ToolStepResult(false, "No layer is selected.")
        ed.renameLayer(id, label.trim())
        return ToolStepResult(true, "Renamed selected layer to \"${label.trim()}\".")
    }

    override fun transformSelected(
        dx: Float?,
        dy: Float?,
        scale: Float?,
        rotation: Float?,
        opacity: Float?,
    ): ToolStepResult {
        val ed = editor() ?: return ToolStepResult(false, "No project is open.")
        if (ed.selected == null) return ToolStepResult(false, "No layer is selected.")
        if (dx != null || dy != null) {
            ed.moveChosen(dx ?: 0f, dy ?: 0f)
        }
        if (scale != null || rotation != null || opacity != null) {
            ed.editSelected { layer ->
                var next = layer
                if (scale != null) {
                    val s = scale.coerceIn(0.05f, 20f)
                    next = next.withTransform("scale", s, s)
                }
                if (rotation != null) next = next.withRotation(rotation)
                if (opacity != null) next = next.withTransform("opacity", opacity.coerceIn(0f, 1f))
                next
            }
        }
        return ToolStepResult(true, "Transformed selected layer.")
    }

    override fun setSelectedFillColor(colorHex: String): ToolStepResult {
        val ed = editor() ?: return ToolStepResult(false, "No project is open.")
        val sel = ed.selected ?: return ToolStepResult(false, "No layer is selected.")
        val col = parseHexColor(colorHex, sel.fillColor)
        ed.editSelected { it.withFill("color", col) }
        return ToolStepResult(true, "Set fill color to $colorHex.")
    }

    override fun toggleSelectedVisibility(action: String): ToolStepResult {
        val ed = editor() ?: return ToolStepResult(false, "No project is open.")
        val id = ed.selectedId ?: return ToolStepResult(false, "No layer is selected.")
        return when (action.trim().lowercase()) {
            "hide" -> { ed.toggleHidden(id); ToolStepResult(true, "Toggled visibility.") }
            "lock" -> { ed.toggleLock(id); ToolStepResult(true, "Toggled lock.") }
            "solo" -> { ed.toggleSolo(id); ToolStepResult(true, "Toggled solo.") }
            else -> ToolStepResult(false, "Use hide, lock, or solo.")
        }
    }

    override fun flipSelected(horizontal: Boolean): ToolStepResult {
        val ed = editor() ?: return ToolStepResult(false, "No project is open.")
        if (ed.selected == null) return ToolStepResult(false, "No layer is selected.")
        ed.flip(horizontal)
        return ToolStepResult(true, "Flipped selected layer ${if (horizontal) "horizontally" else "vertically"}.")
    }

    override fun duplicateSelectedLayer(): ToolStepResult {
        val ed = editor() ?: return ToolStepResult(false, "No project is open.")
        if (ed.selected == null) return ToolStepResult(false, "No layer is selected.")
        ed.duplicateSelected()
        return ToolStepResult(true, "Duplicated selected layer.")
    }

    override fun deleteSelectedLayer(): ToolStepResult {
        val ed = editor() ?: return ToolStepResult(false, "No project is open.")
        val label = ed.selected?.label ?: return ToolStepResult(false, "No layer is selected.")
        ed.deleteSelected()
        return ToolStepResult(true, "Deleted layer \"$label\".")
    }

    override fun trimSelected(side: String): ToolStepResult {
        val ed = editor() ?: return ToolStepResult(false, "No project is open.")
        if (ed.selected == null) return ToolStepResult(false, "No layer is selected.")
        when (side.lowercase()) {
            "trim_start" -> ed.trimStart()
            "trim_end" -> ed.trimEnd()
            else -> return ToolStepResult(false, "Use trim_start or trim_end.")
        }
        return ToolStepResult(true, "Trimmed layer ($side) at frame ${ed.frame}.")
    }

    override fun splitSelected(): ToolStepResult {
        val ed = editor() ?: return ToolStepResult(false, "No project is open.")
        if (ed.selected == null) return ToolStepResult(false, "No layer is selected.")
        ed.split()
        return ToolStepResult(true, "Split layer at frame ${ed.frame}.")
    }

    override fun toggleBookmark(): ToolStepResult {
        val ed = editor() ?: return ToolStepResult(false, "No project is open.")
        ed.toggleBookmark()
        return ToolStepResult(true, "Toggled bookmark at frame ${ed.frame}.")
    }

    override fun seekFrame(frame: Int): ToolStepResult {
        val ed = editor() ?: return ToolStepResult(false, "No project is open.")
        val clamped = frame.coerceIn(0, maxOf(ed.scene.lastFrame, 0))
        ed.frame = clamped
        return ToolStepResult(true, "Moved playhead to frame $clamped.")
    }

    override fun setPlayback(playing: Boolean?): ToolStepResult {
        val ed = editor() ?: return ToolStepResult(false, "No project is open.")
        ed.playing = playing ?: !ed.playing
        return ToolStepResult(true, if (ed.playing) "Playback started." else "Playback paused.")
    }

    override fun undo(): ToolStepResult {
        val ed = editor() ?: return ToolStepResult(false, "No project is open.")
        if (!ed.canUndo) return ToolStepResult(false, "Nothing to undo.")
        ed.undo()
        return ToolStepResult(true, "Undid last edit.")
    }

    override fun redo(): ToolStepResult {
        val ed = editor() ?: return ToolStepResult(false, "No project is open.")
        if (!ed.canRedo) return ToolStepResult(false, "Nothing to redo.")
        ed.redo()
        return ToolStepResult(true, "Redid edit.")
    }

    override fun openEditorPanel(panel: String): ToolStepResult {
        val ed = editor() ?: return ToolStepResult(false, "No project is open.")
        return when (panel.trim().lowercase()) {
            "effects" -> { ed.effectBrowserOpen = true; ToolStepResult(true, "Opened Effects browser.") }
            "transform" -> { ed.panel = EditorPanel.MoveTransform; ToolStepResult(true, "Opened Transform panel.") }
            "color" -> { ed.panel = EditorPanel.ColorFill; ToolStepResult(true, "Opened Color panel.") }
            "text" -> { ed.panel = EditorPanel.EditText; ToolStepResult(true, "Opened Text panel.") }
            "shape" -> { ed.panel = EditorPanel.EditShape; ToolStepResult(true, "Opened Shape panel.") }
            "border" -> { ed.panel = EditorPanel.BorderShadow; ToolStepResult(true, "Opened Border & Shadow panel.") }
            "blending" -> { ed.panel = EditorPanel.Blending; ToolStepResult(true, "Opened Blending panel.") }
            "speed" -> { ed.panel = EditorPanel.Speed; ToolStepResult(true, "Opened Speed panel.") }
            "export" -> { ed.exportOpen = true; ToolStepResult(true, "Opened Export screen.") }
            "media" -> { ed.mediaBrowserOpen = true; ToolStepResult(true, "Opened Media browser.") }
            "presets" -> { ed.presetsOpen = true; ToolStepResult(true, "Opened Presets.") }
            "history" -> { ed.historyOpen = true; ToolStepResult(true, "Opened Version History.") }
            "captions" -> { ed.captionsOpen = true; ToolStepResult(true, "Opened Captions.") }
            "camera" -> { ed.cameraOpen = true; ToolStepResult(true, "Opened Camera.") }
            else -> ToolStepResult(false, "Unknown panel '$panel'.")
        }
    }

    override fun onUiChanged() {
        uiRefresh()
    }

    private fun findProjectId(idOrTitle: String): Pair<String, String>? {
        val q = idOrTitle.trim()
        val list = runCatching { store().list() }.getOrDefault(emptyList())
        val hit = list.firstOrNull { it.id == q }
            ?: list.firstOrNull { it.title.equals(q, ignoreCase = true) }
            ?: list.firstOrNull { it.title.contains(q, ignoreCase = true) }
        return hit?.let { it.id to it.title }
    }

    private fun buildEditorSummaryText(ed: EditorState): String = buildString {
        val sc = ed.scene
        append("Open Project: \"${ed.project.title}\" (id=${ed.projectId})\n")
        append("Canvas: ${sc.width}x${sc.height} @ ${sc.fps}fps | Frame: ${ed.frame}/${sc.lastFrame} | Duration: ${sc.totalTime}ms\n")
        append("Selected layer: ${ed.selected?.let { "${it.label} (id=${it.id}, kind=${it.kind})" } ?: "none"}\n")
        append("Layers (${sc.layers.size}): ")
        if (sc.layers.isEmpty()) {
            append("none")
        } else {
            append(sc.layers.take(25).joinToString(", ") { "${it.label}[${it.kind},id=${it.id}]" })
        }
        append("\n")
    }

    private fun parseHexColor(raw: String, fallback: Int): Int {
        val cleaned = raw.trim().removePrefix("#")
        return runCatching {
            when (cleaned.length) {
                6 -> (0xFF000000L or cleaned.toLong(16)).toInt()
                8 -> cleaned.toLong(16).toInt()
                else -> fallback
            }
        }.getOrDefault(fallback)
    }
}
