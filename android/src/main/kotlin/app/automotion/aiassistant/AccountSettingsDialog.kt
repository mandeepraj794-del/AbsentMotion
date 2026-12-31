package app.automotion.aiassistant

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.automotion.adminstudio.BrandStudioStore
import app.automotion.mcp.ConnectedAgentRecord
import app.automotion.mcp.McpConfigStore
import app.automotion.mcp.McpRuntime
import app.automotion.mcp.McpServiceHost
import app.automotion.ui.home.AutoMotionUiSlots
import app.automotion.ui.theme.Am
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class UnifiedMcpAgent(
    val agentId: String,
    val isCloud: Boolean,
    val clientName: String,
    val clientVersion: String,
    val protocolVersion: String,
    val transport: String,
    val remoteIp: String,
    val accessMode: String,
    val status: String,
    val requestsCount: Int,
    val lastMethod: String,
    val lastTool: String,
    val lastSeenMs: Long,
    val liveSse: Boolean,
)

@Composable
fun AccountSettingsEntryCard(
    controller: AiAssistantController,
    onOpen: () -> Unit,
) {
    val session = controller.session ?: return
    if (!controller.isSignedIn || session.isServerVerifiedAdmin) return
    val avatar = remember(session.photoBase64, controller.keyRevision) {
        AutoMotionUiSlots.userAvatarBitmap ?: BrandStudioStore.decodeBase64ImageBitmap(session.photoBase64)
    }
    val titleName = session.displayName.ifBlank { session.email.substringBefore("@").ifBlank { "AutoMotion User" } }
    val subLine = buildString {
        if (session.username.isNotBlank()) {
            append("@${session.username} • ")
        }
        append(session.email.ifBlank { "Verified Account" })
    }
    val localAgents = McpRuntime.localAgents
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Am.Card)
            .border(1.dp, Am.HomeLine.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
            .clickable(onClick = onOpen)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(Am.HomeAccent.copy(alpha = 0.16f))
                .border(1.dp, Am.HomeAccent.copy(alpha = 0.42f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (avatar != null) {
                Image(
                    bitmap = avatar,
                    contentDescription = titleName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(
                    titleName.firstOrNull()?.uppercaseChar()?.toString() ?: "U",
                    color = Am.HomeAccent,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Account Settings", color = Am.HomeInk, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                if (localAgents.any { it.accessMode == ConnectedAgentRecord.MODE_FULL || it.accessMode == ConnectedAgentRecord.MODE_READ_ONLY }) {
                    AccountBadge("${localAgents.size} MCP", Am.HomeAccent)
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(subLine, color = Am.HomeDim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        AccountBadge("ACCOUNT", Am.HomeAccent)
    }
}

@Composable
fun AccountSettingsDialog(
    controller: AiAssistantController,
    initialTab: Int = 0,
    onOpenMcpControl: () -> Unit = {},
    onClose: () -> Unit,
) {
    val context = controller.host.appContext
    val scope = rememberCoroutineScope()
    val configStore = remember { McpConfigStore(context) }
    val session = controller.session

    var activeTab by remember { mutableIntStateOf(initialTab.coerceIn(0, 3)) }
    var busyAction by remember { mutableStateOf(false) }
    var bannerText by remember { mutableStateOf("") }
    var bannerError by remember { mutableStateOf(false) }

    var displayNameInput by remember(session?.uid) { mutableStateOf(session?.displayName.orEmpty()) }
    var usernameInput by remember(session?.uid) { mutableStateOf(session?.username.orEmpty()) }
    var photoBusy by remember { mutableStateOf(false) }

    var localToken by remember { mutableStateOf(configStore.getOrCreateLocalToken()) }
    var customTokenInput by remember { mutableStateOf("") }
    var showLocalToken by remember { mutableStateOf(false) }
    var showCloudToken by remember { mutableStateOf(false) }

    var cloudAgents by remember { mutableStateOf<List<CloudConnectedAgent>>(emptyList()) }
    var cloudBridgeLive by remember { mutableStateOf(false) }
    var loadingAgents by remember { mutableStateOf(false) }

    val avatarBitmap = remember(session?.photoBase64, controller.keyRevision) {
        val b64 = session?.photoBase64.orEmpty()
        if (b64.isBlank()) null else BrandStudioStore.decodeBase64ImageBitmap(b64)
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        photoBusy = true
        bannerText = "Compressing & uploading profile photo..."
        bannerError = false
        scope.launch {
            val encodedRes = BrandStudioStore.compressLogoUriToBase64(context, uri)
            encodedRes.onSuccess { b64 ->
                val saveRes = controller.updateAccountProfile(photoBase64 = b64)
                photoBusy = false
                saveRes.onSuccess { updated ->
                    AutoMotionUiSlots.userAvatarBitmap = BrandStudioStore.decodeBase64ImageBitmap(updated.photoBase64)
                    bannerText = "Profile photo updated."
                    bannerError = false
                }.onFailure { err ->
                    bannerText = err.message ?: "Could not upload profile photo."
                    bannerError = true
                }
            }.onFailure { err ->
                photoBusy = false
                bannerText = err.message ?: "Could not read selected image."
                bannerError = true
            }
        }
    }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        controller.permRevision++
    }

    fun refreshAgentsNow() {
        loadingAgents = true
        scope.launch {
            val res = controller.listCloudAgents()
            loadingAgents = false
            res.onSuccess { (bridge, list) ->
                cloudBridgeLive = bridge
                cloudAgents = list
            }.onFailure { err ->
                if (activeTab == 2) {
                    bannerText = err.message ?: "Unable to fetch cloud MCP agents."
                    bannerError = true
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        controller.refreshAccountProfile().onSuccess { refreshed ->
            displayNameInput = refreshed.displayName
            usernameInput = refreshed.username
            AutoMotionUiSlots.userAvatarBitmap = BrandStudioStore.decodeBase64ImageBitmap(refreshed.photoBase64)
        }
        refreshAgentsNow()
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
                    Text("Account Settings", color = Am.HomeInk, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    val topSub = if (session?.isServerVerifiedAdmin == true) {
                        "Server-Verified Admin • Tokens & Agents"
                    } else {
                        session?.email?.ifBlank { "AutoMotion User" } ?: "Not signed in"
                    }
                    Text(topSub, color = Am.HomeAccent, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (busyAction || photoBusy || loadingAgents) {
                    CircularProgressIndicator(Modifier.size(20.dp), color = Am.HomeAccent, strokeWidth = 2.dp)
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Am.HomeLine.copy(alpha = 0.5f)))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                AccountTabBtn("Profile", activeTab == 0, Modifier.weight(1f)) { activeTab = 0 }
                AccountTabBtn("Password", activeTab == 1, Modifier.weight(1f)) { activeTab = 1 }
                AccountTabBtn("Agents", activeTab == 2, Modifier.weight(1f)) { activeTab = 2 }
                AccountTabBtn("Permissions", activeTab == 3, Modifier.weight(1f)) { activeTab = 3 }
            }

            if (bannerText.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .padding(bottom = 8.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (bannerError) Color(0xFFEF4444).copy(alpha = 0.14f) else Am.HomeAccent.copy(alpha = 0.14f))
                        .border(1.dp, if (bannerError) Color(0xFFEF4444).copy(alpha = 0.4f) else Am.HomeAccent.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(
                        bannerText,
                        color = if (bannerError) Color(0xFFEF4444) else Am.HomeInk,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            when (activeTab) {
                0 -> ProfileAccountTab(
                    context = context,
                    controller = controller,
                    session = session,
                    avatarBitmap = avatarBitmap,
                    displayNameInput = displayNameInput,
                    usernameInput = usernameInput,
                    busy = busyAction || photoBusy,
                    onDisplayNameChange = { displayNameInput = it },
                    onUsernameChange = { usernameInput = it },
                    onPickPhoto = { photoPicker.launch("image/*") },
                    onRemovePhoto = {
                        photoBusy = true
                        scope.launch {
                            val res = controller.updateAccountProfile(photoBase64 = "")
                            photoBusy = false
                            res.onSuccess {
                                AutoMotionUiSlots.userAvatarBitmap = null
                                bannerText = "Profile photo removed."
                                bannerError = false
                            }.onFailure { err ->
                                bannerText = err.message ?: "Unable to remove photo."
                                bannerError = true
                            }
                        }
                    },
                    onSaveProfile = {
                        busyAction = true
                        bannerText = ""
                        scope.launch {
                            val res = controller.updateAccountProfile(
                                displayName = displayNameInput.trim(),
                                username = usernameInput.trim(),
                            )
                            busyAction = false
                            res.onSuccess { updated ->
                                displayNameInput = updated.displayName
                                usernameInput = updated.username
                                bannerText = "Profile & @username saved cleanly."
                                bannerError = false
                            }.onFailure { err ->
                                bannerText = err.message ?: "Could not save profile."
                                bannerError = true
                            }
                        }
                    },
                )
                1 -> PasswordManagerTab(
                    context = context,
                    controller = controller,
                    session = session,
                    onBanner = { msg, isErr ->
                        bannerText = msg
                        bannerError = isErr
                    },
                    onSignedOut = onClose,
                )
                2 -> AgentsAndTokensTab(
                    context = context,
                    controller = controller,
                    configStore = configStore,
                    localToken = localToken,
                    customTokenInput = customTokenInput,
                    showLocalToken = showLocalToken,
                    showCloudToken = showCloudToken,
                    cloudAgents = cloudAgents,
                    cloudBridgeLive = cloudBridgeLive,
                    loadingAgents = loadingAgents,
                    onLocalTokenChange = { customTokenInput = it },
                    onToggleLocalMask = { showLocalToken = !showLocalToken },
                    onToggleCloudMask = { showCloudToken = !showCloudToken },
                    onRotateLocalToken = {
                        localToken = configStore.rotateLocalToken()
                        customTokenInput = ""
                        bannerText = "Local device token rotated."
                        bannerError = false
                    },
                    onSaveCustomLocalToken = {
                        configStore.setCustomLocalToken(customTokenInput)
                            .onSuccess { saved ->
                                localToken = saved
                                customTokenInput = ""
                                bannerText = "Custom local device token saved."
                                bannerError = false
                            }
                            .onFailure { err ->
                                bannerText = err.message ?: "Invalid custom token."
                                bannerError = true
                            }
                    },
                    onRotateCloudKey = {
                        scope.launch {
                            controller.rotateAccountKey()
                            bannerText = controller.accountStatus
                            bannerError = false
                        }
                    },
                    onRefreshAgents = { refreshAgentsNow() },
                    onOpenMcpControl = onOpenMcpControl,
                    onAgentAction = { agent, action, mode ->
                        if (agent.isCloud) {
                            scope.launch {
                                val res = controller.manageCloudAgent(action, agent.agentId, mode)
                                res.onSuccess { updated ->
                                    cloudAgents = updated
                                    bannerText = "Updated ${agent.clientName}."
                                    bannerError = false
                                }.onFailure { err ->
                                    bannerText = err.message ?: "Failed to update cloud agent."
                                    bannerError = true
                                }
                            }
                        } else {
                            when (action) {
                                "set_mode" -> McpServiceHost.setLocalAgentMode(context, agent.agentId, mode)
                                "disconnect" -> McpServiceHost.disconnectLocalAgent(context, agent.agentId)
                                "remove" -> McpServiceHost.removeLocalAgent(context, agent.agentId)
                            }
                            bannerText = "Updated local agent ${agent.clientName}."
                            bannerError = false
                        }
                    },
                    onDisconnectAll = {
                        McpServiceHost.disconnectAllLocalAgents(context)
                        scope.launch {
                            controller.manageCloudAgent("disconnect_all")
                                .onSuccess { updated -> cloudAgents = updated }
                            bannerText = "Disconnected all connected AI agents."
                            bannerError = false
                        }
                    },
                )
                3 -> AccountPermissionsTab(
                    context = context,
                    permRevision = controller.permRevision,
                    onLaunchPermissions = { perms -> permLauncher.launch(perms) },
                )
            }
        }
    }
}

@Composable
private fun ProfileAccountTab(
    context: Context,
    controller: AiAssistantController,
    session: AuthUserSession?,
    avatarBitmap: androidx.compose.ui.graphics.ImageBitmap?,
    displayNameInput: String,
    usernameInput: String,
    busy: Boolean,
    onDisplayNameChange: (String) -> Unit,
    onUsernameChange: (String) -> Unit,
    onPickPhoto: () -> Unit,
    onRemovePhoto: () -> Unit,
    onSaveProfile: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AccountSectionCard("PROFILE PHOTO & IDENTITY") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(Am.HomeBg)
                        .border(1.5.dp, Am.HomeAccent.copy(alpha = 0.6f), CircleShape)
                        .clickable(enabled = !busy, onClick = onPickPhoto),
                    contentAlignment = Alignment.Center,
                ) {
                    if (avatarBitmap != null) {
                        Image(
                            bitmap = avatarBitmap,
                            contentDescription = "Profile photo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        val ch = displayNameInput.trim().firstOrNull() ?: session?.email?.firstOrNull() ?: 'A'
                        Text(ch.uppercaseChar().toString(), color = Am.HomeAccent, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AccountActionBtn("Change Photo", primary = true, enabled = !busy, onClick = onPickPhoto)
                    if (session?.photoBase64?.isNotBlank() == true) {
                        AccountActionBtn("Remove Photo", primary = false, enabled = !busy, onClick = onRemovePhoto)
                    }
                }
            }
            Text("Display Name", color = Am.HomeDim, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            AccountTextInput(value = displayNameInput, hint = "Your name (min 2 chars)", onChange = onDisplayNameChange)
            Text("Unique Username", color = Am.HomeDim, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            AccountTextInput(value = usernameInput, hint = "username (a-z, 0-9, _ or .)", onChange = onUsernameChange)
            AccountActionBtn(
                label = if (busy) "Saving Profile..." else "Save Profile Changes",
                primary = true,
                enabled = !busy,
                onClick = onSaveProfile,
            )
        }

        AccountSectionCard("LOGGED-IN ACCOUNT DETAILS") {
            AccountMetaCopyRow(context, "Email Address", session?.email.orEmpty().ifBlank { "Not set" })
            AccountMetaCopyRow(context, "User ID (UID)", session?.uid.orEmpty().ifBlank { "Not signed in" })
            val providerName = when (session?.authProvider) {
                "google.com" -> "Google Account"
                "password" -> "Email & Password"
                "admin_code" -> "Server Admin Session"
                else -> session?.authProvider.orEmpty().ifBlank { "Unknown" }
            }
            AccountInfoPair("Sign-In Method", providerName, highlight = Am.HomeInk)
            AccountInfoPair(
                "Verification Status",
                if (session?.emailVerified == true) "Verified" else "Pending",
                highlight = if (session?.emailVerified == true) Color(0xFF10B981) else Color(0xFFF59E0B),
            )
            AccountInfoPair(
                "Daily Cloud AI Quota",
                "${session?.dailyUsed ?: 0} / ${session?.dailyLimit ?: 100} requests today",
                highlight = Am.HomeAccent,
            )
            val readyProviders = buildList {
                if (session?.serverGeminiReady == true) add("Gemini")
                if (session?.serverOpenAiReady == true) add("GPT")
                if (session?.serverClaudeReady == true) add("Claude")
            }.joinToString(", ").ifBlank { "Configure on server or custom key" }
            AccountInfoPair("Cloud Providers", readyProviders, highlight = Am.HomeInk)
        }
        Spacer(Modifier.height(14.dp))
    }
}

@Composable
private fun PasswordManagerTab(
    context: Context,
    controller: AiAssistantController,
    session: AuthUserSession?,
    onBanner: (String, Boolean) -> Unit,
    onSignedOut: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var currentPw by remember { mutableStateOf("") }
    var newPw by remember { mutableStateOf("") }
    var confirmPw by remember { mutableStateOf("") }
    var showPwInputs by remember { mutableStateOf(false) }
    var updateVaultOnChange by remember { mutableStateOf(true) }
    var savingPw by remember { mutableStateOf(false) }

    var addingVault by remember { mutableStateOf(false) }
    var vaultEmail by remember { mutableStateOf(session?.email.orEmpty()) }
    var vaultPassword by remember { mutableStateOf("") }
    var vaultLabel by remember { mutableStateOf(session?.displayName.orEmpty()) }
    var revealedEmails by remember { mutableStateOf(setOf<String>()) }

    val vaultEntries = remember(controller.keyRevision) { controller.savedVaultCredentials() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (session?.authProvider == "password") {
            AccountSectionCard("CHANGE ACCOUNT PASSWORD") {
                AccountTextInput(
                    value = currentPw,
                    hint = "Current password",
                    password = !showPwInputs,
                    trailing = if (showPwInputs) "Hide" else "Show",
                    onTrailingClick = { showPwInputs = !showPwInputs },
                    onChange = { currentPw = it },
                )
                AccountTextInput(
                    value = newPw,
                    hint = "New password (min 6 characters)",
                    password = !showPwInputs,
                    onChange = { newPw = it },
                )
                AccountTextInput(
                    value = confirmPw,
                    hint = "Confirm new password",
                    password = !showPwInputs,
                    onChange = { confirmPw = it },
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { updateVaultOnChange = !updateVaultOnChange }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (updateVaultOnChange) Am.HomeAccent else Color.Transparent)
                            .border(1.dp, if (updateVaultOnChange) Am.HomeAccent else Am.HomeDim, RoundedCornerShape(4.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (updateVaultOnChange) Text("✓", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                    Text("Sync updated password to Keystore Vault", color = Am.HomeDim, fontSize = 11.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Box(Modifier.weight(1f)) {
                        AccountActionBtn(
                            label = if (savingPw) "Updating..." else "Update Password",
                            primary = true,
                            enabled = !savingPw,
                            onClick = {
                                if (newPw != confirmPw) {
                                    onBanner("New password and confirmation do not match.", true)
                                    return@AccountActionBtn
                                }
                                savingPw = true
                                scope.launch {
                                    val res = controller.changeAccountPassword(currentPw, newPw, updateVaultOnChange)
                                    savingPw = false
                                    res.onSuccess { msg ->
                                        currentPw = ""
                                        newPw = ""
                                        confirmPw = ""
                                        onBanner(msg, false)
                                    }.onFailure { err ->
                                        onBanner(err.message ?: "Password update failed.", true)
                                    }
                                }
                            },
                        )
                    }
                    Box(Modifier.weight(1f)) {
                        AccountActionBtn(
                            label = "Send Reset Email",
                            primary = false,
                            enabled = !savingPw,
                            onClick = {
                                val em = session.email
                                savingPw = true
                                scope.launch {
                                    val res = controller.authClient.sendPasswordReset(em)
                                    savingPw = false
                                    res.onSuccess { msg -> onBanner(msg, false) }
                                        .onFailure { err -> onBanner(err.message ?: "Reset failed.", true) }
                                }
                            },
                        )
                    }
                }
            }
        } else {
            AccountSectionCard("PASSWORD & SIGN-IN SECURITY") {
                val note = if (session?.isServerVerifiedAdmin == true) {
                    "Admin sessions authenticate server-side without user email verification or client-stored admin passwords."
                } else {
                    "You signed in via Google (${session?.email.orEmpty()}). Password changes are managed by Google Account, or you can send an email password reset link."
                }
                Text(note, color = Am.HomeDim, fontSize = 12.sp, lineHeight = 17.sp)
                if (session?.isServerVerifiedAdmin != true && !session?.email.isNullOrBlank()) {
                    val targetEmail = session.email
                    AccountActionBtn(
                        label = "Send Email Password Link",
                        primary = false,
                        enabled = !savingPw,
                        onClick = {
                            savingPw = true
                            scope.launch {
                                val res = controller.authClient.sendPasswordReset(targetEmail)
                                savingPw = false
                                res.onSuccess { msg -> onBanner(msg, false) }
                                    .onFailure { err -> onBanner(err.message ?: "Could not send link.", true) }
                            }
                        },
                    )
                }
            }
        }

        if (session?.isServerVerifiedAdmin != true) {
            AccountSectionCard("KEYSTORE PASSWORD MANAGER VAULT") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "${vaultEntries.size} saved login(s) • AES-256-GCM Hardware Keystore",
                        color = Am.HomeDim,
                        fontSize = 11.sp,
                        modifier = Modifier.weight(1f),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AccountMiniChip(if (addingVault) "Cancel" else "+ Add", highlight = true) {
                            addingVault = !addingVault
                        }
                        if (vaultEntries.isNotEmpty()) {
                            AccountMiniChip("Clear All", danger = true) {
                                controller.clearVaultCredentials()
                                onBanner("Saved password vault cleared.", false)
                            }
                        }
                    }
                }
                if (addingVault) {
                    AccountTextInput(value = vaultEmail, hint = "Account email", keyboardType = KeyboardType.Email, onChange = { vaultEmail = it })
                    AccountTextInput(value = vaultPassword, hint = "Password to save", password = true, onChange = { vaultPassword = it })
                    AccountTextInput(value = vaultLabel, hint = "Label (optional)", onChange = { vaultLabel = it })
                    AccountActionBtn("Save to Keystore Vault", primary = true) {
                        val em = vaultEmail.trim()
                        if (!em.contains("@") || vaultPassword.isBlank()) {
                            onBanner("Enter a valid email and password to store.", true)
                        } else {
                            controller.saveVaultCredential(em, vaultPassword, vaultLabel)
                            vaultPassword = ""
                            addingVault = false
                            onBanner("Saved credentials for $em in Keystore Vault.", false)
                        }
                    }
                }
                if (vaultEntries.isEmpty()) {
                    Text(
                        "No saved passwords yet. Enable 'Save password' on Log In or tap '+ Add' above.",
                        color = Am.HomeDim,
                        fontSize = 12.sp,
                    )
                } else {
                    vaultEntries.forEach { entry ->
                        val revealed = entry.email.lowercase() in revealedEmails
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Am.HomeBg)
                                .border(1.dp, Am.HomeLine.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(entry.email, color = Am.HomeInk, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (entry.label.isNotBlank()) {
                                        Text(entry.label, color = Am.HomeDim, fontSize = 11.sp)
                                    }
                                }
                                AccountMiniChip(if (revealed) "Hide" else "Reveal") {
                                    val key = entry.email.lowercase()
                                    revealedEmails = if (key in revealedEmails) revealedEmails - key else revealedEmails + key
                                }
                            }
                            Text(
                                if (revealed) entry.password else "••••••••••••",
                                color = Am.HomeAccent,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                AccountMiniChip("Copy Email") { copyAccountText(context, "Email", entry.email) }
                                AccountMiniChip("Copy Pass") { copyAccountText(context, "Password", entry.password) }
                                Spacer(Modifier.weight(1f))
                                AccountMiniChip("Delete", danger = true) {
                                    controller.deleteVaultCredential(entry.email)
                                    onBanner("Removed ${entry.email} from vault.", false)
                                }
                            }
                        }
                    }
                }
            }
        }

        AccountSectionCard("SESSION CONTROL") {
            AccountActionBtn("Sign Out", primary = false) {
                scope.launch {
                    controller.signOut()
                    onSignedOut()
                }
            }
        }
        Spacer(Modifier.height(14.dp))
    }
}

@Composable
private fun AgentsAndTokensTab(
    context: Context,
    controller: AiAssistantController,
    configStore: McpConfigStore,
    localToken: String,
    customTokenInput: String,
    showLocalToken: Boolean,
    showCloudToken: Boolean,
    cloudAgents: List<CloudConnectedAgent>,
    cloudBridgeLive: Boolean,
    loadingAgents: Boolean,
    onLocalTokenChange: (String) -> Unit,
    onToggleLocalMask: () -> Unit,
    onToggleCloudMask: () -> Unit,
    onRotateLocalToken: () -> Unit,
    onSaveCustomLocalToken: () -> Unit,
    onRotateCloudKey: () -> Unit,
    onRefreshAgents: () -> Unit,
    onOpenMcpControl: () -> Unit,
    onAgentAction: (UnifiedMcpAgent, String, String) -> Unit,
    onDisconnectAll: () -> Unit,
) {
    val localAgents = McpRuntime.localAgents
    val cloudToken = remember(controller.keyRevision, controller.session, controller.useAccountDefault) {
        configStore.effectiveCloudToken(
            session = controller.session,
            proxyApiKey = controller.authStore.proxyApiKey(),
            idToken = controller.authStore.idToken(),
        )
    }
    val unifiedAgents = remember(localAgents, cloudAgents) {
        val localMapped = localAgents.map { a ->
            UnifiedMcpAgent(
                agentId = a.agentId,
                isCloud = false,
                clientName = a.clientName,
                clientVersion = a.clientVersion,
                protocolVersion = a.protocolVersion,
                transport = a.transport,
                remoteIp = a.remoteIp,
                accessMode = a.accessMode,
                status = a.status,
                requestsCount = a.requestsCount,
                lastMethod = a.lastMethod,
                lastTool = a.lastTool,
                lastSeenMs = a.lastSeenMs,
                liveSse = a.liveSse,
            )
        }
        val cloudMapped = cloudAgents.map { c ->
            UnifiedMcpAgent(
                agentId = c.agentId,
                isCloud = true,
                clientName = c.clientName,
                clientVersion = c.clientVersion,
                protocolVersion = c.protocolVersion,
                transport = c.transport,
                remoteIp = c.remoteIp,
                accessMode = c.accessMode,
                status = c.status,
                requestsCount = c.requestsCount,
                lastMethod = c.lastMethod,
                lastTool = c.lastTool,
                lastSeenMs = c.lastSeenMs,
                liveSse = c.liveSse,
            )
        }
        (localMapped + cloudMapped).sortedByDescending { it.lastSeenMs }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AccountSectionCard("LOCAL DEVICE TOKEN & CLOUD KEY") {
            Text("Local MCP Device Token (AES-GCM Keystore)", color = Am.HomeDim, fontSize = 11.sp)
            Text(
                if (showLocalToken) localToken else "${localToken.take(12)}••••••••••••",
                color = Am.HomeInk,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Box(Modifier.weight(1f)) { AccountActionBtn("Copy", primary = true) { copyAccountText(context, "Local Device Token", localToken) } }
                Box(Modifier.weight(1f)) { AccountActionBtn(if (showLocalToken) "Hide" else "Reveal", primary = false, onClick = onToggleLocalMask) }
                Box(Modifier.weight(1f)) { AccountActionBtn("Rotate", primary = false, onClick = onRotateLocalToken) }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) {
                    AccountTextInput(value = customTokenInput, hint = "Custom token (12-128 chars)", onChange = onLocalTokenChange)
                }
                Box(Modifier.width(116.dp)) {
                    AccountActionBtn("Apply Token", primary = false, onClick = onSaveCustomLocalToken)
                }
            }
            if (cloudToken.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text("Personal Cloud Token (${controller.session?.apiKeyPrefix.orEmpty().ifBlank { "Active" }})", color = Am.HomeDim, fontSize = 11.sp)
                Text(
                    if (showCloudToken) cloudToken else "${cloudToken.take(12)}••••••••••••${cloudToken.takeLast(5)}",
                    color = Am.HomeInk,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Box(Modifier.weight(1f)) { AccountActionBtn("Copy Cloud", primary = false) { copyAccountText(context, "Cloud Key", cloudToken) } }
                    Box(Modifier.weight(1f)) { AccountActionBtn(if (showCloudToken) "Hide" else "Reveal", primary = false, onClick = onToggleCloudMask) }
                    if (controller.session?.isServerVerifiedAdmin != true) {
                        Box(Modifier.weight(1f)) { AccountActionBtn("Rotate Key", primary = false, onClick = onRotateCloudKey) }
                    }
                }
            }
            AccountActionBtn("Open MCP Server & Docs PDF", primary = false, onClick = onOpenMcpControl)
        }

        AccountSectionCard("CONNECTED AI AGENTS (${unifiedAgents.size})") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val rt = McpRuntime.snapshot
                Text(
                    buildString {
                        append(if (rt.localRunning) "Local :${rt.boundPort} ON" else "Local OFF")
                        append(" • ")
                        append(if (cloudBridgeLive || rt.bridgeOnline) "Bridge LIVE" else "Bridge Sync")
                    },
                    color = Am.HomeDim,
                    fontSize = 11.sp,
                    modifier = Modifier.weight(1f),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AccountMiniChip(if (loadingAgents) "..." else "Refresh", highlight = true, onClick = onRefreshAgents)
                    if (unifiedAgents.isNotEmpty()) {
                        AccountMiniChip("Disconnect All", danger = true, onClick = onDisconnectAll)
                    }
                }
            }

            if (unifiedAgents.isEmpty()) {
                Text(
                    "No AI agents have connected yet. Connect Antigravity, Claude Desktop, Cursor, or any MCP client using the URLs & tokens inside MCP Docs.",
                    color = Am.HomeDim,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
            } else {
                unifiedAgents.forEach { agent ->
                    val statusColor = when (agent.accessMode) {
                        ConnectedAgentRecord.MODE_REVOKED -> Color(0xFFEF4444)
                        ConnectedAgentRecord.MODE_PAUSED -> Color(0xFFF59E0B)
                        ConnectedAgentRecord.MODE_READ_ONLY -> Am.HomeAccent
                        else -> Color(0xFF10B981)
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Am.HomeBg)
                            .border(1.dp, statusColor.copy(alpha = 0.42f), RoundedCornerShape(14.dp))
                            .padding(11.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                agent.clientName + if (agent.clientVersion.isNotBlank()) " v${agent.clientVersion}" else "",
                                color = Am.HomeInk,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            AccountBadge(if (agent.isCloud) "CLOUD" else "LOCAL", Am.HomeAccent)
                            AccountBadge(agent.status.uppercase(), statusColor)
                        }
                        Text(
                            buildString {
                                append("${agent.transport} • MCP ${agent.protocolVersion}")
                                if (agent.remoteIp.isNotBlank()) append(" • ${agent.remoteIp}")
                            },
                            color = Am.HomeDim,
                            fontSize = 11.sp,
                        )
                        val activityLine = buildString {
                            append("Requests: ${agent.requestsCount}")
                            if (agent.lastTool.isNotBlank()) append(" • Tool: ${agent.lastTool}")
                            else if (agent.lastMethod.isNotBlank()) append(" • ${agent.lastMethod}")
                            if (agent.lastSeenMs > 0L) append(" • ${formatAgentTimestamp(agent.lastSeenMs)}")
                        }
                        Text(activityLine, color = Am.HomeDim, fontSize = 11.sp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            AccountMiniChip(
                                label = "Full Access",
                                highlight = agent.accessMode == ConnectedAgentRecord.MODE_FULL,
                            ) { onAgentAction(agent, "set_mode", ConnectedAgentRecord.MODE_FULL) }
                            AccountMiniChip(
                                label = "Read-Only",
                                highlight = agent.accessMode == ConnectedAgentRecord.MODE_READ_ONLY,
                            ) { onAgentAction(agent, "set_mode", ConnectedAgentRecord.MODE_READ_ONLY) }
                            val paused = agent.accessMode == ConnectedAgentRecord.MODE_PAUSED
                            AccountMiniChip(
                                label = if (paused) "Resume" else "Pause",
                                highlight = paused,
                            ) {
                                val nextMode = if (paused) ConnectedAgentRecord.MODE_FULL else ConnectedAgentRecord.MODE_PAUSED
                                onAgentAction(agent, "set_mode", nextMode)
                            }
                            if (agent.accessMode != ConnectedAgentRecord.MODE_REVOKED) {
                                AccountMiniChip("Disconnect", danger = true) {
                                    onAgentAction(agent, "disconnect", "")
                                }
                            }
                            AccountMiniChip("Remove", danger = true) {
                                onAgentAction(agent, "remove", "")
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
    }
}

@Composable
private fun AccountPermissionsTab(
    context: Context,
    permRevision: Int,
    onLaunchPermissions: (Array<String>) -> Unit,
) {
    val micOk = remember(permRevision) { hasMicPermission(context) }
    val notifOk = remember(permRevision) { hasNotifPermission(context) }
    val photosVideoOk = remember(permRevision) {
        if (Build.VERSION.SDK_INT >= 33) {
            context.checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED &&
                context.checkSelfPermission(Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED
        } else {
            hasMediaPermission(context)
        }
    }
    val audioOk = remember(permRevision) {
        if (Build.VERSION.SDK_INT >= 33) {
            context.checkSelfPermission(Manifest.permission.READ_MEDIA_AUDIO) == PackageManager.PERMISSION_GRANTED
        } else {
            hasMediaPermission(context)
        }
    }
    val cameraOk = remember(permRevision) {
        context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AccountSectionCard("APP & AGENT PERMISSIONS") {
            PermissionControlRow(
                title = "Microphone",
                subtitle = "Voice commands and live speech recognition",
                granted = micOk,
                onRequest = { onLaunchPermissions(arrayOf(Manifest.permission.RECORD_AUDIO)) },
            )
            PermissionControlRow(
                title = "Notifications",
                subtitle = "MCP server status, export alerts, and AI replies",
                granted = notifOk,
                onRequest = {
                    if (Build.VERSION.SDK_INT >= 33) {
                        onLaunchPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                    } else {
                        openAppPermissionSettings(context)
                    }
                },
            )
            PermissionControlRow(
                title = "Photos & Videos",
                subtitle = "Profile avatar selection, media import, and AI vision",
                granted = photosVideoOk,
                onRequest = {
                    val perms = if (Build.VERSION.SDK_INT >= 33) {
                        arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
                    } else {
                        mediaPermissions()
                    }
                    onLaunchPermissions(perms)
                },
            )
            PermissionControlRow(
                title = "Audio & Music",
                subtitle = "Import audio tracks into projects and timeline layers",
                granted = audioOk,
                onRequest = {
                    val perms = if (Build.VERSION.SDK_INT >= 33) {
                        arrayOf(Manifest.permission.READ_MEDIA_AUDIO)
                    } else {
                        mediaPermissions()
                    }
                    onLaunchPermissions(perms)
                },
            )
            PermissionControlRow(
                title = "Camera",
                subtitle = "Capture footage and camera overlays inside editor",
                granted = cameraOk,
                onRequest = { onLaunchPermissions(arrayOf(Manifest.permission.CAMERA)) },
            )
            AccountActionBtn("Grant All Core Permissions", primary = true) {
                onLaunchPermissions(allPermissions() + arrayOf(Manifest.permission.CAMERA))
            }
            AccountActionBtn("Open Android System App Settings", primary = false) {
                openAppPermissionSettings(context)
            }
        }
        Spacer(Modifier.height(14.dp))
    }
}

@Composable
private fun PermissionControlRow(
    title: String,
    subtitle: String,
    granted: Boolean,
    onRequest: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Am.HomeBg)
            .border(1.dp, Am.HomeLine.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
            .clickable(onClick = onRequest)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Am.HomeInk, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = Am.HomeDim, fontSize = 11.sp)
        }
        Spacer(Modifier.width(8.dp))
        AccountBadge(
            text = if (granted) "ALLOWED" else "GRANT",
            color = if (granted) Color(0xFF10B981) else Am.HomeAccent,
        )
    }
}

@Composable
private fun AccountSectionCard(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Am.Card)
            .border(1.dp, Am.HomeLine.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, color = Am.HomeAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        content()
    }
}

@Composable
private fun AccountTextInput(
    value: String,
    hint: String,
    password: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    trailing: String? = null,
    onTrailingClick: (() -> Unit)? = null,
    onChange: (String) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Am.HomeBg)
            .border(1.dp, Am.HomeLine.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(hint, color = Am.HomeDim, fontSize = 12.sp)
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(color = Am.HomeInk, fontSize = 13.sp),
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
                cursorBrush = SolidColor(Am.HomeAccent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (trailing != null && onTrailingClick != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                trailing,
                color = Am.HomeAccent,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable(onClick = onTrailingClick),
            )
        }
    }
}

@Composable
private fun AccountActionBtn(
    label: String,
    primary: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (!enabled) Am.HomeLine.copy(alpha = 0.4f) else if (primary) Am.HomeAccent else Am.HomeBg)
            .border(1.dp, if (primary) Am.HomeAccent else Am.HomeLine.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (primary) Color.White else Am.HomeInk,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun AccountMetaCopyRow(context: Context, label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Am.HomeBg)
            .border(1.dp, Am.HomeLine.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
            .clickable { copyAccountText(context, label, value) }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, color = Am.HomeDim, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
            Text(value, color = Am.HomeInk, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        AccountBadge("COPY", Am.HomeAccent)
    }
}

@Composable
private fun AccountInfoPair(label: String, value: String, highlight: Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = Am.HomeDim, fontSize = 12.sp)
        Text(value, color = highlight, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun AccountTabBtn(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) Am.HomeAccent.copy(alpha = 0.2f) else Am.Card)
            .border(1.dp, if (selected) Am.HomeAccent else Am.HomeLine.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (selected) Am.HomeAccent else Am.HomeDim, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun AccountMiniChip(
    label: String,
    highlight: Boolean = false,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val fg = when {
        danger -> Color(0xFFEF4444)
        highlight -> Am.HomeAccent
        else -> Am.HomeInk
    }
    val bg = when {
        danger -> Color(0xFFEF4444).copy(alpha = 0.14f)
        highlight -> Am.HomeAccent.copy(alpha = 0.16f)
        else -> Am.Card
    }
    val border = when {
        danger -> Color(0xFFEF4444).copy(alpha = 0.48f)
        highlight -> Am.HomeAccent.copy(alpha = 0.6f)
        else -> Am.HomeLine.copy(alpha = 0.55f)
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 5.dp),
    ) {
        Text(label, color = fg, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun AccountBadge(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.16f))
            .padding(horizontal = 7.dp, vertical = 3.dp),
    ) {
        Text(text, color = color, fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

private fun copyAccountText(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
}

private fun openAppPermissionSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", context.packageName, null)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

private fun formatAgentTimestamp(ms: Long): String {
    if (ms <= 0L) return ""
    return SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ms))
}
