package app.automotion.aiassistant

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.speech.RecognizerIntent
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.automotion.R
import app.automotion.ui.theme.Am
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.roundToInt

private val PanelBg: Color
    @Composable get() = if (Am.homeIsLight) Am.HomeBg else Color(0xFF0A0F1F)
private val HeaderBg: Color
    @Composable get() = if (Am.homeIsLight) Am.Card else Color(0xFF10172D)
private val CardBg: Color
    @Composable get() = if (Am.homeIsLight) Am.Card else Color(0xFF151E38)
private val BorderCol: Color
    @Composable get() = if (Am.homeIsLight) Am.HomeLine else Color(0xFF28345F)
private val Accent = Color(0xFF6366F1)
private val AccentSoft: Color
    @Composable get() = if (Am.homeIsLight) Color(0xFF4F46E5) else Color(0xFF8FA2FF)
private val UserBubble = Color(0xFF4F46E5)
private val ToolBubbleBg: Color
    @Composable get() = if (Am.homeIsLight) Color(0xFFE6F7F5) else Color(0xFF0E2A2B)
private val ToolBubbleBorder = Color(0xFF14B8A6)
private val ToolText: Color
    @Composable get() = if (Am.homeIsLight) Color(0xFF0F766E) else Color(0xFF99F6E4)
private val ErrorBubbleBg: Color
    @Composable get() = if (Am.homeIsLight) Color(0xFFFEE2E2) else Color(0xFF3B1D2E)
private val ErrorBubbleBorder = Color(0xFFFB7185)
private val ErrorText: Color
    @Composable get() = if (Am.homeIsLight) Color(0xFF991B1B) else Color(0xFFFECDD3)
private val MutedText: Color
    @Composable get() = if (Am.homeIsLight) Am.HomeMid else Color(0xFF94A3B8)
private val PrimaryInk: Color
    @Composable get() = if (Am.homeIsLight) Am.HomeInk else Color.White
private val LiveRed = Color(0xFFF43F5E)

data class PendingConfirmation(
    val title: String,
    val message: String,
    val onAnswer: (Boolean) -> Unit,
)

class AiAssistantController(val host: AiAssistantHost) {
    val authStore = AuthSessionStore(host.appContext)
    val authClient = FirebaseAuthClient(host.appContext, authStore)
    val voice = AiVoiceManager(host.appContext, host.credentials, host.prefs)

    var isSignedIn by mutableStateOf(authStore.isSignedIn())
    var session by mutableStateOf(authStore.currentSession())
    var useAccountDefault by mutableStateOf(host.prefs.useAccountDefault)
    var syncingAccount by mutableStateOf(false)
    var accountStatus by mutableStateOf("")
    var suspensionKickoutNotice by mutableStateOf("")

    var panelOpen by mutableStateOf(false)
    var floatingEnabled by mutableStateOf(host.prefs.floatingEnabled)
    var selectedProvider by mutableStateOf(host.prefs.selectedProvider)
    var autoFreeModel by mutableStateOf(host.prefs.autoFreeModel)
    var customEndpoint by mutableStateOf(host.prefs.customEndpoint)
    var voiceRepliesEnabled by mutableStateOf(host.prefs.voiceRepliesEnabled)
    var useGeminiNeuralVoice by mutableStateOf(host.prefs.useGeminiNeuralVoice)
    var voiceName by mutableStateOf(host.prefs.voiceName)
    var messages by mutableStateOf(host.prefs.loadHistory())
    var pendingConfirm by mutableStateOf<PendingConfirmation?>(null)
    var busy by mutableStateOf(false)
    var promptDraft by mutableStateOf("")
    var pendingAttachment by mutableStateOf<AiAttachment?>(null)
    var settingsStatus by mutableStateOf("")
    var testingSlot by mutableIntStateOf(-1)
    var fetchingModels by mutableStateOf(false)
    var keyRevision by mutableIntStateOf(0)
    var permRevision by mutableIntStateOf(0)

    private val toolBox = AutoMotionToolBox(host)
    private val clock = SimpleDateFormat("HH:mm", Locale.getDefault())

    fun syncState() {
        isSignedIn = authStore.isSignedIn()
        session = authStore.currentSession()
        useAccountDefault = host.prefs.useAccountDefault
        floatingEnabled = host.prefs.floatingEnabled
        selectedProvider = host.prefs.selectedProvider
        autoFreeModel = host.prefs.autoFreeModel
        customEndpoint = host.prefs.customEndpoint
        voiceRepliesEnabled = host.prefs.voiceRepliesEnabled
        useGeminiNeuralVoice = host.prefs.useGeminiNeuralVoice
        voiceName = host.prefs.voiceName
        messages = host.prefs.loadHistory()
        keyRevision++
        permRevision++
    }

    fun onAuthenticated(newSession: AuthUserSession) {
        session = newSession
        isSignedIn = true
        suspensionKickoutNotice = ""
        host.prefs.useAccountDefault = true
        useAccountDefault = true
        accountStatus = "Synced with ${newSession.email.ifBlank { "your account" }}"
        keyRevision++
    }

    suspend fun redeemResetHandoff(code: String): Result<AuthUserSession> {
        val res = authClient.redeemAuthHandoff(code)
        res.onSuccess { newSession -> onAuthenticated(newSession) }
        return res
    }

    suspend fun refreshAccountSync(silent: Boolean = false) {
        if (!authStore.isSignedIn()) return
        if (!silent) {
            syncingAccount = true
            accountStatus = "Syncing account & default providers..."
        }
        val res = authClient.syncAccount(reissueKey = authStore.proxyApiKey().isNullOrBlank())
        if (!silent) syncingAccount = false
        res.onSuccess { updated ->
            session = updated
            keyRevision++
            if (!silent) {
                accountStatus = "Synced (${updated.email}) • ${updated.dailyUsed}/${updated.dailyLimit} used today"
            }
        }.onFailure { err ->
            if (err is SecurityRejectionException || SecurityGuard.isCompromised(host.appContext)) {
                voice.stop()
                panelOpen = false
                authStore.clearSessionKeepPending()
                session = null
                isSignedIn = false
                accountStatus = ""
                if (err is SecurityRejectionException) {
                    val m = err.message.orEmpty()
                    if (m.contains("suspend", ignoreCase = true)) {
                        suspensionKickoutNotice = m
                    }
                }
                keyRevision++
            } else if (!silent) {
                accountStatus = err.message ?: "Account sync failed."
            }
        }
    }

    suspend fun rotateAccountKey() {
        syncingAccount = true
        accountStatus = "Rotating personal account key..."
        val res = authClient.rotateAccountKey()
        syncingAccount = false
        res.onSuccess { updated ->
            session = updated
            keyRevision++
            accountStatus = "Rotated key: ${updated.apiKeyPrefix}"
        }.onFailure { err ->
            accountStatus = err.message ?: "Could not rotate account key."
        }
    }

    suspend fun refreshAccountProfile(): Result<AuthUserSession> {
        val res = authClient.fetchAccountProfile()
        res.onSuccess { updated ->
            session = updated
            keyRevision++
        }
        return res
    }

    suspend fun updateAccountProfile(
        displayName: String? = null,
        username: String? = null,
        photoBase64: String? = null,
    ): Result<AuthUserSession> {
        syncingAccount = true
        val res = authClient.updateAccountProfile(displayName, username, photoBase64)
        syncingAccount = false
        res.onSuccess { updated ->
            session = updated
            keyRevision++
            accountStatus = "Account profile saved"
        }.onFailure { err ->
            accountStatus = err.message ?: "Profile update failed."
        }
        return res
    }

    suspend fun changeAccountPassword(
        currentPassword: String,
        newPassword: String,
        saveToVault: Boolean = true,
    ): Result<String> {
        val res = authClient.changeAccountPassword(currentPassword, newPassword, saveToVault)
        res.onSuccess { keyRevision++ }
        return res
    }

    fun savedVaultCredentials(): List<SavedAccountCredential> = authClient.loadSavedCredentials()

    fun saveVaultCredential(email: String, password: String, label: String = "") {
        authClient.saveVaultCredential(email, password, label)
        keyRevision++
    }

    fun deleteVaultCredential(email: String) {
        authClient.deleteVaultCredential(email)
        keyRevision++
    }

    fun clearVaultCredentials() {
        authClient.clearVaultCredentials()
        keyRevision++
    }

    suspend fun listCloudAgents(): Result<Pair<Boolean, List<CloudConnectedAgent>>> =
        authClient.listConnectedCloudAgents()

    suspend fun manageCloudAgent(
        action: String,
        agentId: String = "",
        accessMode: String = "",
    ): Result<List<CloudConnectedAgent>> =
        authClient.manageConnectedCloudAgent(action, agentId, accessMode)

    suspend fun signOut() {
        voice.stop()
        panelOpen = false
        authClient.signOut()
        session = null
        isSignedIn = false
        accountStatus = ""
        suspensionKickoutNotice = ""
        keyRevision++
    }

    fun setAccountDefault(enabled: Boolean) {
        useAccountDefault = enabled
        host.prefs.useAccountDefault = enabled
        keyRevision++
    }

    fun openSettingsView() {
        syncState()
        panelOpen = false
        host.openScreen("ai_settings")
    }

    fun isUsingAutoDefault(provider: AiProviderKind): Boolean =
        provider != AiProviderKind.CUSTOM &&
            host.credentials.enabledSlots(provider).isEmpty() &&
            useAccountDefault &&
            !effectiveProxyToken().isNullOrBlank()

    fun effectiveProxyToken(): String? =
        if (useAccountDefault) {
            authStore.proxyApiKey() ?: authStore.idToken()?.takeIf { session?.isServerVerifiedAdmin == true }
        } else null

    fun hasAnyKeyForActive(): Boolean =
        selectedProvider == AiProviderKind.CUSTOM ||
            host.credentials.hasEnabledKey(selectedProvider) ||
            isUsingAutoDefault(selectedProvider)

    fun savedCount(provider: AiProviderKind): Int =
        host.credentials.enabledSlots(provider).size

    fun apiKeySlotLabel(provider: AiProviderKind, slot: Int): String =
        host.credentials.slotLabel(provider, slot)

    fun isApiKeySlotEnabled(provider: AiProviderKind, slot: Int): Boolean =
        host.credentials.isSlotEnabled(provider, slot)

    fun setApiKeySlotEnabled(provider: AiProviderKind, slot: Int, enabled: Boolean) {
        host.credentials.setSlotEnabled(provider, slot, enabled)
        keyRevision++
    }

    fun renameApiKeySlot(provider: AiProviderKind, slot: Int, label: String) {
        host.credentials.setSlotLabel(provider, slot, label)
        keyRevision++
    }

    fun deleteApiKeySlot(provider: AiProviderKind, slot: Int) {
        host.credentials.clearKey(provider, slot)
        keyRevision++
    }

    suspend fun verifyCurrentPassword(currentPassword: String): Result<Unit> =
        authClient.verifyCurrentPassword(currentPassword)

    suspend fun sendAccountSettingsResetLink(): Result<String> =
        authClient.sendAccountSettingsResetLink()

    suspend fun completeAccountSettingsOobReset(oobCode: String, newPassword: String): Result<String> {
        val res = authClient.completeAccountSettingsOobReset(oobCode, newPassword)
        res.onSuccess { keyRevision++ }
        return res
    }

    suspend fun testAndSaveProviderKeySlot(
        provider: AiProviderKind,
        slot: Int,
        typedKey: String,
        customLabel: String? = null,
    ): Result<String> {
        val trimmed = typedKey.trim()
        if (provider != AiProviderKind.CUSTOM && trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Enter an API key first."))
        }
        if (!GeminiErrorMapper.isNetworkConnected(host.appContext)) {
            return Result.failure(IllegalStateException("No internet connection."))
        }
        val client = AiProviderClient(provider, trimmed, customEndpoint)
        val fallback = candidateModels(provider).firstOrNull().orEmpty()
        val res = withContext(Dispatchers.IO) { client.fastTestKey(fallback) }
        return res.map { fast ->
            val chars = trimmed.toCharArray()
            try {
                host.credentials.saveKey(chars, provider, slot)
            } finally {
                chars.fill('\u0000')
            }
            if (!customLabel.isNullOrBlank()) {
                host.credentials.setSlotLabel(provider, slot, customLabel)
            }
            if (fast.allModels.isNotEmpty()) {
                host.prefs.setFetchedModels(provider, fast.allModels)
            }
            keyRevision++
            "${host.credentials.slotLabel(provider, slot)} verified (${fast.latencyMs} ms)"
        }
    }

    fun selectProvider(provider: AiProviderKind) {
        selectedProvider = provider
        host.prefs.selectedProvider = provider
        settingsStatus = ""
        keyRevision++
    }

    fun setAutoFree(enabled: Boolean) {
        autoFreeModel = enabled
        host.prefs.autoFreeModel = enabled
        keyRevision++
    }

    fun setEndpoint(url: String) {
        customEndpoint = url
        host.prefs.customEndpoint = url
    }

    fun setFloating(enabled: Boolean) {
        host.prefs.floatingEnabled = enabled
        floatingEnabled = enabled
        settingsStatus = if (enabled) "Floating AI icon ON." else "Floating AI icon OFF."
    }

    fun setVoiceReplies(enabled: Boolean) {
        host.prefs.voiceRepliesEnabled = enabled
        voiceRepliesEnabled = enabled
        if (!enabled) voice.stop()
    }

    fun setGeminiNeuralVoice(enabled: Boolean) {
        host.prefs.useGeminiNeuralVoice = enabled
        useGeminiNeuralVoice = enabled
    }

    fun selectVoicePersona(name: String) {
        host.prefs.voiceName = name
        voiceName = name
    }

    fun fetchedModelsFor(provider: AiProviderKind): List<String> =
        host.prefs.fetchedModels(provider)

    fun activeModelId(provider: AiProviderKind = selectedProvider): String {
        val manual = host.prefs.manualModel(provider).trim()
        if (!autoFreeModel && manual.isNotEmpty()) return manual
        val detected = host.prefs.detectedFreeModel(provider).trim()
        if (detected.isNotEmpty()) return detected
        return AiModelsConfig.defaultModelsFor(provider).firstOrNull().orEmpty()
    }

    fun selectManualModel(provider: AiProviderKind, modelId: String) {
        val clean = modelId.trim()
        if (clean.isEmpty()) return
        host.prefs.setManualModel(provider, clean)
        autoFreeModel = false
        host.prefs.autoFreeModel = false
        settingsStatus = "Active model set to: $clean"
        keyRevision++
    }

    fun currentModelLabel(provider: AiProviderKind = selectedProvider): String {
        val id = activeModelId(provider)
        if (id.isEmpty()) return "auto-detect"
        return if (autoFreeModel) "$id (auto)" else id
    }

    fun candidateModels(provider: AiProviderKind): List<String> {
        val manual = host.prefs.manualModel(provider).trim()
        val detected = host.prefs.detectedFreeModel(provider).trim()
        val defaults = AiModelsConfig.defaultModelsFor(provider)
        return if (autoFreeModel) {
            (listOf(detected) + defaults + listOf(manual)).filter { it.isNotBlank() }.distinct()
        } else {
            (listOf(manual, detected) + defaults).filter { it.isNotBlank() }.distinct()
        }
    }

    suspend fun testAndSaveSlot(slot: Int, typedKey: String): Boolean {
        val provider = selectedProvider
        val trimmed = typedKey.trim()
        val keyToTest = if (trimmed.isNotEmpty()) {
            trimmed
        } else {
            val saved = host.credentials.readKey(provider, slot)
            val str = saved?.concatToString().orEmpty()
            saved?.fill('\u0000')
            str
        }
        if (provider != AiProviderKind.CUSTOM && keyToTest.isEmpty()) {
            settingsStatus = "Paste an API key in Key ${slot + 1} first."
            return false
        }
        if (!GeminiErrorMapper.isNetworkConnected(host.appContext)) {
            settingsStatus = "No internet connection. Please connect and try again."
            return false
        }
        testingSlot = slot
        settingsStatus = "Fast-testing ${provider.label} Key ${slot + 1}..."
        val client = AiProviderClient(provider, keyToTest, customEndpoint)
        val fallback = candidateModels(provider).firstOrNull().orEmpty()
        val result = withContext(Dispatchers.IO) { client.fastTestKey(fallback) }
        testingSlot = -1
        return result.fold(
            onSuccess = { fast ->
                if (trimmed.isNotEmpty()) {
                    val chars = trimmed.toCharArray()
                    try {
                        host.credentials.saveKey(chars, provider, slot)
                    } finally {
                        chars.fill('\u0000')
                    }
                }
                if (fast.allModels.isNotEmpty()) {
                    host.prefs.setFetchedModels(provider, fast.allModels)
                }
                if (autoFreeModel && fast.model.isNotBlank()) {
                    host.prefs.setDetectedFreeModel(provider, fast.model)
                }
                keyRevision++
                val countLabel = if (fast.allModels.isNotEmpty()) " • ${fast.allModels.size} models loaded" else ""
                settingsStatus = "Connected in ${fast.latencyMs} ms (${fast.model})$countLabel & saved encrypted!"
                true
            },
            onFailure = { err ->
                settingsStatus = "Key ${slot + 1} failed: ${GeminiErrorMapper.fromThrowable(err)}"
                false
            },
        )
    }

    suspend fun detectBestFreeModel(): Boolean {
        val provider = selectedProvider
        val slots = host.credentials.enabledSlots(provider)
        val personalKeys = slots.mapNotNull { slot ->
            val chars = host.credentials.readKey(provider, slot) ?: return@mapNotNull null
            val str = chars.concatToString()
            chars.fill('\u0000')
            str
        }
        val proxyToken = if (provider != AiProviderKind.CUSTOM && personalKeys.isEmpty() && useAccountDefault) {
            authStore.proxyApiKey() ?: withContext(Dispatchers.IO) { authClient.getValidIdToken() }
        } else {
            null
        }
        val proxyKeys = proxyToken?.takeIf { it.isNotBlank() }?.let { listOf(it) }.orEmpty()
        val usingProxy = proxyKeys.isNotEmpty() && personalKeys.isEmpty() && provider != AiProviderKind.CUSTOM
        val keys = when {
            usingProxy -> proxyKeys
            provider == AiProviderKind.CUSTOM && personalKeys.isEmpty() -> listOf("")
            else -> personalKeys
        }
        if (provider != AiProviderKind.CUSTOM && keys.isEmpty()) {
            settingsStatus = "Add at least one ${provider.label} key or enable Account Auto-Default first."
            return false
        }
        if (!GeminiErrorMapper.isNetworkConnected(host.appContext)) {
            settingsStatus = "No internet connection."
            return false
        }
        fetchingModels = true
        settingsStatus = "Fetching available ${provider.label} models..."
        val fallback = AiModelsConfig.defaultModelsFor(provider).firstOrNull().orEmpty()
        var lastError: Throwable? = null
        var loaded: AiProviderClient.FastTestResult? = null
        for (key in keys) {
            val res = withContext(Dispatchers.IO) {
                AiProviderClient(
                    provider = provider,
                    apiKey = key,
                    customEndpoint = customEndpoint,
                    useAutoProxy = usingProxy,
                    proxyBaseUrl = FirebaseAuthConfig.PROXY_BASE_URL,
                ).fastTestKey(fallback)
            }
            if (res.isSuccess) {
                loaded = res.getOrNull()
                break
            } else {
                lastError = res.exceptionOrNull()
            }
        }
        fetchingModels = false
        val fast = loaded
        if (fast != null) {
            if (fast.allModels.isNotEmpty()) {
                host.prefs.setFetchedModels(provider, fast.allModels)
            }
            if (fast.model.isNotBlank()) {
                host.prefs.setDetectedFreeModel(provider, fast.model)
            }
            autoFreeModel = true
            host.prefs.autoFreeModel = true
            keyRevision++
            val count = fast.allModels.size
            val via = if (usingProxy) " via account default" else ""
            settingsStatus = "Auto-selected ${fast.model} in ${fast.latencyMs} ms$via ($count models available)"
            return true
        }
        settingsStatus = lastError?.let { "Could not fetch models: ${GeminiErrorMapper.fromThrowable(it)}" }
            ?: "Could not detect a model list. Enter Model ID manually."
        return false
    }

    fun clearSlot(slot: Int) {
        host.credentials.clearKey(selectedProvider, slot)
        keyRevision++
        settingsStatus = "Removed ${selectedProvider.label} Key ${slot + 1}."
    }

    fun appendMessage(
        text: String,
        isUser: Boolean,
        isError: Boolean = false,
        isToolLog: Boolean = false,
        attachmentLabel: String = "",
    ) {
        val next = messages + AiChatEntry(
            text = text,
            isUser = isUser,
            isError = isError,
            isToolLog = isToolLog,
            timeLabel = clock.format(Date()),
            attachmentLabel = attachmentLabel,
        )
        messages = next
        host.prefs.saveHistory(next)
    }

    suspend fun submitPrompt(rawPrompt: String) {
        val attachment = pendingAttachment
        val prompt = rawPrompt.trim().ifBlank { if (attachment != null) "Analyze this attached file and give 3 creative suggestions." else "" }
        if (prompt.isEmpty() || busy) return

        val provider = selectedProvider
        val keySlots = host.credentials.enabledSlots(provider)
        val personalKeys = keySlots.mapNotNull { slot ->
            val chars = host.credentials.readKey(provider, slot) ?: return@mapNotNull null
            val str = String(chars)
            chars.fill('\u0000')
            str
        }
        val proxyToken = if (provider != AiProviderKind.CUSTOM && personalKeys.isEmpty() && useAccountDefault) {
            authStore.proxyApiKey() ?: withContext(Dispatchers.IO) { authClient.getValidIdToken() }
        } else {
            null
        }
        val proxyKeys = proxyToken?.takeIf { it.isNotBlank() }?.let { listOf(it) }.orEmpty()
        val usingProxy = proxyKeys.isNotEmpty() && personalKeys.isEmpty() && provider != AiProviderKind.CUSTOM
        val effectiveKeys = if (usingProxy) proxyKeys else personalKeys

        if (provider != AiProviderKind.CUSTOM && effectiveKeys.isEmpty()) {
            appendMessage(
                "No ${provider.label} API key available. Enable Account Auto-Default or add your personal key (Key 1–3) in App Settings → API Settings & AI Agent.",
                isUser = false,
                isError = true,
            )
            return
        }
        if (!GeminiErrorMapper.isNetworkConnected(host.appContext)) {
            appendMessage("No internet connection. Check Wi-Fi or mobile data and try again.", isUser = false, isError = true)
            return
        }
        if (attachment != null) {
            val allow = askUser(
                "Send Media to ${provider.label}?",
                "AI wants to upload '${attachment.displayName}' (${attachment.mimeType}) to ${provider.label} to analyze it.\n\nAllow upload?",
            )
            if (!allow) {
                appendMessage("Media upload cancelled.", isUser = false, isError = true)
                return
            }
        }

        val historySnapshot = messages
        promptDraft = ""
        pendingAttachment = null
        appendMessage(prompt, isUser = true, attachmentLabel = attachment?.displayName.orEmpty())
        busy = true

        val engine = GeminiAgentEngine(
            provider = provider,
            apiKeys = effectiveKeys,
            candidateModels = candidateModels(provider),
            customEndpoint = customEndpoint,
            toolBox = toolBox,
            confirmAction = { title, message -> askUser(title, message) },
            useAutoProxy = usingProxy,
            proxyBaseUrl = FirebaseAuthConfig.PROXY_BASE_URL,
            onQuotaHeader = { used, limit ->
                authStore.updateQuota(used, limit)
                session = authStore.currentSession()
            },
        )
        val result = engine.run(prompt, historySnapshot, attachment)
        busy = false
        result.onSuccess { output ->
            output.toolLogs.forEach { logLine ->
                appendMessage(logLine, isUser = false, isToolLog = true)
            }
            appendMessage(output.replyText, isUser = false)
            if (voiceRepliesEnabled) {
                voice.speak(
                    rawText = output.replyText,
                    proxyApiKey = effectiveProxyToken(),
                    proxyBaseUrl = FirebaseAuthConfig.PROXY_BASE_URL,
                )
            }
        }.onFailure { err ->
            appendMessage(GeminiErrorMapper.fromThrowable(err), isUser = false, isError = true)
        }
    }

    fun release() {
        voice.release()
    }

    private suspend fun askUser(title: String, message: String): Boolean =
        suspendCancellableCoroutine { cont ->
            pendingConfirm = PendingConfirmation(title, message) { approved ->
                pendingConfirm = null
                if (cont.isActive) cont.resume(approved)
            }
            cont.invokeOnCancellation { pendingConfirm = null }
        }
}

@Composable
fun ApiSettingsEntryCard(controller: AiAssistantController, onOpen: () -> Unit) {
    val active = controller.selectedProvider
    val count = remember(controller.keyRevision, active) { controller.savedCount(active) }
    val modelCount = remember(controller.keyRevision, active) { controller.fetchedModelsFor(active).size }
    val modelPart = if (modelCount > 0) " • $modelCount models" else ""
    val status = "${active.label} • $count/${AiModelsConfig.MAX_KEY_SLOTS} keys$modelPart • ${if (controller.floatingEnabled) "Bubble ON" else "Bubble OFF"}"
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Am.Card)
            .border(1.dp, Am.HomeLine.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
            .clickable(onClick = onOpen)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.ai_agent_avatar),
                contentDescription = "API Settings",
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(30.dp).clip(CircleShape),
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "API Settings & AI Agent",
                color = Am.HomeInk,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(status, color = Am.HomeDim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        ChevronVectorIcon(tint = Am.HomeMid, size = 18.dp)
    }
}

@Composable
fun AiAssistantOverlayHost(controller: AiAssistantController) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val context = controller.host.appContext

    var isListening by remember { mutableStateOf(false) }
    var voiceHint by remember { mutableStateOf<String?>(null) }
    var baseDraft by remember { mutableStateOf("") }

    val liveVoice = remember(context) {
        LiveVoiceInput(
            context = context,
            onPartial = { partial ->
                controller.promptDraft = listOf(baseDraft, partial).filter { it.isNotEmpty() }.joinToString(" ")
            },
            onFinal = { final ->
                controller.promptDraft = listOf(baseDraft, final).filter { it.isNotEmpty() }.joinToString(" ")
                voiceHint = null
            },
            onState = { listening, err ->
                isListening = listening
                if (err != null) voiceHint = err
            },
        )
    }

    DisposableEffect(liveVoice) {
        onDispose { liveVoice.stop() }
    }
    LaunchedEffect(controller.panelOpen) {
        if (!controller.panelOpen && isListening) {
            liveVoice.stop()
        }
    }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        controller.permRevision++
    }
    val voiceLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty().trim()
            if (spoken.isNotEmpty()) {
                controller.promptDraft = listOf(controller.promptDraft.trim(), spoken)
                    .filter { it.isNotEmpty() }
                    .joinToString(" ")
            }
        }
    }
    val mediaLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val loaded = withContext(Dispatchers.IO) { readAttachment(context, uri) }
                if (loaded != null) {
                    controller.pendingAttachment = loaded
                } else {
                    Toast.makeText(context, "Could not read selected file.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        val bubblePx = with(density) { 54.dp.toPx() }
        val maxXPx = (constraints.maxWidth - bubblePx).coerceAtLeast(1f)
        val maxYPx = (constraints.maxHeight - bubblePx).coerceAtLeast(1f)
        var xPx by remember(maxXPx) { mutableFloatStateOf(controller.host.prefs.bubbleXFraction * maxXPx) }
        var yPx by remember(maxYPx) { mutableFloatStateOf(controller.host.prefs.bubbleYFraction * maxYPx) }

        if (controller.floatingEnabled && !controller.panelOpen) {
            Box(
                modifier = Modifier
                    .offset { IntOffset(xPx.coerceIn(0f, maxXPx).roundToInt(), yPx.coerceIn(0f, maxYPx).roundToInt()) }
                    .size(54.dp)
                    .shadow(10.dp, CircleShape)
                    .clip(CircleShape)
                    .background(Color(0xEE11172A))
                    .border(2.dp, Accent, CircleShape)
                    .pointerInput(maxXPx, maxYPx) {
                        detectDragGestures(
                            onDragEnd = {
                                controller.host.prefs.bubbleXFraction = (xPx / maxXPx).coerceIn(0f, 1f)
                                controller.host.prefs.bubbleYFraction = (yPx / maxYPx).coerceIn(0.08f, 0.9f)
                            },
                        ) { change, drag ->
                            change.consume()
                            xPx = (xPx + drag.x).coerceIn(0f, maxXPx)
                            yPx = (yPx + drag.y).coerceIn(0f, maxYPx)
                        }
                    }
                    .clickable {
                        controller.syncState()
                        voiceHint = null
                        controller.panelOpen = true
                    },
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.ai_agent_avatar),
                    contentDescription = "AI Assistant",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(CircleShape),
                )
            }
        }

        if (controller.panelOpen) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x70000000))
                    .imePadding()
                    .clickable {
                        liveVoice.stop()
                        controller.panelOpen = false
                    },
                contentAlignment = Alignment.BottomCenter,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 560.dp)
                        .heightIn(max = 650.dp)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(PanelBg)
                        .border(1.dp, BorderCol, RoundedCornerShape(24.dp))
                        .clickable(enabled = false) {},
                ) {
                    PanelHeader(
                        controller = controller,
                        onOpenSettings = {
                            liveVoice.stop()
                            controller.openSettingsView()
                        },
                        onClose = {
                            liveVoice.stop()
                            controller.panelOpen = false
                        },
                    )
                    Box(Modifier.fillMaxWidth().height(1.dp).background(BorderCol))
                    AiChatBody(
                        controller = controller,
                        isListening = isListening,
                        voiceHint = voiceHint,
                        onStopVoice = { liveVoice.stop() },
                        onDismissVoiceHint = { voiceHint = null },
                        onSend = {
                            if (isListening) liveVoice.stop()
                            voiceHint = null
                            scope.launch { controller.submitPrompt(controller.promptDraft) }
                        },
                        onQuickPrompt = { text ->
                            if (isListening) liveVoice.stop()
                            voiceHint = null
                            scope.launch { controller.submitPrompt(text) }
                        },
                        onAttach = {
                            if (!hasMediaPermission(context)) {
                                permLauncher.launch(mediaPermissions())
                            }
                            runCatching { mediaLauncher.launch(arrayOf("image/*", "video/*", "audio/*")) }.onFailure {
                                Toast.makeText(context, "File picker unavailable.", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onVoice = {
                            if (isListening) {
                                liveVoice.stop()
                                return@AiChatBody
                            }
                            if (!hasMicPermission(context)) {
                                permLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                                return@AiChatBody
                            }
                            controller.voice.stop()
                            voiceHint = null
                            baseDraft = controller.promptDraft.trim()
                            val started = liveVoice.start("en-IN")
                            if (!started) {
                                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                                    putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak in Hindi, Hinglish, or English...")
                                }
                                runCatching { voiceLauncher.launch(intent) }.onFailure {
                                    voiceHint = "Voice input unavailable on this device."
                                }
                            }
                        },
                    )
                }
            }
        }
    }

    controller.pendingConfirm?.let { ask ->
        AlertDialog(
            onDismissRequest = { ask.onAnswer(false) },
            title = { Text(ask.title, color = PrimaryInk, fontWeight = FontWeight.Bold) },
            text = { Text(ask.message, color = MutedText, fontSize = 14.sp) },
            containerColor = HeaderBg,
            confirmButton = {
                TextButton(onClick = { ask.onAnswer(true) }) {
                    Text("Allow", color = AccentSoft, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { ask.onAnswer(false) }) {
                    Text("Cancel", color = MutedText)
                }
            },
        )
    }
}

@Composable
private fun PanelHeader(
    controller: AiAssistantController,
    onOpenSettings: () -> Unit,
    onClose: () -> Unit,
) {
    val screen = controller.host.currentScreenName()
    val modelInfo = remember(controller.selectedProvider, controller.autoFreeModel, controller.keyRevision) {
        "${controller.selectedProvider.label} • ${controller.currentModelLabel()}"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(HeaderBg)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painter = painterResource(R.drawable.ai_agent_avatar),
            contentDescription = "AI Avatar",
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(36.dp).clip(CircleShape).border(1.5.dp, Accent, CircleShape),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            val brandName = app.automotion.ui.home.AutoMotionUiSlots.liveBrand.appName.trim().ifBlank { "AutoMotion" }
            Text(
                text = "$brandName AI",
                color = PrimaryInk,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
            Text(
                text = "$modelInfo • $screen",
                color = AccentSoft,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF06B6D4).copy(alpha = 0.2f))
                .border(1.dp, Color(0xFF06B6D4).copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                .clickable {
                    controller.panelOpen = false
                    controller.host.openScreen("mcp")
                }
                .padding(horizontal = 8.dp, vertical = 6.dp),
        ) {
            Text("MCP", color = if (Am.homeIsLight) Color(0xFF0E7490) else Color(0xFF67E8F9), fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(6.dp))
        HeaderIconBtn(
            active = controller.voiceRepliesEnabled,
            onClick = { controller.setVoiceReplies(!controller.voiceRepliesEnabled) },
        ) {
            VolumeVectorIcon(
                tint = if (controller.voiceRepliesEnabled) PrimaryInk else MutedText,
                muted = !controller.voiceRepliesEnabled,
                size = 17.dp,
            )
        }
        Spacer(Modifier.width(6.dp))
        HeaderIconBtn(active = false, onClick = onOpenSettings) {
            SettingsVectorIcon(tint = PrimaryInk, size = 17.dp)
        }
        Spacer(Modifier.width(6.dp))
        HeaderIconBtn(active = false, onClick = onClose) {
            CloseVectorIcon(tint = PrimaryInk, size = 14.dp)
        }
    }
}

@Composable
private fun HeaderIconBtn(
    active: Boolean,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(if (active) Accent.copy(alpha = 0.25f) else if (Am.homeIsLight) Am.HomePanel else Color(0xFF1E294D))
            .border(1.dp, if (active) Accent.copy(alpha = 0.65f) else BorderCol, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun AiChatBody(
    controller: AiAssistantController,
    isListening: Boolean,
    voiceHint: String?,
    onStopVoice: () -> Unit,
    onDismissVoiceHint: () -> Unit,
    onSend: () -> Unit,
    onQuickPrompt: (String) -> Unit,
    onAttach: () -> Unit,
    onVoice: () -> Unit,
) {
    val scroll = rememberScrollState()
    LaunchedEffect(controller.messages.size, controller.busy) {
        scroll.animateScrollTo(scroll.maxValue)
    }

    val pulseTransition = rememberInfiniteTransition(label = "micPulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(650, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "micScale",
    )
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(650, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "micAlpha",
    )

    Column(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .heightIn(min = 210.dp, max = 380.dp)
                .verticalScroll(scroll)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (controller.messages.isEmpty()) {
                MessageBubble(
                    AiChatEntry(
                        text = "Namaste! Main aapka AutoMotion AI Creative Assistant hoon.\n\n• Hindi / Hinglish / English mein text, live Mic ya media attach karke command dein\n• Gemini, GPT, Claude aur Custom API support (3 keys auto-failover)\n• Settings gear icon dabayein → App Settings ke andar full model list aur keys manage karein",
                        isUser = false,
                    ),
                )
            } else {
                controller.messages.forEach { entry -> MessageBubble(entry) }
            }
            if (controller.busy) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = AccentSoft)
                    Spacer(Modifier.width(8.dp))
                    Text("Soch raha hoon...", color = AccentSoft, fontSize = 12.sp)
                }
            }
        }

        if (isListening) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF2B1020))
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(LiveRed.copy(alpha = pulseAlpha)),
                )
                Text(
                    "Listening live... Hindi / Hinglish / English",
                    color = Color(0xFFFFE4E6),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(LiveRed.copy(alpha = 0.25f))
                        .border(1.dp, LiveRed.copy(alpha = 0.6f), RoundedCornerShape(999.dp))
                        .clickable(onClick = onStopVoice)
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                ) {
                    Text("Stop", color = Color(0xFFFFE4E6), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
        } else if (!voiceHint.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF1F1630))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(voiceHint, color = ErrorText, fontSize = 11.sp, modifier = Modifier.weight(1f))
                Text("Dismiss", color = MutedText, fontSize = 11.sp, modifier = Modifier.clickable(onClick = onDismissVoiceHint))
            }
        }

        controller.pendingAttachment?.let { att ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF131D38))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AttachVectorIcon(tint = AccentSoft, size = 14.dp)
                Spacer(Modifier.width(6.dp))
                Text(att.displayName, color = AccentSoft, fontSize = 11.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Remove", color = ErrorText, fontSize = 11.sp, modifier = Modifier.clickable { controller.pendingAttachment = null })
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF0D1429))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            QuickChip("3 Reel Ideas") { onQuickPrompt("Mujhe viral reel ke liye 3 creative ideas aur motion hooks do.") }
            QuickChip("New 9:16 Project") { onQuickPrompt("Ek naya 1080x1920 30fps project 'Reel Edit' banao aur kholo.") }
            QuickChip("Add Title") { onQuickPrompt("Center mein ek bold white title text layer 'HELLO' add karo.") }
            QuickChip("App Status") { onQuickPrompt("Abhi main kis screen par hoon aur app/project ka status kya hai?") }
        }

        Box(Modifier.fillMaxWidth().height(1.dp).background(BorderCol))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(HeaderBg)
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            val btnSurface = if (Am.homeIsLight) Am.HomePanel else Color(0xFF1E294D)
            val btnIcon = if (Am.homeIsLight) Accent else Color(0xFFC7D2FE)
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(btnSurface)
                    .border(1.dp, BorderCol, CircleShape)
                    .clickable(enabled = !controller.busy, onClick = onAttach),
                contentAlignment = Alignment.Center,
            ) {
                AttachVectorIcon(tint = btnIcon, size = 18.dp)
            }
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .scale(if (isListening) pulseScale else 1f)
                    .clip(CircleShape)
                    .background(if (isListening) LiveRed.copy(alpha = 0.24f) else btnSurface)
                    .border(
                        width = if (isListening) 2.dp else 1.dp,
                        color = if (isListening) LiveRed.copy(alpha = pulseAlpha) else BorderCol,
                        shape = CircleShape,
                    )
                    .clickable(enabled = !controller.busy, onClick = onVoice),
                contentAlignment = Alignment.Center,
            ) {
                MicVectorIcon(
                    tint = if (isListening) LiveRed else btnIcon,
                    size = 18.dp,
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 38.dp, max = 96.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(PanelBg)
                    .border(1.dp, if (isListening) LiveRed.copy(alpha = 0.65f) else BorderCol, RoundedCornerShape(20.dp))
                    .padding(horizontal = 13.dp, vertical = 9.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (controller.promptDraft.isEmpty()) {
                    Text(
                        if (isListening) "Speak now..." else "Ask or command in Hindi / Hinglish / English",
                        color = MutedText,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = controller.promptDraft,
                    onValueChange = { controller.promptDraft = it },
                    textStyle = TextStyle(color = PrimaryInk, fontSize = 13.sp),
                    cursorBrush = SolidColor(Accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { onSend() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(if (controller.busy) Color(0xFF334155) else Accent)
                    .clickable(enabled = !controller.busy, onClick = onSend),
                contentAlignment = Alignment.Center,
            ) {
                SendVectorIcon(tint = Color.White, size = 18.dp)
            }
        }
    }
}

@Composable
private fun QuickChip(label: String, onClick: () -> Unit) {
    val bg = if (Am.homeIsLight) Am.HomePanel else Color(0xFF182240)
    val fg = if (Am.homeIsLight) Accent else Color(0xFFC7D2FE)
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .border(1.dp, BorderCol, RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp),
    ) {
        Text(label, color = fg, fontSize = 11.sp)
    }
}

@Composable
private fun MessageBubble(entry: AiChatEntry) {
    val bg = when {
        entry.isError -> ErrorBubbleBg
        entry.isToolLog -> ToolBubbleBg
        entry.isUser -> UserBubble
        else -> CardBg
    }
    val border = when {
        entry.isError -> ErrorBubbleBorder
        entry.isToolLog -> ToolBubbleBorder
        entry.isUser -> Accent
        else -> BorderCol
    }
    val txtColor = when {
        entry.isError -> ErrorText
        entry.isToolLog -> ToolText
        entry.isUser -> Color.White
        else -> PrimaryInk
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (entry.isUser) Arrangement.End else Arrangement.Start,
    ) {
        Column(horizontalAlignment = if (entry.isUser) Alignment.End else Alignment.Start) {
            Box(
                modifier = Modifier
                    .widthIn(max = 320.dp)
                    .clip(RoundedCornerShape(if (entry.isToolLog) 9.dp else 14.dp))
                    .background(bg)
                    .border(1.dp, border, RoundedCornerShape(if (entry.isToolLog) 9.dp else 14.dp))
                    .padding(horizontal = 11.dp, vertical = if (entry.isToolLog) 5.dp else 8.dp),
            ) {
                Column {
                    if (entry.attachmentLabel.isNotBlank()) {
                        Text(entry.attachmentLabel, color = Color(0xFFC7D2FE), fontSize = 10.sp)
                        Spacer(Modifier.height(2.dp))
                    }
                    Text(
                        text = entry.text,
                        color = txtColor,
                        fontSize = if (entry.isToolLog) 11.sp else 13.sp,
                    )
                }
            }
            if (!entry.isToolLog && entry.timeLabel.isNotBlank()) {
                val sender = if (entry.isUser) "You" else if (entry.isError) "Error" else "AI"
                Text(
                    text = "$sender • ${entry.timeLabel}",
                    color = Color(0xFF64748B),
                    fontSize = 10.sp,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                )
            }
        }
    }
}

internal fun hasMicPermission(context: Context): Boolean =
    context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

internal fun hasNotifPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT < 33 ||
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

internal fun hasMediaPermission(context: Context): Boolean =
    if (Build.VERSION.SDK_INT >= 33) {
        context.checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED ||
            context.checkSelfPermission(Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED ||
            context.checkSelfPermission(Manifest.permission.READ_MEDIA_AUDIO) == PackageManager.PERMISSION_GRANTED
    } else {
        context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    }

internal fun mediaPermissions(): Array<String> =
    if (Build.VERSION.SDK_INT >= 33) {
        arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_AUDIO,
        )
    } else {
        arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

internal fun allPermissions(): Array<String> = buildList {
    add(Manifest.permission.RECORD_AUDIO)
    if (Build.VERSION.SDK_INT >= 33) {
        add(Manifest.permission.POST_NOTIFICATIONS)
    }
    addAll(mediaPermissions())
}.toTypedArray()

private fun readAttachment(context: Context, uri: Uri): AiAttachment? = runCatching {
    val resolver = context.contentResolver
    val mime = resolver.getType(uri) ?: "application/octet-stream"
    var name = uri.lastPathSegment ?: "media_file"
    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) name = cursor.getString(idx) ?: name
        }
    }
    val b64 = if (mime.startsWith("image/")) {
        resolver.openInputStream(uri)?.use { stream ->
            val bytes = stream.readBytes()
            if (bytes.size <= 3_500_000) Base64.encodeToString(bytes, Base64.NO_WRAP) else null
        }
    } else {
        null
    }
    AiAttachment(displayName = name, mimeType = mime, base64Data = b64)
}.getOrNull()
