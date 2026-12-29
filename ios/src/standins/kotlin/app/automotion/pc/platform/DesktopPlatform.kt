package app.automotion.pc.platform

import java.io.File

object DesktopPlatform {
    val windows = false
    val mac = false
    val dataDir: File get() = app.automotion.ios.IosOs.dataDir
    fun assets(): File = android.content.AssetManager.root()
}
