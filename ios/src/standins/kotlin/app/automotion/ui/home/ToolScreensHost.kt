package app.automotion.ui.home

import app.automotion.ios.fromSwift
import android.content.Desk
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.automotion.R
import app.automotion.ai.AiDevice
import app.automotion.ai.AiEnhance
import app.automotion.ai.EnhanceOptions
import app.automotion.ai.aiEstimate
import app.automotion.ai.imageEstimateText
import app.automotion.model.MediaDeclaration
import app.automotion.model.XmlNode
import app.automotion.tools.AudioJob
import app.automotion.tools.Compressed
import app.automotion.tools.GifJob
import app.automotion.tools.MergeClip
import app.automotion.tools.MergeJob
import app.automotion.tools.PictureFormat
import app.automotion.tools.PickedMedia
import app.automotion.tools.PictureJob
import app.automotion.tools.TrimJob
import app.automotion.tools.VideoJob
import app.automotion.tools.compressFolder
import app.automotion.tools.compressPicture
import app.automotion.tools.compressVideo
import app.automotion.tools.convertPicture
import app.automotion.tools.extractAudio
import app.automotion.tools.makeGif
import app.automotion.tools.mergeVideos
import app.automotion.tools.outputName
import app.automotion.tools.trimVideo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class CompressRun {
    var retry by mutableStateOf(false)
}

fun startCompress(work: ToolWork, run: CompressRun, media: PickedMedia, video: VideoJob?, picture: PictureJob?) {
    val context = Desk.context
    run.retry = false
    work.start { progress ->
        try {
            if (video != null) compressVideo(context, media, video) { fraction, retry ->
                if (run.retry != retry) run.retry = retry
                progress(fraction)
            } else compressPicture(context, media, checkNotNull(picture))
        } catch (e: OutOfMemoryError) {
            throw IllegalStateException(context.getString(R.string.compress_too_big))
        }
    }
}

fun startTrim(work: ToolWork, media: PickedMedia, job: TrimJob) = work.start { progress -> trimVideo(Desk.context, media, job, progress) }

fun startExtract(work: ToolWork, media: PickedMedia, jobs: List<AudioJob>) = work.start { progress -> extractAudio(Desk.context, media, jobs, progress) }

fun startGif(work: ToolWork, media: PickedMedia, job: GifJob) = work.start { progress -> makeGif(Desk.context, media, job, progress) }

fun startMerge(work: ToolWork, clips: List<MergeClip>, job: MergeJob) = work.start { progress -> mergeVideos(Desk.context, clips, job, progress) }

fun startConvert(work: ToolWork, media: PickedMedia, to: PictureFormat) = work.start { progress -> convertPicture(Desk.context, media, to, progress) }

fun startEnhance(work: ToolWork, media: PickedMedia, chosen: EnhanceOptions) {
    val context = Desk.context
    work.start { report ->
        withContext(Dispatchers.IO) {
            for (model in chosen.models) if (!model.installed(context)) model.download(context) { report(it * 0.1f) }
            val declaration = MediaDeclaration(XmlNode("media", mapOf("uri" to media.uri.toString(), "width" to "${media.source.width}", "height" to "${media.source.height}", "orientation" to "${media.rotation}")))
            val output = AiEnhance.image(context, media.uri.toString(), declaration, chosen, { fraction, _ -> withContext(Dispatchers.Main) { report(0.1f + fraction * 0.9f) } }, upright = true)
            try {
                val target = java.io.File(compressFolder(context).apply { mkdirs() }, outputName(media, "png", "enhanced"))
                output.file.copyTo(target, overwrite = true)
                Compressed(target, "image/png", false)
            } finally { output.file.delete() }
        }
    }
}

fun enhanceMissingBytes(options: EnhanceOptions): Long = options.models.filterNot { it.installed(Desk.context) }.sumOf { it.bytes }

@Throws(Exception::class)
suspend fun enhanceEstimate(options: EnhanceOptions, width: Int, height: Int, set: (String) -> Unit): Unit = fromSwift {
    val context = Desk.context
    val phone = AiDevice.phone(context)
    val gmac = options.gmacPerFrame(width, height)
    set(imageEstimateText(aiEstimate(phone, gmac, AiDevice.measured(options.model, phone.usesGpu))))
    AiDevice.benchmark(context, options.model)?.let { set(imageEstimateText(aiEstimate(phone, gmac, it))) }
}

fun collectToolHaptics(scope: kotlinx.coroutines.CoroutineScope, play: (Int) -> Unit): kotlinx.coroutines.Job = scope.launch {
    app.automotion.tools.custom.ToolEffects.haptics.collect {
        play(when (it) {
            androidx.compose.ui.hapticfeedback.HapticFeedbackType.SegmentTick -> 0
            androidx.compose.ui.hapticfeedback.HapticFeedbackType.ContextClick -> 1
            androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress -> 2
            else -> 3
        })
    }
}

fun defaultCustom() = app.automotion.tools.CustomChoice()

fun defaultGif() = app.automotion.tools.GifChoice()

fun defaultExtract() = app.automotion.tools.ExtractChoice()

fun defaultEnhance() = EnhanceOptions(max = app.automotion.platform.PlatformFeatures.desktop)

fun listTools(): List<app.automotion.tools.custom.InstalledTool> = runCatching { app.automotion.tools.custom.ToolStore(Desk.context).list() }.getOrDefault(emptyList())

@Throws(Exception::class)
suspend fun installTool(review: app.automotion.tools.custom.Review): app.automotion.tools.custom.InstalledTool =
    fromSwift(kotlinx.coroutines.Dispatchers.IO) { app.automotion.tools.custom.installTool(Desk.context, review) }

@Throws(Exception::class)
suspend fun runUserTool(
    stop: app.automotion.ios.SwiftStop, tool: app.automotion.tools.custom.InstalledTool, values: Map<String, Any?>,
    project: app.automotion.tools.custom.ToolProject?, progress: (Float) -> Unit, status: (String) -> Unit,
): app.automotion.tools.custom.ToolEnd = fromSwift(stop.job) {
    app.automotion.tools.custom.runTool(Desk.context, tool, app.automotion.tools.custom.ToolStore(Desk.context), values, project, progress, status)
}

@Throws(Exception::class)
suspend fun downloadToolModel(
    stop: app.automotion.ios.SwiftStop, tool: app.automotion.tools.custom.InstalledTool, model: app.automotion.tools.custom.ToolModel, progress: (Float) -> Unit,
): Unit = fromSwift(stop.job) { app.automotion.tools.custom.toolModelDownload(Desk.context, tool, model, progress) }

@Throws(Exception::class)
suspend fun setToolEnabled(tool: app.automotion.tools.custom.InstalledTool, on: Boolean) =
    fromSwift(kotlinx.coroutines.Dispatchers.IO) { app.automotion.tools.custom.ToolStore(Desk.context).setEnabled(tool, on) }

@Throws(Exception::class)
suspend fun deleteTool(tool: app.automotion.tools.custom.InstalledTool) =
    fromSwift(kotlinx.coroutines.Dispatchers.IO) { app.automotion.tools.custom.removeTool(Desk.context, app.automotion.tools.custom.ToolStore(Desk.context), tool) }

@Throws(Exception::class)
suspend fun saveToolSettings(tool: app.automotion.tools.custom.InstalledTool, values: Map<String, Any?>) =
    fromSwift(kotlinx.coroutines.Dispatchers.IO) { app.automotion.tools.custom.ToolSettings.save(Desk.context, tool, values) }

fun trimCopies(job: TrimJob): Boolean = job.copy

fun mergeCopies(job: MergeJob): Boolean = job.copy
