package app.automotion.pc

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import java.util.prefs.Preferences
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import app.automotion.model.Scene
import app.automotion.pc.engine.DesktopEngine
import app.automotion.pc.platform.DesktopPlatform
import app.automotion.desk.DeskApp
import app.automotion.desk.DeskAppState
import app.automotion.desk.DeskBack
import app.automotion.desk.DeskFiles
import app.automotion.desk.DeskExportMini
import app.automotion.desk.DeskInstance
import app.automotion.desk.DeskOpen
import app.automotion.desk.DeskOs
import app.automotion.desk.DeskTaskbar
import app.automotion.desk.DeskTyping
import app.automotion.desk.DeskWindow
import app.automotion.export.DeskExports
import app.automotion.export.ExportRun
import app.automotion.desk.DeskKeys
import app.automotion.desk.DeskMenus
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.roundToInt

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
fun main(args: Array<String>) {
    System.getProperty("am.startMarker")?.let { runCatching { File(it).delete() } }
    if ("--mcp" in args) { app.automotion.pc.mcp.runMcp(); System.exit(0); return }
    if (args.firstOrNull() == app.automotion.engine.GpuGuard.PROBE) { app.automotion.engine.GpuGuard.probeChild(); return }
    if (args.firstOrNull() == app.automotion.export.EncoderGuard.PROBE) { app.automotion.export.EncoderGuard.probeChild(); return }
    app.automotion.desk.DeskMemory.tune()
    System.setProperty("apple.awt.application.appearance", "system")
    app.automotion.ui.home.localFeed()?.let { app.automotion.ui.home.Updates.source = it }
    app.automotion.ui.home.localCommunity()?.let { app.automotion.library.CommunityFeed.source = it }
    when (args.firstOrNull()) {
        "--warmup" -> { warmup(); return }
        "--scene-check" -> { sceneCheck(); return }
        "--render-check" -> { renderCheck(); return }
        "--render" -> {
            val source = File(args[1])
            DesktopEngine(DesktopPlatform.assets(), System.getProperty("am.repo")?.let(::File)).use { engine ->
                val scene = Scene.parse(source.readText())
                engine.setScene(scene, source.parentFile)
                val scale = minOf(1.0, 1200.0 / maxOf(scene.width, scene.height))
                ImageIO.write(engine.render(args.getOrNull(3)?.toIntOrNull() ?: 0, (scene.width * scale).roundToInt(), (scene.height * scale).roundToInt()), "png", File(args[2]))
                println("Effects loaded: ${engine.definitions.size - engine.loadErrors.size}; failures: ${engine.loadErrors}")
            }
            return
        }
    }
    java.util.Locale.setDefault(app.automotion.desk.Strings.locale)
    val files = DeskOpen.fromArguments(args)
    if (!DeskInstance.claim(files)) return
    runCatching { app.automotion.engine.GpuGuard.start() }
    runCatching { app.automotion.export.EncoderGuard.start() }
    DeskOpen.offer(files)
    DeskOpen.listenForFiles()
    DeskInstance.serve { DeskOpen.offer(it); DeskOpen.raise() }
    Runtime.getRuntime().addShutdownHook(Thread { DeskOs.stopTools(); runCatching { app.automotion.pc.mcp.McpLocks.hold(null) } })
    app.automotion.Tier.hashCode()
    app.automotion.desk.DeskWrap.install()
    application {
        val prefs = remember { Preferences.userNodeForPackage(DesktopPlatform::class.java) }
        val placed = remember {
            val saved = if (prefs.getInt("windowWidth", 0) > 0) java.awt.Rectangle(prefs.getInt("windowX", 0), prefs.getInt("windowY", 0), prefs.getInt("windowWidth", 0), prefs.getInt("windowHeight", 0)) else null
            val (screens, primary) = DeskWindow.screens()
            DeskWindow.place(saved, screens, primary, 800, 560)
        }
        val state = rememberWindowState(
            placement = if (prefs.getBoolean("windowMaximized", false)) WindowPlacement.Maximized else WindowPlacement.Floating,
            position = WindowPosition(placed.x.dp, placed.y.dp), width = placed.width.dp, height = placed.height.dp,
        )
        val desk = remember { DeskAppState() }
        val scope = rememberCoroutineScope()
        remember { desk.quitNow = { app.automotion.ui.home.UpdateInstall.rearm(); exitApplication() } }
        LaunchedEffect(desk.settings.discordStatus) { DiscordPresence.enable(desk.settings.discordStatus) }
        LaunchedEffect(desk.editor?.projectId) { app.automotion.pc.mcp.McpLocks.hold(desk.editor?.projectId) }
        LaunchedEffect(desk.settings.dragPastEdge) { app.automotion.desk.DeskWrap.edges.on = desk.settings.dragPastEdge && app.automotion.platform.PlatformFeatures.dragPastEdge }
        LaunchedEffect(DeskOpen.raised.intValue) { if (DeskOpen.raised.intValue > 0) desk.hidden = false }
        DisposableEffect(Unit) {
            val platform = runCatching { java.awt.Desktop.getDesktop().takeIf { java.awt.Desktop.isDesktopSupported() && it.isSupported(java.awt.Desktop.Action.APP_QUIT_HANDLER) } }.getOrNull()
            platform?.setQuitHandler { _, response ->
                if (ExportRun.running) { response.cancelQuit(); desk.requestQuit() }
                else scope.launch { if (desk.shutdown()) { app.automotion.ui.home.UpdateInstall.rearm(); response.performQuit() } else { response.cancelQuit(); desk.afterClose = desk.quitNow } }
            }
            val reopen = object : java.awt.desktop.AppReopenedListener { override fun appReopened(e: java.awt.desktop.AppReopenedEvent) { desk.hidden = false } }
            val events = runCatching { java.awt.Desktop.getDesktop().takeIf { java.awt.Desktop.isDesktopSupported() && it.isSupported(java.awt.Desktop.Action.APP_EVENT_REOPENED) } }.getOrNull()
            events?.addAppEventListener(reopen)
            onDispose { runCatching { platform?.setQuitHandler(null) }; runCatching { events?.removeAppEventListener(reopen) } }
        }
        LaunchedEffect(DeskExports.running, (DeskExports.fraction * 100).toInt()) { DeskTaskbar.progress(if (DeskExports.running) (DeskExports.fraction * 100).toInt() else null) }
        if (desk.hidden) Window(onCloseRequest = desk::requestQuit, title = "AutoMotion", state = rememberWindowState(position = WindowPosition(Alignment.Center), width = 460.dp, height = 220.dp), resizable = false) {
            remember(window) { DeskWindow.secondary(window) }
            DeskExportMini(desk)
        }
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.window.LocalWindowExceptionHandlerFactory provides app.automotion.pc.engine.NativeLoad.errors) { Window(onCloseRequest = desk::requestQuit, visible = !desk.hidden, title = "AutoMotion", state = state,
            onPreviewKeyEvent = { it.type == KeyEventType.KeyDown && it.key == Key.Escape && DeskTyping.active == 0 && DeskBack.back() || DeskKeys.handle(desk, it) },
            onKeyEvent = { it.type == KeyEventType.KeyDown && it.key == Key.Escape && DeskTyping.active > 0 && DeskBack.back() || app.automotion.desk.DeskGlobalKeys.handle(desk, it) }) {
            DeskFiles.window = window
            LaunchedEffect(window, app.automotion.desk.DeskScale.percent) {
                val factor = app.automotion.desk.DeskScale.percent / 100f
                window.minimumSize = java.awt.Dimension((820 * factor).roundToInt(), (560 * factor).roundToInt())
            }
            remember(window) { DeskWindow.attach(window) }
            LaunchedEffect(window) { app.automotion.desk.copyDrops(window) }
            if (DeskOs.mac) DeskMenus(desk)
            DisposableEffect(window) {
                val listener = object : ComponentAdapter() {
                    private fun save() {
                        if (!window.isShowing || window.extendedState != java.awt.Frame.NORMAL) return
                        prefs.putInt("windowWidth", window.width); prefs.putInt("windowHeight", window.height)
                        prefs.putInt("windowX", window.x); prefs.putInt("windowY", window.y)
                    }
                    override fun componentMoved(e: ComponentEvent) = save()
                    override fun componentResized(e: ComponentEvent) = save()
                }
                val maximized = java.awt.event.WindowStateListener { prefs.putBoolean("windowMaximized", it.newState and java.awt.Frame.MAXIMIZED_BOTH == java.awt.Frame.MAXIMIZED_BOTH) }
                window.addComponentListener(listener)
                window.addWindowStateListener(maximized)
                onDispose { window.removeComponentListener(listener); window.removeWindowStateListener(maximized) }
            }
            app.automotion.ui.theme.ThemeFadeHost { app.automotion.ui.theme.FollowSystemTheme(desk.settings); app.automotion.ui.theme.UiFontHost(desk.settings) { DeskApp(desk) } }
        } }
    }
}
