package app.automotion.ui.home

import androidx.compose.foundation.background
import app.automotion.ui.AppDialog
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.automotion.platform.sheetDialogProperties
import app.automotion.ui.adaptive.AdaptiveWindow
import app.automotion.ui.adaptive.adaptiveWindowIsWide
import app.automotion.R
import app.automotion.library.CrashEntry
import app.automotion.library.CrashLogs
import app.automotion.library.fitReport
import app.automotion.library.redactHome
import app.automotion.library.redactPaths
import app.automotion.library.systemName
import app.automotion.platform.Context
import app.automotion.platform.LocalContext
import app.automotion.platform.versionName
import app.automotion.ui.theme.Am
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URI

internal data class ReportLinks(val issues: String, val discord: String, val form: String, val feature: String = TELEGRAM_DIRECT) {
    fun named(name: String): String? = when (name) {
        "github-issues" -> issues
        "discord" -> discord
        "bug-form" -> form
        "feature-form" -> feature
        else -> name.takeIf { it.startsWith("https://") }
    }

    companion object {
        val BuiltIn = ReportLinks(
            issues = "mailto:mandeepraj793@gmail.com",
            discord = "https://t.me/+6QBJTx7RWlQ4ZGI9",
            form = "https://t.me/Mr_Mandeep",
            feature = "https://t.me/Mr_Mandeep",
        )

        fun stored(context: Context): ReportLinks = BuiltIn

        fun refresh(context: Context): ReportLinks = BuiltIn
    }
}

@Composable
internal fun rememberReportLinks(): ReportLinks {
    val brand = AutoMotionUiSlots.liveBrand
    return ReportLinks(
        issues = brand.supportEmail.takeIf { it.isNotBlank() }?.let { "mailto:$it" } ?: ReportLinks.BuiltIn.issues,
        discord = brand.telegramGroupUrl.ifBlank { ReportLinks.BuiltIn.discord },
        form = brand.telegramDirectUrl.ifBlank { ReportLinks.BuiltIn.form },
        feature = brand.telegramDirectUrl.ifBlank { ReportLinks.BuiltIn.feature },
    )
}

internal object ReadmeSource : UpdateSource {
    override val releases = "https://absentmotion-ai-proxy-516133101581.asia-southeast1.run.app/api/automotion/version.json"
    override fun asset(tag: String, name: String) = releases

    override fun allows(url: URI, first: Boolean): Boolean = false
}

private val TelegramLink = Regex("""https://t\.me/[A-Za-z0-9_+-]+""")
private val FormLink = Regex("""https://(?:forms\.gle/[A-Za-z0-9_-]+|docs\.google\.com/forms/d/(?:e/)?[A-Za-z0-9_-]+/viewform)""")

internal fun isDiscordLink(text: String) = TelegramLink.matches(text)

internal fun isFormLink(text: String) = FormLink.matches(text)

internal fun parseReportLinks(readme: String, fallback: ReportLinks = ReportLinks.BuiltIn): ReportLinks = fallback

private val MailAddress = Regex("""[\w.+-]+@[\w-]+(?:\.[\w-]+)+""")

internal fun scrubReport(text: String, home: String? = System.getProperty("user.home")): String =
    MailAddress.replace(redactPaths(redactHome(text, home)), "[email]")

internal fun reportDetails(context: Context, summary: String, live: Boolean = true): String {
    val appTitle = AutoMotionUiSlots.liveBrand.appName.ifBlank { "AutoMotion" }
    return fitReport(scrubReport(if (live) "$appTitle ${versionName(context)}\n${systemName()}\n\n$summary\n\n${runCatching { CrashLogs.snapshot() }.getOrDefault("")}".trimEnd() else summary))
}

@Suppress("DEPRECATION")
@Composable
internal fun ReportDialog(summary: String, live: Boolean = true, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val opener = LocalUriHandler.current
    val details = remember(summary) { reportDetails(context, summary, live) }
    val found = rememberReportLinks()
    fun openLink(url: String) {
        val safe = AutoMotionUiSlots.openUrl
        if (safe != null) safe(context, url) else runCatching { opener.openUri(url) }
    }
    LaunchedEffect(details) { clipboard.setText(AnnotatedString(details)) }
    if (adaptiveWindowIsWide()) {
        Dialog(onDismiss, sheetDialogProperties()) {
            AdaptiveWindow(1000.dp, 400.dp, onDismiss = onDismiss) {
                Column(Modifier.fillMaxSize().background(Am.Card).padding(24.dp)) {
                    Text(stringResource(R.string.report_title), color = Am.Navy, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Row(Modifier.weight(1f).fillMaxWidth().padding(top = 24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                            Text(stringResource(R.string.report_copied), color = Am.Navy, fontSize = 14.sp, lineHeight = 19.sp)
                        }
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ReportLinkButton("Email Support") { openLink(found.issues) }
                            ReportLinkButton("Telegram Community") { openLink(found.discord) }
                            ReportLinkButton("Direct Telegram") { openLink(found.form) }
                        }
                    }
                    DialogPill(stringResource(R.string.action_close), Modifier.align(Alignment.End), onClick = onDismiss)
                }
            }
        }
        return
    }
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.report_title), color = Am.Navy) },
        text = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.report_copied), color = Am.Navy, fontSize = 14.sp, lineHeight = 19.sp)
                ReportLinkButton("Email Support") { openLink(found.issues) }
                ReportLinkButton("Telegram Community") { openLink(found.discord) }
                ReportLinkButton("Direct Telegram") { openLink(found.form) }
            }
        },
        confirmButton = { DialogPill(stringResource(R.string.action_close), onClick = onDismiss) },
        containerColor = Am.Card,
    )
}

@Composable
private fun ReportLinkButton(label: String, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(14.dp)).background(Am.Navy).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = Am.OnNavy, fontSize = 15.sp, fontWeight = FontWeight.Medium) }
}

@Composable
internal fun CrashReportDialog(log: CrashEntry, onDismiss: () -> Unit) {
    val sentence = stringResource(log.reason.sentence)
    val detail by produceState<String?>(null, log.file) { value = withContext(Dispatchers.IO) { CrashLogs.text(log) } }
    detail?.let { ReportDialog("$sentence\n\n$it", live = false, onDismiss = onDismiss) }
}
