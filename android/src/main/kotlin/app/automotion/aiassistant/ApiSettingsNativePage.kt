package app.automotion.aiassistant

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.automotion.ui.theme.Am
import kotlinx.coroutines.launch

@Composable
fun ApiSettingsNativePage(
    controller: AiAssistantController,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = controller.host.appContext
    val scroll = rememberScrollState()
    val provider = controller.selectedProvider
    var confirmSignOut by remember { mutableStateOf(false) }
    var openAdminCenter by remember { mutableStateOf(false) }
    var openCustomizationStudio by remember { mutableStateOf(false) }
    var openMcpCenter by remember { mutableStateOf(false) }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        controller.permRevision++
    }

    var endpointText by remember { mutableStateOf(controller.customEndpoint) }
    var manualModelText by remember(provider) { mutableStateOf(controller.host.prefs.manualModel(provider)) }
    var modelSearch by remember(provider) { mutableStateOf("") }
    var freeOnlyFilter by remember(provider) { mutableStateOf(false) }
    var showModelList by remember(provider) { mutableStateOf(controller.fetchedModelsFor(provider).isNotEmpty()) }

    var slotInput0 by remember(provider) { mutableStateOf("") }
    var slotInput1 by remember(provider) { mutableStateOf("") }
    var slotInput2 by remember(provider) { mutableStateOf("") }
    val slotInputs = listOf(slotInput0, slotInput1, slotInput2)
    val setSlotInput: (Int, String) -> Unit = { idx, v ->
        when (idx) {
            0 -> slotInput0 = v
            1 -> slotInput1 = v
            else -> slotInput2 = v
        }
    }

    val allModels = remember(controller.keyRevision, provider) { controller.fetchedModelsFor(provider) }
    val activeModel = remember(controller.keyRevision, controller.autoFreeModel, provider) { controller.activeModelId(provider) }
    val micOk = remember(controller.permRevision) { hasMicPermission(context) }
    val notifOk = remember(controller.permRevision) { hasNotifPermission(context) }
    val mediaOk = remember(controller.permRevision) { hasMediaPermission(context) }
    val session = controller.session
    val usingAutoDefault = remember(controller.keyRevision, controller.useAccountDefault, provider, session) {
        controller.isUsingAutoDefault(provider)
    }

    val filteredModels = remember(allModels, modelSearch, freeOnlyFilter, provider) {
        val q = modelSearch.trim().lowercase()
        allModels.filter { id ->
            val matchQuery = q.isEmpty() || id.lowercase().contains(q)
            val matchFree = !freeOnlyFilter || isFreeOrEconomyModel(provider, id)
            matchQuery && matchFree
        }
    }

    Column(Modifier.fillMaxSize().background(Am.HomeBg)) {
        Box(
            Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Am.Card)
                    .border(1.dp, Am.HomeLine.copy(alpha = 0.55f), CircleShape)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                BackVectorIcon(tint = Am.HomeInk, size = 20.dp)
            }
            Text(
                "API Settings & AI Agent",
                Modifier.padding(horizontal = 56.dp),
                color = Am.HomeInk,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (scroll.value > 4) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(Am.HomeLine.copy(alpha = 0.6f)))
        }

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(horizontal = 16.dp)
                .padding(top = 8.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (session != null) {
                NativeCard("ACCOUNT & AUTO-DEFAULT") {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        val initial = session.displayName.ifBlank { session.email }.firstOrNull()?.uppercase() ?: "U"
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(Am.HomeAccent.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(initial, color = Am.HomeAccent, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                session.displayName.ifBlank { "AutoMotion Account" },
                                color = Am.HomeInk,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                session.email,
                                color = Am.HomeDim,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        ModelBadge(
                            when {
                                session.isServerVerifiedAdmin -> "ADMIN"
                                session.authProvider == "google.com" -> "GOOGLE"
                                else -> "EMAIL"
                            },
                            if (session.isServerVerifiedAdmin) Color(0xFF8B5CF6) else Color(0xFF10B981),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Am.HomeBg)
                            .border(1.dp, Am.HomeLine.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Account Key (Auto-Provisioned)", color = Am.HomeDim, fontSize = 11.sp)
                            Text(
                                session.apiKeyPrefix.ifBlank { "Tap Refresh Sync to provision" },
                                color = Am.HomeInk,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                        Text(
                            "${session.dailyUsed}/${session.dailyLimit} today",
                            color = Am.HomeDim,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f)) {
                            Text("Auto-Default (Gemini, GPT, Claude)", color = Am.HomeInk, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text("Personal Key 1–3 always overrides; Custom API stays manual", color = Am.HomeDim, fontSize = 11.sp)
                        }
                        Switch(checked = controller.useAccountDefault, onCheckedChange = { controller.setAccountDefault(it) })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                        ModelBadge("GEMINI: ${if (session.serverGeminiReady) "READY" else "PENDING"}", if (session.serverGeminiReady) Color(0xFF10B981) else Color(0xFFF59E0B))
                        ModelBadge("GPT: ${if (session.serverOpenAiReady) "READY" else "PENDING"}", if (session.serverOpenAiReady) Color(0xFF10B981) else Color(0xFFF59E0B))
                        ModelBadge("CLAUDE: ${if (session.serverClaudeReady) "READY" else "PENDING"}", if (session.serverClaudeReady) Color(0xFF10B981) else Color(0xFFF59E0B))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Box(Modifier.weight(1f)) {
                            NativeButton(
                                label = if (controller.syncingAccount) "Syncing..." else "Refresh Sync",
                                primary = true,
                                enabled = !controller.syncingAccount,
                            ) {
                                scope.launch { controller.refreshAccountSync(silent = false) }
                            }
                        }
                        NativeButton("Rotate", enabled = !controller.syncingAccount) {
                            scope.launch { controller.rotateAccountKey() }
                        }
                        NativeButton("Sign Out", danger = true, enabled = !controller.syncingAccount) {
                            confirmSignOut = true
                        }
                    }
                    if (controller.accountStatus.isNotBlank()) {
                        Text(controller.accountStatus, color = Am.HomeAccent, fontSize = 11.sp)
                    }
                }
                if (session.isServerVerifiedAdmin) {
                    val flags = remember { SecurityGuard.checkFlags(context) }
                    NativeCard("ADMIN PANEL (SERVER-VERIFIED)") {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.weight(1f)) {
                                Text("Admin Session Active", color = Am.HomeInk, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text("Role verified via signed backend JWT token", color = Am.HomeDim, fontSize = 11.sp)
                            }
                            ModelBadge("ADMIN JWT", Color(0xFF8B5CF6))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            ModelBadge(
                                if (flags == 0) "INTEGRITY: VERIFIED" else "INTEGRITY: CHECK",
                                if (flags == 0) Color(0xFF10B981) else Color(0xFFF59E0B),
                            )
                            ModelBadge("BUILD: ${app.automotion.BuildConfig.VERSION_NAME}", Am.HomeAccent)
                        }
                        NativeButton("Open Admin Control Center", primary = true) {
                            openAdminCenter = true
                        }
                        NativeButton("Open App Customization Studio") {
                            openCustomizationStudio = true
                        }
                    }
                }
            }

            NativeCard("AI PROVIDER") {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AiProviderKind.entries.forEach { kind ->
                        val active = kind == provider
                        val saved = remember(controller.keyRevision, kind) { controller.savedCount(kind) }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (active) Am.HomeAccent else Am.HomeBg)
                                .border(1.dp, if (active) Am.HomeAccent else Am.HomeLine.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                                .clickable { controller.selectProvider(kind) }
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(
                                    kind.label,
                                    color = if (active) Color.White else Am.HomeInk,
                                    fontSize = 13.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                )
                                if (saved > 0) {
                                    Text(
                                        "$saved",
                                        color = if (active) Color(0xFFDCE7FF) else Am.HomeDim,
                                        fontSize = 11.sp,
                                    )
                                }
                            }
                        }
                    }
                }
                if (provider == AiProviderKind.CUSTOM) {
                    Text("Custom Base URL (OpenAI-compatible / Proxy)", color = Am.HomeDim, fontSize = 12.sp)
                    NativeInput(
                        value = endpointText,
                        hint = "https://openrouter.ai/api/v1",
                        onChange = {
                            endpointText = it
                            controller.setEndpoint(it)
                        },
                    )
                }
            }

            NativeCard("MODEL SELECTION") {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text("Auto-Select Free Model", color = Am.HomeInk, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(
                            if (controller.autoFreeModel) "Picks best free/fast model automatically" else "Using your manually selected model",
                            color = Am.HomeDim,
                            fontSize = 12.sp,
                        )
                    }
                    Switch(checked = controller.autoFreeModel, onCheckedChange = { controller.setAutoFree(it) })
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Am.HomeBg)
                        .border(1.dp, Am.HomeLine.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Active Model", color = Am.HomeDim, fontSize = 11.sp)
                        Text(
                            activeModel.ifBlank { "Tap Fetch / Test & Save" },
                            color = Am.HomeInk,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    ModelBadge(
                        text = if (controller.autoFreeModel) "AUTO" else "MANUAL",
                        accent = if (controller.autoFreeModel) Color(0xFF10B981) else Am.HomeAccent,
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Box(Modifier.weight(1f)) {
                        NativeButton(
                            label = if (controller.fetchingModels) "Fetching..." else "Auto-Detect & Fetch",
                            primary = true,
                            enabled = !controller.fetchingModels,
                        ) {
                            scope.launch {
                                val ok = controller.detectBestFreeModel()
                                if (ok) {
                                    manualModelText = controller.host.prefs.manualModel(provider)
                                    showModelList = true
                                }
                            }
                        }
                    }
                    NativeButton(
                        label = if (showModelList) "Hide (${allModels.size})" else "Models (${allModels.size})",
                        enabled = true,
                    ) {
                        showModelList = !showModelList
                    }
                }

                if (showModelList) {
                    if (allModels.isEmpty()) {
                        Text(
                            "No fetched models yet. Add an API key below and tap 'Test & Save' or 'Auto-Detect & Fetch' to load all available models.",
                            color = Am.HomeDim,
                            fontSize = 12.sp,
                        )
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Am.HomeBg)
                                .border(1.dp, Am.HomeLine.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SearchVectorIcon(tint = Am.HomeDim, size = 15.dp)
                            Box(Modifier.weight(1f)) {
                                if (modelSearch.isEmpty()) {
                                    Text("Search ${allModels.size} models...", color = Am.HomeDim, fontSize = 12.sp)
                                }
                                BasicTextField(
                                    value = modelSearch,
                                    onValueChange = { modelSearch = it },
                                    singleLine = true,
                                    textStyle = TextStyle(color = Am.HomeInk, fontSize = 13.sp),
                                    cursorBrush = SolidColor(Am.HomeAccent),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            if (modelSearch.isNotEmpty()) {
                                Box(Modifier.clickable { modelSearch = "" }.padding(2.dp)) {
                                    CloseVectorIcon(tint = Am.HomeDim, size = 13.dp)
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterPill("All (${allModels.size})", !freeOnlyFilter) { freeOnlyFilter = false }
                            val freeCount = allModels.count { isFreeOrEconomyModel(provider, it) }
                            FilterPill("Free / Lite ($freeCount)", freeOnlyFilter) { freeOnlyFilter = true }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 280.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Am.HomeBg)
                                .border(1.dp, Am.HomeLine.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                .verticalScroll(rememberScrollState()),
                        ) {
                            if (filteredModels.isEmpty()) {
                                Text(
                                    "No models match your filter.",
                                    color = Am.HomeDim,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(14.dp),
                                )
                            } else {
                                filteredModels.forEachIndexed { idx, modelId ->
                                    if (idx > 0) {
                                        Box(Modifier.fillMaxWidth().height(1.dp).background(Am.HomeLine.copy(alpha = 0.35f)))
                                    }
                                    val isSelected = modelId == activeModel
                                    val isFree = isFreeOrEconomyModel(provider, modelId)
                                    val isRecommended = idx == 0 && modelSearch.isBlank() && !freeOnlyFilter
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(if (isSelected) Am.HomeAccent.copy(alpha = 0.14f) else Color.Transparent)
                                            .clickable {
                                                controller.selectManualModel(provider, modelId)
                                                manualModelText = modelId
                                            }
                                            .padding(horizontal = 12.dp, vertical = 11.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                modelId,
                                                color = Am.HomeInk,
                                                fontSize = 13.sp,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                                modifier = Modifier.padding(top = 3.dp),
                                            ) {
                                                if (isFree) ModelBadge("FREE / LITE", Color(0xFF10B981))
                                                if (isRecommended) ModelBadge("RECOMMENDED", Color(0xFF6366F1))
                                                if (isSelected) ModelBadge("ACTIVE", Am.HomeAccent)
                                            }
                                        }
                                        if (isSelected) {
                                            CheckVectorIcon(tint = Am.HomeAccent, size = 18.dp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Text("Manual Model ID (optional)", color = Am.HomeDim, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        NativeInput(
                            value = manualModelText,
                            hint = "Type or pick from list above...",
                            onChange = {
                                manualModelText = it
                                controller.host.prefs.setManualModel(provider, it)
                            },
                        )
                    }
                    if (manualModelText.isNotBlank()) {
                        NativeButton("Use") {
                            controller.selectManualModel(provider, manualModelText)
                        }
                    }
                }
            }

            val keyCardTitle = if (provider == AiProviderKind.CUSTOM) {
                "CUSTOM API KEYS (MANUAL • UP TO 3)"
            } else {
                "${provider.label.uppercase()} PERSONAL KEY OVERRIDE (UP TO 3)"
            }
            NativeCard(keyCardTitle) {
                if (usingAutoDefault) {
                    ModelBadge("USING AUTO-DEFAULT (${session?.email.orEmpty()})", Color(0xFF10B981))
                } else if (provider != AiProviderKind.CUSTOM && controller.savedCount(provider) > 0) {
                    ModelBadge("USING PERSONAL KEY OVERRIDE", Am.HomeAccent)
                }
                Text(
                    if (provider == AiProviderKind.CUSTOM) {
                        "Custom API stays fully manual. Keys are encrypted on-device with Android Keystore (AES-256-GCM)."
                    } else {
                        "Optional override: paste your own ${provider.label} key(s) below. Keys are encrypted with Android Keystore (AES-256-GCM) and failover Key 1 → Key 2 → Key 3."
                    },
                    color = Am.HomeDim,
                    fontSize = 12.sp,
                )
                for (slot in 0 until AiModelsConfig.MAX_KEY_SLOTS) {
                    val hasSlot = remember(controller.keyRevision, provider, slot) { controller.host.credentials.hasKeySlot(provider, slot) }
                    val suffix = remember(controller.keyRevision, provider, slot) { controller.host.credentials.maskedSuffix(provider, slot).orEmpty() }
                    val slotEnabled = remember(controller.keyRevision, provider, slot) { controller.isApiKeySlotEnabled(provider, slot) }
                    val customLbl = remember(controller.keyRevision, provider, slot) { controller.apiKeySlotLabel(provider, slot) }
                    val title = if (hasSlot) customLbl else if (slot == 0) "Key 1 (Default)" else "Key ${slot + 1} (Backup)"
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Am.HomeBg)
                            .border(1.dp, Am.HomeLine.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                            .padding(11.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text(title, color = Am.HomeInk, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Text(
                                when {
                                    hasSlot && slotEnabled -> "Saved $suffix"
                                    hasSlot -> "Disabled $suffix"
                                    else -> "Empty"
                                },
                                color = when {
                                    hasSlot && slotEnabled -> Color(0xFF10B981)
                                    hasSlot -> Color(0xFFF59E0B)
                                    else -> Am.HomeDim
                                },
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                        NativeInput(
                            value = slotInputs[slot],
                            hint = if (hasSlot) "Leave blank to re-test saved key" else "Paste API key here...",
                            password = true,
                            onChange = { setSlotInput(slot, it) },
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Box(Modifier.weight(1f)) {
                                NativeButton(
                                    label = if (controller.testingSlot == slot) "Fast-testing..." else "Test & Save",
                                    primary = true,
                                    enabled = controller.testingSlot == -1,
                                ) {
                                    val raw = slotInputs[slot]
                                    scope.launch {
                                        if (controller.testAndSaveSlot(slot, raw)) {
                                            setSlotInput(slot, "")
                                            showModelList = true
                                        }
                                    }
                                }
                            }
                            if (hasSlot) {
                                NativeButton("Clear", danger = true, enabled = controller.testingSlot == -1) {
                                    setSlotInput(slot, "")
                                    controller.clearSlot(slot)
                                }
                            }
                        }
                    }
                }
                if (controller.settingsStatus.isNotBlank()) {
                    Text(
                        controller.settingsStatus,
                        color = if (controller.settingsStatus.contains("failed", true) || controller.settingsStatus.contains("error", true) || controller.settingsStatus.contains("No internet", true)) {
                            Color(0xFFEF4444)
                        } else {
                            Am.HomeAccent
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            NativeCard("FLOATING AI AGENT") {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text("Floating AI Icon", color = Am.HomeInk, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text("Show draggable AI bubble anywhere in AutoMotion", color = Am.HomeDim, fontSize = 12.sp)
                    }
                    Switch(checked = controller.floatingEnabled, onCheckedChange = { controller.setFloating(it) })
                }
            }

            NativeCard("NATURAL VOICE (NON-ROBOTIC TTS)") {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text("Speak AI Replies", color = Am.HomeInk, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text("Read responses aloud naturally", color = Am.HomeDim, fontSize = 12.sp)
                    }
                    Switch(checked = controller.voiceRepliesEnabled, onCheckedChange = { controller.setVoiceReplies(it) })
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text("Gemini Neural HD Voice", color = Am.HomeInk, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text("Uses ${AiModelsConfig.GEMINI_TTS_MODEL} with neural device fallback", color = Am.HomeDim, fontSize = 11.sp)
                    }
                    Switch(checked = controller.useGeminiNeuralVoice, onCheckedChange = { controller.setGeminiNeuralVoice(it) })
                }
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AiModelsConfig.NATURAL_VOICES.forEach { persona ->
                        val active = persona == controller.voiceName
                        FilterPill(persona, active) { controller.selectVoicePersona(persona) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Box(Modifier.weight(1f)) {
                        NativeButton("Test Voice", primary = true) {
                            scope.launch {
                                controller.voice.speak(
                                    rawText = "Namaste! Main aapka AutoMotion AI Creative Assistant hoon. Ab meri awaaz natural aur smooth hai.",
                                    force = true,
                                    proxyApiKey = controller.effectiveProxyToken(),
                                    proxyBaseUrl = FirebaseAuthConfig.PROXY_BASE_URL,
                                )
                            }
                        }
                    }
                    NativeButton("Stop", danger = true) { controller.voice.stop() }
                }
            }

            NativeCard("PERMISSIONS") {
                NativePermRow("Microphone (Voice Input)", micOk) {
                    permLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                }
                NativePermRow("Notifications", notifOk) {
                    if (Build.VERSION.SDK_INT >= 33) permLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                }
                NativePermRow("Media & Upload Access", mediaOk) {
                    permLauncher.launch(mediaPermissions())
                }
                NativeButton("Grant All Permissions") {
                    permLauncher.launch(allPermissions())
                }
            }
            app.automotion.mcp.McpSettingsEntryCard(controller) {
                openMcpCenter = true
            }
            val liveBrand = app.automotion.ui.home.AutoMotionUiSlots.liveBrand
            if (liveBrand.showBrandCredit && liveBrand.brandCredit.isNotBlank()) {
                Text(
                    liveBrand.brandCredit,
                    color = Am.HomeDim,
                    fontSize = 11.sp,
                    modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp),
                )
            }
        }
    }

    if (openAdminCenter) {
        AdminControlCenterDialog(
            controller = controller,
            onOpenAiSettings = { openAdminCenter = false },
            onOpenCustomizationStudio = {
                openAdminCenter = false
                openCustomizationStudio = true
            },
            onOpenMcpControl = {
                openAdminCenter = false
                openMcpCenter = true
            },
            onClose = { openAdminCenter = false },
        )
    }

    if (openCustomizationStudio) {
        app.automotion.adminstudio.AdminCustomizationStudioDialog(
            controller = controller,
            onOpenMcpControl = {
                openCustomizationStudio = false
                openMcpCenter = true
            },
            onClose = { openCustomizationStudio = false },
        )
    }

    if (openMcpCenter) {
        app.automotion.mcp.McpControlPanelDialog(
            controller = controller,
            onClose = { openMcpCenter = false },
        )
    }

    if (confirmSignOut) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false },
            title = { Text("Sign Out?", color = Am.HomeInk, fontWeight = FontWeight.Bold) },
            text = { Text("You will be returned to the login screen. Your personal Key 1–3 overrides remain encrypted on this device.", color = Am.HomeDim, fontSize = 13.sp) },
            containerColor = Am.Card,
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmSignOut = false
                        scope.launch {
                            controller.signOut()
                            onBack()
                        }
                    },
                ) {
                    Text("Sign Out", color = Color(0xFFEF4444), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmSignOut = false }) {
                    Text("Cancel", color = Am.HomeDim)
                }
            },
        )
    }
}

@Composable
private fun NativeCard(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Am.Card)
            .border(1.dp, Am.HomeLine.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(title, color = Am.HomeDim, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        content()
    }
}

@Composable
private fun NativeInput(
    value: String,
    hint: String,
    password: Boolean = false,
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
            textStyle = TextStyle(color = Am.HomeInk, fontSize = 13.sp),
            visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
            cursorBrush = SolidColor(Am.HomeAccent),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun NativeButton(
    label: String,
    primary: Boolean = false,
    danger: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val bg = when {
        !enabled -> Am.HomeLine.copy(alpha = 0.5f)
        danger -> Color(0xFFEF4444).copy(alpha = 0.14f)
        primary -> Am.HomeAccent
        else -> Am.HomeBg
    }
    val borderCol = when {
        danger -> Color(0xFFEF4444).copy(alpha = 0.45f)
        primary -> Am.HomeAccent
        else -> Am.HomeLine.copy(alpha = 0.7f)
    }
    val txtCol = when {
        !enabled -> Am.HomeDim
        danger -> Color(0xFFEF4444)
        primary -> Color.White
        else -> Am.HomeInk
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(11.dp))
            .background(bg)
            .border(1.dp, borderCol, RoundedCornerShape(11.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = txtCol, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun FilterPill(label: String, active: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (active) Am.HomeAccent else Am.HomeBg)
            .border(1.dp, if (active) Am.HomeAccent else Am.HomeLine.copy(alpha = 0.65f), RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(label, color = if (active) Color.White else Am.HomeInk, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun ModelBadge(text: String, accent: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(accent.copy(alpha = 0.14f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(text, color = accent, fontSize = 9.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun NativePermRow(label: String, granted: Boolean, onGrant: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, color = Am.HomeInk, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(if (granted) Color(0xFF10B981).copy(alpha = 0.15f) else Am.HomeAccent.copy(alpha = 0.14f))
                .clickable(enabled = !granted, onClick = onGrant)
                .padding(horizontal = 11.dp, vertical = 5.dp),
        ) {
            Text(
                if (granted) "Granted" else "Grant",
                color = if (granted) Color(0xFF10B981) else Am.HomeAccent,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

private fun isFreeOrEconomyModel(provider: AiProviderKind, id: String): Boolean {
    val lower = id.lowercase()
    return when (provider) {
        AiProviderKind.GEMINI -> lower.contains("flash-lite") || lower.contains("flash")
        AiProviderKind.OPENAI -> lower.contains("mini") || lower.contains("nano")
        AiProviderKind.CLAUDE -> lower.contains("haiku")
        AiProviderKind.CUSTOM -> lower.contains("free") || lower.contains("mini") || lower.contains("flash") || lower.contains("lite")
    }
}
