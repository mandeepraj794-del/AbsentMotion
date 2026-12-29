package app.automotion.ios

import android.content.Context
import androidx.compose.ui.input.key.Key
import app.automotion.desk.DeskMenuHost
import app.automotion.desk.DeskMenuItem
import app.automotion.desk.DeskShortcuts
import app.automotion.desk.MenuKey
import app.automotion.desk.ModifierKeys
import app.automotion.desk.Shortcut
import app.automotion.desk.ShortcutPlatform
import app.automotion.desk.deskMenus
import app.automotion.desk.shortcutText
import app.automotion.editor.EditorState
import app.automotion.i18n.AppText
import app.automotion.ui.editor.MediaPicks
import app.automotion.ui.home.HomeChrome
import app.automotion.ui.home.Updates
import java.io.File

enum class MenuPage { Settings, Help, Shortcuts, About, CrashLogs }

class IosMenu(private val app: IosAppState, private val upload: () -> Unit) : DeskMenuHost {
    override val context: Context get() = app.context
    override val editor: EditorState? get() = app.editor
    override val canStartProject: Boolean get() = editor == null && app.firstRun == null && app.editingTemplate == null && app.exportingFromList == null && app.menuPage == null && !app.opening
    override val canImportLink: Boolean get() = canStartProject && app.projectLinkInput == null
    override val linkedFolders: List<Pair<String, () -> Unit>> get() = IosFolders.changes.let { IosFolders.folders() }.map { path -> File(path).name to { IosFolders.unlink(path) } }
    override fun newProject() { HomeChrome.newAsked = true }
    override fun openSettings() { app.menuPage = MenuPage.Settings }
    override fun importMedia() = MediaPicks.openFiles()
    override fun importProjects() = upload()
    override fun importLink() { app.projectLinkInput = "" }
    override fun closeProject() = app.leave()
    override fun openHelp() { app.menuPage = MenuPage.Help }
    override fun checkForUpdate() = Updates.check(context, app.settings, manual = true)
    override fun openShortcuts() { app.menuPage = MenuPage.Shortcuts }
    override fun openAbout() { app.menuPage = MenuPage.About }
    override fun openCrashLogs() { app.menuPage = MenuPage.CrashLogs }

    fun menus(): List<DeskMenuItem> = deskMenus(this)
    fun divides(item: DeskMenuItem): Boolean = item === DeskMenuItem.Separator
    fun keys(item: DeskMenuItem): String? = item.action?.let(DeskShortcuts::text)?.ifEmpty { null }
    fun run(item: DeskMenuItem) = Reads.together { item.run() }

    fun global(action: Shortcut): Boolean {
        when (action) {
            Shortcut.NewProject -> if (canStartProject && !HomeChrome.covered) newProject() else return false
            Shortcut.Settings -> if (app.menuPage == null && app.firstRun == null && !HomeChrome.covered) openSettings() else return false
            else -> return false
        }
        return true
    }
}

class ShortcutGroup(val name: String, val actions: List<Shortcut>)

object ShortcutEdit {
    private val idle = setOf(Shortcut.ZoomIn, Shortcut.ZoomOut, Shortcut.ActualSize)

    val groups: List<ShortcutGroup> get() = DeskShortcuts.shown.filter { it !in idle }.groupBy { it.group }.map { ShortcutGroup(AppText.get(it.key), it.value) }
    val changed: Boolean get() = DeskShortcuts.custom.isNotEmpty()
    fun changed(action: Shortcut): Boolean = action in DeskShortcuts.custom
    fun text(action: Shortcut): String = DeskShortcuts.text(action)
    fun chord(code: Long, command: Boolean, alt: Boolean, shift: Boolean, ctrl: Boolean): MenuKey? = Key(code).takeIf { it !in ModifierKeys }?.let { MenuKey(it, command, alt, shift, ctrl) }
    fun text(key: MenuKey): String = shortcutText(key, ShortcutPlatform.mac)
    fun clash(action: Shortcut, keys: List<MenuKey>): String? = DeskShortcuts.conflict(action, keys)?.text
    fun assign(action: Shortcut, keys: List<MenuKey>) = Reads.together { DeskShortcuts.assign(action, keys) }
    fun resetAll() = Reads.together { DeskShortcuts.resetAll() }
}
