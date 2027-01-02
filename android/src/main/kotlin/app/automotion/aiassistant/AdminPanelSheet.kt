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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import app.automotion.ui.home.AutoMotionUiSlots
import app.automotion.ui.home.ThemeAppearancePills
import app.automotion.ui.theme.Am
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
    var moderatingUid by remember { mutableStateOf("") }
    var statusMsg by remember { mutableStateOf("") }
    var statusErr by remember { mutableStateOf(false) }

    var userQuery by remember { mutableStateOf("") }
    var userFilter by remember { mutableStateOf("all") }
    var tempTarget by remember { mutableStateOf<AdminUserSummary?>(null) }
    var permTarget by remember { mutableStateOf<AdminUserSummary?>(null) }
    var suspendDurationInput by remember { mutableStateOf("24") }
    var suspendUnit by remember { mutableStateOf("hours") }
    var suspendReasonInput by remember { mutableStateOf("") }
    var presetDurationMinutes by remember { mutableLongStateOf(0L) }

    var appNameDraft by remember { mutableStateOf(AutoMotionUiSlots.liveBrand.appName) }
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
            appNameDraft = data.appName.ifBlank { AutoMotionUiSlots.liveBrand.appName }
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

    fun applyModeration(target: AdminUserSummary, action: String, durationMinutes: Long = 0L, reason: String = "") {
        moderatingUid = target.uid
        scope.launch {
            val res = controller.authClient.moderateAdminUser(
                targetUid = target.uid,
                action = action,
                durationMinutes = durationMinutes,
                reason = reason,
            )
            moderatingUid = ""
            res.onSuccess { (msg, updatedUser) ->
                tempTarget = null
                permTarget = null
                overview = overview?.let { cur ->
                    cur.copy(recentUsers = cur.recentUsers.map { if (it.uid == updatedUser.uid) updatedUser else it })
                }
                statusMsg = msg
                statusErr = false
            }.onFailure { err ->
                statusMsg = err.message ?: "Moderation action failed."
                statusErr = true
            }
        }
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

                val themeGetter = AutoMotionUiSlots.themeModeGetter
                val themeSetter = AutoMotionUiSlots.themeModeSetter
                if (themeGetter != null && themeSetter != null) {
                    val curMode = themeGetter()
                    val sysDark = AutoMotionUiSlots.systemDarkGetter?.invoke() ?: false
                    AdminCard("APP THEME APPEARANCE (ADMIN & USER)") {
                        Text(
                            "Switch System, Light, or Dark appearance across Admin and User screens.",
                            color = Am.HomeDim,
                            fontSize = 11.sp,
                        )
                        ThemeAppearancePills(
                            mode = curMode,
                            systemIsDark = sysDark,
                            onSelect = { chosen ->
                                if (chosen != curMode) themeSetter(chosen)
                            },
                        )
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

                val allUsers = overview?.recentUsers.orEmpty()
                val suspendedCount = allUsers.count { it.suspensionStatus != "active" }
                val onlineCount = allUsers.count { it.online }
                AdminCard("USERS & MODERATION (${overview?.userCount ?: 0} • $onlineCount online • $suspendedCount suspended)") {
                    AdminInput(
                        value = userQuery,
                        hint = "Search user by email, name, or @username...",
                        onChange = { userQuery = it },
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        listOf("all" to "All (${allUsers.size})", "active" to "Active", "suspended" to "Suspended ($suspendedCount)").forEach { (key, lbl) ->
                            val picked = userFilter == key
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (picked) Color(0xFF7C3AED).copy(alpha = 0.2f) else Am.HomeBg)
                                    .border(1.dp, if (picked) Color(0xFF8B5CF6) else Am.HomeLine.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                                    .clickable { userFilter = key }
                                    .padding(vertical = 7.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(lbl, color = if (picked) Color(0xFFA78BFA) else Am.HomeDim, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            }
                        }
                    }
                    val filteredUsers = remember(allUsers, userQuery, userFilter) {
                        val q = userQuery.trim().lowercase()
                        allUsers.filter { u ->
                            val matchesFilter = when (userFilter) {
                                "active" -> u.suspensionStatus == "active"
                                "suspended" -> u.suspensionStatus != "active"
                                else -> true
                            }
                            val matchesQuery = q.isEmpty() ||
                                u.email.lowercase().contains(q) ||
                                u.displayName.lowercase().contains(q) ||
                                u.username.lowercase().contains(q) ||
                                u.uid.lowercase().contains(q)
                            matchesFilter && matchesQuery
                        }
                    }
                    if (filteredUsers.isEmpty()) {
                        Text(
                            if (loading) "Loading Firestore users..." else "No matching users.",
                            color = Am.HomeDim,
                            fontSize = 12.sp,
                        )
                    } else {
                        filteredUsers.forEachIndexed { idx, user ->
                            if (idx > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Am.HomeLine.copy(alpha = 0.35f)))
                            val isPerm = user.suspensionStatus == "perm_suspended"
                            val isTemp = user.suspensionStatus == "temp_suspended"
                            val isSuspended = isPerm || isTemp
                            val busyThis = moderatingUid == user.uid
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Am.HomeBg)
                                    .border(
                                        1.dp,
                                        when {
                                            isPerm -> Color(0xFFEF4444).copy(alpha = 0.55f)
                                            isTemp -> Color(0xFFF59E0B).copy(alpha = 0.55f)
                                            else -> Am.HomeLine.copy(alpha = 0.45f)
                                        },
                                        RoundedCornerShape(12.dp),
                                    )
                                    .padding(11.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            user.displayName.ifBlank { user.email.ifBlank { user.uid } },
                                            color = Am.HomeInk,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            buildString {
                                                append(user.email.ifBlank { user.uid })
                                                if (user.username.isNotBlank()) append(" (@${user.username})")
                                            },
                                            color = Am.HomeMid,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            "${user.provider} • ${user.dailyUsed}/${user.dailyLimit} today • ${if (user.online) "Online now" else formatLoginStamp(user.lastActiveAtMs, user.lastLoginAt)}",
                                            color = Am.HomeDim,
                                            fontSize = 10.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        if (user.online) {
                                            AdminPillBadge("ONLINE", Color(0xFF10B981))
                                        }
                                        when {
                                            isPerm -> AdminPillBadge("PERMANENT", Color(0xFFEF4444))
                                            isTemp -> AdminPillBadge("TEMP • ${formatRemainShort(user.suspendedUntilMs)}", Color(0xFFF59E0B))
                                            else -> AdminPillBadge("ACTIVE", Color(0xFF10B981))
                                        }
                                    }
                                }
                                if (isSuspended && user.suspendReason.isNotBlank()) {
                                    Text(
                                        "Reason: ${user.suspendReason}",
                                        color = if (isPerm) Color(0xFFEF4444) else Color(0xFFF59E0B),
                                        fontSize = 11.sp,
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                    if (isSuspended) {
                                        Box(Modifier.weight(1f)) {
                                            AdminActionTile(
                                                label = if (busyThis) "Working..." else "Unsuspend",
                                                accent = Color(0xFF10B981),
                                                enabled = moderatingUid.isEmpty(),
                                            ) {
                                                applyModeration(user, "unsuspend")
                                            }
                                        }
                                    }
                                    if (!isTemp) {
                                        Box(Modifier.weight(1f)) {
                                            AdminActionTile(
                                                label = "Temp Suspend",
                                                accent = Color(0xFFF59E0B),
                                                enabled = moderatingUid.isEmpty(),
                                            ) {
                                                suspendDurationInput = "24"
                                                suspendUnit = "hours"
                                                presetDurationMinutes = 0L
                                                suspendReasonInput = user.suspendReason
                                                tempTarget = user
                                            }
                                        }
                                    }
                                    if (!isPerm) {
                                        Box(Modifier.weight(1f)) {
                                            AdminActionTile(
                                                label = "Perm Suspend",
                                                accent = Color(0xFFEF4444),
                                                enabled = moderatingUid.isEmpty(),
                                            ) {
                                                suspendReasonInput = user.suspendReason
                                                permTarget = user
                                            }
                                        }
                                    }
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

                val liveBrand = AutoMotionUiSlots.liveBrand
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

    tempTarget?.let { target ->
        Dialog(onDismissRequest = { if (moderatingUid.isEmpty()) tempTarget = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(Am.Card)
                    .border(1.dp, Color(0xFFF59E0B).copy(alpha = 0.5f), RoundedCornerShape(20.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Temporary Suspend User", color = Am.HomeInk, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(target.email.ifBlank { target.uid }, color = Am.HomeMid, fontSize = 12.sp)
                Text("Quick Duration", color = Am.HomeDim, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                    listOf(
                        15L to "15 Min",
                        60L to "1 Hour",
                        360L to "6 Hours",
                        1440L to "24 Hours",
                        10080L to "7 Days",
                        43200L to "30 Days",
                    ).forEach { (mins, label) ->
                        val picked = presetDurationMinutes == mins
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (picked) Color(0xFFF59E0B).copy(alpha = 0.22f) else Am.HomeBg)
                                .border(1.dp, if (picked) Color(0xFFF59E0B) else Am.HomeLine.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                                .clickable {
                                    presetDurationMinutes = mins
                                    when {
                                        mins >= 1440L && mins % 1440L == 0L -> {
                                            suspendDurationInput = (mins / 1440L).toString()
                                            suspendUnit = "days"
                                        }
                                        mins >= 60L && mins % 60L == 0L -> {
                                            suspendDurationInput = (mins / 60L).toString()
                                            suspendUnit = "hours"
                                        }
                                        else -> {
                                            suspendDurationInput = mins.toString()
                                            suspendUnit = "mins"
                                        }
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Text(label, color = if (picked) Color(0xFFF59E0B) else Am.HomeInk, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                Text("Custom Duration", color = Am.HomeDim, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        AdminInput(
                            value = suspendDurationInput,
                            hint = "24",
                            keyboardType = KeyboardType.Number,
                            onChange = { raw ->
                                if (raw.all { it.isDigit() } && raw.length <= 5) {
                                    suspendDurationInput = raw
                                    presetDurationMinutes = 0L
                                }
                            },
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf("mins" to "Min", "hours" to "Hrs", "days" to "Days").forEach { (u, lbl) ->
                            val picked = suspendUnit == u
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (picked) Color(0xFF7C3AED) else Am.HomeBg)
                                    .border(1.dp, Am.HomeLine.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                                    .clickable {
                                        suspendUnit = u
                                        presetDurationMinutes = 0L
                                    }
                                    .padding(horizontal = 9.dp, vertical = 8.dp),
                            ) {
                                Text(lbl, color = if (picked) Color.White else Am.HomeInk, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
                Text("Reason (Optional)", color = Am.HomeDim, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                AdminInput(
                    value = suspendReasonInput,
                    hint = "e.g. Policy review or unusual usage",
                    onChange = { if (it.length <= 180) suspendReasonInput = it },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Box(Modifier.weight(1f)) {
                        AdminBtn("Cancel", enabled = moderatingUid.isEmpty(), modifier = Modifier.fillMaxWidth()) { tempTarget = null }
                    }
                    Box(Modifier.weight(1f)) {
                        AdminBtn(
                            label = if (moderatingUid.isNotEmpty()) "Applying..." else "Suspend User",
                            primary = true,
                            enabled = moderatingUid.isEmpty(),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            val num = suspendDurationInput.trim().toLongOrNull() ?: 0L
                            val mult = when (suspendUnit) {
                                "days" -> 1440L
                                "hours" -> 60L
                                else -> 1L
                            }
                            val mins = (num * mult).coerceAtLeast(0L)
                            if (mins < 1L) {
                                statusMsg = "Enter a valid positive duration."
                                statusErr = true
                                return@AdminBtn
                            }
                            applyModeration(target, "temp_suspend", durationMinutes = mins, reason = suspendReasonInput)
                        }
                    }
                }
            }
        }
    }

    permTarget?.let { target ->
        Dialog(onDismissRequest = { if (moderatingUid.isEmpty()) permTarget = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(Am.Card)
                    .border(1.dp, Color(0xFFEF4444).copy(alpha = 0.6f), RoundedCornerShape(20.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Permanent Suspend User?", color = Color(0xFFEF4444), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(
                    "Block '${target.email.ifBlank { target.uid }}' from signing in, syncing, or using AutoMotion APIs until you manually unsuspend them.",
                    color = Am.HomeMid,
                    fontSize = 12.sp,
                )
                Text("Reason (Optional)", color = Am.HomeDim, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                AdminInput(
                    value = suspendReasonInput,
                    hint = "e.g. Terms violation",
                    onChange = { if (it.length <= 180) suspendReasonInput = it },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Box(Modifier.weight(1f)) {
                        AdminBtn("Cancel", enabled = moderatingUid.isEmpty(), modifier = Modifier.fillMaxWidth()) { permTarget = null }
                    }
                    Box(Modifier.weight(1f)) {
                        AdminBtn(
                            label = if (moderatingUid.isNotEmpty()) "Suspending..." else "Permanent Suspend",
                            danger = true,
                            enabled = moderatingUid.isEmpty(),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            applyModeration(target, "perm_suspend", reason = suspendReasonInput)
                        }
                    }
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
    modifier: Modifier = Modifier,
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
        modifier = modifier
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
private fun AdminActionTile(
    label: String,
    accent: Color,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(9.dp))
            .background(accent.copy(alpha = if (enabled) 0.15f else 0.06f))
            .border(1.dp, accent.copy(alpha = if (enabled) 0.5f else 0.2f), RoundedCornerShape(9.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (enabled) accent else Am.HomeDim, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun formatRemainShort(untilMs: Long): String {
    val remMs = (untilMs - System.currentTimeMillis()).coerceAtLeast(0L)
    if (remMs <= 0L) return "Expired"
    val totalMins = ((remMs + 59_999L) / 60_000L).coerceAtLeast(1L)
    val days = totalMins / 1440L
    val hours = (totalMins % 1440L) / 60L
    val mins = totalMins % 60L
    return when {
        days > 0L && hours > 0L -> "${days}d ${hours}h left"
        days > 0L -> "${days}d left"
        hours > 0L && mins > 0L -> "${hours}h ${mins}m left"
        hours > 0L -> "${hours}h left"
        else -> "${mins}m left"
    }
}

private fun formatLoginStamp(lastActiveAtMs: Long, iso: String): String {
    val ts = if (lastActiveAtMs > 0L) lastActiveAtMs else runCatching {
        java.time.Instant.parse(iso).toEpochMilli()
    }.getOrDefault(0L)
    if (ts <= 0L) return "Seen recently"
    return SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date(ts))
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
