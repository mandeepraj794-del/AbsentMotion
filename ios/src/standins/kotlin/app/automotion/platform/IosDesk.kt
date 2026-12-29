package app.automotion.platform

import app.automotion.audio.AudioTake

fun desktopFrameReader(context: Context, uri: String): app.automotion.media.DesktopFrameInput = app.automotion.media.DeskFrameReader(context, uri)

fun startAudioTake(context: Context): AudioTake {
    val native = app.automotion.ios.IosHost.native ?: throw java.io.IOException("no microphone")
    val file = java.io.File(context.cacheDir, "voice-${System.currentTimeMillis()}.m4a")
    if (!native.recordStart(file.path)) throw java.io.IOException("the microphone did not start")
    return object : AudioTake {
        override val file = file
        override val mime = "audio/mp4"
        override val peak: Float get() = native.recordPeak()
        override fun pause() = native.recordPause(true)
        override fun resume() = native.recordPause(false)
        override fun stop() = native.recordStop()
        override fun close() { try { stop() } finally { file.delete() } }
    }
}
