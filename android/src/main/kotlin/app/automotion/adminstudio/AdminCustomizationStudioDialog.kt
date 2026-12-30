package app.automotion.adminstudio

import android.graphics.Color as AndroidColor
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.automotion.BuildConfig
import app.automotion.R
import app.automotion.aiassistant.AiAssistantController
import app.automotion.aiassistant.BackVectorIcon
import app.automotion.aiassistant.SecurityGuard
import app.automotion.ui.theme.Am
import kotlinx.coroutines.launch

@Composable
fun SettingsStudioEntryCard(controller: AiAssistantController, onClick: () -> Unit) {
    if (controller.session?.isServerVerifiedAdmin != true) return
    val accent = Color(0xFF06B6D4)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(accent.copy(alpha = 0.13f))
            .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("App Customization Studio", color = Am.HomeInk, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text("Edit app name, logo, About, contacts & APK build spec", color = accent, fontSize = 12.sp)
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(accent.copy(alpha = 0.18f))
                .padding(horizontal = 7.dp, vertical = 3.dp),
        ) {
            Text("STUDIO", color = accent, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun AdminCustomizationStudioDialog(
    controller: AiAssistantController,
    onOpenMcpControl: () -> Unit = {},
    onClose: () -> Unit,
) {
    val session = controller.session ?: return
    if (!session.isServerVerifiedAdmin) {
        LaunchedEffect(Unit) { onClose() }
        return
    }
    val context = controller.host.appContext
    val scope = rememberCoroutineScope()
    var draft by remember { mutableStateOf(BrandStudioStore.loadLocal(context)) }
    var activeTab by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("") }
    var statusError by remember { mutableStateOf(false) }
    var versionCodeField by remember { mutableStateOf(draft.apkVersionCodeDraft.toString()) }
    var syncLiveFromTab2 by remember { mutableStateOf(true) }
    var tab2EditedName by remember { mutableStateOf(false) }
    var tab2EditedVer by remember { mutableStateOf(false) }
    val certSha = remember { SecurityGuard.currentCertSha256(context) }
    val previewLogo = remember(draft.customLogoBase64) {
        BrandStudioStore.decodeBase64ImageBitmap(draft.customLogoBase64)
    }

    val logoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                statusText = ""
                val res = BrandStudioStore.compressLogoUriToBase64(context, uri)
                res.onSuccess { b64 ->
                    draft = draft.copy(customLogoBase64 = b64)
                    statusText = "Logo image loaded. Tap 'Save & Publish Live' to sync across users."
                    statusError = false
                }.onFailure { err ->
                    statusText = err.message ?: "Failed to load logo image."
                    statusError = true
                }
            }
        }
    }

    suspend fun syncFromServer() {
        loading = true
        val res = BrandStudioStore.fetchAdminBrand(context, controller.authStore)
        loading = false
        res.onSuccess { loaded ->
            draft = loaded
            versionCodeField = loaded.apkVersionCodeDraft.toString()
        }.onFailure { err ->
            statusText = err.message ?: "Using locally cached studio configuration."
            statusError = true
        }
    }

    LaunchedEffect(Unit) { syncFromServer() }

    val previewAccent = remember(draft.accentColorHex) {
        parseHexColorOrDefault(draft.accentColorHex, Am.HomeAccent)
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
                    Text("App Customization Studio", color = Am.HomeInk, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("No-code layout controls • Verified Admin only", color = Color(0xFF06B6D4), fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF06B6D4).copy(alpha = 0.16f))
                        .border(1.dp, Color(0xFF06B6D4).copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                        .clickable {
                            onClose()
                            onOpenMcpControl()
                        }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                ) {
                    Text("MCP", color = Color(0xFF06B6D4), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Am.HomeBg)
                        .border(1.dp, Am.HomeLine.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                        .clickable(enabled = !loading && !saving) { scope.launch { syncFromServer() } }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                ) {
                    Text(if (loading) "Sync..." else "Reload", color = Am.HomeInk, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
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
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(Am.Card)
                        .border(1.dp, previewAccent.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF0B1020)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (previewLogo != null) {
                            Image(
                                bitmap = previewLogo,
                                contentDescription = draft.appName,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop,
                            )
                        } else {
                            Image(
                                painter = painterResource(R.drawable.automotion_logo),
                                contentDescription = draft.appName,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Fit,
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            draft.appName.ifBlank { "AutoMotion" },
                            color = Am.HomeInk,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val shownVer = draft.versionLabelOverride.trim().ifBlank { BuildConfig.VERSION_NAME }
                        Text("Version $shownVer • ${draft.apkPackageNameDraft}", color = Am.HomeDim, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (draft.showBrandCredit && draft.brandCredit.isNotBlank()) {
                            Text(draft.brandCredit, color = previewAccent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Am.Card)
                        .border(1.dp, Am.HomeLine.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    StudioTab("Brand & Logo", activeTab == 0, Modifier.weight(1f)) { activeTab = 0 }
                    StudioTab("About & Links", activeTab == 1, Modifier.weight(1f)) { activeTab = 1 }
                    StudioTab("APK & Package", activeTab == 2, Modifier.weight(1f)) { activeTab = 2 }
                }

                when (activeTab) {
                    0 -> {
                        StudioSectionCard("APP IDENTITY (LIVE SYNC)") {
                            LimitedInputField(
                                label = "App Display Name",
                                value = draft.appName,
                                maxLen = BrandValidationLimits.MAX_APP_NAME,
                                hint = "AutoMotion",
                                onChange = { draft = draft.copy(appName = it.take(BrandValidationLimits.MAX_APP_NAME)) },
                            )
                            LimitedInputField(
                                label = "Display Version Label (Optional Override)",
                                value = draft.versionLabelOverride,
                                maxLen = BrandValidationLimits.MAX_VERSION_LABEL,
                                hint = "Leave blank to use ${BuildConfig.VERSION_NAME}",
                                onChange = { draft = draft.copy(versionLabelOverride = it.take(BrandValidationLimits.MAX_VERSION_LABEL)) },
                            )
                            LimitedInputField(
                                label = "Brand Credit / Tagline",
                                value = draft.brandCredit,
                                maxLen = BrandValidationLimits.MAX_BRAND_CREDIT,
                                hint = "Powered by Auto Motion",
                                onChange = { draft = draft.copy(brandCredit = it.take(BrandValidationLimits.MAX_BRAND_CREDIT)) },
                            )
                            StudioSwitchRow(
                                title = "Show Brand Credit Footer",
                                subtitle = "Displays attribution under About, Settings, and Login",
                                checked = draft.showBrandCredit,
                                onCheckedChange = { draft = draft.copy(showBrandCredit = it) },
                            )
                        }

                        StudioSectionCard("IN-APP LOGO & ACCENT PRESET") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(Modifier.weight(1f)) {
                                    StudioActionBtn("Pick Logo Image", primary = true) {
                                        logoPicker.launch("image/*")
                                    }
                                }
                                if (draft.customLogoBase64.isNotBlank()) {
                                    StudioActionBtn("Reset Logo") {
                                        draft = draft.copy(customLogoBase64 = "")
                                        statusText = "Reverted preview to default AM logo."
                                        statusError = false
                                    }
                                }
                            }
                            Text(
                                "Uploaded logos are resized cleanly (max 256px PNG) and synced live inside Login, Settings, and About.",
                                color = Am.HomeDim,
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                            )
                            Text("Brand Highlight Accent", color = Am.HomeInk, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                BrandAccentPresets.items.forEach { preset ->
                                    val selected = draft.accentColorHex.equals(preset.hex, ignoreCase = true)
                                    val swatchColor = if (preset.hex.isBlank()) Am.HomeAccent else parseHexColorOrDefault(preset.hex, Am.HomeAccent)
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (selected) swatchColor.copy(alpha = 0.22f) else Am.HomeBg)
                                            .border(1.dp, if (selected) swatchColor else Am.HomeLine.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                                            .clickable { draft = draft.copy(accentColorHex = preset.hex) }
                                            .padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Box(Modifier.size(12.dp).clip(CircleShape).background(swatchColor))
                                        Text(preset.name, color = Am.HomeInk, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                    }
                                }
                            }
                        }
                    }

                    1 -> {
                        StudioSectionCard("ABOUT SECTION COPY (LIVE SYNC)") {
                            LimitedInputField(
                                label = "About Headline",
                                value = draft.aboutHeadline,
                                maxLen = BrandValidationLimits.MAX_ABOUT_HEADLINE,
                                singleLine = false,
                                hint = "Short overview of your app",
                                onChange = { draft = draft.copy(aboutHeadline = it.take(BrandValidationLimits.MAX_ABOUT_HEADLINE)) },
                            )
                            LimitedInputField(
                                label = "About Secondary Note",
                                value = draft.aboutSubtext,
                                maxLen = BrandValidationLimits.MAX_ABOUT_SUBTEXT,
                                singleLine = false,
                                hint = "Additional details shown below headline",
                                onChange = { draft = draft.copy(aboutSubtext = it.take(BrandValidationLimits.MAX_ABOUT_SUBTEXT)) },
                            )
                            LimitedInputField(
                                label = "Privacy Policy Row Title",
                                value = draft.privacyTitle,
                                maxLen = BrandValidationLimits.MAX_PRIVACY_TITLE,
                                hint = "Privacy Policy",
                                onChange = { draft = draft.copy(privacyTitle = it.take(BrandValidationLimits.MAX_PRIVACY_TITLE)) },
                            )
                        }

                        StudioSectionCard("CONTACT & SOCIAL LINKS") {
                            LimitedInputField(
                                label = "Official Support Email",
                                value = draft.supportEmail,
                                maxLen = BrandValidationLimits.MAX_EMAIL,
                                keyboardType = KeyboardType.Email,
                                hint = "support@yourdomain.com",
                                onChange = { draft = draft.copy(supportEmail = it.take(BrandValidationLimits.MAX_EMAIL)) },
                            )
                            StudioSwitchRow("Show Support Email", "Visible in About and Report Issue dialogs", draft.showSupportEmail) {
                                draft = draft.copy(showSupportEmail = it)
                            }
                            LimitedInputField(
                                label = "Direct Telegram Contact URL",
                                value = draft.telegramDirectUrl,
                                maxLen = BrandValidationLimits.MAX_URL,
                                keyboardType = KeyboardType.Uri,
                                hint = "https://t.me/username",
                                onChange = { draft = draft.copy(telegramDirectUrl = it.take(BrandValidationLimits.MAX_URL)) },
                            )
                            StudioSwitchRow("Show Direct Contact", "Visible in Settings Help/Report and About", draft.showDirectContact) {
                                draft = draft.copy(showDirectContact = it)
                            }
                            LimitedInputField(
                                label = "Telegram Community Group URL",
                                value = draft.telegramGroupUrl,
                                maxLen = BrandValidationLimits.MAX_URL,
                                keyboardType = KeyboardType.Uri,
                                hint = "https://t.me/+...",
                                onChange = { draft = draft.copy(telegramGroupUrl = it.take(BrandValidationLimits.MAX_URL)) },
                            )
                            StudioSwitchRow("Show Telegram Community", "Visible in Settings and About", draft.showTelegramGroup) {
                                draft = draft.copy(showTelegramGroup = it)
                            }
                            LimitedInputField(
                                label = "YouTube Channel URL",
                                value = draft.youtubeUrl,
                                maxLen = BrandValidationLimits.MAX_URL,
                                keyboardType = KeyboardType.Uri,
                                hint = "https://youtube.com/@...",
                                onChange = { draft = draft.copy(youtubeUrl = it.take(BrandValidationLimits.MAX_URL)) },
                            )
                            StudioSwitchRow("Show YouTube Button", "Visible in About and Tools footer", draft.showYouTube) {
                                draft = draft.copy(showYouTube = it)
                            }
                            LimitedInputField(
                                label = "Instagram Profile URL",
                                value = draft.instagramUrl,
                                maxLen = BrandValidationLimits.MAX_URL,
                                keyboardType = KeyboardType.Uri,
                                hint = "https://www.instagram.com/...",
                                onChange = { draft = draft.copy(instagramUrl = it.take(BrandValidationLimits.MAX_URL)) },
                            )
                            StudioSwitchRow("Show Instagram Button", "Visible in About screen", draft.showInstagram) {
                                draft = draft.copy(showInstagram = it)
                            }
                        }
                    }

                    2 -> {
                        StudioSectionCard("INSTALLED APK IDENTITY (READ-ONLY)") {
                            Text("Package Name (applicationId): ${BuildConfig.APPLICATION_ID}", color = Am.HomeInk, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Text("Installed Build: v${BuildConfig.VERSION_NAME} (versionCode ${BuildConfig.VERSION_CODE})", color = Am.HomeDim, fontSize = 11.sp)
                            Text("Release Signer SHA-256: ${certSha.take(16)}...${certSha.takeLast(8)}", color = Am.HomeDim, fontSize = 11.sp)
                            Text(
                                "Android OS binds installed packageName, launcher icon, and APK signature at compile time. Changes below publish OTA updates immediately and export a ready Build Spec ZIP for your next APK build.",
                                color = Color(0xFF06B6D4),
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                            )
                        }

                        StudioSectionCard("APK BUILD SPEC & OTA UPDATE MANAGER") {
                            LimitedInputField(
                                label = "Target Package Name (applicationId)",
                                value = draft.apkPackageNameDraft,
                                maxLen = BrandValidationLimits.MAX_PACKAGE_NAME,
                                hint = "app.automotion",
                                onChange = { draft = draft.copy(apkPackageNameDraft = it.take(BrandValidationLimits.MAX_PACKAGE_NAME)) },
                            )
                            LimitedInputField(
                                label = "Target Launcher Icon Name",
                                value = draft.apkLauncherLabelDraft,
                                maxLen = BrandValidationLimits.MAX_LAUNCHER_LABEL,
                                hint = "AutoMotion",
                                onChange = {
                                    tab2EditedName = true
                                    draft = draft.copy(apkLauncherLabelDraft = it.take(BrandValidationLimits.MAX_LAUNCHER_LABEL))
                                },
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Column(Modifier.weight(1f)) {
                                    LimitedInputField(
                                        label = "Target Version Code",
                                        value = versionCodeField,
                                        maxLen = 6,
                                        keyboardType = KeyboardType.Number,
                                        hint = "82",
                                        onChange = { raw ->
                                            val digits = raw.filter { it.isDigit() }.take(6)
                                            versionCodeField = digits
                                            val parsed = digits.toIntOrNull()
                                            if (parsed != null) {
                                                draft = draft.copy(apkVersionCodeDraft = parsed)
                                            }
                                        },
                                    )
                                }
                                Column(Modifier.weight(1f)) {
                                    LimitedInputField(
                                        label = "Target Version Name",
                                        value = draft.apkVersionNameDraft,
                                        maxLen = BrandValidationLimits.MAX_VERSION_LABEL,
                                        hint = "6.1.0",
                                        onChange = {
                                            tab2EditedVer = true
                                            draft = draft.copy(apkVersionNameDraft = it.take(BrandValidationLimits.MAX_VERSION_LABEL))
                                        },
                                    )
                                }
                            }
                            LimitedInputField(
                                label = "OTA APK Download URL (HTTPS)",
                                value = draft.apkDownloadUrl,
                                maxLen = BrandValidationLimits.MAX_URL,
                                keyboardType = KeyboardType.Uri,
                                hint = "https://drive.google.com/...",
                                onChange = { draft = draft.copy(apkDownloadUrl = it.take(BrandValidationLimits.MAX_URL)) },
                            )
                            StudioSwitchRow(
                                title = "Sync Name & Version Live Now",
                                subtitle = "Applies Target Name/Version across Home, Settings, About & What's New immediately",
                                checked = syncLiveFromTab2,
                                onCheckedChange = { syncLiveFromTab2 = it },
                            )
                            StudioSwitchRow(
                                title = "Force Update Dialog on Launch",
                                subtitle = "Prompts users when target Version Code exceeds ${BuildConfig.VERSION_CODE}",
                                checked = draft.apkForceUpdate,
                                onCheckedChange = { draft = draft.copy(apkForceUpdate = it) },
                            )
                            StudioActionBtn(
                                label = if (exporting) "Packaging Build Spec ZIP..." else "Export & Share APK Build Spec (.zip)",
                                primary = false,
                                enabled = !exporting && !saving,
                            ) {
                                exporting = true
                                scope.launch {
                                    val res = BrandStudioStore.exportAndShareBuildSpecZip(context, draft)
                                    exporting = false
                                    res.onSuccess { file ->
                                        statusText = "Build spec exported (${file.name}) with Gradle flags & logo asset."
                                        statusError = false
                                    }.onFailure { err ->
                                        statusText = err.message ?: "Failed to export APK build spec."
                                        statusError = true
                                    }
                                }
                            }
                        }
                    }
                }

                if (statusText.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (statusError) Color(0xFFEF4444).copy(alpha = 0.14f) else Color(0xFF10B981).copy(alpha = 0.14f))
                            .padding(12.dp),
                    ) {
                        Text(
                            statusText,
                            color = if (statusError) Color(0xFFEF4444) else Color(0xFF10B981),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }

            Box(Modifier.fillMaxWidth().height(1.dp).background(Am.HomeLine.copy(alpha = 0.5f)))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Am.Card)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFEF4444).copy(alpha = 0.14f))
                        .border(1.dp, Color(0xFFEF4444).copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                        .clickable(enabled = !saving) { confirmReset = true }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Text("Reset", color = Color(0xFFEF4444), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (saving) Am.HomeLine else Color(0xFF06B6D4))
                        .clickable(enabled = !saving) {
                            val codeParsed = versionCodeField.toIntOrNull() ?: 0
                            var candidate = draft.copy(apkVersionCodeDraft = codeParsed)
                            if (syncLiveFromTab2) {
                                if (tab2EditedName && candidate.apkLauncherLabelDraft.trim().length >= 2) {
                                    candidate = candidate.copy(appName = candidate.apkLauncherLabelDraft.trim())
                                }
                                if (tab2EditedVer && candidate.apkVersionNameDraft.trim().isNotEmpty()) {
                                    candidate = candidate.copy(versionLabelOverride = candidate.apkVersionNameDraft.trim())
                                }
                            }
                            val err = candidate.validate()
                            if (err != null) {
                                statusText = err
                                statusError = true
                                return@clickable
                            }
                            saving = true
                            statusText = ""
                            scope.launch {
                                val res = BrandStudioStore.publishAdminBrand(context, controller.authStore, candidate, syncOtaVersion = true)
                                saving = false
                                res.onSuccess { saved ->
                                    draft = saved
                                    tab2EditedName = false
                                    tab2EditedVer = false
                                    versionCodeField = saved.apkVersionCodeDraft.toString()
                                    statusText = "Published live across ${saved.appName}! Settings, About, Contacts & OTA Version updated."
                                    statusError = false
                                    Toast.makeText(context, "Brand customization published live", Toast.LENGTH_SHORT).show()
                                }.onFailure { fail ->
                                    statusText = fail.message ?: "Could not publish brand config."
                                    statusError = true
                                }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (saving) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                    } else {
                        Text("Save & Publish Live", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            containerColor = Am.Card,
            title = { Text("Reset Brand Customization?", color = Am.HomeInk, fontWeight = FontWeight.Bold) },
            text = { Text("This restores default AutoMotion name, logo, About copy, contact links, and OTA defaults.", color = Am.HomeDim, fontSize = 13.sp) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmReset = false
                        saving = true
                        scope.launch {
                            val res = BrandStudioStore.resetAdminBrand(context, controller.authStore)
                            saving = false
                            res.onSuccess { restored ->
                                draft = restored
                                versionCodeField = restored.apkVersionCodeDraft.toString()
                                statusText = "Restored default AutoMotion branding across app and server."
                                statusError = false
                            }.onFailure { err ->
                                statusText = err.message ?: "Failed to reset brand defaults."
                                statusError = true
                            }
                        }
                    },
                ) { Text("Reset Now", color = Color(0xFFEF4444), fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) { Text("Cancel", color = Am.HomeDim) }
            },
        )
    }
}

@Composable
private fun StudioTab(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) Color(0xFF06B6D4) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp, horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (selected) Color.White else Am.HomeDim,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun StudioSectionCard(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Am.Card)
            .border(1.dp, Am.HomeLine.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(title, color = Color(0xFF06B6D4), fontSize = 11.sp, fontWeight = FontWeight.Bold)
        content()
    }
}

@Composable
private fun LimitedInputField(
    label: String,
    value: String,
    maxLen: Int,
    hint: String,
    singleLine: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
    onChange: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = Am.HomeDim, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            Text("${value.length}/$maxLen", color = if (value.length >= maxLen) Color(0xFFF59E0B) else Am.HomeDim, fontSize = 10.sp)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Am.HomeBg)
                .border(1.dp, Am.HomeLine.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            if (value.isEmpty()) {
                Text(hint, color = Am.HomeDim.copy(alpha = 0.7f), fontSize = 12.sp, maxLines = if (singleLine) 1 else 3, overflow = TextOverflow.Ellipsis)
            }
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = singleLine,
                maxLines = if (singleLine) 1 else 5,
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                textStyle = TextStyle(color = Am.HomeInk, fontSize = 13.sp),
                cursorBrush = SolidColor(Am.HomeAccent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun StudioSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Am.HomeInk, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = Am.HomeDim, fontSize = 11.sp)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun StudioActionBtn(
    label: String,
    primary: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val bg = when {
        !enabled -> Am.HomeLine.copy(alpha = 0.5f)
        primary -> Color(0xFF06B6D4)
        else -> Am.HomeBg
    }
    val borderCol = if (primary) Color.Transparent else Am.HomeLine.copy(alpha = 0.65f)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(11.dp))
            .background(bg)
            .border(1.dp, borderCol, RoundedCornerShape(11.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (!enabled) Am.HomeDim else if (primary) Color.White else Am.HomeInk,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun parseHexColorOrDefault(hex: String, fallback: Color): Color {
    val clean = hex.trim()
    if (clean.isEmpty()) return fallback
    return runCatching { Color(AndroidColor.parseColor(clean)) }.getOrDefault(fallback)
}
