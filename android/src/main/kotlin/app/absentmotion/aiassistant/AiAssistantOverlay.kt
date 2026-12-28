package app.absentmotion.aiassistant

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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.R
import app.absentmotion.ui.theme.Am
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.roundToInt

private val PanelBg = Color(0xFF0A0F1F)
private val HeaderBg = Color(0xFF10172D)
private val CardBg = Color(0xFF151E38)
private val BorderCol = Color(0xFF28345F)
private val Accent = Color(0xFF6366F1)
private val AccentSoft = Color(0xFF8FA2FF)
private val UserBubble = Color(0xFF4F46E5)
private val ToolBubbleBg = Color(0xFF0E2A2B)
private val ToolBubbleBorder = Color(0xFF14B8A6)
private val ToolText = Color(0xFF99F6E4)
private val ErrorBubbleBg = Color(0xFF3B1D2E)
private val ErrorBubbleBorder = Color(0xFFFB7185)
private val ErrorText = Color(0xFFFECDD3)
private val SuccessText = Color(0xFF6EE7B7)
private val MutedText = Color(0xFF94A3B8)

data class PendingConfirmation(
    val title: String,
    val message: String,
    val onAnswer: (Boolean) -> Unit,
)

class AiAssistantController(val host: AiAssistantHost) {
    val voice = AiVoiceManager(host.appContext, host.credentials, host.prefs)

    var panelOpen by mutableStateOf(false)
    var showSettings by mutableStateOf(false)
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
    var keyRevision by mutableIntStateOf(0)
    var permRevision by mutableIntStateOf(0)

    private val toolBox = AbsentMotionToolBox(host)
    private val clock = SimpleDateFormat("HH:mm", Locale.getDefault())

    fun syncState() {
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

    fun openSettingsView() {
        syncState()
        showSettings = true
        panelOpen = true
    }

    fun hasAnyKeyForActive(): Boolean =
        selectedProvider == AiProviderKind.CUSTOM || host.credentials.hasKey(selectedProvider)

    fun savedCount(provider: AiProviderKind): Int =
        host.credentials.activeSlots(provider).size

    fun selectProvider(provider: AiProviderKind) {
        selectedProvider = provider
        host.prefs.selectedProvider = provider
        settingsStatus = ""
        keyRevision++
    }

    fun setAutoFree(enabled: Boolean) {
        autoFreeModel = enabled
        host.prefs.autoFreeModel = enabled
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

    fun currentModelLabel(provider: AiProviderKind = selectedProvider): String {
        val manual = host.prefs.manualModel(provider)
        if (!autoFreeModel && manual.isNotBlank()) return manual
        val detected = host.prefs.detectedFreeModel(provider)
        if (detected.isNotBlank()) return "$detected (auto)"
        return AiModelsConfig.defaultModelsFor(provider).firstOrNull()?.let { "$it (auto)" } ?: "auto-detect"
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
        settingsStatus = "Testing ${provider.label} Key ${slot + 1}..."
        val client = AiProviderClient(provider, keyToTest, customEndpoint)
        val fallback = candidateModels(provider).firstOrNull().orEmpty()
        val modelToUse = withContext(Dispatchers.IO) {
            if (autoFreeModel) client.discoverFreeModel(fallback) else fallback.ifBlank { client.discoverFreeModel("") }
        }
        if (modelToUse.isBlank()) {
            testingSlot = -1
            settingsStatus = "Enter a Model ID or valid Custom API URL first."
            return false
        }
        val result = withContext(Dispatchers.IO) { client.testConnection(modelToUse) }
        testingSlot = -1
        return result.fold(
            onSuccess = {
                if (trimmed.isNotEmpty()) {
                    val chars = trimmed.toCharArray()
                    try {
                        host.credentials.saveKey(chars, provider, slot)
                    } finally {
                        chars.fill('\u0000')
                    }
                }
                if (autoFreeModel) host.prefs.setDetectedFreeModel(provider, modelToUse)
                keyRevision++
                settingsStatus = "Key ${slot + 1} connected ($modelToUse) & saved encrypted!"
                true
            },
            onFailure = { err ->
                settingsStatus = "Key ${slot + 1} failed: ${GeminiErrorMapper.fromThrowable(err)}"
                false
            },
        )
    }

    suspend fun detectBestFreeModel() {
        val provider = selectedProvider
        val keyChars = host.credentials.readKey(provider)
        val key = keyChars?.concatToString().orEmpty()
        keyChars?.fill('\u0000')
        if (provider != AiProviderKind.CUSTOM && key.isEmpty()) {
            settingsStatus = "Add at least one ${provider.label} key first to detect free models."
            return
        }
        if (!GeminiErrorMapper.isNetworkConnected(host.appContext)) {
            settingsStatus = "No internet connection."
            return
        }
        settingsStatus = "Detecting best free/economy model..."
        val fallback = AiModelsConfig.defaultModelsFor(provider).firstOrNull().orEmpty()
        val detected = withContext(Dispatchers.IO) {
            AiProviderClient(provider, key, customEndpoint).discoverFreeModel(fallback)
        }
        if (detected.isNotBlank()) {
            host.prefs.setDetectedFreeModel(provider, detected)
            keyRevision++
            settingsStatus = "Auto-selected model: $detected"
        } else {
            settingsStatus = "Could not detect a model list. Enter Model ID manually."
        }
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
        val keySlots = host.credentials.activeSlots(provider)
        val keys = keySlots.mapNotNull { slot ->
            val chars = host.credentials.readKey(provider, slot) ?: return@mapNotNull null
            val str = String(chars)
            chars.fill('\u0000')
            str
        }
        if (provider != AiProviderKind.CUSTOM && keys.isEmpty()) {
            appendMessage(
                "No ${provider.label} API key saved. Open App Settings → API Settings, add your key (Key 1–3), and tap 'Test & Save'.",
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
            apiKeys = keys,
            candidateModels = candidateModels(provider),
            customEndpoint = customEndpoint,
            toolBox = toolBox,
            confirmAction = { title, message -> askUser(title, message) },
        )
        val result = engine.run(prompt, historySnapshot, attachment)
        busy = false
        result.onSuccess { output ->
            output.toolLogs.forEach { logLine ->
                appendMessage(logLine, isUser = false, isToolLog = true)
            }
            appendMessage(output.replyText, isUser = false)
            if (voiceRepliesEnabled) {
                voice.speak(output.replyText)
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
fun ApiSettingsEntryCard(controller: AiAssistantController) {
    val active = controller.selectedProvider
    val count = remember(controller.keyRevision, active) { controller.savedCount(active) }
    val status = "${active.label} • $count/${AiModelsConfig.MAX_KEY_SLOTS} keys • ${if (controller.floatingEnabled) "Bubble ON" else "Bubble OFF"}"
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Am.Card)
            .border(1.dp, Am.HomeLine.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
            .clickable { controller.openSettingsView() }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(Accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.ai_agent_avatar),
                contentDescription = "API Settings",
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(28.dp).clip(CircleShape),
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("API Settings & AI Agent", color = Am.HomeInk, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(status, color = Am.HomeDim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text("›", color = Am.HomeMid, fontSize = 22.sp, fontWeight = FontWeight.Light)
    }
}

@Composable
fun AiAssistantOverlayHost(controller: AiAssistantController) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val context = controller.host.appContext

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
                        controller.showSettings = false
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
                    .clickable { controller.panelOpen = false },
                contentAlignment = Alignment.BottomCenter,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 560.dp)
                        .heightIn(max = 650.dp)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(PanelBg)
                        .border(1.dp, BorderCol, RoundedCornerShape(20.dp))
                        .clickable(enabled = false) {},
                ) {
                    PanelHeader(controller)
                    Box(Modifier.fillMaxWidth().height(1.dp).background(BorderCol))
                    if (controller.showSettings) {
                        ApiSettingsBody(
                            controller = controller,
                            onRequestPermissions = { perms -> permLauncher.launch(perms) },
                        )
                    } else {
                        AiChatBody(
                            controller = controller,
                            onSend = { scope.launch { controller.submitPrompt(controller.promptDraft) } },
                            onQuickPrompt = { text -> scope.launch { controller.submitPrompt(text) } },
                            onAttach = {
                                if (!hasMediaPermission(context)) {
                                    permLauncher.launch(mediaPermissions())
                                }
                                runCatching { mediaLauncher.launch(arrayOf("image/*", "video/*", "audio/*")) }.onFailure {
                                    Toast.makeText(context, "File picker unavailable.", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onVoice = {
                                if (!hasMicPermission(context)) {
                                    permLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                                    return@AiChatBody
                                }
                                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                                    putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak in Hindi, Hinglish, or English...")
                                }
                                runCatching { voiceLauncher.launch(intent) }.onFailure {
                                    Toast.makeText(context, "Voice input unavailable on this device.", Toast.LENGTH_SHORT).show()
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    controller.pendingConfirm?.let { ask ->
        AlertDialog(
            onDismissRequest = { ask.onAnswer(false) },
            title = { Text(ask.title, color = Color.White, fontWeight = FontWeight.Bold) },
            text = { Text(ask.message, color = Color(0xFFE2E8F0), fontSize = 14.sp) },
            containerColor = HeaderBg,
            confirmButton = {
                TextButton(onClick = { ask.onAnswer(true) }) {
                    Text("Allow", color = Color(0xFF818CF8), fontWeight = FontWeight.Bold)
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
private fun PanelHeader(controller: AiAssistantController) {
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
            modifier = Modifier.size(36.dp).clip(CircleShape).border(1.dp, Accent, CircleShape),
        )
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = if (controller.showSettings) "API Settings" else "AbsentMotion AI",
                color = Color.White,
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
        HeaderChip(if (controller.voiceRepliesEnabled) "Voice" else "Muted") {
            controller.setVoiceReplies(!controller.voiceRepliesEnabled)
        }
        Spacer(Modifier.width(5.dp))
        HeaderChip(if (controller.showSettings) "Chat" else "Settings") {
            controller.showSettings = !controller.showSettings
        }
        Spacer(Modifier.width(5.dp))
        HeaderChip("×") { controller.panelOpen = false }
    }
}

@Composable
private fun HeaderChip(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(9.dp))
            .background(Color(0xFF1E294D))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 6.dp),
    ) {
        Text(label, color = Color(0xFFE0E7FF), fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun ApiSettingsBody(
    controller: AiAssistantController,
    onRequestPermissions: (Array<String>) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = controller.host.appContext
    val provider = controller.selectedProvider
    var manualModelText by remember(provider) { mutableStateOf(controller.host.prefs.manualModel(provider)) }
    var endpointText by remember { mutableStateOf(controller.customEndpoint) }
    var slotInput0 by remember(provider) { mutableStateOf("") }
    var slotInput1 by remember(provider) { mutableStateOf("") }
    var slotInput2 by remember(provider) { mutableStateOf("") }
    val slotInputs = listOf(slotInput0, slotInput1, slotInput2)
    val setSlotInput: (Int, String) -> Unit = { idx, value ->
        when (idx) {
            0 -> slotInput0 = value
            1 -> slotInput1 = value
            else -> slotInput2 = value
        }
    }

    val micOk = remember(controller.permRevision) { hasMicPermission(context) }
    val notifOk = remember(controller.permRevision) { hasNotifPermission(context) }
    val mediaOk = remember(controller.permRevision) { hasMediaPermission(context) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SettingsCard("AI PROVIDER & AUTO FREE MODEL") {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                AiProviderKind.entries.forEach { kind ->
                    val active = kind == provider
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (active) Accent else PanelBg)
                            .border(1.dp, if (active) Accent else BorderCol, RoundedCornerShape(10.dp))
                            .clickable { controller.selectProvider(kind) }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(kind.label, color = Color.White, fontSize = 12.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text("Auto-Select Free Model", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text("Active: ${controller.currentModelLabel(provider)}", color = MutedText, fontSize = 11.sp)
                }
                Switch(checked = controller.autoFreeModel, onCheckedChange = { controller.setAutoFree(it) })
            }
            if (provider == AiProviderKind.CUSTOM) {
                StyledInput(
                    value = endpointText,
                    hint = "https://openrouter.ai/api/v1 or proxy URL",
                    onChange = {
                        endpointText = it
                        controller.setEndpoint(it)
                    },
                )
            }
            StyledInput(
                value = manualModelText,
                hint = "Optional Model ID override (auto when blank)",
                onChange = {
                    manualModelText = it
                    controller.host.prefs.setManualModel(provider, it)
                },
            )
            ActionButton("Detect Best Free Model", secondary = true) {
                scope.launch { controller.detectBestFreeModel() }
            }
        }

        SettingsCard("${provider.label.uppercase()} API KEYS (UP TO 3 • AUTO-FAILOVER)") {
            Text(
                "No API key is hardcoded inside the app/APK for security. Paste your key once into Key 1 (Default) and optional backup keys in Key 2 / Key 3.",
                color = MutedText,
                fontSize = 11.sp,
            )
            for (slot in 0 until AiModelsConfig.MAX_KEY_SLOTS) {
                val hasSlot = remember(controller.keyRevision, provider, slot) { controller.host.credentials.hasKeySlot(provider, slot) }
                val suffix = remember(controller.keyRevision, provider, slot) { controller.host.credentials.maskedSuffix(provider, slot).orEmpty() }
                val title = if (slot == 0) "Key 1 (Default)" else "Key ${slot + 1} (Backup)"
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(PanelBg)
                        .border(1.dp, BorderCol, RoundedCornerShape(10.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text(
                            if (hasSlot) "Saved $suffix" else "Empty",
                            color = if (hasSlot) SuccessText else MutedText,
                            fontSize = 11.sp,
                        )
                    }
                    StyledInput(
                        value = slotInputs[slot],
                        hint = if (hasSlot) "Leave blank to re-test saved key" else "Paste API key here...",
                        password = true,
                        onChange = { setSlotInput(slot, it) },
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        Box(Modifier.weight(1f)) {
                            ActionButton(
                                label = if (controller.testingSlot == slot) "Testing..." else "Test & Save",
                                enabled = controller.testingSlot == -1,
                            ) {
                                val raw = slotInputs[slot]
                                scope.launch {
                                    if (controller.testAndSaveSlot(slot, raw)) {
                                        setSlotInput(slot, "")
                                    }
                                }
                            }
                        }
                        if (hasSlot) {
                            ActionButton(label = "Clear", danger = true, enabled = controller.testingSlot == -1) {
                                setSlotInput(slot, "")
                                controller.clearSlot(slot)
                            }
                        }
                    }
                }
            }
            if (controller.settingsStatus.isNotBlank()) {
                Text(controller.settingsStatus, color = Color(0xFF38BDF8), fontSize = 12.sp)
            }
        }

        SettingsCard("FLOATING AGENT ICON") {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text("Floating AI Icon", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text("Show draggable AI bubble anywhere in the app", color = MutedText, fontSize = 11.sp)
                }
                Switch(checked = controller.floatingEnabled, onCheckedChange = { controller.setFloating(it) })
            }
        }

        SettingsCard("NATURAL VOICE (NON-ROBOTIC TTS)") {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text("Speak AI Replies", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text("Read replies aloud in a natural voice", color = MutedText, fontSize = 11.sp)
                }
                Switch(checked = controller.voiceRepliesEnabled, onCheckedChange = { controller.setVoiceReplies(it) })
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text("Gemini Neural HD Voice", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text("Uses ${AiModelsConfig.GEMINI_TTS_MODEL} when Gemini key saved; falls back to best device neural voice", color = MutedText, fontSize = 10.sp)
                }
                Switch(checked = controller.useGeminiNeuralVoice, onCheckedChange = { controller.setGeminiNeuralVoice(it) })
            }
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                AiModelsConfig.NATURAL_VOICES.forEach { persona ->
                    val active = persona == controller.voiceName
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (active) Accent else PanelBg)
                            .border(1.dp, if (active) Accent else BorderCol, RoundedCornerShape(999.dp))
                            .clickable { controller.selectVoicePersona(persona) }
                            .padding(horizontal = 11.dp, vertical = 6.dp),
                    ) {
                        Text(persona, color = Color.White, fontSize = 11.sp)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                Box(Modifier.weight(1f)) {
                    ActionButton("Test Voice", secondary = true) {
                        scope.launch {
                            controller.voice.speak(
                                "Namaste! Main aapka AbsentMotion AI Creative Assistant hoon. Ab meri awaaz pehle se zyada natural aur smooth hai.",
                                force = true,
                            )
                        }
                    }
                }
                ActionButton("Stop", danger = true) { controller.voice.stop() }
            }
        }

        SettingsCard("APP PERMISSIONS") {
            PermRow("Microphone (Voice Input)", micOk) { onRequestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO)) }
            PermRow("Notifications", notifOk) {
                if (Build.VERSION.SDK_INT >= 33) onRequestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
            }
            PermRow("Media & Upload Access", mediaOk) { onRequestPermissions(mediaPermissions()) }
            ActionButton("Grant All Permissions", secondary = true) {
                onRequestPermissions(allPermissions())
            }
        }

        Text(
            "Security: All keys are encrypted with Android Keystore (AES-256-GCM). Keys are never logged, hardcoded, or placed in URLs.",
            color = Color(0xFF64748B),
            fontSize = 11.sp,
        )
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CardBg)
            .border(1.dp, BorderCol, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Text(title, color = AccentSoft, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        content()
    }
}

@Composable
private fun StyledInput(
    value: String,
    hint: String,
    password: Boolean = false,
    onChange: (String) -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(9.dp))
            .background(Color(0xFF070C18))
            .border(1.dp, BorderCol, RoundedCornerShape(9.dp))
            .padding(horizontal = 10.dp, vertical = 9.dp),
    ) {
        if (value.isEmpty()) {
            Text(hint, color = Color(0xFF64748B), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(color = Color.White, fontSize = 12.sp),
            visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
            cursorBrush = SolidColor(Accent),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ActionButton(
    label: String,
    secondary: Boolean = false,
    danger: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val bg = when {
        !enabled -> Color(0xFF334155)
        danger -> ErrorBubbleBg
        secondary -> Color(0xFF1E294D)
        else -> Accent
    }
    val txt = if (danger) ErrorText else Color.White
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(9.dp))
            .background(bg)
            .then(if (danger) Modifier.border(1.dp, ErrorBubbleBorder, RoundedCornerShape(9.dp)) else Modifier)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = txt, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun PermRow(label: String, granted: Boolean, onGrant: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, color = Color.White, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(if (granted) ToolBubbleBg else Color(0xFF1E294D))
                .border(1.dp, if (granted) ToolBubbleBorder else Accent, RoundedCornerShape(999.dp))
                .clickable(enabled = !granted, onClick = onGrant)
                .padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            Text(if (granted) "Granted ✓" else "Grant", color = if (granted) ToolText else Color.White, fontSize = 11.sp)
        }
    }
}

@Composable
private fun AiChatBody(
    controller: AiAssistantController,
    onSend: () -> Unit,
    onQuickPrompt: (String) -> Unit,
    onAttach: () -> Unit,
    onVoice: () -> Unit,
) {
    val scroll = rememberScrollState()
    LaunchedEffect(controller.messages.size, controller.busy) {
        scroll.animateScrollTo(scroll.maxValue)
    }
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
                        text = "Namaste! Main aapka AbsentMotion AI Creative Assistant hoon.\n\n• Hindi / Hinglish / English mein text, Mic ya media attach karke command dein\n• Gemini, GPT, Claude aur Custom API support (3 keys auto-failover)\n• Natural non-robotic voice replies + 30+ full app control tools",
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

        controller.pendingAttachment?.let { att ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF131D38))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Attached: ${att.displayName}", color = AccentSoft, fontSize = 11.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            SmallToolBtn("+", !controller.busy, onAttach)
            SmallToolBtn("Mic", !controller.busy, onVoice)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 38.dp, max = 92.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(PanelBg)
                    .border(1.dp, BorderCol, RoundedCornerShape(10.dp))
                    .padding(horizontal = 9.dp, vertical = 9.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (controller.promptDraft.isEmpty()) {
                    Text("Hindi / Hinglish / English...", color = Color(0xFF64748B), fontSize = 12.sp)
                }
                BasicTextField(
                    value = controller.promptDraft,
                    onValueChange = { controller.promptDraft = it },
                    textStyle = TextStyle(color = Color.White, fontSize = 13.sp),
                    cursorBrush = SolidColor(Accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { onSend() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Box(
                modifier = Modifier
                    .height(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (controller.busy) Color(0xFF334155) else Accent)
                    .clickable(enabled = !controller.busy, onClick = onSend)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("Send", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun SmallToolBtn(label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .height(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF1E294D))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = Color(0xFFC7D2FE), fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun QuickChip(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(Color(0xFF182240))
            .border(1.dp, BorderCol, RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp),
    ) {
        Text(label, color = Color(0xFFC7D2FE), fontSize = 11.sp)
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
        else -> Color.White
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (entry.isUser) Arrangement.End else Arrangement.Start,
    ) {
        Column(horizontalAlignment = if (entry.isUser) Alignment.End else Alignment.Start) {
            Box(
                modifier = Modifier
                    .widthIn(max = 320.dp)
                    .clip(RoundedCornerShape(if (entry.isToolLog) 9.dp else 13.dp))
                    .background(bg)
                    .border(1.dp, border, RoundedCornerShape(if (entry.isToolLog) 9.dp else 13.dp))
                    .padding(horizontal = 11.dp, vertical = if (entry.isToolLog) 5.dp else 8.dp),
            ) {
                Column {
                    if (entry.attachmentLabel.isNotBlank()) {
                        Text("📎 ${entry.attachmentLabel}", color = Color(0xFFC7D2FE), fontSize = 10.sp)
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

private fun hasMicPermission(context: Context): Boolean =
    context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

private fun hasNotifPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT < 33 ||
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

private fun hasMediaPermission(context: Context): Boolean =
    if (Build.VERSION.SDK_INT >= 33) {
        context.checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED ||
            context.checkSelfPermission(Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED ||
            context.checkSelfPermission(Manifest.permission.READ_MEDIA_AUDIO) == PackageManager.PERMISSION_GRANTED
    } else {
        context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    }

private fun mediaPermissions(): Array<String> =
    if (Build.VERSION.SDK_INT >= 33) {
        arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_AUDIO,
        )
    } else {
        arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

private fun allPermissions(): Array<String> = buildList {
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
