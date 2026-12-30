package app.automotion.aiassistant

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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.automotion.BuildConfig
import app.automotion.ui.theme.Am
import kotlinx.coroutines.launch

@Composable
fun AdminControlCenterDialog(
    controller: AiAssistantController,
    onOpenAiSettings: () -> Unit,
    onOpenCustomizationStudio: () -> Unit = {},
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
    var overview by remember { mutableStateOf<AdminOverviewPayload?>(null) }
    var loading by remember { mutableStateOf(true) }
    var savingVersion by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf("") }
    var statusErr by remember { mutableStateOf(false) }

    var appNameDraft by remember { mutableStateOf(app.automotion.ui.home.AutoMotionUiSlots.liveBrand.appName) }
    var versionCodeDraft by remember { mutableStateOf(BuildConfig.VERSION_CODE.toString()) }
    var versionNameDraft by remember { mutableStateOf(BuildConfig.VERSION_NAME) }
    var downloadUrlDraft by remember { mutableStateOf("") }
    var forceUpdateDraft by remember { mutableStateOf(false) }

    val integrityFlags = remember { SecurityGuard.checkFlags(context) }
    val dexDigest = remember { SecurityGuard.currentDexDigest(context) }
    val certSha = remember { SecurityGuard.currentCertSha256(context) }
    val expiresRemainingMin = remember(session) {
        ((controller.authStore.expiresAtEpochMs() - System.currentTimeMillis()) / 60_000L).coerceAtLeast(0L)
    }

    suspend fun reloadOverview() {
        loading = true
        val res = controller.authClient.fetchAdminOverview()
        loading = false
        res.onSuccess { data ->
            overview = data
            appNameDraft = data.appName.ifBlank { app.automotion.ui.home.AutoMotionUiSlots.liveBrand.appName }
            versionCodeDraft = data.versionCode.toString()
            versionNameDraft = data.versionName
            downloadUrlDraft = data.downloadUrl
            forceUpdateDraft = data.forceUpdate
            statusMsg = ""
            statusErr = false
        }.onFailure { err ->
            statusMsg = err.message ?: "Failed to load admin overview."
            statusErr = true
        }
    }

    LaunchedEffect(Unit) { reloadOverview() }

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
                    Text("Admin Control Center", color = Am.HomeInk, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("Server-verified JWT • ${expiresRemainingMin}m remaining", color = Color(0xFFA78BFA), fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Am.HomeBg)
                        .border(1.dp, Am.HomeLine.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                        .clickable(enabled = !loading) { scope.launch { reloadOverview() } }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                ) {
                    Text(if (loading) "Sync..." else "Refresh", color = Am.HomeInk, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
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
                AdminCard("ADMIN SESSION & PRIVACY") {
                    Text("Signed in as: ${session.displayName} (${session.email})", color = Am.HomeInk, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text("Role verified exclusively on backend Cloud Run server using constant-time SHA-256 hash comparison and HMAC-SHA256 JWT.", color = Am.HomeDim, fontSize = 11.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                        AdminPillBadge("ROLE: ADMIN", Color(0xFF8B5CF6))
                        AdminPillBadge("GEMINI: ${if (overview?.geminiReady ?: session.serverGeminiReady) "READY" else "PENDING"}", if (overview?.geminiReady ?: session.serverGeminiReady) Color(0xFF10B981) else Color(0xFFF59E0B))
                        AdminPillBadge("GPT: ${if (overview?.openaiReady ?: session.serverOpenAiReady) "READY" else "PENDING"}", if (overview?.openaiReady ?: session.serverOpenAiReady) Color(0xFF10B981) else Color(0xFFF59E0B))
                        AdminPillBadge("CLAUDE: ${if (overview?.claudeReady ?: session.serverClaudeReady) "READY" else "PENDING"}", if (overview?.claudeReady ?: session.serverClaudeReady) Color(0xFF10B981) else Color(0xFFF59E0B))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Box(Modifier.weight(1f)) {
                            AdminBtn("AI & API Settings", primary = true) {
                                onClose()
                                onOpenAiSettings()
                            }
                        }
                        Box(Modifier.weight(1f)) {
                            AdminBtn("Brand Studio", primary = true) {
                                onClose()
                                onOpenCustomizationStudio()
                            }
                        }
                    }
                    AdminBtn("MCP Server & Docs (Agent Bridge + PDF)", primary = true) {
                        onClose()
                        onOpenMcpControl()
                    }
                    AdminBtn("Sign Out Admin Session", danger = true) {
                        scope.launch {
                            controller.signOut()
                            onClose()
                        }
                    }
                }

                AdminCard("SECURITY & ANTI-TAMPER TELEMETRY") {
                    Text("Runtime JNI & Certificate Verification: ${if (integrityFlags == 0) "VERIFIED CLEAN" else "FLAGGED"}", color = if (integrityFlags == 0) Color(0xFF10B981) else Color(0xFFEF4444), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text("Signing Cert SHA-256: ${certSha.take(16)}...${certSha.takeLast(8)}", color = Am.HomeDim, fontSize = 11.sp)
                    if (dexDigest.isNotBlank()) {
                        Text("Native APK Sample Digest: $dexDigest", color = Am.HomeDim, fontSize = 11.sp)
                    }
                    Text("TLS Certificate Pinning + R8 Obfuscation + Anti-Debug/Frida Active", color = Am.HomeDim, fontSize = 11.sp)
                }

                AdminCard("APP IDENTITY & PRIVATE UPDATE SERVER") {
                    Text("Publishes App Name & Version live across the app and /api/automotion/version.json.", color = Am.HomeDim, fontSize = 11.sp)
                    Text("App Display Name", color = Am.HomeDim, fontSize = 11.sp)
                    AdminInput(
                        value = appNameDraft,
                        hint = "AutoMotion",
                        onChange = { if (it.length <= 32) appNameDraft = it },
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Version Code", color = Am.HomeDim, fontSize = 11.sp)
                            AdminInput(
                                value = versionCodeDraft,
                                hint = "82",
                                keyboardType = KeyboardType.Number,
                                onChange = { raw -> if (raw.all { it.isDigit() } && raw.length <= 6) versionCodeDraft = raw },
                            )
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Version Name", color = Am.HomeDim, fontSize = 11.sp)
                            AdminInput(
                                value = versionNameDraft,
                                hint = "6.1.0",
                                onChange = { if (it.length <= 24) versionNameDraft = it },
                            )
                        }
                    }
                    Text("Download URL (HTTPS)", color = Am.HomeDim, fontSize = 11.sp)
                    AdminInput(
                        value = downloadUrlDraft,
                        hint = "https://...",
                        onChange = { downloadUrlDraft = it },
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f)) {
                            Text("Force Update Prompt on Launch", color = Am.HomeInk, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text("Prompts users when server version code exceeds ${BuildConfig.VERSION_CODE}", color = Am.HomeDim, fontSize = 11.sp)
                        }
                        Switch(checked = forceUpdateDraft, onCheckedChange = { forceUpdateDraft = it })
                    }
                    AdminBtn(
                        label = if (savingVersion) "Publishing..." else "Save App Name & Version Live",
                        primary = true,
                        enabled = !savingVersion,
                    ) {
                        val cleanApp = appNameDraft.trim()
                        if (cleanApp.length < 2) {
                            statusMsg = "App Display Name must be at least 2 characters."
                            statusErr = true
                            return@AdminBtn
                        }
                        val codeInt = versionCodeDraft.trim().toIntOrNull()
                        if (codeInt == null || codeInt <= 0) {
                            statusMsg = "Enter a valid positive integer version code."
                            statusErr = true
                            return@AdminBtn
                        }
                        savingVersion = true
                        scope.launch {
                            val res = controller.authClient.updateServerVersionConfig(
                                versionCode = codeInt,
                                versionName = versionNameDraft.trim(),
                                downloadUrl = downloadUrlDraft.trim(),
                                forceUpdate = forceUpdateDraft,
                                appName = cleanApp,
                            )
                            savingVersion = false
                            res.onSuccess { msg ->
                                statusMsg = msg
                                statusErr = false
                                reloadOverview()
                            }.onFailure { err ->
                                statusMsg = err.message ?: "Failed to update version manifest."
                                statusErr = true
                            }
                        }
                    }
                }

                AdminCard("SYNCED USERS (${overview?.userCount ?: 0})") {
                    val users = overview?.recentUsers.orEmpty()
                    if (users.isEmpty()) {
                        Text(
                            if (loading) "Loading Firestore users..." else "No synced users yet.",
                            color = Am.HomeDim,
                            fontSize = 12.sp,
                        )
                    } else {
                        users.forEachIndexed { idx, user ->
                            if (idx > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Am.HomeLine.copy(alpha = 0.35f)))
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        user.email.ifBlank { user.uid },
                                        color = Am.HomeInk,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        "${user.provider} • ${user.dailyUsed}/${user.dailyLimit} today",
                                        color = Am.HomeDim,
                                        fontSize = 11.sp,
                                    )
                                }
                            }
                        }
                    }
                }

                if (statusMsg.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (statusErr) Color(0xFFEF4444).copy(alpha = 0.14f) else Color(0xFF10B981).copy(alpha = 0.14f))
                            .padding(12.dp),
                    ) {
                        Text(
                            statusMsg,
                            color = if (statusErr) Color(0xFFEF4444) else Color(0xFF10B981),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }

                val liveBrand = app.automotion.ui.home.AutoMotionUiSlots.liveBrand
                if (liveBrand.showBrandCredit && liveBrand.brandCredit.isNotBlank()) {
                    Text(
                        liveBrand.brandCredit,
                        color = Am.HomeDim,
                        fontSize = 11.sp,
                        modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun AdminCard(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Am.Card)
            .border(1.dp, Am.HomeLine.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(title, color = Color(0xFFA78BFA), fontSize = 11.sp, fontWeight = FontWeight.Bold)
        content()
    }
}

@Composable
private fun AdminInput(
    value: String,
    hint: String,
    keyboardType: KeyboardType = KeyboardType.Text,
    onChange: (String) -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Am.HomeBg)
            .border(1.dp, Am.HomeLine.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        if (value.isEmpty()) {
            Text(hint, color = Am.HomeDim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            textStyle = TextStyle(color = Am.HomeInk, fontSize = 13.sp),
            cursorBrush = SolidColor(Am.HomeAccent),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun AdminBtn(
    label: String,
    primary: Boolean = false,
    danger: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val bg = when {
        !enabled -> Am.HomeLine.copy(alpha = 0.5f)
        danger -> Color(0xFFEF4444).copy(alpha = 0.14f)
        primary -> Color(0xFF7C3AED)
        else -> Am.HomeBg
    }
    val col = when {
        !enabled -> Am.HomeDim
        danger -> Color(0xFFEF4444)
        primary -> Color.White
        else -> Am.HomeInk
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(11.dp))
            .background(bg)
            .border(1.dp, if (danger) Color(0xFFEF4444).copy(alpha = 0.45f) else Color.Transparent, RoundedCornerShape(11.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = col, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun AdminPillBadge(text: String, accent: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(accent.copy(alpha = 0.14f))
            .padding(horizontal = 7.dp, vertical = 3.dp),
    ) {
        Text(text, color = accent, fontSize = 9.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun AdminControlRowCard(controller: AiAssistantController, onClick: () -> Unit) {
    if (controller.session?.isServerVerifiedAdmin != true) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF7C3AED).copy(alpha = 0.14f))
            .border(1.dp, Color(0xFF8B5CF6).copy(alpha = 0.55f), RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Admin Control Center", color = Am.HomeInk, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text("Server-verified Admin JWT active", color = Color(0xFFA78BFA), fontSize = 12.sp)
        }
        AdminPillBadge("ADMIN", Color(0xFFA78BFA))
    }
}

@Composable
fun HomeAdminModeBar(controller: AiAssistantController, onOpenMcp: (() -> Unit)? = null, onClick: () -> Unit) {
    if (controller.session?.isServerVerifiedAdmin != true) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF7C3AED).copy(alpha = 0.14f))
            .border(1.dp, Color(0xFF8B5CF6).copy(alpha = 0.5f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AdminPillBadge("ADMIN MODE", Color(0xFFA78BFA))
        Spacer(Modifier.width(8.dp))
        Text(
            "Open Admin Control Center",
            color = Am.HomeInk,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        if (onOpenMcp != null) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF06B6D4).copy(alpha = 0.18f))
                    .border(1.dp, Color(0xFF06B6D4).copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                    .clickable(onClick = onOpenMcp)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Text("MCP", color = Color(0xFF06B6D4), fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(8.dp))
        }
        Text("Open", color = Color(0xFFA78BFA), fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}
