package app.automotion.aiassistant

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.automotion.BuildConfig
import app.automotion.ui.theme.Am
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URI

data class ChangelogCategory(
    val title: String,
    val items: List<String>,
)

data class AutoMotionVersionInfo(
    val versionCode: Int,
    val versionName: String,
    val releaseDate: String,
    val downloadUrl: String,
    val forceUpdate: Boolean,
    val categories: List<ChangelogCategory>,
)

object AutoMotionUpdater {
    val endpointUrl: String
        get() = "${FirebaseAuthConfig.PROXY_BASE_URL.trimEnd('/')}/api/automotion/version.json"

    val bundledFallback: AutoMotionVersionInfo = AutoMotionVersionInfo(
        versionCode = BuildConfig.VERSION_CODE,
        versionName = BuildConfig.VERSION_NAME,
        releaseDate = "2026-12-29",
        downloadUrl = "",
        forceUpdate = false,
        categories = listOf(
            ChangelogCategory(
                "New Features",
                listOf(
                    "Complete AutoMotion rebrand with official AM gradient logo and Powered by Auto Motion credit.",
                    "Added unrestricted per-app Display Scale / Smallest Width (dp) control inside Settings → Customization.",
                    "Added bundled offline Privacy Policy PDF viewer with smooth vertical scroll and pinch-to-zoom.",
                    "Added Google Sign-In and Email authentication with encrypted key management.",
                ),
            ),
            ChangelogCategory(
                "Performance & Speed Improvements",
                listOf(
                    "Fast single-round-trip API key verification with live latency display and full model listing.",
                    "Optimized native JNI anti-tamper and signature checks inside libamengine.so.",
                ),
            ),
            ChangelogCategory(
                "Memory & Resource Optimizations",
                listOf(
                    "Replaced legacy icon vectors with crisp compact raster assets and Compose Canvas icons.",
                    "Reused cached PDF page bitmaps with automatic PdfRenderer cleanup on exit.",
                ),
            ),
            ChangelogCategory(
                "Bug Fixes & Stability",
                listOf(
                    "Removed intrusive startup tour and legacy GitHub release warning pop-ups.",
                    "Replaced legacy Discord/GitHub/TikTok links with verified AutoMotion Telegram, YouTube, Instagram, and email links.",
                    "Added safe browser fallback when external social apps are not installed.",
                ),
            ),
        ),
    )

    suspend fun fetchLatest(context: Context): Result<AutoMotionVersionInfo> {
        if (SecurityGuard.isCompromised(context)) {
            return Result.failure(IllegalStateException("Unable to check updates."))
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                val conn = (URI(endpointUrl).toURL().openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8_000
                    readTimeout = 12_000
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("User-Agent", "AutoMotion/${BuildConfig.VERSION_NAME}")
                }
                try {
                    val code = conn.responseCode
                    if (code !in 200..299) throw IllegalStateException("Update server returned HTTP $code.")
                    val raw = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use(BufferedReader::readText)
                    parseManifest(raw)
                } finally {
                    conn.disconnect()
                }
            }
        }
    }

    private fun parseManifest(raw: String): AutoMotionVersionInfo {
        val obj = JSONObject(raw)
        val cats = mutableListOf<ChangelogCategory>()
        val arr = obj.optJSONArray("changelog") ?: JSONArray()
        for (i in 0 until arr.length()) {
            val c = arr.optJSONObject(i) ?: continue
            val title = c.optString("category", "").trim()
            val itemsArr = c.optJSONArray("items") ?: JSONArray()
            val items = (0 until itemsArr.length()).mapNotNull { itemsArr.optString(it).trim().takeIf(String::isNotEmpty) }
            if (title.isNotEmpty() && items.isNotEmpty()) {
                cats += ChangelogCategory(title, items)
            }
        }
        return AutoMotionVersionInfo(
            versionCode = obj.optInt("latest_version_code", BuildConfig.VERSION_CODE),
            versionName = obj.optString("latest_version_name", BuildConfig.VERSION_NAME),
            releaseDate = obj.optString("release_date", ""),
            downloadUrl = obj.optString("download_url", ""),
            forceUpdate = obj.optBoolean("force_update", false),
            categories = cats.ifEmpty { bundledFallback.categories },
        )
    }
}

@Composable
fun AutoMotionWhatsNewDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    var info by remember { mutableStateOf(AutoMotionUpdater.bundledFallback) }
    var sourceLabel by remember { mutableStateOf("Bundled offline changelog") }

    LaunchedEffect(Unit) {
        val liveName = app.automotion.ui.home.AutoMotionUiSlots.liveBrand.appName.trim().ifBlank { "AutoMotion" }
        AutoMotionUpdater.fetchLatest(context).onSuccess { latest ->
            info = latest
            sourceLabel = "Synced from $liveName server"
        }
    }

    val liveBrandState = app.automotion.ui.home.AutoMotionUiSlots.liveBrand
    val displayVersion = liveBrandState.versionLabelOverride.trim().ifBlank { info.versionName }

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
                    Text("What's New", color = Am.HomeInk, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Version $displayVersion${if (info.releaseDate.isNotBlank()) " • ${info.releaseDate}" else ""}", color = Am.HomeDim, fontSize = 12.sp)
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Am.HomeLine.copy(alpha = 0.5f)))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Am.Card)
                        .border(1.dp, Am.HomeLine.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                        .padding(16.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("${liveBrandState.appName} v$displayVersion", color = Am.HomeInk, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text(sourceLabel, color = Am.HomeAccent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }

                info.categories.forEachIndexed { catIdx, cat ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(Am.Card)
                            .border(1.dp, Am.HomeLine.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            "${catIdx + 1}. ${cat.title}",
                            color = Am.HomeInk,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        cat.items.forEachIndexed { itemIdx, item ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    "${itemIdx + 1}.",
                                    color = Am.HomeAccent,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    item,
                                    color = Am.HomeDim,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }

                val liveBrand = app.automotion.ui.home.AutoMotionUiSlots.liveBrand
                if (liveBrand.showBrandCredit && liveBrand.brandCredit.isNotBlank()) {
                    Text(
                        liveBrand.brandCredit,
                        color = Am.HomeDim,
                        fontSize = 12.sp,
                        modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun AutoMotionUpdatePrompt(info: AutoMotionVersionInfo, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val brandName = app.automotion.ui.home.AutoMotionUiSlots.liveBrand.appName
    val newer = info.versionCode > BuildConfig.VERSION_CODE
    AlertDialog(
        onDismissRequest = { if (!info.forceUpdate) onDismiss() },
        containerColor = Am.Card,
        title = {
            Text(
                if (newer) "$brandName ${info.versionName} Available" else "Up to Date",
                color = Am.HomeInk,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    if (newer) {
                        "A new $brandName update (v${info.versionName}, build ${info.versionCode}) is available from your official server."
                    } else {
                        "You are running the latest $brandName version (${BuildConfig.VERSION_NAME})."
                    },
                    color = Am.HomeDim,
                    fontSize = 13.sp,
                )
            }
        },
        confirmButton = {
            if (newer && info.downloadUrl.isNotBlank()) {
                TextButton(
                    onClick = {
                        openExternalUrlSafe(context, info.downloadUrl)
                        if (!info.forceUpdate) onDismiss()
                    },
                ) {
                    Text("Download", color = Am.HomeAccent, fontWeight = FontWeight.Bold)
                }
            } else {
                TextButton(onClick = onDismiss) {
                    Text("OK", color = Am.HomeAccent, fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            if (newer && !info.forceUpdate) {
                TextButton(onClick = onDismiss) {
                    Text("Later", color = Am.HomeDim)
                }
            }
        },
    )
}
