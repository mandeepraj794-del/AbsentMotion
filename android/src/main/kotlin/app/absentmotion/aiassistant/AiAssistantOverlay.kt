package app.absentmotion.aiassistant

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.R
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
private val MutedText = Color(0xFF94A3B8)

private data class PendingConfirmation(
    val title: String,
    val message: String,
    val onAnswer: (Boolean) -> Unit,
)

class AiAssistantController(val host: AiAssistantHost) {
    var panelOpen by mutableStateOf(false)
    var showSettings by mutableStateOf(false)
    var floatingEnabled by mutableStateOf(host.prefs.floatingEnabled)
    var hasKey by mutableStateOf(host.credentials.hasKey())
    var messages by mutableStateOf(host.prefs.loadHistory())
    var pendingConfirm by mutableStateOf<PendingConfirmation?>(null)
    var busy by mutableStateOf(false)
    var promptDraft by mutableStateOf("")
    var settingsStatus by mutableStateOf("")
    var testingKey by mutableStateOf(false)

    private val toolBox = AbsentMotionToolBox(host)
    private val clock = SimpleDateFormat("HH:mm", Locale.getDefault())

    fun syncState() {
        floatingEnabled = host.prefs.floatingEnabled
        hasKey = host.credentials.hasKey()
        messages = host.prefs.loadHistory()
    }

    fun openSettingsView() {
        showSettings = true
        panelOpen = true
    }

    fun appendMessage(text: String, isUser: Boolean, isError: Boolean = false, isToolLog: Boolean = false) {
        val next = messages + AiChatEntry(
            text = text,
            isUser = isUser,
            isError = isError,
            isToolLog = isToolLog,
            timeLabel = clock.format(Date()),
        )
        messages = next
        host.prefs.saveHistory(next)
    }

    fun setFloating(enabled: Boolean) {
        host.prefs.floatingEnabled = enabled
        floatingEnabled = enabled
        settingsStatus = if (enabled) "Floating AI icon ON." else "Floating AI icon OFF."
    }

    suspend fun testAndSaveApiKey(typedKey: String) {
        val trimmed = typedKey.trim()
        val keyToTest = if (trimmed.isNotEmpty()) {
            trimmed
        } else {
            val saved = host.credentials.readKey()
            val str = saved?.concatToString().orEmpty()
            saved?.fill('\u0000')
            str
        }
        if (keyToTest.isEmpty()) {
            settingsStatus = "Please paste your Gemini API key first."
            return
        }
        if (!GeminiErrorMapper.isNetworkConnected(host.appContext)) {
            settingsStatus = "No internet connection. Please connect and try again."
            return
        }
        testingKey = true
        settingsStatus = "Testing key with ${GeminiConfig.DEFAULT_MODEL}..."
        val result = withContext(Dispatchers.IO) {
            GeminiRestClient(keyToTest, GeminiConfig.DEFAULT_MODEL).testConnection()
        }
        testingKey = false
        result.onSuccess {
            if (trimmed.isNotEmpty()) {
                val chars = trimmed.toCharArray()
                try {
                    host.credentials.saveKey(chars)
                } finally {
                    chars.fill('\u0000')
                }
            }
            hasKey = host.credentials.hasKey()
            settingsStatus = "Connected & saved securely with Android Keystore!"
        }.onFailure { err ->
            settingsStatus = GeminiErrorMapper.fromThrowable(err)
        }
    }

    fun clearSavedKey() {
        host.credentials.clearKey()
        hasKey = false
        settingsStatus = "Saved Gemini API key removed."
    }

    suspend fun submitPrompt(rawPrompt: String) {
        val prompt = rawPrompt.trim()
        if (prompt.isEmpty() || busy) return
        val keyChars = host.credentials.readKey()
        if (keyChars == null || keyChars.isEmpty()) {
            appendMessage(
                "Gemini API key missing. Tap Settings, paste your Gemini API key, and press 'Test & Save'.",
                isUser = false,
                isError = true,
            )
            return
        }
        val apiKey = String(keyChars)
        keyChars.fill('\u0000')
        if (!GeminiErrorMapper.isNetworkConnected(host.appContext)) {
            appendMessage(
                "No internet connection. Check Wi-Fi or mobile data and try again.",
                isUser = false,
                isError = true,
            )
            return
        }
        val historySnapshot = messages
        promptDraft = ""
        appendMessage(prompt, isUser = true)
        busy = true
        val engine = GeminiAgentEngine(
            client = GeminiRestClient(apiKey, GeminiConfig.DEFAULT_MODEL),
            toolBox = toolBox,
            confirmAction = { title, message -> askUser(title, message) },
        )
        val result = engine.run(prompt, historySnapshot)
        busy = false
        result.onSuccess { output ->
            output.toolLogs.forEach { logLine ->
                appendMessage(logLine, isUser = false, isToolLog = true)
            }
            appendMessage(output.replyText, isUser = false)
        }.onFailure { err ->
            appendMessage(GeminiErrorMapper.fromThrowable(err), isUser = false, isError = true)
        }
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
fun AiAssistantOverlayHost(controller: AiAssistantController) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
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
                        .widthIn(max = 540.dp)
                        .heightIn(max = 560.dp)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(PanelBg)
                        .border(1.dp, BorderCol, RoundedCornerShape(20.dp))
                        .clickable(enabled = false) {},
                ) {
                    PanelHeader(controller)
                    Box(Modifier.fillMaxWidth().height(1.dp).background(BorderCol))
                    if (controller.showSettings) {
                        AiSettingsBody(controller)
                    } else {
                        AiChatBody(
                            controller = controller,
                            onSend = {
                                val text = controller.promptDraft
                                scope.launch { controller.submitPrompt(text) }
                            },
                            onQuickPrompt = { text ->
                                scope.launch { controller.submitPrompt(text) }
                            },
                            onVoice = {
                                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                                    putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak in Hindi, Hinglish, or English...")
                                }
                                runCatching { voiceLauncher.launch(intent) }.onFailure {
                                    Toast.makeText(controller.host.appContext, "Voice input unavailable on this device.", Toast.LENGTH_SHORT).show()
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
    val statusLine = if (controller.hasKey) {
        "${GeminiConfig.DEFAULT_MODEL} • $screen"
    } else {
        "Add API key • $screen"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(HeaderBg)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painter = painterResource(R.drawable.ai_agent_avatar),
            contentDescription = "AI Avatar",
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(38.dp).clip(CircleShape).border(1.dp, Accent, CircleShape),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = if (controller.showSettings) "AI Settings" else "AbsentMotion AI",
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
            Text(
                text = statusLine,
                color = AccentSoft,
                fontSize = 11.sp,
                maxLines = 1,
            )
        }
        HeaderChip(if (controller.showSettings) "Chat" else "Settings") {
            controller.showSettings = !controller.showSettings
        }
        Spacer(Modifier.width(6.dp))
        HeaderChip("Close") { controller.panelOpen = false }
    }
}

@Composable
private fun HeaderChip(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF1E294D))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
    ) {
        Text(label, color = Color(0xFFE0E7FF), fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun AiSettingsBody(controller: AiAssistantController) {
    val scope = rememberCoroutineScope()
    var apiKeyInput by remember { mutableStateOf("") }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(CardBg)
                .border(1.dp, BorderCol, RoundedCornerShape(14.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("GEMINI API KEY", color = AccentSoft, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Text("Active model: ${GeminiConfig.DEFAULT_MODEL}", color = MutedText, fontSize = 12.sp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(PanelBg)
                    .border(1.dp, BorderCol, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 11.dp),
            ) {
                if (apiKeyInput.isEmpty()) {
                    Text("Paste Gemini API key (leave blank to re-test saved)", color = Color(0xFF64748B), fontSize = 13.sp)
                }
                BasicTextField(
                    value = apiKeyInput,
                    onValueChange = { apiKeyInput = it },
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 13.sp),
                    visualTransformation = PasswordVisualTransformation(),
                    cursorBrush = SolidColor(Accent),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Text(
                text = if (controller.hasKey) "Key saved securely (Android Keystore AES-256-GCM)." else "No key saved yet.",
                color = if (controller.hasKey) Color(0xFF6EE7B7) else MutedText,
                fontSize = 12.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (controller.testingKey) Color(0xFF334155) else Accent)
                        .clickable(enabled = !controller.testingKey) {
                            val toSave = apiKeyInput
                            scope.launch {
                                controller.testAndSaveApiKey(toSave)
                                if (controller.hasKey && controller.settingsStatus.startsWith("Connected")) {
                                    apiKeyInput = ""
                                }
                            }
                        }
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (controller.testingKey) "Testing..." else "Test & Save",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(ErrorBubbleBg)
                        .border(1.dp, ErrorBubbleBorder, RoundedCornerShape(10.dp))
                        .clickable(enabled = !controller.testingKey) {
                            apiKeyInput = ""
                            controller.clearSavedKey()
                        }
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Clear", color = ErrorText, fontSize = 13.sp)
                }
            }
            if (controller.settingsStatus.isNotBlank()) {
                Text(controller.settingsStatus, color = Color(0xFF38BDF8), fontSize = 12.sp)
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(CardBg)
                .border(1.dp, BorderCol, RoundedCornerShape(14.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Floating AI Icon", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text("Har screen par draggable bubble dikhao", color = MutedText, fontSize = 12.sp)
            }
            Switch(
                checked = controller.floatingEnabled,
                onCheckedChange = { controller.setFloating(it) },
            )
        }

        Text(
            "Security: API key is encrypted with Android Keystore and is never hardcoded, logged, or placed in URLs.",
            color = Color(0xFF64748B),
            fontSize = 11.sp,
        )
    }
}

@Composable
private fun AiChatBody(
    controller: AiAssistantController,
    onSend: () -> Unit,
    onQuickPrompt: (String) -> Unit,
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
                .heightIn(min = 210.dp, max = 360.dp)
                .verticalScroll(scroll)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (controller.messages.isEmpty()) {
                MessageBubble(
                    AiChatEntry(
                        text = "Namaste! Main aapka AbsentMotion AI Creative Assistant hoon.\n\n• Hindi / Hinglish / English mein text ya Mic se command dein\n• 2–3 creative reel ideas, colors, typography & effects paayein\n• Projects, layers, effects, timeline aur settings directly control karein",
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
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .height(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF1E294D))
                    .clickable(enabled = !controller.busy, onClick = onVoice)
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("Mic", color = Color(0xFFC7D2FE), fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 40.dp, max = 96.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(PanelBg)
                    .border(1.dp, BorderCol, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (controller.promptDraft.isEmpty()) {
                    Text("Hindi / Hinglish / English...", color = Color(0xFF64748B), fontSize = 13.sp)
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
                    .height(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (controller.busy) Color(0xFF334155) else Accent)
                    .clickable(enabled = !controller.busy, onClick = onSend)
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("Send", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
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
                    .widthIn(max = 310.dp)
                    .clip(RoundedCornerShape(if (entry.isToolLog) 9.dp else 13.dp))
                    .background(bg)
                    .border(1.dp, border, RoundedCornerShape(if (entry.isToolLog) 9.dp else 13.dp))
                    .padding(horizontal = 11.dp, vertical = if (entry.isToolLog) 5.dp else 8.dp),
            ) {
                Text(
                    text = entry.text,
                    color = txtColor,
                    fontSize = if (entry.isToolLog) 11.sp else 13.sp,
                )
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
