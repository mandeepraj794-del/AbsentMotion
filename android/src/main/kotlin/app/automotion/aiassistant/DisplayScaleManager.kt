package app.automotion.aiassistant

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.automotion.ui.theme.Am
import kotlinx.coroutines.delay
import kotlin.math.min
import kotlin.math.roundToInt

object DisplayScaleManager {
    private const val PREFS_NAME = "automotion_display_scale"
    private const val KEY_DP = "custom_smallest_width_dp"
    private const val KEY_PENDING_PREV = "pending_prev_dp"
    private const val KEY_PENDING_CONFIRM = "pending_confirm_flag"

    const val SLIDER_MIN_DP = 320
    const val SLIDER_MAX_DP = 1200

    fun savedDp(context: Context): Int =
        runCatching {
            val raw = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getInt(KEY_DP, 0)
            if (raw in 120..2400) raw else 0
        }.getOrDefault(0)

    fun saveDp(context: Context, dp: Int, confirmExtreme: Boolean = false, previousDp: Int = 0) {
        val clean = if (dp in 120..2400) dp else 0
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_DP, clean)
            .putBoolean(KEY_PENDING_CONFIRM, confirmExtreme)
            .putInt(KEY_PENDING_PREV, previousDp)
            .apply()
    }

    fun consumePendingConfirmation(context: Context): Int? {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_PENDING_CONFIRM, false)) return null
        return prefs.getInt(KEY_PENDING_PREV, 0)
    }

    fun clearPendingConfirmation(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_PENDING_CONFIRM, false)
            .remove(KEY_PENDING_PREV)
            .apply()
    }

    fun systemSmallestPx(): Int {
        val sys = Resources.getSystem().displayMetrics
        return min(sys.widthPixels, sys.heightPixels).coerceAtLeast(320)
    }

    fun systemDensityDpi(): Int =
        Resources.getSystem().displayMetrics.densityDpi.coerceAtLeast(120)

    fun defaultSmallestWidthDp(): Int =
        ((systemSmallestPx() * 160f) / systemDensityDpi()).roundToInt().coerceAtLeast(240)

    fun computeDensityDpi(targetDp: Int): Int {
        val safeDp = targetDp.coerceIn(120, 2400)
        return ((systemSmallestPx() * 160f) / safeDp.toFloat()).roundToInt().coerceIn(72, 640)
    }

    fun buildScaledConfiguration(baseConfig: Configuration, baseContext: Context, targetDp: Int): Configuration {
        if (targetDp <= 0) return Configuration(baseConfig)
        val sys = Resources.getSystem().displayMetrics
        val targetDpi = computeDensityDpi(targetDp)
        val sysMinPx = min(sys.widthPixels, sys.heightPixels).coerceAtLeast(320)
        val rawDm = baseContext.resources.displayMetrics
        val cfgBaseDpi = if (baseConfig.densityDpi > 0) baseConfig.densityDpi else systemDensityDpi()
        val winWPx = if (baseConfig.screenWidthDp > 0 && baseConfig.screenWidthDp != Configuration.SCREEN_WIDTH_DP_UNDEFINED) {
            ((baseConfig.screenWidthDp * cfgBaseDpi) / 160f).roundToInt().coerceAtLeast(240)
        } else {
            rawDm.widthPixels.coerceAtLeast(320)
        }
        val winHPx = if (baseConfig.screenHeightDp > 0 && baseConfig.screenHeightDp != Configuration.SCREEN_HEIGHT_DP_UNDEFINED) {
            ((baseConfig.screenHeightDp * cfgBaseDpi) / 160f).roundToInt().coerceAtLeast(240)
        } else {
            rawDm.heightPixels.coerceAtLeast(320)
        }
        val scaledW = ((winWPx * 160f) / targetDpi.toFloat()).roundToInt().coerceAtLeast(160)
        val scaledH = ((winHPx * 160f) / targetDpi.toFloat()).roundToInt().coerceAtLeast(160)
        val isSplitNarrow = min(winWPx, winHPx) < (sysMinPx * 0.9f)
        val scaledSmallest = if (isSplitNarrow) min(scaledW, scaledH) else targetDp
        return Configuration(baseConfig).apply {
            densityDpi = targetDpi
            screenWidthDp = scaledW
            screenHeightDp = scaledH
            smallestScreenWidthDp = scaledSmallest
        }
    }

    fun wrapContext(base: Context): Context {
        val targetDp = savedDp(base)
        if (targetDp <= 0) return base
        val config = buildScaledConfiguration(base.resources.configuration, base, targetDp)
        return base.createConfigurationContext(config)
    }

    @Suppress("DEPRECATION")
    fun syncApplication(app: Application, sourceConfig: Configuration? = null) {
        val targetDp = savedDp(app)
        val base = sourceConfig ?: Resources.getSystem().configuration
        val next = if (targetDp > 0) buildScaledConfiguration(base, app, targetDp) else Configuration(Resources.getSystem().configuration)
        val dm = app.resources.displayMetrics
        dm.densityDpi = next.densityDpi
        dm.density = next.densityDpi / 160f
        dm.scaledDensity = dm.density * app.resources.configuration.fontScale
        app.resources.updateConfiguration(next, dm)
    }

    @Suppress("DEPRECATION")
    fun syncActivityConfig(activity: Activity, newSystemConfig: Configuration): Configuration {
        val targetDp = savedDp(activity)
        val next = if (targetDp > 0) buildScaledConfiguration(newSystemConfig, activity, targetDp) else Configuration(newSystemConfig)
        val dm = activity.resources.displayMetrics
        dm.densityDpi = next.densityDpi
        dm.density = next.densityDpi / 160f
        dm.scaledDensity = dm.density * next.fontScale
        activity.resources.updateConfiguration(next, dm)
        return next
    }

    @Composable
    fun ProvideDisplayScale(
        revision: Int,
        content: @Composable () -> Unit,
    ) {
        val context = LocalContext.current
        val currentConfig = LocalConfiguration.current
        val currentDensity = LocalDensity.current
        val targetDp = remember(revision) { savedDp(context) }
        if (targetDp <= 0) {
            content()
        } else {
            val scaledConfig = remember(targetDp, currentConfig.orientation, currentConfig.screenWidthDp, currentConfig.screenHeightDp, revision) {
                buildScaledConfiguration(currentConfig, context, targetDp)
            }
            val scaledDensity = remember(scaledConfig.densityDpi, currentDensity.fontScale) {
                Density(scaledConfig.densityDpi / 160f, currentDensity.fontScale)
            }
            CompositionLocalProvider(
                LocalConfiguration provides scaledConfig,
                LocalDensity provides scaledDensity,
            ) {
                content()
            }
        }
    }
}

@Composable
fun DisplayScaleSettingRow() {
    val context = LocalContext.current
    var currentDp by remember { mutableIntStateOf(DisplayScaleManager.savedDp(context)) }
    var dialogOpen by remember { mutableStateOf(false) }
    val defaultDp = remember { DisplayScaleManager.defaultSmallestWidthDp() }
    val effectiveDp = if (currentDp > 0) currentDp else defaultDp

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { dialogOpen = true }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                "Smallest width",
                color = Am.HomeInk,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                if (currentDp > 0) "App-only override (Default: $defaultDp dp)" else "Device default ($defaultDp dp)",
                color = Am.HomeDim,
                fontSize = 12.sp,
            )
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(if (currentDp > 0) Am.HomeAccent.copy(alpha = 0.16f) else Am.HomeBg)
                .border(
                    1.dp,
                    if (currentDp > 0) Am.HomeAccent.copy(alpha = 0.6f) else Am.HomeLine.copy(alpha = 0.7f),
                    RoundedCornerShape(8.dp),
                )
                .padding(horizontal = 10.dp, vertical = 5.dp),
        ) {
            Text(
                "$effectiveDp dp",
                color = if (currentDp > 0) Am.HomeAccent else Am.HomeInk,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }

    if (dialogOpen) {
        val initialVal = if (currentDp > 0) currentDp else defaultDp
        var draftText by remember { mutableStateOf(initialVal.toString()) }
        var errorText by remember { mutableStateOf("") }
        val parsed = draftText.trim().toIntOrNull()
        val previewDp = (parsed ?: initialVal).coerceIn(120, 2400)
        val previewDpi = DisplayScaleManager.computeDensityDpi(previewDp)
        val sliderPos = previewDp.coerceIn(DisplayScaleManager.SLIDER_MIN_DP, DisplayScaleManager.SLIDER_MAX_DP).toFloat()

        AlertDialog(
            onDismissRequest = { dialogOpen = false },
            containerColor = Am.Card,
            title = {
                Column {
                    Text("Smallest width", color = Am.HomeInk, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "Device default: $defaultDp dp • Affects AutoMotion only",
                        color = Am.HomeDim,
                        fontSize = 11.sp,
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Slider(
                        value = sliderPos,
                        onValueChange = { raw ->
                            draftText = raw.roundToInt().toString()
                            errorText = ""
                        },
                        valueRange = DisplayScaleManager.SLIDER_MIN_DP.toFloat()..DisplayScaleManager.SLIDER_MAX_DP.toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = Am.HomeAccent,
                            activeTrackColor = Am.HomeAccent,
                            inactiveTrackColor = Am.HomeLine.copy(alpha = 0.5f),
                        ),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("${DisplayScaleManager.SLIDER_MIN_DP} dp", color = Am.HomeDim, fontSize = 10.sp)
                        Text("Current preview: $previewDp dp ($previewDpi dpi)", color = Am.HomeAccent, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                        Text("${DisplayScaleManager.SLIDER_MAX_DP} dp", color = Am.HomeDim, fontSize = 10.sp)
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        AdjustBtn("-10") {
                            val v = ((draftText.toIntOrNull() ?: defaultDp) - 10).coerceAtLeast(120)
                            draftText = v.toString()
                            errorText = ""
                        }
                        AdjustBtn("-1") {
                            val v = ((draftText.toIntOrNull() ?: defaultDp) - 1).coerceAtLeast(120)
                            draftText = v.toString()
                            errorText = ""
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Am.HomeBg)
                                .border(1.dp, Am.HomeLine.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            BasicTextField(
                                value = draftText,
                                onValueChange = { raw ->
                                    if (raw.all { it.isDigit() } && raw.length <= 4) {
                                        draftText = raw
                                        errorText = ""
                                    }
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                textStyle = TextStyle(color = Am.HomeInk, fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                                cursorBrush = SolidColor(Am.HomeAccent),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        AdjustBtn("+1") {
                            val v = ((draftText.toIntOrNull() ?: defaultDp) + 1).coerceAtMost(2400)
                            draftText = v.toString()
                            errorText = ""
                        }
                        AdjustBtn("+10") {
                            val v = ((draftText.toIntOrNull() ?: defaultDp) + 10).coerceAtMost(2400)
                            draftText = v.toString()
                            errorText = ""
                        }
                    }

                    LiveScaleMiniPreview(previewDp, previewDpi, defaultDp)

                    if (errorText.isNotBlank()) {
                        Text(errorText, color = Color(0xFFEF4444), fontSize = 12.sp)
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Am.HomeBg)
                            .border(1.dp, Am.HomeLine.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                            .clickable {
                                DisplayScaleManager.saveDp(context, 0, false, 0)
                                currentDp = 0
                                dialogOpen = false
                                (context as? Activity)?.recreate()
                            }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("Reset to device default", color = Am.HomeInk, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val value = draftText.trim().toIntOrNull()
                        if (value == null || value < 120 || value > 2400) {
                            errorText = "Enter a valid smallest width between 120 and 2400 dp."
                            return@TextButton
                        }
                        val extreme = value < DisplayScaleManager.SLIDER_MIN_DP || value > DisplayScaleManager.SLIDER_MAX_DP
                        val prev = DisplayScaleManager.savedDp(context)
                        DisplayScaleManager.saveDp(context, value, confirmExtreme = extreme, previousDp = prev)
                        currentDp = value
                        dialogOpen = false
                        (context as? Activity)?.recreate()
                    },
                ) {
                    Text("Apply", color = Am.HomeAccent, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { dialogOpen = false }) {
                    Text("Cancel", color = Am.HomeDim)
                }
            },
        )
    }
}

@Composable
private fun LiveScaleMiniPreview(previewDp: Int, previewDpi: Int, defaultDp: Int) {
    val scaleFactor = (defaultDp.toFloat() / previewDp.toFloat()).coerceIn(0.32f, 1.55f)
    val baseDensity = LocalDensity.current
    val previewDensity = remember(scaleFactor, baseDensity.density) {
        Density(baseDensity.density * scaleFactor, 1f)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Am.HomeBg)
            .border(1.dp, Am.HomeLine.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("LIVE PREVIEW", color = Am.HomeDim, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Text("$previewDp dp • $previewDpi dpi", color = Am.HomeAccent, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
        }
        CompositionLocalProvider(LocalDensity provides previewDensity) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Am.Card)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("Projects", color = Am.HomeInk, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Am.HomeAccent.copy(alpha = 0.16f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text("New +", color = Am.HomeAccent, fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(7.dp))
                            .background(Am.HomeBg)
                            .padding(7.dp),
                    ) {
                        Text("Intro Edit.amproj", color = Am.HomeInk, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(7.dp))
                            .background(Am.HomeBg)
                            .padding(7.dp),
                    ) {
                        Text("Transitions", color = Am.HomeDim, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Projects", color = Am.HomeAccent, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    Text("Community", color = Am.HomeDim, fontSize = 9.sp)
                    Box(Modifier.size(14.dp).clip(CircleShape).background(Am.HomeAccent), contentAlignment = Alignment.Center) {
                        Text("+", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                    Text("Templates", color = Am.HomeDim, fontSize = 9.sp)
                    Text("Tools", color = Am.HomeDim, fontSize = 9.sp)
                }
            }
        }
    }
}

@Composable
fun DisplayScaleRevertGuard(activity: Activity) {
    var revertTo by remember { mutableStateOf(DisplayScaleManager.consumePendingConfirmation(activity)) }
    var secondsLeft by remember { mutableIntStateOf(5) }
    val activeDp = remember(revertTo) { DisplayScaleManager.savedDp(activity) }

    if (revertTo != null) {
        LaunchedEffect(revertTo) {
            secondsLeft = 5
            while (secondsLeft > 0) {
                delay(1000L)
                secondsLeft--
            }
            val prev = revertTo ?: 0
            DisplayScaleManager.saveDp(activity, prev, false, 0)
            revertTo = null
            activity.recreate()
        }
        AlertDialog(
            onDismissRequest = {
                val prev = revertTo ?: 0
                DisplayScaleManager.saveDp(activity, prev, false, 0)
                revertTo = null
                activity.recreate()
            },
            containerColor = Am.Card,
            title = { Text("Keep this smallest width?", color = Am.HomeInk, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Smallest width changed to $activeDp dp. Auto-reverting in ${secondsLeft}s unless you confirm.",
                    color = Am.HomeDim,
                    fontSize = 13.sp,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        DisplayScaleManager.clearPendingConfirmation(activity)
                        revertTo = null
                    },
                ) {
                    Text("Keep ($activeDp dp)", color = Am.HomeAccent, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        val prev = revertTo ?: 0
                        DisplayScaleManager.saveDp(activity, prev, false, 0)
                        revertTo = null
                        activity.recreate()
                    },
                ) {
                    Text("Revert now", color = Am.HomeDim)
                }
            },
        )
    }
}

@Composable
private fun AdjustBtn(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(9.dp))
            .background(Am.HomeBg)
            .border(1.dp, Am.HomeLine.copy(alpha = 0.65f), RoundedCornerShape(9.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = Am.HomeInk, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}
