package app.automotion.aiassistant

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.automotion.ui.theme.Am
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun PrivacyPolicyScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    var pages by remember { mutableStateOf<List<ImageBitmap>>(emptyList()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    val holder = remember { arrayOfNulls<Any>(2) }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { (holder[0] as? PdfRenderer)?.close() }
            runCatching { (holder[1] as? ParcelFileDescriptor)?.close() }
        }
    }

    LaunchedEffect(Unit) {
        val loaded = withContext(Dispatchers.IO) {
            runCatching { renderBundledPdf(context, holder) }
        }
        loaded.onSuccess { pages = it }
            .onFailure { errorMsg = it.message ?: "Unable to open Privacy Policy PDF." }
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Am.HomeBg)
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Am.Card)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Am.HomeBg)
                        .border(1.dp, Am.HomeLine.copy(alpha = 0.55f), CircleShape)
                        .clickable(onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    BackVectorIcon(tint = Am.HomeInk, size = 18.dp)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "Privacy Policy",
                        color = Am.HomeInk,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "Powered by Auto Motion • Offline PDF",
                        color = Am.HomeDim,
                        fontSize = 11.sp,
                        maxLines = 1,
                    )
                }
                if (scale > 1.05f) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Am.HomeAccent.copy(alpha = 0.16f))
                            .clickable {
                                scale = 1f
                                offsetX = 0f
                                offsetY = 0f
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Text(
                            "${(scale * 100).toInt()}% Reset",
                            color = Am.HomeAccent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Am.HomeLine.copy(alpha = 0.5f)))

            when {
                errorMsg != null -> {
                    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text(errorMsg.orEmpty(), color = Color(0xFFEF4444), fontSize = 14.sp)
                    }
                }
                pages.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            CircularProgressIndicator(color = Am.HomeAccent, strokeWidth = 2.5.dp)
                            Text("Loading Privacy Policy...", color = Am.HomeDim, fontSize = 13.sp)
                        }
                    }
                }
                else -> {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clipToBounds()
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onDoubleTap = {
                                        if (scale > 1.2f) {
                                            scale = 1f
                                            offsetX = 0f
                                            offsetY = 0f
                                        } else {
                                            scale = 2.2f
                                        }
                                    },
                                )
                            }
                            .pointerInput(Unit) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    val next = (scale * zoom).coerceIn(1f, 4f)
                                    scale = next
                                    if (next > 1f) {
                                        val maxPan = (next - 1f) * 600f
                                        offsetX = (offsetX + pan.x).coerceIn(-maxPan, maxPan)
                                        offsetY = (offsetY + pan.y).coerceIn(-maxPan, maxPan)
                                    } else {
                                        offsetX = 0f
                                        offsetY = 0f
                                    }
                                }
                            },
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState(), enabled = scale <= 1.05f)
                                .padding(horizontal = 12.dp, vertical = 14.dp)
                                .graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                    translationX = offsetX
                                    translationY = offsetY
                                },
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            pages.forEachIndexed { idx, bitmap ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color.White)
                                        .border(1.dp, Am.HomeLine.copy(alpha = 0.45f), RoundedCornerShape(14.dp)),
                                ) {
                                    Image(
                                        bitmap = bitmap,
                                        contentDescription = "Privacy Policy page ${idx + 1}",
                                        contentScale = ContentScale.FillWidth,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                            Text(
                                "Pinch or double-tap to zoom • Page ${pages.size} of ${pages.size}",
                                color = Am.HomeDim,
                                fontSize = 11.sp,
                                modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp, bottom = 12.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun renderBundledPdf(context: Context, holder: Array<Any?>): List<ImageBitmap> {
    val outFile = File(context.cacheDir, "privacy_policy.pdf")
    if (!outFile.exists() || outFile.length() == 0L) {
        context.assets.open("privacy_policy.pdf").use { input ->
            outFile.outputStream().use { output -> input.copyTo(output) }
        }
    }
    val pfd = ParcelFileDescriptor.open(outFile, ParcelFileDescriptor.MODE_READ_ONLY)
    val renderer = PdfRenderer(pfd)
    holder[0] = renderer
    holder[1] = pfd
    val targetWidth = (context.resources.displayMetrics.widthPixels * 1.6f).toInt().coerceIn(960, 2200)
    val list = ArrayList<ImageBitmap>(renderer.pageCount)
    for (i in 0 until renderer.pageCount) {
        renderer.openPage(i).use { page ->
            val ratio = page.height.toFloat() / page.width.toFloat().coerceAtLeast(1f)
            val width = targetWidth
            val height = (width * ratio).toInt().coerceAtLeast(1)
            val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(android.graphics.Color.WHITE)
            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            list.add(bmp.asImageBitmap())
        }
    }
    return list
}
