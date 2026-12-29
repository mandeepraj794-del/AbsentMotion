package app.automotion.pc

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.*
import app.automotion.desk.DeskAppState
import app.automotion.model.Scene
import app.automotion.library.CommunityInfo
import app.automotion.library.ImportReport
import app.automotion.library.reportText
import app.automotion.ui.home.ImportDialog
import app.automotion.ui.home.TemplateEditor
import app.automotion.ui.tutorial.OfferDialog
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import app.automotion.platform.Context
import app.automotion.ui.editor.LocalTablet
import app.automotion.ui.editor.LocalWide
import app.automotion.ui.editor.TransitionSheet
import app.automotion.ui.home.CrashLogsScreen
import app.automotion.ui.home.SettingsPage
import app.automotion.ui.home.TrimScreen
import app.automotion.ui.home.ExtractAudioScreen
import app.automotion.ui.home.CompressScreen
import app.automotion.ui.home.GifScreen
import app.automotion.ui.home.DownloaderScreen
import app.automotion.ui.home.NewProjectSheet
import app.automotion.ui.home.ReportDialog
import app.automotion.ui.home.VersionHistory
import app.automotion.ui.home.ClosedDialog
import app.automotion.ui.home.OpenFailedDialog
import app.automotion.ui.home.UpdateAskDialog
import app.automotion.ui.home.WideUpdateCard
import app.automotion.ui.home.UpdateOfferContent
import app.automotion.ui.home.UpdateAnswer
import app.automotion.ui.home.Release
import app.automotion.ui.home.ApkAsset
import app.automotion.ui.home.HomeIcons
import app.automotion.ui.home.WhatsNew
import app.automotion.ui.home.WhatsNewDialog
import app.automotion.ui.adaptive.AdaptiveWindow
import app.automotion.ui.onboarding.FirstRun
import app.automotion.ui.onboarding.Onboarding
import app.automotion.ui.onboarding.OnboardingStep
import app.automotion.ui.theme.Am
import java.io.File
import javax.imageio.ImageIO
import kotlinx.coroutines.runBlocking
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class AdaptivePagesShotsTest {
    init { System.setProperty("am.data", File("build/adaptive-pages-data").absolutePath) }
    private val sizes = listOf(1280 to 800, 1920 to 1080)

    private fun ComposeUiTest.shot(name: String, w: Int, h: Int) {
        waitForIdle()
        mainClock.advanceTimeBy(1000)
        val dir = File("build/ui-shots/adaptive").also { it.mkdirs() }
        ImageIO.write(onAllNodes(isRoot()).onFirst().captureToImage().toAwtImage(), "png", dir.resolve("$name-${w}x$h.png"))
    }

    @Test fun onboarding() {
        val app = DeskAppState()
        for ((w, h) in sizes) for ((step, label) in listOf(
            OnboardingStep.Language to "Choose your language",
            OnboardingStep.Look to "Select your theme",
            OnboardingStep.Check to "Check what this device can do",
        )) {
            runSkikoComposeUiTest(size = Size(w.toFloat(), h.toFloat())) {
                setContent { Onboarding(app.settings, FirstRun(step), { error("Not started") }) {} }
                onNodeWithText(label).assertExists()
                shot("onboarding-${step.name.lowercase()}", w, h)
            }
        }
    }

    @Test fun settings() {
        val app = DeskAppState()
        for ((w, h) in sizes) runSkikoComposeUiTest(size = Size(w.toFloat(), h.toFloat())) {
            setContent {
                SettingsPage(app.settings, onRestored = {}) {}
            }
            onNodeWithText("Settings").assertExists()
            shot("settings", w, h)
            onNodeWithText("Backup").performClick()
            shot("settings-backup", w, h)
        }
    }

    @Test fun crashLogs() {
        val folder = Context().filesDir.resolve("crashlogs")
        folder.mkdirs()
        val log = folder.resolve("1700000000000_Error.txt")
        log.writeText("Example crash detail")
        try {
            for ((w, h) in sizes) runSkikoComposeUiTest(size = Size(w.toFloat(), h.toFloat())) {
                setContent {
                    CompositionLocalProvider(LocalWide provides true, LocalTablet provides true) {
                        Box(Modifier.fillMaxSize().background(Am.HomeBg))
                        CrashLogsScreen {}
                    }
                }
                waitUntil(timeoutMillis = 10000) { onAllNodesWithText("It hit an error it could not recover from.").fetchSemanticsNodes().isNotEmpty() }
                onAllNodesWithText("It hit an error it could not recover from.").onFirst().performClick()
                waitUntil(timeoutMillis = 10000) { onAllNodesWithText("Example crash detail").fetchSemanticsNodes().isNotEmpty() }
                shot("crash-logs", w, h)
            }
        } finally { log.delete() }
    }

    @Test fun tools() {
        val app = DeskAppState()
        for ((w, h) in sizes) for (page in listOf("trim", "extract", "compress", "gif", "downloader")) {
            runSkikoComposeUiTest(size = Size(w.toFloat(), h.toFloat())) {
                setContent {
                    Box(Modifier.fillMaxSize().background(Am.HomeBg))
                    when (page) {
                        "trim" -> TrimScreen {}
                        "extract" -> ExtractAudioScreen {}
                        "compress" -> CompressScreen {}
                        "gif" -> GifScreen {}
                        else -> DownloaderScreen(app.store, app.settings, {}, {}, {})
                    }
                }
                shot("tool-$page", w, h)
            }
        }
    }

    @Test fun newProjectTablet() {
        val app = DeskAppState()
        for ((w, h) in sizes) runSkikoComposeUiTest(size = Size(w.toFloat(), h.toFloat())) {
            setContent {
                CompositionLocalProvider(LocalTablet provides true) {
                    NewProjectSheet(app.store, app.settings, emptyList(), false, 0, {}, {})
                }
            }
            onNodeWithText("New project").assertExists()
            shot("new-project-tablet", w, h)
        }
    }

    @Test fun report() {
        for ((w, h) in sizes) runSkikoComposeUiTest(size = Size(w.toFloat(), h.toFloat())) {
            setContent {
                Box(Modifier.fillMaxSize().background(Am.HomeBg))
                ReportDialog("Example report") {}
            }
            onNodeWithText("Copy and Report").assertExists()
            shot("report", w, h)
        }
    }

    @Test fun projectSafety() {
        val app = DeskAppState()
        val xml = File("../testdata/scenes/styles.xml").readText()
        val id = app.store.create(Scene.parse(xml))
        val folder = app.store.versions.dir(id).also { it.mkdirs() }
        repeat(4) { folder.resolve("${1700000000000L + it * 60000}.xml").writeText(xml) }
        for ((w, h) in sizes) runSkikoComposeUiTest(size = Size(w.toFloat(), h.toFloat())) {
            setContent {
                Box(Modifier.fillMaxSize().background(Am.HomeBg))
                VersionHistory(app.store, id, "Example project", app.engine, {}, damaged = true) {}
            }
            waitUntil(timeoutMillis = 10000) { onAllNodesWithText("Restore").fetchSemanticsNodes().size == 4 }
            shot("project-safety", w, h)
        }
    }

    @Test fun recoveryNotices() {
        for ((w, h) in sizes) {
            runSkikoComposeUiTest(size = Size(w.toFloat(), h.toFloat())) {
                setContent {
                    Box(Modifier.fillMaxSize().background(Am.HomeBg))
                    ClosedDialog(null, "Example project", null, {}, {}, {})
                }
                onNodeWithText("Restore").assertExists()
                shot("recovery-notice", w, h)
            }
            runSkikoComposeUiTest(size = Size(w.toFloat(), h.toFloat())) {
                setContent {
                    Box(Modifier.fillMaxSize().background(Am.HomeBg))
                    OpenFailedDialog({}, null) {}
                }
                onNodeWithText("Version history").assertExists()
                shot("open-failed", w, h)
            }
        }
    }

    @Test fun updateWindows() {
        val app = DeskAppState()
        for ((w, h) in sizes) {
            runSkikoComposeUiTest(size = Size(w.toFloat(), h.toFloat())) {
                setContent {
                    Box(Modifier.fillMaxSize().background(Am.HomeBg))
                    UpdateAskDialog(app.settings)
                }
                onNodeWithText("Check for a new version each time the app opens").assertExists()
                shot("update-ask", w, h)
            }
            runSkikoComposeUiTest(size = Size(w.toFloat(), h.toFloat())) {
                setContent {
                    AdaptiveWindow(1000.dp, 440.dp) {
                        val release = Release("5.2.0", "https://example.com", ApkAsset("update.apk", "https://example.com", 120L * 1024 * 1024, null, null))
                        WideUpdateCard(HomeIcons.ArrowDown, "AutoMotion 5.2.0 is available", null) {
                            UpdateOfferContent(UpdateAnswer.Available(release), "5.1.1", false, null, {}, {}, {})
                        }
                    }
                }
                onNodeWithText("Download update").assertExists()
                shot("update-available", w, h)
            }
        }
    }

    @Test fun whatsNew() {
        val notes = WhatsNew.parse(File("../shared/assets/whats-new/5.1.1.md").readText())
        for ((w, h) in sizes) runSkikoComposeUiTest(size = Size(w.toFloat(), h.toFloat())) {
            setContent {
                Box(Modifier.fillMaxSize().background(Am.HomeBg))
                WhatsNewDialog(notes) {}
            }
            onNodeWithText(notes.title).assertExists()
            onNodeWithText("New features").assertExists()
            shot("whats-new", w, h)
            onNodeWithText("Improvements").performClick()
            shot("whats-new-expanded", w, h)
        }
    }

    @Test fun importSheets() {
        val bytes = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(320, 180, BufferedImage.TYPE_INT_RGB), "png", it) }.toByteArray()
        val community = CommunityInfo("Example item", "Example creator", "An example community item description.", listOf("Motion", "Design"), bytes)
        val section = listOf(reportText("Import details") to listOf(reportText("Example imported project")))
        for ((w, h) in sizes) for (withCommunity in listOf(false, true)) runSkikoComposeUiTest(size = Size(w.toFloat(), h.toFloat())) {
            val report = ImportReport("example", "Example project", false, section, community = community.takeIf { withCommunity })
            setContent {
                Box(Modifier.fillMaxSize().background(Am.HomeBg))
                ImportDialog(listOf(report), {}, {})
            }
            onNodeWithText("Import details").assertExists()
            if (withCommunity) onNodeWithText("Example item").assertExists()
            shot(if (withCommunity) "community-import" else "bundle-import", w, h)
        }
    }

    @Test fun templateEditor() {
        val app = DeskAppState()
        val folder = Context().filesDir.resolve("templates/adaptive-shot").also { it.mkdirs() }
        folder.resolve("scene.xml").writeText(File("../testdata/scenes/media.xml").readText())
        try {
            for ((w, h) in sizes) runSkikoComposeUiTest(size = Size(w.toFloat(), h.toFloat())) {
                setContent { TemplateEditor("adaptive-shot", app.engine, app.settings, {}, {}) }
                waitUntil(timeoutMillis = 10000) { onAllNodesWithText("Media slots").fetchSemanticsNodes().isNotEmpty() }
                shot("template-editor", w, h)
            }
        } finally { folder.deleteRecursively() }
    }

    @Test fun tutorialOffer() {
        for ((w, h) in sizes) runSkikoComposeUiTest(size = Size(w.toFloat(), h.toFloat())) {
            setContent {
                Box(Modifier.fillMaxSize().background(Am.HomeBg))
                OfferDialog({}, {}, {})
            }
            onNodeWithText("Start the tour").assertExists()
            shot("tutorial-offer", w, h)
        }
    }

    @Test fun motion() {
        val app = DeskAppState()
        val id = app.store.create(Scene.parse(File("../testdata/scenes/styles.xml").readText()))
        val state = runBlocking { app.openNow(id)!! }
        val ids = state.scene.layers.take(2).map { it.id }
        for ((w, h) in sizes) runSkikoComposeUiTest(size = Size(w.toFloat(), h.toFloat())) {
            setContent {
                CompositionLocalProvider(LocalWide provides true, LocalTablet provides true) {
                    Box(Modifier.fillMaxSize().background(Am.HomeBg))
                    TransitionSheet(state, ids[0], ids[1]) {}
                }
            }
            onNodeWithText("Transition").assertExists()
            shot("motion", w, h)
        }
    }
    @Test fun editorPages() {
        val desk = DeskAppState()
        val id = desk.store.create(Scene.parse(File("../testdata/scenes/styles.xml").readText()))
        val state = runBlocking { desk.openNow(id)!! }
        state.selectedId = state.scene.layers.first().id
        val ids = state.scene.layers.take(2).map { it.id }.toSet()
        val fonts = app.automotion.fonts.FontLibrary(Context())
        for ((w, h) in sizes) for (page in listOf("stretch", "voice", "captions", "presets", "effects", "colour", "fonts")) {
            runSkikoComposeUiTest(size = Size(w.toFloat(), h.toFloat())) {
                setContent {
                    CompositionLocalProvider(LocalWide provides true, LocalTablet provides true) {
                        Box(Modifier.fillMaxSize().background(Am.HomeBg))
                        when (page) {
                            "stretch" -> app.automotion.ui.editor.StretchSheet(state, ids) {}
                            "voice" -> app.automotion.ui.editor.VoiceSheet(state) {}
                            "captions" -> app.automotion.ui.editor.CaptionsSheet(state) {}
                            else -> AdaptiveWindow {
                                when (page) {
                                    "presets" -> app.automotion.ui.editor.PresetScreen(state)
                                    "effects" -> app.automotion.ui.editor.effects.EffectBrowser(state)
                                    "colour" -> app.automotion.ui.editor.panels.FullColorPicker(state, app.automotion.editor.FullColor(0xFF4488CC.toInt()) { _, _ -> })
                                    "fonts" -> app.automotion.ui.editor.FontBrowser(fonts, {}, {})
                                }
                            }
                        }
                    }
                }
                when (page) {
                    "stretch" -> onNodeWithText("Stretch Timing").assertExists()
                    "voice" -> onNodeWithText("Text to Speech").assertExists()
                    "captions" -> onNodeWithText("Generate").assertExists()
                    "presets" -> onNodeWithText("Try a Preset").assertExists()
                    "effects" -> onNodeWithText("Effects Library").assertExists()
                    "colour" -> onNodeWithContentDescription("Color sliders").assertExists()
                    "fonts" -> onNodeWithText("All Fonts").assertExists()
                }
                shot("editor-$page", w, h)
                if (page == "colour") {
                    onNodeWithContentDescription("Color sliders").performClick()
                    shot("editor-colour-sliders", w, h)
                }
            }
        }
    }

}
