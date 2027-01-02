package app.automotion.aiassistant

import android.Manifest
import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.automotion.BuildConfig
import app.automotion.adminstudio.BrandStudioStore
import app.automotion.mcp.ConnectedAgentRecord
import app.automotion.mcp.McpConfigStore
import app.automotion.mcp.McpRuntime
import app.automotion.mcp.McpServiceHost
import app.automotion.ui.home.AutoMotionUiSlots
import app.automotion.ui.theme.Am
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.min
import android.graphics.Canvas as AndroidCanvas

private val HtmlBg: Color
    @Composable get() = if (Am.homeIsLight) Am.HomeBg else Color(0xFF121317)
private val HtmlCard: Color
    @Composable get() = if (Am.homeIsLight) Am.Card else Color(0xFF1D2028)
private val HtmlCardElevated: Color
    @Composable get() = if (Am.homeIsLight) Am.HomePanel else Color(0xFF232732)
private val HtmlBorder: Color
    @Composable get() = if (Am.homeIsLight) Am.HomeLine else Color(0xFF292D38)
private val HtmlText: Color
    @Composable get() = if (Am.homeIsLight) Am.HomeInk else Color(0xFFF5F5F7)
private val HtmlMuted: Color
    @Composable get() = if (Am.homeIsLight) Am.HomeMid else Color(0xFF9699A3)
private val HtmlTeal: Color
    @Composable get() = if (Am.homeIsLight) Color(0xFF0E9AA9) else Color(0xFF20B9CA)
private val HtmlOnTeal: Color
    @Composable get() = if (Am.homeIsLight) Color.White else Color(0xFF0A0B0E)
private val HtmlOrange: Color
    @Composable get() = if (Am.homeIsLight) Color(0xFFD95D32) else Color(0xFFF47C52)
private val HtmlDanger: Color
    @Composable get() = if (Am.homeIsLight) Color(0xFFD9383E) else Color(0xFFE5484D)
private val HtmlGreen: Color
    @Composable get() = if (Am.homeIsLight) Color(0xFF059669) else Color(0xFF10B981)
private val HtmlAmber: Color
    @Composable get() = if (Am.homeIsLight) Color(0xFFD97706) else Color(0xFFF59E0B)

private enum class AccountScreen {
    HOME,
    PERSONAL_INFO,
    PASSWORD,
    CONNECTED_AGENTS,
    API_KEYS,
    PERMISSION,
}

private enum class AccountIconKind {
    BACK,
    PROFILE_SILHOUETTE,
    PERSON,
    LOCK,
    AGENT,
    KEY,
    PERMISSION,
    LOGOUT,
    EDIT,
    COPY,
    EYE_OPEN,
    EYE_CLOSED,
    CAMERA,
    GALLERY,
    CHEVRON_RIGHT,
    CHEVRON_DOWN,
    CHEVRON_UP,
    REFRESH,
}

private data class UnifiedMcpAgentItem(
    val agentId: String,
    val source: String,
    val clientName: String,
    val clientVersion: String,
    val protocolVersion: String,
    val transport: String,
    val remoteIp: String,
    val accessMode: String,
    val status: String,
    val requestsCount: Int,
    val lastTool: String,
    val connectedAtMs: Long,
    val lastSeenMs: Long,
    val liveSse: Boolean,
)

private data class SavedApiKeyEntry(
    val provider: AiProviderKind,
    val slot: Int,
    val label: String,
    val maskedSuffix: String,
    val enabled: Boolean,
)

@Composable
fun AccountSettingsEntryCard(
    controller: AiAssistantController,
    onOpen: () -> Unit,
) {
    val session = controller.session
    if (!controller.isSignedIn || session == null || session.isServerVerifiedAdmin) return

    val avatarBitmap = remember(controller.keyRevision, session.photoBase64, AutoMotionUiSlots.userAvatarBitmap) {
        AutoMotionUiSlots.userAvatarBitmap ?: BrandStudioStore.decodeBase64ImageBitmap(session.photoBase64)
    }

    val entryGrad = if (Am.homeIsLight) {
        listOf(Color(0xFFE7F6F8), Am.Card, Color(0xFFFFF3EC))
    } else {
        listOf(Color(0xFF132932), Color(0xFF1C202B), Color(0xFF211C25))
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Brush.horizontalGradient(entryGrad))
            .border(1.dp, HtmlTeal.copy(alpha = 0.44f), RoundedCornerShape(16.dp))
            .clickable { onOpen() }
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(HtmlTeal.copy(alpha = 0.14f))
                .border(1.5.dp, HtmlTeal.copy(alpha = 0.55f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (avatarBitmap != null) {
                Image(
                    bitmap = avatarBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(CircleShape),
                )
            } else {
                HtmlVectorIcon(AccountIconKind.PROFILE_SILHOUETTE, tint = HtmlTeal, size = 24.dp)
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                "Account Settings",
                color = HtmlText,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "Manage your account and preferences",
                color = HtmlMuted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(HtmlTeal.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            HtmlVectorIcon(AccountIconKind.CHEVRON_RIGHT, tint = HtmlTeal, size = 16.dp)
        }
    }
}

@Composable
fun AccountSettingsDialog(
    controller: AiAssistantController,
    initialTab: Int = 0,
    pendingPwResetOobCode: String = "",
    pendingPwResetEmail: String = "",
    onConsumePwResetOob: () -> Unit = {},
    onOpenMcpConsole: () -> Unit = {},
    onOpenApiSettings: () -> Unit = {},
    onLoggedOut: () -> Unit = {},
    onClose: () -> Unit,
) {
    val session = controller.session
    if (!controller.isSignedIn || session == null || session.isServerVerifiedAdmin) {
        LaunchedEffect(Unit) { onClose() }
        return
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val mcpStore = remember { McpConfigStore(context) }

    var activeScreen by remember(initialTab, pendingPwResetOobCode) {
        mutableStateOf(
            when {
                pendingPwResetOobCode.isNotBlank() -> AccountScreen.PASSWORD
                initialTab == 1 -> AccountScreen.PERSONAL_INFO
                initialTab == 2 -> AccountScreen.PASSWORD
                initialTab == 3 -> AccountScreen.CONNECTED_AGENTS
                initialTab == 4 -> AccountScreen.API_KEYS
                initialTab == 5 -> AccountScreen.PERMISSION
                else -> AccountScreen.HOME
            },
        )
    }

    var localAvatarBitmap by remember(session.uid) {
        mutableStateOf(AutoMotionUiSlots.userAvatarBitmap ?: BrandStudioStore.decodeBase64ImageBitmap(session.photoBase64))
    }

    var toastMessage by remember { mutableStateOf("") }
    var toastIsError by remember { mutableStateOf(false) }

    fun showToast(msg: String, isError: Boolean = false) {
        toastMessage = msg
        toastIsError = isError
    }

    LaunchedEffect(toastMessage) {
        if (toastMessage.isNotBlank()) {
            delay(2800L)
            toastMessage = ""
        }
    }

    var cloudAgents by remember { mutableStateOf<List<CloudConnectedAgent>>(emptyList()) }
    var bridgeOnline by remember { mutableStateOf(false) }
    var agentsLoading by remember { mutableStateOf(false) }

    suspend fun refreshAgentsList() {
        agentsLoading = true
        controller.listCloudAgents().onSuccess { (online, list) ->
            bridgeOnline = online
            cloudAgents = list
        }
        agentsLoading = false
    }

    LaunchedEffect(session.uid) {
        controller.refreshAccountProfile().onSuccess { refreshed ->
            val bmp = BrandStudioStore.decodeBase64ImageBitmap(refreshed.photoBase64)
            localAvatarBitmap = bmp
            AutoMotionUiSlots.userAvatarBitmap = bmp
        }
        refreshAgentsList()
    }

    var editProfileModalOpen by remember { mutableStateOf(false) }
    var editDisplayName by remember(session.displayName) { mutableStateOf(session.displayName) }
    var editUsername by remember(session.username) { mutableStateOf(effectiveUsername(session)) }
    var savingProfile by remember { mutableStateOf(false) }

    var photoSheetOpen by remember { mutableStateOf(false) }
    var cropBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var cropZoom by remember { mutableFloatStateOf(1f) }
    var cropOffsetX by remember { mutableFloatStateOf(0f) }
    var cropOffsetY by remember { mutableFloatStateOf(0f) }
    var cropViewportPx by remember { mutableFloatStateOf(0f) }
    var uploadingPhoto by remember { mutableStateOf(false) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }

    fun openCropperForUri(uri: Uri) {
        scope.launch {
            val bmp = withContext(Dispatchers.IO) { decodeOrientedBitmap(context, uri, 1024) }
            if (bmp != null) {
                cropBitmap = bmp
                cropZoom = 1f
                cropOffsetX = 0f
                cropOffsetY = 0f
                photoSheetOpen = false
            } else {
                showToast("Could not load selected photo.", true)
            }
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            openCropperForUri(uri)
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = pendingCameraUri
        val file = pendingCameraFile
        if (ok && uri != null) {
            openCropperForUri(uri)
        } else {
            runCatching { file?.delete() }
        }
    }

    fun launchCameraCapture() {
        runCatching {
            val camDir = File(context.getExternalFilesDir("avatar_cam") ?: context.filesDir, "shots").apply {
                mkdirs()
            }
            val outFile = File(camDir, "am_avatar_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.files", outFile)
            pendingCameraFile = outFile
            pendingCameraUri = uri
            photoSheetOpen = false
            cameraLauncher.launch(uri)
        }.onFailure { err ->
            showToast(err.message ?: "Camera unavailable.", true)
        }
    }

    val cameraPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            launchCameraCapture()
        } else {
            showToast("Camera permission is needed to take a photo.", true)
        }
    }

    var passwordStep by remember(pendingPwResetOobCode) {
        mutableIntStateOf(if (pendingPwResetOobCode.isNotBlank()) 2 else 1)
    }
    var activeOobCode by remember(pendingPwResetOobCode) { mutableStateOf(pendingPwResetOobCode) }
    var currentPwInput by remember { mutableStateOf("") }
    var currentPwVisible by remember { mutableStateOf(false) }
    var newPwInput by remember { mutableStateOf("") }
    var newPwVisible by remember { mutableStateOf(false) }
    var confirmPwInput by remember { mutableStateOf("") }
    var confirmPwVisible by remember { mutableStateOf(false) }
    var passwordBusy by remember { mutableStateOf(false) }
    var passwordError by remember { mutableStateOf("") }
    var forgotModalOpen by remember { mutableStateOf(false) }
    var forgotSending by remember { mutableStateOf(false) }
    var forgotStatus by remember { mutableStateOf("") }
    var showVaultCard by remember { mutableStateOf(false) }
    var revealVaultEmail by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(pendingPwResetOobCode) {
        if (pendingPwResetOobCode.isNotBlank()) {
            activeScreen = AccountScreen.PASSWORD
            activeOobCode = pendingPwResetOobCode
            passwordStep = 2
            passwordError = ""
            val targetEmail = pendingPwResetEmail.ifBlank { session.email }
            showToast("Email verified for $targetEmail. Set your new password below.")
        }
    }

    var permTick by remember { mutableIntStateOf(0) }
    val multiPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permTick++
        controller.permRevision++
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permTick++
                controller.permRevision++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var confirmDeleteAgent by remember { mutableStateOf<UnifiedMcpAgentItem?>(null) }
    var confirmDeleteKey by remember { mutableStateOf<SavedApiKeyEntry?>(null) }
    var renameKeyTarget by remember { mutableStateOf<SavedApiKeyEntry?>(null) }
    var renameKeyText by remember { mutableStateOf("") }
    var addKeyModalOpen by remember { mutableStateOf(false) }
    var addKeyProvider by remember { mutableStateOf(AiProviderKind.GEMINI) }
    var addKeyLabel by remember { mutableStateOf("") }
    var addKeySecret by remember { mutableStateOf("") }
    var addKeyBusy by remember { mutableStateOf(false) }
    var addKeyError by remember { mutableStateOf("") }

    Dialog(
        onDismissRequest = {
            when {
                cropBitmap != null -> cropBitmap = null
                photoSheetOpen -> photoSheetOpen = false
                editProfileModalOpen -> editProfileModalOpen = false
                forgotModalOpen -> forgotModalOpen = false
                addKeyModalOpen -> addKeyModalOpen = false
                activeScreen != AccountScreen.HOME -> activeScreen = AccountScreen.HOME
                else -> onClose()
            }
        },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        BackHandler {
            when {
                cropBitmap != null -> cropBitmap = null
                photoSheetOpen -> photoSheetOpen = false
                editProfileModalOpen -> editProfileModalOpen = false
                forgotModalOpen -> forgotModalOpen = false
                addKeyModalOpen -> addKeyModalOpen = false
                activeScreen != AccountScreen.HOME -> activeScreen = AccountScreen.HOME
                else -> onClose()
            }
        }

        Surface(
            modifier = Modifier.fillMaxSize(),
            color = HtmlBg,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding(),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 520.dp),
                ) {
                    when (activeScreen) {
                        AccountScreen.HOME -> {
                            AccountHomeScreen(
                                session = session,
                                avatarBitmap = localAvatarBitmap,
                                onClose = onClose,
                                onOpenScreen = { screen ->
                                    if (screen == AccountScreen.CONNECTED_AGENTS) {
                                        scope.launch { refreshAgentsList() }
                                    }
                                    activeScreen = screen
                                },
                                onLogout = {
                                    scope.launch {
                                        controller.signOut()
                                        AutoMotionUiSlots.userAvatarBitmap = null
                                        localAvatarBitmap = null
                                        onConsumePwResetOob()
                                        Toast.makeText(context, "Logged out of AutoMotion", Toast.LENGTH_SHORT).show()
                                        onLoggedOut()
                                    }
                                },
                            )
                        }

                        AccountScreen.PERSONAL_INFO -> {
                            AccountPersonalInfoScreen(
                                session = session,
                                avatarBitmap = localAvatarBitmap,
                                uploadingPhoto = uploadingPhoto,
                                onBack = { activeScreen = AccountScreen.HOME },
                                onOpenPhotoPicker = { photoSheetOpen = true },
                                onEditDetails = {
                                    editDisplayName = session.displayName
                                    editUsername = effectiveUsername(session)
                                    editProfileModalOpen = true
                                },
                                onCopyUid = {
                                    copyToClipboard(context, "AutoMotion User ID", session.uid)
                                    showToast("User ID copied")
                                },
                            )
                        }

                        AccountScreen.PASSWORD -> {
                            AccountPasswordScreen(
                                step = passwordStep,
                                email = session.email,
                                isEmailVerifiedReset = activeOobCode.isNotBlank(),
                                currentPw = currentPwInput,
                                currentPwVisible = currentPwVisible,
                                newPw = newPwInput,
                                newPwVisible = newPwVisible,
                                confirmPw = confirmPwInput,
                                confirmPwVisible = confirmPwVisible,
                                busy = passwordBusy,
                                errorText = passwordError,
                                vaultItems = remember(controller.keyRevision, activeScreen, showVaultCard) {
                                    controller.savedVaultCredentials()
                                },
                                showVaultCard = showVaultCard,
                                revealVaultEmail = revealVaultEmail,
                                onBack = {
                                    if (passwordStep == 2 && activeOobCode.isBlank()) {
                                        passwordStep = 1
                                        passwordError = ""
                                    } else {
                                        activeScreen = AccountScreen.HOME
                                    }
                                },
                                onCurrentPwChange = { currentPwInput = it; passwordError = "" },
                                onToggleCurrentPwVisible = { currentPwVisible = !currentPwVisible },
                                onNewPwChange = { newPwInput = it; passwordError = "" },
                                onToggleNewPwVisible = { newPwVisible = !newPwVisible },
                                onConfirmPwChange = { confirmPwInput = it; passwordError = "" },
                                onToggleConfirmPwVisible = { confirmPwVisible = !confirmPwVisible },
                                onOpenForgot = {
                                    forgotStatus = ""
                                    forgotModalOpen = true
                                },
                                onContinue = {
                                    if (currentPwInput.isBlank()) {
                                        passwordError = "Enter your current password to continue."
                                        return@AccountPasswordScreen
                                    }
                                    passwordBusy = true
                                    passwordError = ""
                                    scope.launch {
                                        val res = controller.verifyCurrentPassword(currentPwInput)
                                        passwordBusy = false
                                        res.onSuccess {
                                            passwordStep = 2
                                            newPwInput = ""
                                            confirmPwInput = ""
                                        }.onFailure { err ->
                                            passwordError = err.message ?: "Current password is incorrect."
                                        }
                                    }
                                },
                                onCancelStep2 = {
                                    activeOobCode = ""
                                    onConsumePwResetOob()
                                    passwordStep = 1
                                    newPwInput = ""
                                    confirmPwInput = ""
                                    passwordError = ""
                                },
                                onSaveStep2 = {
                                    val strengthErr = validateStrongPassword(newPwInput)
                                    if (strengthErr != null) {
                                        passwordError = strengthErr
                                        return@AccountPasswordScreen
                                    }
                                    if (newPwInput != confirmPwInput) {
                                        passwordError = "Passwords do not match."
                                        return@AccountPasswordScreen
                                    }
                                    passwordBusy = true
                                    passwordError = ""
                                    scope.launch {
                                        val res = if (activeOobCode.isNotBlank()) {
                                            controller.completeAccountSettingsOobReset(activeOobCode, newPwInput)
                                        } else {
                                            controller.changeAccountPassword(currentPwInput, newPwInput, saveToVault = true)
                                        }
                                        passwordBusy = false
                                        res.onSuccess { msg ->
                                            activeOobCode = ""
                                            onConsumePwResetOob()
                                            currentPwInput = ""
                                            newPwInput = ""
                                            confirmPwInput = ""
                                            passwordStep = 1
                                            showToast(msg)
                                        }.onFailure { err ->
                                            passwordError = err.message ?: "Could not update password."
                                        }
                                    }
                                },
                                onToggleVault = { showVaultCard = !showVaultCard },
                                onRevealVault = { em -> revealVaultEmail = if (revealVaultEmail == em) null else em },
                                onCopyVaultPw = { pw ->
                                    copyToClipboard(context, "AutoMotion Saved Password", pw)
                                    showToast("Saved password copied")
                                },
                                onDeleteVault = { em ->
                                    controller.deleteVaultCredential(em)
                                    showToast("Removed from Vault")
                                },
                            )
                        }

                        AccountScreen.CONNECTED_AGENTS -> {
                            AccountConnectedAgentsScreen(
                                localAgents = McpRuntime.localAgents,
                                cloudAgents = cloudAgents,
                                bridgeOnline = bridgeOnline,
                                agentsLoading = agentsLoading,
                                mcpStore = mcpStore,
                                session = session,
                                onBack = { activeScreen = AccountScreen.HOME },
                                onRefresh = { scope.launch { refreshAgentsList() } },
                                onCopyToken = { tok, label ->
                                    copyToClipboard(context, label, tok)
                                    showToast("$label copied")
                                },
                                onRotateLocalToken = {
                                    mcpStore.rotateLocalToken()
                                    showToast("Local Device Token rotated")
                                },
                                onRotateCloudToken = {
                                    scope.launch {
                                        controller.rotateAccountKey()
                                        showToast("Cloud MCP Token rotated")
                                    }
                                },
                                onOpenMcpConsole = onOpenMcpConsole,
                                onToggleAgentEnabled = { item, enableNow ->
                                    val nextMode = if (enableNow) ConnectedAgentRecord.MODE_FULL else ConnectedAgentRecord.MODE_PAUSED
                                    if (item.source == "Local") {
                                        McpServiceHost.setLocalAgentMode(context, item.agentId, nextMode)
                                        showToast(if (enableNow) "${item.clientName} enabled" else "${item.clientName} disabled")
                                    } else {
                                        scope.launch {
                                            controller.manageCloudAgent("set_mode", item.agentId, nextMode)
                                                .onSuccess { updated ->
                                                    cloudAgents = updated
                                                    showToast(if (enableNow) "${item.clientName} enabled" else "${item.clientName} disabled")
                                                }
                                                .onFailure { err -> showToast(err.message ?: "Action failed", true) }
                                        }
                                    }
                                },
                                onDeleteAgent = { item -> confirmDeleteAgent = item },
                            )
                        }

                        AccountScreen.API_KEYS -> {
                            val entries = remember(controller.keyRevision, activeScreen) {
                                buildList {
                                    AiProviderKind.entries.forEach { prov ->
                                        controller.host.credentials.activeSlots(prov).forEach { slot ->
                                            add(
                                                SavedApiKeyEntry(
                                                    provider = prov,
                                                    slot = slot,
                                                    label = controller.apiKeySlotLabel(prov, slot),
                                                    maskedSuffix = controller.host.credentials.maskedSuffix(prov, slot).orEmpty(),
                                                    enabled = controller.isApiKeySlotEnabled(prov, slot),
                                                ),
                                            )
                                        }
                                    }
                                }
                            }
                            AccountApiKeysScreen(
                                controller = controller,
                                session = session,
                                keys = entries,
                                onBack = { activeScreen = AccountScreen.HOME },
                                onToggleAutoDefault = { enableNow ->
                                    controller.setAccountDefault(enableNow)
                                    showToast(if (enableNow) "Auto-Default Cloud Key enabled" else "Auto-Default Cloud Key disabled")
                                },
                                onRotateAutoDefault = {
                                    scope.launch {
                                        controller.rotateAccountKey()
                                        showToast("Cloud token rotated")
                                    }
                                },
                                onToggleKeyEnabled = { entry, enableNow ->
                                    controller.setApiKeySlotEnabled(entry.provider, entry.slot, enableNow)
                                    showToast(if (enableNow) "${entry.label} enabled" else "${entry.label} disabled")
                                },
                                onRenameKey = { entry ->
                                    renameKeyTarget = entry
                                    renameKeyText = entry.label
                                },
                                onDeleteKey = { entry -> confirmDeleteKey = entry },
                                onOpenAddModal = {
                                    addKeyProvider = AiProviderKind.GEMINI
                                    addKeyLabel = ""
                                    addKeySecret = ""
                                    addKeyError = ""
                                    addKeyModalOpen = true
                                },
                                onOpenFullSettings = onOpenApiSettings,
                            )
                        }

                        AccountScreen.PERMISSION -> {
                            AccountPermissionScreen(
                                permTick = permTick,
                                onBack = { activeScreen = AccountScreen.HOME },
                                onAllowSinglePermission = { reqList ->
                                    multiPermLauncher.launch(reqList.toTypedArray())
                                },
                                onOpenAppNotifSettings = {
                                    openNotificationSettings(context)
                                },
                                onRequestBackgroundAllow = {
                                    requestBackgroundExecution(context)
                                    permTick++
                                },
                                onAllowAll = { missingPerms, needBg, needNotifSettings ->
                                    if (missingPerms.isNotEmpty()) {
                                        multiPermLauncher.launch(missingPerms.toTypedArray())
                                    }
                                    if (needBg) {
                                        requestBackgroundExecution(context)
                                    } else if (needNotifSettings && missingPerms.isEmpty()) {
                                        openNotificationSettings(context)
                                    }
                                    permTick++
                                    controller.permRevision++
                                },
                            )
                        }
                    }
                }

                if (toastMessage.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 20.dp, vertical = 22.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(HtmlCardElevated)
                            .border(
                                1.dp,
                                if (toastIsError) HtmlDanger.copy(alpha = 0.7f) else HtmlTeal.copy(alpha = 0.65f),
                                RoundedCornerShape(24.dp),
                            )
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Text(
                            toastMessage,
                            color = if (toastIsError) Color(0xFFFCA5A5) else HtmlText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }

    if (photoSheetOpen) {
        ModalSheetOverlay(onDismiss = { photoSheetOpen = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 380.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(HtmlCard)
                    .border(1.dp, HtmlBorder, RoundedCornerShape(20.dp))
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Profile Picture", color = HtmlText, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text("Choose how to set your AutoMotion profile picture", color = HtmlMuted, fontSize = 12.sp)
                Spacer(Modifier.height(2.dp))
                SheetOptionButton(
                    icon = AccountIconKind.CAMERA,
                    label = "Camera",
                    subtitle = "Take a new photo",
                    accent = HtmlTeal,
                ) {
                    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                    if (granted) {
                        launchCameraCapture()
                    } else {
                        cameraPermLauncher.launch(Manifest.permission.CAMERA)
                    }
                }
                SheetOptionButton(
                    icon = AccountIconKind.GALLERY,
                    label = "Gallery",
                    subtitle = "Pick from photos on device",
                    accent = HtmlOrange,
                ) {
                    photoSheetOpen = false
                    galleryLauncher.launch("image/*")
                }
                if (localAvatarBitmap != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(HtmlDanger.copy(alpha = 0.12f))
                            .border(1.dp, HtmlDanger.copy(alpha = 0.38f), RoundedCornerShape(12.dp))
                            .clickable(enabled = !uploadingPhoto) {
                                uploadingPhoto = true
                                photoSheetOpen = false
                                scope.launch {
                                    controller.updateAccountProfile(photoBase64 = "")
                                        .onSuccess {
                                            localAvatarBitmap = null
                                            AutoMotionUiSlots.userAvatarBitmap = null
                                            showToast("Profile photo removed")
                                        }
                                        .onFailure { err -> showToast(err.message ?: "Could not remove photo", true) }
                                    uploadingPhoto = false
                                }
                            }
                            .padding(vertical = 11.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("Remove Current Photo", color = HtmlDanger, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(HtmlBg)
                        .border(1.dp, HtmlBorder, RoundedCornerShape(12.dp))
                        .clickable { photoSheetOpen = false }
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Cancel", color = HtmlMuted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }

    val rawCrop = cropBitmap
    if (rawCrop != null) {
        val cropImg = remember(rawCrop) { rawCrop.asImageBitmap() }
        ModalSheetOverlay(onDismiss = { cropBitmap = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 390.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(HtmlCard)
                    .border(1.dp, HtmlBorder, RoundedCornerShape(20.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Crop & Adjust", color = HtmlText, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text("Drag to reposition or pinch / slide to zoom", color = HtmlMuted, fontSize = 12.sp)
                Box(
                    modifier = Modifier
                        .size(250.dp)
                        .align(Alignment.CenterHorizontally)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF0A0B0E))
                        .border(1.dp, HtmlBorder, RoundedCornerShape(16.dp))
                        .clipToBounds()
                        .onSizeChanged { sz -> cropViewportPx = minOf(sz.width, sz.height).toFloat() }
                        .pointerInput(rawCrop) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val nextZoom = (cropZoom * zoom).coerceIn(1f, 3f)
                                cropZoom = nextZoom
                                val vp = cropViewportPx.coerceAtLeast(1f)
                                val baseScale = maxOf(vp / rawCrop.width, vp / rawCrop.height)
                                val maxX = (((rawCrop.width * baseScale * nextZoom) - vp) / 2f).coerceAtLeast(0f)
                                val maxY = (((rawCrop.height * baseScale * nextZoom) - vp) / 2f).coerceAtLeast(0f)
                                cropOffsetX = (cropOffsetX + pan.x).coerceIn(-maxX, maxX)
                                cropOffsetY = (cropOffsetY + pan.y).coerceIn(-maxY, maxY)
                            }
                        }
                        .pointerInput(rawCrop) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                val vp = cropViewportPx.coerceAtLeast(1f)
                                val baseScale = maxOf(vp / rawCrop.width, vp / rawCrop.height)
                                val maxX = (((rawCrop.width * baseScale * cropZoom) - vp) / 2f).coerceAtLeast(0f)
                                val maxY = (((rawCrop.height * baseScale * cropZoom) - vp) / 2f).coerceAtLeast(0f)
                                cropOffsetX = (cropOffsetX + dragAmount.x).coerceIn(-maxX, maxX)
                                cropOffsetY = (cropOffsetY + dragAmount.y).coerceIn(-maxY, maxY)
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        bitmap = cropImg,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = cropZoom
                                scaleY = cropZoom
                                translationX = cropOffsetX
                                translationY = cropOffsetY
                            },
                    )
                    val cropRingColor = HtmlTeal
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen),
                    ) {
                        drawRect(color = Color.Black.copy(alpha = 0.52f))
                        val radius = minOf(size.width, size.height) * 0.48f
                        drawCircle(
                            color = Color.Transparent,
                            radius = radius,
                            center = center,
                            blendMode = BlendMode.Clear,
                        )
                        drawCircle(
                            color = cropRingColor,
                            radius = radius,
                            center = center,
                            style = Stroke(width = 2.dp.toPx()),
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Zoom", color = HtmlMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Slider(
                        value = cropZoom,
                        onValueChange = { z ->
                            cropZoom = z
                            val vp = cropViewportPx.coerceAtLeast(1f)
                            val baseScale = maxOf(vp / rawCrop.width, vp / rawCrop.height)
                            val maxX = (((rawCrop.width * baseScale * z) - vp) / 2f).coerceAtLeast(0f)
                            val maxY = (((rawCrop.height * baseScale * z) - vp) / 2f).coerceAtLeast(0f)
                            cropOffsetX = cropOffsetX.coerceIn(-maxX, maxX)
                            cropOffsetY = cropOffsetY.coerceIn(-maxY, maxY)
                        },
                        valueRange = 1f..3f,
                        modifier = Modifier.weight(1f),
                        colors = SliderDefaults.colors(
                            thumbColor = HtmlTeal,
                            activeTrackColor = HtmlTeal,
                            inactiveTrackColor = HtmlBorder,
                        ),
                    )
                    Text("${(cropZoom * 100).toInt()}%", color = HtmlTeal, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HtmlButton(
                        label = "Cancel",
                        primary = false,
                        modifier = Modifier.weight(1f),
                        enabled = !uploadingPhoto,
                    ) { cropBitmap = null }
                    HtmlButton(
                        label = if (uploadingPhoto) "Saving..." else "Apply Crop",
                        primary = true,
                        modifier = Modifier.weight(1f),
                        enabled = !uploadingPhoto,
                    ) {
                        uploadingPhoto = true
                        val vp = cropViewportPx.coerceAtLeast(250f)
                        val zoomSnapshot = cropZoom
                        val xSnapshot = cropOffsetX
                        val ySnapshot = cropOffsetY
                        scope.launch {
                            val resultPair = withContext(Dispatchers.Default) {
                                cropSquareToBase64(rawCrop, vp, zoomSnapshot, xSnapshot, ySnapshot)
                            }
                            if (resultPair == null) {
                                uploadingPhoto = false
                                showToast("Crop failed", true)
                                return@launch
                            }
                            val (croppedBmp, encodedBase64) = resultPair
                            val previewImg = croppedBmp.asImageBitmap()
                            localAvatarBitmap = previewImg
                            AutoMotionUiSlots.userAvatarBitmap = previewImg
                            cropBitmap = null
                            controller.updateAccountProfile(photoBase64 = encodedBase64)
                                .onSuccess { updated ->
                                    val synced = BrandStudioStore.decodeBase64ImageBitmap(updated.photoBase64) ?: previewImg
                                    localAvatarBitmap = synced
                                    AutoMotionUiSlots.userAvatarBitmap = synced
                                    showToast("Profile photo saved!")
                                }
                                .onFailure { err -> showToast(err.message ?: "Could not upload photo", true) }
                            uploadingPhoto = false
                        }
                    }
                }
            }
        }
    }

    if (editProfileModalOpen) {
        ModalSheetOverlay(onDismiss = { if (!savingProfile) editProfileModalOpen = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 390.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(HtmlCard)
                    .border(1.dp, HtmlBorder, RoundedCornerShape(20.dp))
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Edit Profile Details", color = HtmlText, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text("DISPLAY NAME", color = HtmlMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                HtmlTextField(
                    value = editDisplayName,
                    hint = "Your name",
                    onChange = { editDisplayName = it },
                )
                Text("USERNAME (@HANDLE)", color = HtmlMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                HtmlTextField(
                    value = editUsername,
                    hint = "username",
                    prefix = "@",
                    onChange = { raw ->
                        editUsername = raw.lowercase().replace(" ", "").filter { it.isLetterOrDigit() || it == '_' || it == '.' }.take(24)
                    },
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HtmlButton("Cancel", primary = false, modifier = Modifier.weight(1f), enabled = !savingProfile) {
                        editProfileModalOpen = false
                    }
                    HtmlButton(
                        if (savingProfile) "Saving..." else "Save",
                        primary = true,
                        modifier = Modifier.weight(1f),
                        enabled = !savingProfile,
                    ) {
                        val cleanName = editDisplayName.trim()
                        val cleanUser = editUsername.trim().trimStart('@')
                        if (cleanName.length < 2) {
                            showToast("Display name must be at least 2 characters", true)
                            return@HtmlButton
                        }
                        if (cleanUser.length < 3) {
                            showToast("Username must be at least 3 characters", true)
                            return@HtmlButton
                        }
                        savingProfile = true
                        scope.launch {
                            controller.updateAccountProfile(displayName = cleanName, username = cleanUser)
                                .onSuccess {
                                    editProfileModalOpen = false
                                    showToast("Profile details updated!")
                                }
                                .onFailure { err -> showToast(err.message ?: "Update failed", true) }
                            savingProfile = false
                        }
                    }
                }
            }
        }
    }

    if (forgotModalOpen) {
        ModalSheetOverlay(onDismiss = { if (!forgotSending) forgotModalOpen = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 390.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(HtmlCard)
                    .border(1.dp, HtmlBorder, RoundedCornerShape(20.dp))
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Reset Password", color = HtmlText, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "We'll send a verification link to your account email. Tapping Reset Password in the email brings you directly back to Step 2 inside AutoMotion while keeping you logged in.",
                    color = HtmlMuted,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(HtmlBg)
                        .border(1.dp, HtmlBorder, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Text(session.email, color = HtmlTeal, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
                if (forgotStatus.isNotBlank()) {
                    Text(forgotStatus, color = HtmlGreen, fontSize = 12.sp, lineHeight = 17.sp)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HtmlButton("Close", primary = false, modifier = Modifier.weight(1f), enabled = !forgotSending) {
                        forgotModalOpen = false
                    }
                    HtmlButton(
                        if (forgotSending) "Sending..." else "Send Reset Link",
                        primary = true,
                        modifier = Modifier.weight(1f),
                        enabled = !forgotSending,
                    ) {
                        forgotSending = true
                        forgotStatus = ""
                        scope.launch {
                            val res = controller.sendAccountSettingsResetLink()
                            forgotSending = false
                            res.onSuccess { msg ->
                                forgotStatus = msg
                                showToast("Reset link sent to ${session.email}")
                            }.onFailure { err ->
                                showToast(err.message ?: "Could not send reset email", true)
                            }
                        }
                    }
                }
            }
        }
    }

    if (addKeyModalOpen) {
        ModalSheetOverlay(onDismiss = { if (!addKeyBusy) addKeyModalOpen = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 400.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(HtmlCard)
                    .border(1.dp, HtmlBorder, RoundedCornerShape(20.dp))
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Add & Save API Key", color = HtmlText, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text("PROVIDER", color = HtmlMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AiProviderKind.entries.forEach { prov ->
                        val selected = addKeyProvider == prov
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) HtmlTeal.copy(alpha = 0.18f) else HtmlBg)
                                .border(1.dp, if (selected) HtmlTeal else HtmlBorder, RoundedCornerShape(10.dp))
                                .clickable(enabled = !addKeyBusy) { addKeyProvider = prov }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                prov.label,
                                color = if (selected) HtmlTeal else HtmlMuted,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }
                    }
                }
                Text("KEY NAME (OPTIONAL)", color = HtmlMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                HtmlTextField(value = addKeyLabel, hint = "e.g. API Key 1", onChange = { addKeyLabel = it })
                Text("API KEY SECRET", color = HtmlMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                HtmlTextField(value = addKeySecret, hint = "Paste API key here...", password = true, onChange = { addKeySecret = it; addKeyError = "" })
                if (addKeyError.isNotBlank()) {
                    Text(addKeyError, color = HtmlDanger, fontSize = 12.sp)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HtmlButton("Cancel", primary = false, modifier = Modifier.weight(1f), enabled = !addKeyBusy) {
                        addKeyModalOpen = false
                    }
                    HtmlButton(
                        if (addKeyBusy) "Testing..." else "Test & Save",
                        primary = true,
                        modifier = Modifier.weight(1f),
                        enabled = !addKeyBusy,
                    ) {
                        val freeSlot = (0 until AiModelsConfig.MAX_KEY_SLOTS).firstOrNull {
                            !controller.host.credentials.hasKeySlot(addKeyProvider, it)
                        } ?: 0
                        addKeyBusy = true
                        addKeyError = ""
                        scope.launch {
                            val res = controller.testAndSaveProviderKeySlot(
                                provider = addKeyProvider,
                                slot = freeSlot,
                                typedKey = addKeySecret,
                                customLabel = addKeyLabel.ifBlank { "${addKeyProvider.label} Key ${freeSlot + 1}" },
                            )
                            addKeyBusy = false
                            res.onSuccess { msg ->
                                addKeyModalOpen = false
                                showToast(msg)
                            }.onFailure { err ->
                                addKeyError = GeminiErrorMapper.fromThrowable(err)
                            }
                        }
                    }
                }
            }
        }
    }

    renameKeyTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameKeyTarget = null },
            containerColor = HtmlCard,
            titleContentColor = HtmlText,
            textContentColor = HtmlMuted,
            title = { Text("Rename API Key", fontWeight = FontWeight.SemiBold) },
            text = {
                HtmlTextField(
                    value = renameKeyText,
                    hint = "${target.provider.label} Key ${target.slot + 1}",
                    onChange = { renameKeyText = it },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        controller.renameApiKeySlot(target.provider, target.slot, renameKeyText)
                        renameKeyTarget = null
                        showToast("API key renamed")
                    },
                ) { Text("Save", color = HtmlTeal) }
            },
            dismissButton = {
                TextButton(onClick = { renameKeyTarget = null }) { Text("Cancel", color = HtmlMuted) }
            },
        )
    }

    confirmDeleteAgent?.let { target ->
        AlertDialog(
            onDismissRequest = { confirmDeleteAgent = null },
            containerColor = HtmlCard,
            titleContentColor = HtmlText,
            textContentColor = HtmlMuted,
            title = { Text("Delete Connected Agent?", fontWeight = FontWeight.SemiBold) },
            text = { Text("Permanently remove '${target.clientName}' from ${target.source} MCP access?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDeleteAgent = null
                        if (target.source == "Local") {
                            McpServiceHost.removeLocalAgent(context, target.agentId)
                            showToast("${target.clientName} deleted permanently")
                        } else {
                            scope.launch {
                                controller.manageCloudAgent("remove", target.agentId)
                                    .onSuccess { updated ->
                                        cloudAgents = updated
                                        showToast("${target.clientName} deleted permanently")
                                    }
                                    .onFailure { err -> showToast(err.message ?: "Delete failed", true) }
                            }
                        }
                    },
                ) { Text("Delete", color = HtmlDanger, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteAgent = null }) { Text("Cancel", color = HtmlMuted) }
            },
        )
    }

    confirmDeleteKey?.let { target ->
        AlertDialog(
            onDismissRequest = { confirmDeleteKey = null },
            containerColor = HtmlCard,
            titleContentColor = HtmlText,
            textContentColor = HtmlMuted,
            title = { Text("Delete API Key?", fontWeight = FontWeight.SemiBold) },
            text = { Text("Permanently delete '${target.label}' (${target.maskedSuffix}) from encrypted Keystore storage?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        controller.deleteApiKeySlot(target.provider, target.slot)
                        confirmDeleteKey = null
                        showToast("${target.label} deleted")
                    },
                ) { Text("Delete", color = HtmlDanger, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteKey = null }) { Text("Cancel", color = HtmlMuted) }
            },
        )
    }
}

@Composable
private fun AccountHomeScreen(
    session: AuthUserSession,
    avatarBitmap: ImageBitmap?,
    onClose: () -> Unit,
    onOpenScreen: (AccountScreen) -> Unit,
    onLogout: () -> Unit,
) {
    val handle = "@" + effectiveUsername(session)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
            CircularIconBtn(AccountIconKind.BACK) { onClose() }
        }
        Spacer(Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .size(104.dp)
                .clip(CircleShape)
                .background(HtmlCard)
                .border(3.dp, HtmlBorder, CircleShape)
                .clickable { onOpenScreen(AccountScreen.PERSONAL_INFO) },
            contentAlignment = Alignment.Center,
        ) {
            if (avatarBitmap != null) {
                Image(
                    bitmap = avatarBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(CircleShape),
                )
            } else {
                HtmlVectorIcon(AccountIconKind.PROFILE_SILHOUETTE, tint = HtmlText, size = 56.dp)
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            session.displayName.ifBlank { "AutoMotion User" },
            color = HtmlText,
            fontSize = 25.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            handle,
            color = HtmlMuted,
            fontSize = 14.sp,
            fontWeight = FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(22.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(HtmlCard)
                .border(1.dp, HtmlBorder, RoundedCornerShape(18.dp)),
        ) {
            HtmlMenuRow(
                icon = AccountIconKind.PERSON,
                accent = HtmlTeal,
                title = "Personal Information",
                subtitle = "Update details, @username & profile photo",
                onClick = { onOpenScreen(AccountScreen.PERSONAL_INFO) },
            )
            HtmlDivider()
            HtmlMenuRow(
                icon = AccountIconKind.LOCK,
                accent = HtmlOrange,
                title = "Password",
                subtitle = "Change your password & mobile vault",
                onClick = { onOpenScreen(AccountScreen.PASSWORD) },
            )
            HtmlDivider()
            HtmlMenuRow(
                icon = AccountIconKind.AGENT,
                accent = HtmlTeal,
                title = "Connected Agent",
                subtitle = "Manage AI agents & local/cloud MCP tokens",
                onClick = { onOpenScreen(AccountScreen.CONNECTED_AGENTS) },
            )
            HtmlDivider()
            HtmlMenuRow(
                icon = AccountIconKind.KEY,
                accent = HtmlTeal,
                title = "API KEY",
                subtitle = "Manage your saved API keys",
                onClick = { onOpenScreen(AccountScreen.API_KEYS) },
            )
            HtmlDivider()
            HtmlMenuRow(
                icon = AccountIconKind.PERMISSION,
                accent = HtmlOrange,
                title = "Permission",
                subtitle = "Manage media, audio, camera & background access",
                onClick = { onOpenScreen(AccountScreen.PERMISSION) },
            )
        }
        Spacer(Modifier.height(22.dp))
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .clickable { onLogout() }
                .padding(horizontal = 24.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HtmlVectorIcon(AccountIconKind.LOGOUT, tint = HtmlDanger, size = 18.dp)
            Text("Logout", color = HtmlDanger, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun AccountPersonalInfoScreen(
    session: AuthUserSession,
    avatarBitmap: ImageBitmap?,
    uploadingPhoto: Boolean,
    onBack: () -> Unit,
    onOpenPhotoPicker: () -> Unit,
    onEditDetails: () -> Unit,
    onCopyUid: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SubpageHeader(title = "Personal Information", onBack = onBack)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(HtmlCard)
                .border(1.dp, HtmlBorder, RoundedCornerShape(16.dp))
                .clickable(enabled = !uploadingPhoto) { onOpenPhotoPicker() }
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(80.dp)
                    .clip(RoundedCornerShape(19.dp))
                    .background(HtmlBg)
                    .border(2.dp, HtmlBorder, RoundedCornerShape(19.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (avatarBitmap != null) {
                    Image(
                        bitmap = avatarBitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(19.dp)),
                    )
                } else {
                    HtmlVectorIcon(AccountIconKind.PROFILE_SILHOUETTE, tint = HtmlText, size = 44.dp)
                }
                if (uploadingPhoto) {
                    Box(
                        modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(Modifier.size(22.dp), color = HtmlTeal, strokeWidth = 2.dp)
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Profile Picture", color = HtmlText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text("Tap photo to change", color = HtmlMuted, fontSize = 12.sp)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(HtmlCard)
                .border(1.dp, HtmlBorder, RoundedCornerShape(16.dp)),
        ) {
            DetailItemRow(
                label = "DISPLAY NAME",
                value = session.displayName.ifBlank { "AutoMotion User" },
                trailingIcon = AccountIconKind.EDIT,
                trailingTint = HtmlTeal,
                onTrailingClick = onEditDetails,
            )
            HtmlDivider()
            DetailItemRow(
                label = "USERNAME",
                value = "@" + effectiveUsername(session),
                trailingIcon = AccountIconKind.EDIT,
                trailingTint = HtmlTeal,
                onTrailingClick = onEditDetails,
            )
            HtmlDivider()
            DetailItemRow(
                label = "USER ID",
                value = session.uid,
                helper = "Cannot be edited",
                mono = true,
                trailingIcon = AccountIconKind.COPY,
                trailingTint = HtmlMuted,
                onTrailingClick = onCopyUid,
            )
            HtmlDivider()
            DetailItemRow(
                label = "EMAIL ADDRESS",
                value = session.email,
                helper = "Cannot be edited",
            )
        }
    }
}

@Composable
private fun AccountPasswordScreen(
    step: Int,
    email: String,
    isEmailVerifiedReset: Boolean,
    currentPw: String,
    currentPwVisible: Boolean,
    newPw: String,
    newPwVisible: Boolean,
    confirmPw: String,
    confirmPwVisible: Boolean,
    busy: Boolean,
    errorText: String,
    vaultItems: List<SavedAccountCredential>,
    showVaultCard: Boolean,
    revealVaultEmail: String?,
    onBack: () -> Unit,
    onCurrentPwChange: (String) -> Unit,
    onToggleCurrentPwVisible: () -> Unit,
    onNewPwChange: (String) -> Unit,
    onToggleNewPwVisible: () -> Unit,
    onConfirmPwChange: (String) -> Unit,
    onToggleConfirmPwVisible: () -> Unit,
    onOpenForgot: () -> Unit,
    onContinue: () -> Unit,
    onCancelStep2: () -> Unit,
    onSaveStep2: () -> Unit,
    onToggleVault: () -> Unit,
    onRevealVault: (String) -> Unit,
    onCopyVaultPw: (String) -> Unit,
    onDeleteVault: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SubpageHeader(title = "Password", onBack = onBack)

        if (step == 1) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(HtmlCard)
                    .border(1.dp, HtmlBorder, RoundedCornerShape(16.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("CURRENT PASSWORD", color = HtmlMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.7.sp)
                HtmlTextField(
                    value = currentPw,
                    hint = "Enter current password",
                    password = !currentPwVisible,
                    trailingIcon = if (currentPwVisible) AccountIconKind.EYE_CLOSED else AccountIconKind.EYE_OPEN,
                    onTrailingClick = onToggleCurrentPwVisible,
                    onChange = onCurrentPwChange,
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Text(
                        "Forgot password?",
                        color = HtmlTeal,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = !busy) { onOpenForgot() }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                    )
                }
                if (errorText.isNotBlank()) {
                    Text(errorText, color = HtmlDanger, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
                HtmlButton(
                    label = if (busy) "Verifying..." else "Continue",
                    primary = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onContinue,
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(HtmlCard)
                    .border(1.dp, HtmlBorder, RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggleVault() },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Mobile Password Vault", color = HtmlText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Auto-synced with server (${vaultItems.size} saved)",
                            color = HtmlMuted,
                            fontSize = 11.sp,
                        )
                    }
                    Text(
                        if (showVaultCard) "Hide" else "Show",
                        color = HtmlTeal,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                AnimatedVisibility(visible = showVaultCard) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (vaultItems.isEmpty()) {
                            Text(
                                "Passwords saved when updating in AutoMotion appear here encrypted in Android Keystore.",
                                color = HtmlMuted,
                                fontSize = 11.sp,
                            )
                        } else {
                            vaultItems.forEach { cred ->
                                val revealed = revealVaultEmail == cred.email
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(HtmlBg)
                                        .border(1.dp, HtmlBorder, RoundedCornerShape(12.dp))
                                        .padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(cred.email, color = HtmlText, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                    Text(
                                        if (revealed) cred.password else "••••••••••••",
                                        color = HtmlMuted,
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace,
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        MiniActionPill(if (revealed) "Hide" else "View", HtmlTeal) { onRevealVault(cred.email) }
                                        MiniActionPill("Copy", HtmlTeal) { onCopyVaultPw(cred.password) }
                                        MiniActionPill("Delete", HtmlDanger) { onDeleteVault(cred.email) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            if (isEmailVerifiedReset) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(HtmlTeal.copy(alpha = 0.14f))
                        .border(1.dp, HtmlTeal.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Text(
                        "Email reset link verified for $email. Create your new password below.",
                        color = HtmlTeal,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(HtmlCard)
                    .border(1.dp, HtmlBorder, RoundedCornerShape(16.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("NEW PASSWORD", color = HtmlMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.7.sp)
                HtmlTextField(
                    value = newPw,
                    hint = "Min 8 chars (letters + numbers + symbols)",
                    password = !newPwVisible,
                    trailingIcon = if (newPwVisible) AccountIconKind.EYE_CLOSED else AccountIconKind.EYE_OPEN,
                    onTrailingClick = onToggleNewPwVisible,
                    onChange = onNewPwChange,
                )
                Text("CONFIRM NEW PASSWORD", color = HtmlMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.7.sp)
                HtmlTextField(
                    value = confirmPw,
                    hint = "Confirm new password",
                    password = !confirmPwVisible,
                    trailingIcon = if (confirmPwVisible) AccountIconKind.EYE_CLOSED else AccountIconKind.EYE_OPEN,
                    onTrailingClick = onToggleConfirmPwVisible,
                    onChange = onConfirmPwChange,
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(HtmlBg)
                        .border(1.dp, HtmlBorder, RoundedCornerShape(10.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    PasswordRuleCheck("At least 8 characters", newPw.length >= 8)
                    PasswordRuleCheck("Includes letters (A–Z / a–z)", newPw.any { it.isLetter() })
                    PasswordRuleCheck("Includes numbers (0–9)", newPw.any { it.isDigit() })
                    PasswordRuleCheck("Includes symbols (!@#$%...)", newPw.any { !it.isLetterOrDigit() })
                }
                if (errorText.isNotBlank()) {
                    Text(errorText, color = HtmlDanger, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HtmlButton(
                        label = "Cancel",
                        primary = false,
                        modifier = Modifier.weight(1f),
                        enabled = !busy,
                        onClick = onCancelStep2,
                    )
                    HtmlButton(
                        label = if (busy) "Updating..." else "Save",
                        primary = true,
                        modifier = Modifier.weight(1f),
                        enabled = !busy,
                        onClick = onSaveStep2,
                    )
                }
            }
        }
    }
}

@Composable
private fun AccountConnectedAgentsScreen(
    localAgents: List<ConnectedAgentRecord>,
    cloudAgents: List<CloudConnectedAgent>,
    bridgeOnline: Boolean,
    agentsLoading: Boolean,
    mcpStore: McpConfigStore,
    session: AuthUserSession,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onCopyToken: (String, String) -> Unit,
    onRotateLocalToken: () -> Unit,
    onRotateCloudToken: () -> Unit,
    onOpenMcpConsole: () -> Unit,
    onToggleAgentEnabled: (UnifiedMcpAgentItem, Boolean) -> Unit,
    onDeleteAgent: (UnifiedMcpAgentItem) -> Unit,
) {
    var expandedAgentKey by remember { mutableStateOf<String?>(null) }
    var showTokens by remember { mutableStateOf(false) }

    val unifiedAgents = remember(localAgents, cloudAgents) {
        val localItems = localAgents.map { a ->
            UnifiedMcpAgentItem(
                agentId = a.agentId,
                source = "Local",
                clientName = a.clientName,
                clientVersion = a.clientVersion,
                protocolVersion = a.protocolVersion,
                transport = a.transport,
                remoteIp = a.remoteIp,
                accessMode = a.accessMode,
                status = a.status,
                requestsCount = a.requestsCount,
                lastTool = a.lastTool,
                connectedAtMs = a.connectedAtMs,
                lastSeenMs = a.lastSeenMs,
                liveSse = a.liveSse,
            )
        }
        val cloudItems = cloudAgents.map { a ->
            UnifiedMcpAgentItem(
                agentId = a.agentId,
                source = "Cloud",
                clientName = a.clientName,
                clientVersion = a.clientVersion,
                protocolVersion = a.protocolVersion,
                transport = a.transport,
                remoteIp = "",
                accessMode = a.accessMode,
                status = a.status,
                requestsCount = a.requestsCount,
                lastTool = a.lastTool,
                connectedAtMs = a.connectedAtMs,
                lastSeenMs = a.lastSeenMs,
                liveSse = a.liveSse,
            )
        }
        (localItems + cloudItems).sortedByDescending { maxOf(it.lastSeenMs, it.connectedAtMs) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SubpageHeader(
            title = "Connected Agent",
            onBack = onBack,
            trailingAction = {
                CircularIconBtn(AccountIconKind.REFRESH, tint = HtmlTeal) { onRefresh() }
            },
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(HtmlCard)
                .border(1.dp, HtmlBorder, RoundedCornerShape(14.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showTokens = !showTokens },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("MCP Tokens & Bridge", color = HtmlText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (bridgeOnline) "Cloud Bridge Online • ${unifiedAgents.size} agent(s)" else "Local MCP • ${unifiedAgents.size} agent(s)",
                        color = if (bridgeOnline) HtmlGreen else HtmlMuted,
                        fontSize = 11.sp,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    MiniActionPill("MCP Console", HtmlTeal) { onOpenMcpConsole() }
                    HtmlVectorIcon(
                        if (showTokens) AccountIconKind.CHEVRON_UP else AccountIconKind.CHEVRON_DOWN,
                        tint = HtmlMuted,
                        size = 16.dp,
                    )
                }
            }
            AnimatedVisibility(visible = showTokens) {
                val localTok = remember(showTokens) { mcpStore.getOrCreateLocalToken() }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(HtmlBg)
                            .border(1.dp, HtmlBorder, RoundedCornerShape(10.dp))
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Local Device Token", color = HtmlMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Text(maskSecretToken(localTok), color = HtmlText, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            MiniActionPill("Copy", HtmlTeal) { onCopyToken(localTok, "Local Token") }
                            MiniActionPill("Rotate", HtmlOrange) { onRotateLocalToken() }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(HtmlBg)
                            .border(1.dp, HtmlBorder, RoundedCornerShape(10.dp))
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Cloud MCP Token", color = HtmlMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Text(session.apiKeyPrefix.ifBlank { "Active Cloud Token" }, color = HtmlText, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                        }
                        MiniActionPill("Rotate", HtmlOrange) { onRotateCloudToken() }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(HtmlCard)
                .border(1.dp, HtmlBorder, RoundedCornerShape(16.dp)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(HtmlCardElevated)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("AGENT", color = HtmlMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1.35f))
                Text("CONNECTED", color = HtmlMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1.05f))
                Text("STATUS", color = HtmlMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(72.dp))
                Spacer(Modifier.width(24.dp))
            }
            HtmlDivider()

            if (agentsLoading && unifiedAgents.isEmpty()) {
                Box(Modifier.fillMaxWidth().padding(22.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(22.dp), color = HtmlTeal, strokeWidth = 2.dp)
                }
            } else if (unifiedAgents.isEmpty()) {
                Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                    Text(
                        "No AI agents connected yet. Copy your MCP URL & token from MCP Console to connect Claude, Cursor, or custom agents.",
                        color = HtmlMuted,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                unifiedAgents.forEachIndexed { idx, item ->
                    if (idx > 0) HtmlDivider()
                    val rowKey = "${item.source}_${item.agentId}"
                    val isExpanded = expandedAgentKey == rowKey
                    val isDisabled = item.accessMode == ConnectedAgentRecord.MODE_PAUSED || item.accessMode == ConnectedAgentRecord.MODE_REVOKED
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { expandedAgentKey = if (isExpanded) null else rowKey }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1.35f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    item.clientName,
                                    color = HtmlText,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    item.source,
                                    color = if (item.source == "Local") HtmlTeal else HtmlOrange,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Text(
                                formatCompactDateTime(item.connectedAtMs.takeIf { it > 0L } ?: item.lastSeenMs),
                                color = HtmlMuted,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1.05f),
                            )
                            Box(modifier = Modifier.width(72.dp)) {
                                StatusBadge(
                                    label = if (isDisabled) "Disabled" else "Active",
                                    color = if (isDisabled) HtmlAmber else HtmlGreen,
                                )
                            }
                            HtmlVectorIcon(
                                if (isExpanded) AccountIconKind.CHEVRON_UP else AccountIconKind.CHEVRON_DOWN,
                                tint = HtmlTeal,
                                size = 16.dp,
                            )
                        }

                        AnimatedVisibility(visible = isExpanded) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 10.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(HtmlBg)
                                    .border(1.dp, HtmlBorder, RoundedCornerShape(12.dp))
                                    .padding(11.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    DetailMetaChip("Connected At", formatFullDateTime(item.connectedAtMs.takeIf { it > 0L } ?: item.lastSeenMs), Modifier.weight(1f))
                                    DetailMetaChip("Last Activity", formatFullDateTime(item.lastSeenMs), Modifier.weight(1f))
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    DetailMetaChip("Transport", "${item.transport} • ${item.protocolVersion}", Modifier.weight(1f))
                                    DetailMetaChip("Requests / Tool", "${item.requestsCount} • ${item.lastTool.ifBlank { "Idle" }}", Modifier.weight(1f))
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (isDisabled) {
                                        HtmlButton(
                                            label = "Enable",
                                            primary = true,
                                            modifier = Modifier.weight(1f),
                                        ) { onToggleAgentEnabled(item, true) }
                                    } else {
                                        HtmlButton(
                                            label = "Disable",
                                            amber = true,
                                            modifier = Modifier.weight(1f),
                                        ) { onToggleAgentEnabled(item, false) }
                                    }
                                    HtmlButton(
                                        label = "Delete",
                                        danger = true,
                                        modifier = Modifier.weight(1f),
                                    ) { onDeleteAgent(item) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountApiKeysScreen(
    controller: AiAssistantController,
    session: AuthUserSession,
    keys: List<SavedApiKeyEntry>,
    onBack: () -> Unit,
    onToggleAutoDefault: (Boolean) -> Unit,
    onRotateAutoDefault: () -> Unit,
    onToggleKeyEnabled: (SavedApiKeyEntry, Boolean) -> Unit,
    onRenameKey: (SavedApiKeyEntry) -> Unit,
    onDeleteKey: (SavedApiKeyEntry) -> Unit,
    onOpenAddModal: () -> Unit,
    onOpenFullSettings: () -> Unit,
) {
    var expandedKeyId by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SubpageHeader(
            title = "API KEY",
            onBack = onBack,
            trailingAction = {
                MiniActionPill("+ Add Key", HtmlTeal) { onOpenAddModal() }
            },
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(HtmlCard)
                .border(1.dp, HtmlBorder, RoundedCornerShape(16.dp)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(HtmlCardElevated)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("KEY NAME", color = HtmlMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1.3f))
                Text("KEY", color = HtmlMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(0.95f))
                Text("STATUS", color = HtmlMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(72.dp))
                Spacer(Modifier.width(24.dp))
            }
            HtmlDivider()

            val cloudExpanded = expandedKeyId == "cloud_auto_default"
            val cloudEnabled = controller.useAccountDefault
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expandedKeyId = if (cloudExpanded) null else "cloud_auto_default" }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1.3f)) {
                        Text("Account Auto-Default", color = HtmlText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("AutoMotion Cloud", color = HtmlTeal, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Text(
                        session.apiKeyPrefix.ifBlank { "am_live_••" },
                        color = HtmlMuted,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        modifier = Modifier.weight(0.95f),
                    )
                    Box(Modifier.width(72.dp)) {
                        StatusBadge(if (cloudEnabled) "Active" else "Disabled", if (cloudEnabled) HtmlGreen else HtmlAmber)
                    }
                    HtmlVectorIcon(
                        if (cloudExpanded) AccountIconKind.CHEVRON_UP else AccountIconKind.CHEVRON_DOWN,
                        tint = HtmlTeal,
                        size = 16.dp,
                    )
                }
                AnimatedVisibility(visible = cloudExpanded) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(HtmlBg)
                            .border(1.dp, HtmlBorder, RoundedCornerShape(12.dp))
                            .padding(11.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            "Quota used today: ${session.dailyUsed} / ${session.dailyLimit}",
                            color = HtmlMuted,
                            fontSize = 11.sp,
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (cloudEnabled) {
                                HtmlButton("Disable", amber = true, modifier = Modifier.weight(1f)) {
                                    onToggleAutoDefault(false)
                                }
                            } else {
                                HtmlButton("Enable", primary = true, modifier = Modifier.weight(1f)) {
                                    onToggleAutoDefault(true)
                                }
                            }
                            HtmlButton("Rotate", primary = false, modifier = Modifier.weight(1f)) {
                                onRotateAutoDefault()
                            }
                        }
                    }
                }
            }

            if (keys.isEmpty()) {
                HtmlDivider()
                Box(Modifier.fillMaxWidth().padding(18.dp), contentAlignment = Alignment.Center) {
                    Text(
                        "No personal provider API keys saved yet. Tap '+ Add Key' above to add Gemini, GPT, Claude or Custom keys.",
                        color = HtmlMuted,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                keys.forEach { entry ->
                    HtmlDivider()
                    val rowId = "${entry.provider.id}_${entry.slot}"
                    val isExpanded = expandedKeyId == rowId
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { expandedKeyId = if (isExpanded) null else rowId }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1.3f)) {
                                Text(entry.label, color = HtmlText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${entry.provider.label} • Slot ${entry.slot + 1}", color = HtmlOrange, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Text(
                                entry.maskedSuffix.ifBlank { "••••saved" },
                                color = HtmlMuted,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                modifier = Modifier.weight(0.95f),
                            )
                            Box(Modifier.width(72.dp)) {
                                StatusBadge(if (entry.enabled) "Active" else "Disabled", if (entry.enabled) HtmlGreen else HtmlAmber)
                            }
                            HtmlVectorIcon(
                                if (isExpanded) AccountIconKind.CHEVRON_UP else AccountIconKind.CHEVRON_DOWN,
                                tint = HtmlTeal,
                                size = 16.dp,
                            )
                        }
                        AnimatedVisibility(visible = isExpanded) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 10.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(HtmlBg)
                                    .border(1.dp, HtmlBorder, RoundedCornerShape(12.dp))
                                    .padding(11.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("Encrypted in Android Keystore", color = HtmlMuted, fontSize = 11.sp)
                                    MiniActionPill("Rename", HtmlTeal) { onRenameKey(entry) }
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (entry.enabled) {
                                        HtmlButton("Disable", amber = true, modifier = Modifier.weight(1f)) {
                                            onToggleKeyEnabled(entry, false)
                                        }
                                    } else {
                                        HtmlButton("Enable", primary = true, modifier = Modifier.weight(1f)) {
                                            onToggleKeyEnabled(entry, true)
                                        }
                                    }
                                    HtmlButton("Delete", danger = true, modifier = Modifier.weight(1f)) {
                                        onDeleteKey(entry)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        HtmlButton(
            label = "Open Full AI & Model Settings",
            primary = false,
            modifier = Modifier.fillMaxWidth(),
            onClick = onOpenFullSettings,
        )
    }
}

@Composable
private fun AccountPermissionScreen(
    permTick: Int,
    onBack: () -> Unit,
    onAllowSinglePermission: (List<String>) -> Unit,
    onOpenAppNotifSettings: () -> Unit,
    onRequestBackgroundAllow: () -> Unit,
    onAllowAll: (missingRuntimePerms: List<String>, needBackground: Boolean, needNotifSettings: Boolean) -> Unit,
) {
    val context = LocalContext.current
    val micOk = remember(permTick) { hasMicPerm(context) }
    val camOk = remember(permTick) { hasCameraPerm(context) }
    val notifOk = remember(permTick) { hasNotifPerm(context) }
    val mediaOk = remember(permTick) { hasMediaPerm(context) }
    val bgOk = remember(permTick) { isIgnoringBatteryOpts(context) }

    val missingRuntime = remember(permTick) {
        buildList {
            if (!micOk) add(Manifest.permission.RECORD_AUDIO)
            if (!camOk) add(Manifest.permission.CAMERA)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notifOk) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
            if (!mediaOk) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    add(Manifest.permission.READ_MEDIA_IMAGES)
                    add(Manifest.permission.READ_MEDIA_VIDEO)
                    add(Manifest.permission.READ_MEDIA_AUDIO)
                } else {
                    add(Manifest.permission.READ_EXTERNAL_STORAGE)
                }
            }
        }
    }

    val allAllowed = micOk && camOk && notifOk && mediaOk && bgOk

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SubpageHeader(title = "Permission", onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(HtmlCard)
                .border(1.dp, HtmlBorder, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("App, Media & Background Access", color = HtmlText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(
                "Allow permissions individually or tap below to grant microphone, camera, media, notifications and background execution.",
                color = HtmlMuted,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
            if (allAllowed) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(HtmlGreen.copy(alpha = 0.14f))
                        .border(1.dp, HtmlGreen.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("All Permissions Allowed", color = HtmlGreen, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            } else {
                HtmlButton(
                    label = "Allow All Permissions",
                    primary = true,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    val needNotifSettings = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU && !notifOk
                    onAllowAll(missingRuntime, !bgOk, needNotifSettings)
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(HtmlCard)
                .border(1.dp, HtmlBorder, RoundedCornerShape(16.dp)),
        ) {
            PermissionAllowRow(
                title = "Microphone",
                subtitle = "Voice chat & audio commands",
                allowed = micOk,
                onAllow = { onAllowSinglePermission(listOf(Manifest.permission.RECORD_AUDIO)) },
            )
            HtmlDivider()
            PermissionAllowRow(
                title = "Camera",
                subtitle = "Capture profile photo & camera input",
                allowed = camOk,
                onAllow = { onAllowSinglePermission(listOf(Manifest.permission.CAMERA)) },
            )
            HtmlDivider()
            PermissionAllowRow(
                title = "Media & Audio Files",
                subtitle = "Access photos, videos & audio files",
                allowed = mediaOk,
                onAllow = {
                    val mediaPerms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        listOf(
                            Manifest.permission.READ_MEDIA_IMAGES,
                            Manifest.permission.READ_MEDIA_VIDEO,
                            Manifest.permission.READ_MEDIA_AUDIO,
                        )
                    } else {
                        listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
                    }
                    onAllowSinglePermission(mediaPerms)
                },
            )
            HtmlDivider()
            PermissionAllowRow(
                title = "Notifications",
                subtitle = "AI alerts & background service status",
                allowed = notifOk,
                onAllow = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        onAllowSinglePermission(listOf(Manifest.permission.POST_NOTIFICATIONS))
                    } else {
                        onOpenAppNotifSettings()
                    }
                },
            )
            HtmlDivider()
            PermissionAllowRow(
                title = "Run in Background",
                subtitle = "Allow uninterrupted background AI & MCP execution",
                allowed = bgOk,
                onAllow = onRequestBackgroundAllow,
            )
        }
    }
}

@Composable
private fun PermissionAllowRow(
    title: String,
    subtitle: String,
    allowed: Boolean,
    onAllow: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = HtmlText, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = HtmlMuted, fontSize = 11.sp)
        }
        if (allowed) {
            StatusBadge("Allowed", HtmlGreen)
        } else {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(HtmlTeal)
                    .clickable { onAllow() }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            ) {
                Text("Allow", color = HtmlOnTeal, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun SubpageHeader(
    title: String,
    onBack: () -> Unit,
    trailingAction: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CircularIconBtn(AccountIconKind.BACK) { onBack() }
        Text(
            title,
            color = HtmlText,
            fontSize = 19.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        trailingAction?.invoke()
    }
}

@Composable
private fun CircularIconBtn(
    kind: AccountIconKind,
    tint: Color = HtmlText,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(HtmlCard)
            .border(1.dp, HtmlBorder, CircleShape)
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        HtmlVectorIcon(kind, tint = tint, size = 18.dp)
    }
}

@Composable
private fun HtmlMenuRow(
    icon: AccountIconKind,
    accent: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            HtmlVectorIcon(icon, tint = accent, size = 18.dp)
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = HtmlText, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = HtmlMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        HtmlVectorIcon(AccountIconKind.CHEVRON_RIGHT, tint = HtmlMuted, size = 16.dp)
    }
}

@Composable
private fun DetailItemRow(
    label: String,
    value: String,
    helper: String = "",
    mono: Boolean = false,
    trailingIcon: AccountIconKind? = null,
    trailingTint: Color = HtmlMuted,
    onTrailingClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, color = HtmlMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.7.sp)
            Text(
                value,
                color = HtmlText,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (helper.isNotBlank()) {
                Text(helper, color = HtmlMuted.copy(alpha = 0.75f), fontSize = 11.sp)
            }
        }
        if (trailingIcon != null && onTrailingClick != null) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(HtmlBg)
                    .border(1.dp, HtmlBorder, CircleShape)
                    .clickable { onTrailingClick() },
                contentAlignment = Alignment.Center,
            ) {
                HtmlVectorIcon(trailingIcon, tint = trailingTint, size = 16.dp)
            }
        }
    }
}

@Composable
private fun HtmlDivider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(HtmlBorder))
}

@Composable
private fun PasswordRuleCheck(label: String, satisfied: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            if (satisfied) "✓" else "•",
            color = if (satisfied) HtmlGreen else HtmlMuted,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            label,
            color = if (satisfied) HtmlGreen else HtmlMuted,
            fontSize = 11.sp,
            fontWeight = if (satisfied) FontWeight.Medium else FontWeight.Normal,
        )
    }
}

@Composable
private fun StatusBadge(label: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(color.copy(alpha = 0.16f))
            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(label, color = color, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun MiniActionPill(label: String, color: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(color.copy(alpha = 0.15f))
            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Text(label, color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun DetailMetaChip(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, color = HtmlMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Text(value, color = HtmlText, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun HtmlButton(
    label: String,
    primary: Boolean = false,
    amber: Boolean = false,
    danger: Boolean = false,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val bg = when {
        danger -> HtmlDanger.copy(alpha = 0.18f)
        amber -> HtmlAmber.copy(alpha = 0.18f)
        primary -> HtmlTeal
        else -> HtmlBg
    }
    val border = when {
        danger -> HtmlDanger.copy(alpha = 0.55f)
        amber -> HtmlAmber.copy(alpha = 0.55f)
        primary -> HtmlTeal
        else -> HtmlBorder
    }
    val textColor = when {
        danger -> HtmlDanger
        amber -> HtmlAmber
        primary -> HtmlOnTeal
        else -> HtmlText
    }
    Box(
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (enabled) bg else HtmlBorder)
            .border(1.dp, border, RoundedCornerShape(12.dp))
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = textColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun HtmlTextField(
    value: String,
    hint: String,
    password: Boolean = false,
    prefix: String = "",
    trailingIcon: AccountIconKind? = null,
    onTrailingClick: (() -> Unit)? = null,
    onChange: (String) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(HtmlBg)
            .border(1.dp, HtmlBorder, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (prefix.isNotBlank()) {
            Text(prefix, color = HtmlTeal, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(hint, color = HtmlMuted.copy(alpha = 0.65f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(color = HtmlText, fontSize = 14.sp),
                cursorBrush = SolidColor(HtmlTeal),
                visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (password) KeyboardType.Password else KeyboardType.Text,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (trailingIcon != null && onTrailingClick != null) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable { onTrailingClick() }
                    .padding(4.dp),
            ) {
                HtmlVectorIcon(trailingIcon, tint = HtmlMuted, size = 18.dp)
            }
        }
    }
}

@Composable
private fun SheetOptionButton(
    icon: AccountIconKind,
    label: String,
    subtitle: String,
    accent: Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(HtmlBg)
            .border(1.dp, HtmlBorder, RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            HtmlVectorIcon(icon, tint = accent, size = 20.dp)
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, color = HtmlText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = HtmlMuted, fontSize = 11.sp)
        }
        HtmlVectorIcon(AccountIconKind.CHEVRON_RIGHT, tint = HtmlMuted, size = 16.dp)
    }
}

@Composable
private fun ModalSheetOverlay(
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.68f))
                .clickable(onClick = onDismiss)
                .padding(horizontal = 18.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(modifier = Modifier.clickable(enabled = false) {}) {
                content()
            }
        }
    }
}

@Composable
private fun HtmlVectorIcon(
    kind: AccountIconKind,
    tint: Color,
    size: Dp,
) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = Stroke(width = w * 0.085f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (kind) {
            AccountIconKind.BACK -> {
                val p = Path().apply {
                    moveTo(w * 0.62f, h * 0.22f)
                    lineTo(w * 0.34f, h * 0.50f)
                    lineTo(w * 0.62f, h * 0.78f)
                }
                drawPath(p, color = tint, style = stroke)
            }
            AccountIconKind.CHEVRON_RIGHT -> {
                val p = Path().apply {
                    moveTo(w * 0.38f, h * 0.24f)
                    lineTo(w * 0.66f, h * 0.50f)
                    lineTo(w * 0.38f, h * 0.76f)
                }
                drawPath(p, color = tint, style = stroke)
            }
            AccountIconKind.CHEVRON_DOWN -> {
                val p = Path().apply {
                    moveTo(w * 0.24f, h * 0.38f)
                    lineTo(w * 0.50f, h * 0.64f)
                    lineTo(w * 0.76f, h * 0.38f)
                }
                drawPath(p, color = tint, style = stroke)
            }
            AccountIconKind.CHEVRON_UP -> {
                val p = Path().apply {
                    moveTo(w * 0.24f, h * 0.62f)
                    lineTo(w * 0.50f, h * 0.36f)
                    lineTo(w * 0.76f, h * 0.62f)
                }
                drawPath(p, color = tint, style = stroke)
            }
            AccountIconKind.PROFILE_SILHOUETTE, AccountIconKind.PERSON -> {
                drawCircle(color = tint, radius = w * 0.19f, center = Offset(w * 0.50f, h * 0.33f), style = stroke)
                val arc = Path().apply {
                    moveTo(w * 0.18f, h * 0.84f)
                    cubicTo(w * 0.18f, h * 0.60f, w * 0.82f, h * 0.60f, w * 0.82f, h * 0.84f)
                }
                drawPath(arc, color = tint, style = stroke)
            }
            AccountIconKind.LOCK -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.20f, h * 0.44f),
                    size = Size(w * 0.60f, h * 0.42f),
                    cornerRadius = CornerRadius(w * 0.10f, w * 0.10f),
                    style = stroke,
                )
                drawArc(
                    color = tint,
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(w * 0.31f, h * 0.16f),
                    size = Size(w * 0.38f, h * 0.54f),
                    style = stroke,
                )
            }
            AccountIconKind.AGENT -> {
                drawCircle(color = tint, radius = w * 0.14f, center = Offset(w * 0.50f, h * 0.32f), style = stroke)
                drawCircle(color = tint, radius = w * 0.12f, center = Offset(w * 0.24f, h * 0.72f), style = stroke)
                drawCircle(color = tint, radius = w * 0.12f, center = Offset(w * 0.76f, h * 0.72f), style = stroke)
                drawLine(color = tint, start = Offset(w * 0.42f, h * 0.44f), end = Offset(w * 0.30f, h * 0.61f), strokeWidth = stroke.width)
                drawLine(color = tint, start = Offset(w * 0.58f, h * 0.44f), end = Offset(w * 0.70f, h * 0.61f), strokeWidth = stroke.width)
            }
            AccountIconKind.KEY -> {
                drawCircle(color = tint, radius = w * 0.20f, center = Offset(w * 0.34f, h * 0.52f), style = stroke)
                drawLine(color = tint, start = Offset(w * 0.52f, h * 0.52f), end = Offset(w * 0.86f, h * 0.52f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(color = tint, start = Offset(w * 0.70f, h * 0.52f), end = Offset(w * 0.70f, h * 0.69f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(color = tint, start = Offset(w * 0.82f, h * 0.52f), end = Offset(w * 0.82f, h * 0.66f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            }
            AccountIconKind.PERMISSION -> {
                val p = Path().apply {
                    moveTo(w * 0.50f, h * 0.14f)
                    lineTo(w * 0.82f, h * 0.26f)
                    lineTo(w * 0.82f, h * 0.52f)
                    cubicTo(w * 0.82f, h * 0.72f, w * 0.66f, h * 0.84f, w * 0.50f, h * 0.90f)
                    cubicTo(w * 0.34f, h * 0.84f, w * 0.18f, h * 0.72f, w * 0.18f, h * 0.52f)
                    lineTo(w * 0.18f, h * 0.26f)
                    close()
                }
                drawPath(p, color = tint, style = stroke)
                val check = Path().apply {
                    moveTo(w * 0.36f, h * 0.52f)
                    lineTo(w * 0.46f, h * 0.62f)
                    lineTo(w * 0.66f, h * 0.40f)
                }
                drawPath(check, color = tint, style = stroke)
            }
            AccountIconKind.LOGOUT -> {
                val door = Path().apply {
                    moveTo(w * 0.48f, h * 0.18f)
                    lineTo(w * 0.22f, h * 0.18f)
                    lineTo(w * 0.22f, h * 0.82f)
                    lineTo(w * 0.48f, h * 0.82f)
                }
                drawPath(door, color = tint, style = stroke)
                drawLine(color = tint, start = Offset(w * 0.44f, h * 0.50f), end = Offset(w * 0.84f, h * 0.50f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                val arrow = Path().apply {
                    moveTo(w * 0.68f, h * 0.34f)
                    lineTo(w * 0.84f, h * 0.50f)
                    lineTo(w * 0.68f, h * 0.66f)
                }
                drawPath(arrow, color = tint, style = stroke)
            }
            AccountIconKind.EDIT -> {
                val p = Path().apply {
                    moveTo(w * 0.20f, h * 0.80f)
                    lineTo(w * 0.26f, h * 0.56f)
                    lineTo(w * 0.68f, h * 0.14f)
                    lineTo(w * 0.86f, h * 0.32f)
                    lineTo(w * 0.44f, h * 0.74f)
                    close()
                }
                drawPath(p, color = tint, style = stroke)
            }
            AccountIconKind.COPY -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.34f, h * 0.32f),
                    size = Size(w * 0.48f, h * 0.52f),
                    cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
                    style = stroke,
                )
                val back = Path().apply {
                    moveTo(w * 0.22f, h * 0.66f)
                    lineTo(w * 0.18f, h * 0.22f)
                    lineTo(w * 0.62f, h * 0.22f)
                }
                drawPath(back, color = tint, style = stroke)
            }
            AccountIconKind.EYE_OPEN, AccountIconKind.EYE_CLOSED -> {
                val eye = Path().apply {
                    moveTo(w * 0.14f, h * 0.50f)
                    cubicTo(w * 0.30f, h * 0.22f, w * 0.70f, h * 0.22f, w * 0.86f, h * 0.50f)
                    cubicTo(w * 0.70f, h * 0.78f, w * 0.30f, h * 0.78f, w * 0.14f, h * 0.50f)
                }
                drawPath(eye, color = tint, style = stroke)
                drawCircle(color = tint, radius = w * 0.12f, center = Offset(w * 0.50f, h * 0.50f), style = stroke)
                if (kind == AccountIconKind.EYE_CLOSED) {
                    drawLine(color = tint, start = Offset(w * 0.20f, h * 0.80f), end = Offset(w * 0.80f, h * 0.20f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                }
            }
            AccountIconKind.CAMERA -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.14f, h * 0.30f),
                    size = Size(w * 0.72f, h * 0.50f),
                    cornerRadius = CornerRadius(w * 0.10f, w * 0.10f),
                    style = stroke,
                )
                drawCircle(color = tint, radius = w * 0.15f, center = Offset(w * 0.50f, h * 0.55f), style = stroke)
            }
            AccountIconKind.GALLERY -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.16f, h * 0.20f),
                    size = Size(w * 0.68f, h * 0.60f),
                    cornerRadius = CornerRadius(w * 0.10f, w * 0.10f),
                    style = stroke,
                )
                drawCircle(color = tint, radius = w * 0.08f, center = Offset(w * 0.36f, h * 0.40f))
                val hill = Path().apply {
                    moveTo(w * 0.22f, h * 0.74f)
                    lineTo(w * 0.44f, h * 0.52f)
                    lineTo(w * 0.60f, h * 0.66f)
                    lineTo(w * 0.78f, h * 0.48f)
                }
                drawPath(hill, color = tint, style = stroke)
            }
            AccountIconKind.REFRESH -> {
                drawArc(
                    color = tint,
                    startAngle = 35f,
                    sweepAngle = 290f,
                    useCenter = false,
                    topLeft = Offset(w * 0.18f, h * 0.18f),
                    size = Size(w * 0.64f, h * 0.64f),
                    style = stroke,
                )
            }
        }
    }
}

private fun effectiveUsername(session: AuthUserSession): String {
    val clean = session.username.trim().trimStart('@')
    if (clean.isNotEmpty()) return clean
    return session.email.substringBefore('@').lowercase().replace(Regex("[^a-z0-9_.]"), "").ifBlank { "user" }
}

private fun validateStrongPassword(password: String): String? {
    if (password.length < 8) return "Password must be at least 8 characters."
    if (password.none { it.isLetter() }) return "Password must include at least one letter (A–Z / a–z)."
    if (password.none { it.isDigit() }) return "Password must include at least one number (0–9)."
    if (password.none { !it.isLetterOrDigit() }) return "Password must include at least one symbol (e.g. !@#\$%)."
    return null
}

private fun maskSecretToken(raw: String): String {
    if (raw.length <= 12) return "••••••••"
    return "${raw.take(9)}••••${raw.takeLast(5)}"
}

private fun formatCompactDateTime(ms: Long): String {
    if (ms <= 0L) return "Unknown"
    return SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date(ms))
}

private fun formatFullDateTime(ms: Long): String {
    if (ms <= 0L) return "Just connected"
    return SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(ms))
}

private fun hasMicPerm(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

private fun hasCameraPerm(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

private fun hasNotifPerm(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
    return context.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() ?: true
}

private fun hasMediaPerm(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val img = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
        val vid = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED
        val aud = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_AUDIO) == PackageManager.PERMISSION_GRANTED
        return img && vid && aud
    }
    return ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
}

private fun isIgnoringBatteryOpts(context: Context): Boolean {
    val pm = context.getSystemService(PowerManager::class.java) ?: return true
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}

private fun openNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

private fun requestBackgroundExecution(context: Context) {
    val pkg = context.packageName
    val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
        data = Uri.parse("package:$pkg")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val opened = runCatching {
        context.startActivity(direct)
        true
    }.getOrDefault(false)
    if (!opened) {
        val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(fallback) }
    }
}

private fun decodeOrientedBitmap(context: Context, uri: Uri, maxDim: Int): Bitmap? {
    val cr = context.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    var sample = 1
    var w = bounds.outWidth
    var h = bounds.outHeight
    while (maxOf(w / sample, h / sample) > maxDim * 2) {
        sample *= 2
    }
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    val raw = cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null

    val rotation = runCatching {
        cr.openInputStream(uri)?.use { input ->
            when (ExifInterface(input).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } ?: 0f
    }.getOrDefault(0f)

    val rotated = if (rotation != 0f) {
        val m = Matrix().apply { postRotate(rotation) }
        val r = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
        if (r != raw) raw.recycle()
        r
    } else raw

    val maxSide = maxOf(rotated.width, rotated.height)
    if (maxSide <= maxDim) return rotated
    val ratio = maxDim.toFloat() / maxSide.toFloat()
    val scaled = Bitmap.createScaledBitmap(
        rotated,
        (rotated.width * ratio).toInt().coerceAtLeast(1),
        (rotated.height * ratio).toInt().coerceAtLeast(1),
        true,
    )
    if (scaled != rotated) rotated.recycle()
    return scaled
}

private fun cropSquareToBase64(
    src: Bitmap,
    viewportPx: Float,
    zoom: Float,
    offsetX: Float,
    offsetY: Float,
): Pair<Bitmap, String>? {
    return runCatching {
        val baseScale = maxOf(viewportPx / src.width, viewportPx / src.height)
        val totalScale = baseScale * zoom
        val visibleSize = (viewportPx / totalScale).coerceIn(16f, min(src.width, src.height).toFloat())
        val centerX = (src.width / 2f) - (offsetX / totalScale)
        val centerY = (src.height / 2f) - (offsetY / totalScale)
        val left = (centerX - visibleSize / 2f).coerceIn(0f, (src.width - visibleSize).coerceAtLeast(0f))
        val top = (centerY - visibleSize / 2f).coerceIn(0f, (src.height - visibleSize).coerceAtLeast(0f))
        val right = (left + visibleSize).coerceAtMost(src.width.toFloat())
        val bottom = (top + visibleSize).coerceAtMost(src.height.toFloat())

        val outSize = 256
        val outBmp = Bitmap.createBitmap(outSize, outSize, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(outBmp)
        val srcRect = Rect(left.toInt(), top.toInt(), right.toInt().coerceAtLeast(left.toInt() + 1), bottom.toInt().coerceAtLeast(top.toInt() + 1))
        val dstRect = Rect(0, 0, outSize, outSize)
        canvas.drawBitmap(src, srcRect, dstRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))

        var quality = 86
        var encoded = ""
        while (quality >= 55) {
            val baos = ByteArrayOutputStream()
            outBmp.compress(Bitmap.CompressFormat.JPEG, quality, baos)
            val bytes = baos.toByteArray()
            if (bytes.size <= 90_000 || quality == 55) {
                encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
                break
            }
            quality -= 10
        }
        outBmp to encoded
    }.getOrNull()
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(ClipboardManager::class.java) ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

