package app.automotion.pc

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import app.automotion.R
import app.automotion.desk.DeskAppState
import app.automotion.export.ExportRun
import app.automotion.ui.theme.Am
import app.automotion.ui.theme.FollowSystemTheme
import app.automotion.ui.theme.Palette
import app.automotion.ui.theme.ThemeFadeHost
import app.automotion.ui.theme.Themes
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

@OptIn(ExperimentalTestApi::class)
class ThemeFollowTest {
    private fun fresh(name: String): DeskAppState {
        System.setProperty("am.data", File("build/$name-data").also { it.deleteRecursively(); it.mkdirs() }.absolutePath)
        System.setProperty("am.systemDark", "false")
        return DeskAppState()
    }

    @org.junit.After fun restore() {
        System.setProperty("am.systemDark", "false")
        Am.palette = Palette.AutoMotion
    }

    @Test fun aNewInstallStartsOnSystemDefaultAndFollowsTheDevice() = runComposeUiTest {
        val settings = fresh("theme-follow").settings
        assertEquals(Themes.SYSTEM, settings.theme)
        assertEquals(Themes.SYSTEM, settings.themes.first().first)
        assertEquals(Palette.AutoMotion, Am.palette)
        setContent { ThemeFadeHost { FollowSystemTheme(settings) } }
        System.setProperty("am.systemDark", "true")
        mainClock.advanceTimeBy(4000)
        waitForIdle()
        mainClock.advanceTimeBy(1000)
        assertEquals(Palette.Dark, Am.palette)
        System.setProperty("am.systemDark", "false")
        mainClock.advanceTimeBy(4000)
        waitForIdle()
        mainClock.advanceTimeBy(1000)
        assertEquals(Palette.AutoMotion, Am.palette)
    }

    @Test fun theDeviceThemeWaitsForARunningExport() = runComposeUiTest {
        val app = fresh("theme-busy")
        val settings = app.settings
        setContent { ThemeFadeHost { FollowSystemTheme(settings) } }
        ExportRun.begin(app.context, R.string.export_running) {}
        try {
            System.setProperty("am.systemDark", "true")
            mainClock.advanceTimeBy(10000)
            waitForIdle()
            assertEquals(Palette.AutoMotion, Am.palette)
        } finally {
            ExportRun.end(true)
        }
        mainClock.advanceTimeBy(2000)
        waitForIdle()
        mainClock.advanceTimeBy(1000)
        assertEquals(Palette.Dark, Am.palette)
    }

    @Test fun aChosenThemeIgnoresTheDevice() = runComposeUiTest {
        val settings = fresh("theme-fixed").settings
        settings.theme = Themes.DEFAULT
        setContent { ThemeFadeHost { FollowSystemTheme(settings) } }
        System.setProperty("am.systemDark", "true")
        mainClock.advanceTimeBy(5000)
        waitForIdle()
        assertEquals(Palette.AutoMotion, Am.palette)
    }
}

@OptIn(ExperimentalTestApi::class)
class ThemeChosenDarkTest {
    @org.junit.After fun restore() {
        System.setProperty("am.systemDark", "false")
        Am.palette = Palette.AutoMotion
    }

    @Test fun darkChosenInSettingsAppliesNowAndAfterARestartWhateverTheDeviceSays() = runComposeUiTest {
        System.setProperty("am.data", File("build/theme-dark-data").also { it.deleteRecursively(); it.mkdirs() }.absolutePath)
        System.setProperty("am.systemDark", "false")
        val desk = DeskAppState()
        val settings = desk.settings
        setContent { ThemeFadeHost { FollowSystemTheme(settings) } }
        waitForIdle()
        app.automotion.ui.theme.ThemeFade.change { settings.theme = "Dark" }
        mainClock.advanceTimeBy(2000)
        waitForIdle()
        assertEquals(Palette.Dark, Am.palette)
        Am.palette = Palette.AutoMotion
        assertEquals("Dark", app.automotion.library.AppSettings(desk.context).theme)
        assertEquals(Palette.Dark, Am.palette)
    }
}
