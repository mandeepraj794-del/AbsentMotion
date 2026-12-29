package app.automotion.aiassistant

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.res.Configuration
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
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

    fun savedDp(context: Context): Int =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_DP, 0)

    fun saveDp(context: Context, dp: Int, confirmExtreme: Boolean = false, previousDp: Int = 0) {
        val clean = if (dp <= 0) 0 else dp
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

    fun naturalSmallestPx(context: Context): Int {
        val dm = context.resources.displayMetrics
        return min(dm.widthPixels, dm.heightPixels).coerceAtLeast(320)
    }

    fun defaultSmallestWidthDp(context: Context): Int {
        val sys = android.content.res.Resources.getSystem().displayMetrics
        val minPx = min(sys.widthPixels, sys.heightPixels).coerceAtLeast(320)
        return ((minPx * 160f) / sys.densityDpi.coerceAtLeast(120)).roundToInt()
    }

    fun computeDensityDpi(context: Context, targetDp: Int): Int {
        val minPx = naturalSmallestPx(context)
        return ((minPx * 160f) / targetDp.toFloat()).roundToInt().coerceAtLeast(36)
    }

    fun wrapContext(base: Context): Context {
        val targetDp = savedDp(base)
        if (targetDp <= 0) return base
        val targetDpi = computeDensityDpi(base, targetDp)
        val config = Configuration(base.resources.configuration).apply {
            densityDpi = targetDpi
            smallestScreenWidthDp = targetDp
        }
        return base.createConfigurationContext(config)
    }

    @Suppress("DEPRECATION")
    fun syncApplication(app: Application) {
        val targetDp = savedDp(app)
        if (targetDp <= 0) return
        val targetDpi = computeDensityDpi(app, targetDp)
        val config = Configuration(app.resources.configuration).apply {
            densityDpi = targetDpi
            smallestScreenWidthDp = targetDp
        }
        app.resources.updateConfiguration(config, app.resources.displayMetrics)
    }
}

@Composable
fun DisplayScaleSettingRow() {
    val context = LocalContext.current
    var currentDp by remember { mutableIntStateOf(DisplayScaleManager.savedDp(context)) }
    var dialogOpen by remember { mutableStateOf(false) }
    val defaultDp = remember { DisplayScaleManager.defaultSmallestWidthDp(context) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { dialogOpen = true }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                "Display Scale / Smallest Width (dp)",
                color = Am.HomeInk,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                if (currentDp > 0) "Custom: $currentDp dp (tap to edit)" else "Device default ($defaultDp dp)",
                color = Am.HomeDim,
                fontSize = 12.sp,
            )
        }
        ChevronVectorIcon(tint = Am.HomeMid, size = 16.dp)
    }

    if (dialogOpen) {
        val initialVal = if (currentDp > 0) currentDp else defaultDp
        var draftText by remember { mutableStateOf(initialVal.toString()) }
        var errorText by remember { mutableStateOf("") }
        val parsed = draftText.trim().toIntOrNull()
        val computedDpi = if (parsed != null && parsed > 0) DisplayScaleManager.computeDensityDpi(context, parsed) else null

        AlertDialog(
            onDismissRequest = { dialogOpen = false },
            containerColor = Am.Card,
            title = {
                Text("Smallest Width (dp)", color = Am.HomeInk, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Type any positive integer dp value (applies strictly inside AutoMotion). Higher dp = smaller/compact layout (e.g. 702, 850, 1000). Lower dp = larger UI.",
                        color = Am.HomeDim,
                        fontSize = 12.sp,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        AdjustBtn("-10") {
                            val v = ((draftText.toIntOrNull() ?: defaultDp) - 10).coerceAtLeast(1)
                            draftText = v.toString()
                            errorText = ""
                        }
                        AdjustBtn("-1") {
                            val v = ((draftText.toIntOrNull() ?: defaultDp) - 1).coerceAtLeast(1)
                            draftText = v.toString()
                            errorText = ""
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Am.HomeBg)
                                .border(1.dp, Am.HomeLine.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            BasicTextField(
                                value = draftText,
                                onValueChange = { raw ->
                                    if (raw.all { it.isDigit() } && raw.length <= 5) {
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
                            val v = (draftText.toIntOrNull() ?: defaultDp) + 1
                            draftText = v.toString()
                            errorText = ""
                        }
                        AdjustBtn("+10") {
                            val v = (draftText.toIntOrNull() ?: defaultDp) + 10
                            draftText = v.toString()
                            errorText = ""
                        }
                    }
                    if (computedDpi != null) {
                        Text(
                            "Preview: $parsed dp → $computedDpi dpi (${DisplayScaleManager.naturalSmallestPx(context)} px smallest side)",
                            color = Am.HomeAccent,
                            fontSize = 11.sp,
                        )
                    }
                    if (errorText.isNotBlank()) {
                        Text(errorText, color = Color(0xFFEF4444), fontSize = 12.sp)
                    }
                    Spacer(Modifier.height(2.dp))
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
                        Text("Reset to Device Default ($defaultDp dp)", color = Am.HomeInk, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val value = draftText.trim().toIntOrNull()
                        if (value == null || value <= 0) {
                            errorText = "Enter a valid positive integer dp value."
                            return@TextButton
                        }
                        val extreme = value < 260 || value > 900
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
            title = { Text("Keep this display scale?", color = Am.HomeInk, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Display scale changed to $activeDp dp. Auto-reverting in ${secondsLeft}s unless you confirm.",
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
