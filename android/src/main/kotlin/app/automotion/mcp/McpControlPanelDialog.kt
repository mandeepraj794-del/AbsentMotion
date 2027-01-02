package app.automotion.mcp

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import app.automotion.BuildConfig
import app.automotion.aiassistant.AiAssistantController
import app.automotion.aiassistant.BackVectorIcon
import app.automotion.ui.theme.Am
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun McpSettingsEntryCard(
    controller: AiAssistantController,
    onOpen: () -> Unit,
) {
    val rt = McpRuntime.snapshot
    val accent = Color(0xFF06B6D4)
    val runningText = when {
        rt.localRunning && rt.bridgeOnline -> "Local :${rt.boundPort} + Cloud Bridge LIVE"
        rt.localRunning -> "Local HTTP+SSE active on :${rt.boundPort}"
        rt.bridgeOnline -> "Cloud Phone Bridge LIVE"
        else -> "Connect Antigravity, Claude, Cursor & agents • PDF Docs inside"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Am.Card)
            .border(1.dp, accent.copy(alpha = 0.48f), RoundedCornerShape(18.dp))
            .clickable(onClick = onOpen)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("MCP Server & Docs", color = Am.HomeInk, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                if (controller.session?.isServerVerifiedAdmin == true) {
                    McpBadge("USER + ADMIN", Color(0xFFA78BFA))
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(runningText, color = accent, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        McpBadge(if (rt.localRunning || rt.bridgeOnline) "LIVE" else "MCP DOCS", if (rt.localRunning || rt.bridgeOnline) Color(0xFF10B981) else accent)
    }
}

@Composable
fun McpControlPanelDialog(
    controller: AiAssistantController,
    initialTab: Int = 0,
    onOpenAccountSettings: () -> Unit = {},
    onClose: () -> Unit,
) {
    val context = controller.host.appContext
    val scope = rememberCoroutineScope()
    val configStore = remember { McpConfigStore(context) }
    val runtime = McpRuntime.snapshot

    var activeTab by remember { mutableIntStateOf(initialTab.coerceIn(0, 2)) }
    var localEnabled by remember { mutableStateOf(configStore.localEnabled) }
    var lanExposed by remember { mutableStateOf(configStore.lanExposed) }
    var remoteBridgeEnabled by remember { mutableStateOf(configStore.remoteBridgeEnabled) }
    var portInput by remember { mutableStateOf(configStore.port.toString()) }
    var localToken by remember { mutableStateOf(configStore.getOrCreateLocalToken()) }
    var customLocalTokenInput by remember { mutableStateOf("") }
    var showLocalToken by remember { mutableStateOf(false) }
    var showCloudToken by remember { mutableStateOf(false) }
    var clientTab by remember { mutableStateOf("antigravity") }
    var toolQuery by remember { mutableStateOf("") }
    var openFullscreenPdf by remember { mutableStateOf(false) }

    val cloudToken = remember(controller.keyRevision, controller.session, controller.useAccountDefault) {
        configStore.effectiveCloudToken(
            session = controller.session,
            proxyApiKey = controller.authStore.proxyApiKey(),
            idToken = controller.authStore.idToken(),
        )
    }

    val engine = remember(controller.session, controller.selectedProvider) {
        McpServiceHost.engine ?: AutoMotionMcpEngine(controller, configStore)
    }
    val allTools = remember(controller.session, controller.keyRevision) {
        engine.catalog(includeAdmin = controller.session?.isServerVerifiedAdmin == true)
    }
    val filteredTools = remember(allTools, toolQuery) {
        val q = toolQuery.trim().lowercase()
        if (q.isEmpty()) allTools else allTools.filter { it.name.contains(q) || it.description.lowercase().contains(q) }
    }

    val localEndpoint = remember(lanExposed, runtime.lanIp, portInput) {
        if (lanExposed) configStore.lanMcpUrl() else configStore.loopbackMcpUrl()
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
                    Text("MCP Server & Official Docs", color = Am.HomeInk, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(
                        "${allTools.size} tools • Spec ${McpConfigStore.MCP_PROTOCOL_LATEST} & ${McpConfigStore.MCP_PROTOCOL_LEGACY}",
                        color = Color(0xFF06B6D4),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF06B6D4).copy(alpha = 0.16f))
                        .border(1.dp, Color(0xFF06B6D4).copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                        .clickable {
                            scope.launch {
                                val res = withContext(Dispatchers.IO) { shareBundledMcpPdf(context) }
                                res.onFailure {
                                    Toast.makeText(context, it.message ?: "Unable to share PDF.", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                ) {
                    Text("Share PDF", color = Color(0xFF06B6D4), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Am.HomeLine.copy(alpha = 0.5f)))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Am.Card.copy(alpha = 0.72f))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                QuickLiveChip(
                    label = if (runtime.localRunning) "LOCAL :${runtime.boundPort}" else "LOCAL OFF",
                    active = runtime.localRunning,
                    onClick = {
                        localEnabled = !localEnabled
                        configStore.localEnabled = localEnabled
                        McpServiceHost.sync(context)
                    },
                )
                QuickLiveChip(
                    label = if (runtime.bridgeOnline) "BRIDGE LIVE" else if (remoteBridgeEnabled) "BRIDGE SYNC" else "BRIDGE OFF",
                    active = remoteBridgeEnabled,
                    onClick = {
                        remoteBridgeEnabled = !remoteBridgeEnabled
                        configStore.remoteBridgeEnabled = remoteBridgeEnabled
                        McpServiceHost.sync(context)
                    },
                )
                Spacer(Modifier.weight(1f))
                QuickActionPill("Copy URL") { copyMcpText(context, "MCP URL", localEndpoint) }
                QuickActionPill("PDF Full") { openFullscreenPdf = true }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Am.HomeLine.copy(alpha = 0.45f)))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                McpTabButton("MCP Docs (PDF)", activeTab == 0, Modifier.weight(1f)) { activeTab = 0 }
                McpTabButton("Server & Bridge", activeTab == 1, Modifier.weight(1f)) { activeTab = 1 }
                McpTabButton("Agents & Tools", activeTab == 2, Modifier.weight(1f)) { activeTab = 2 }
            }

            when (activeTab) {
                0 -> McpDocsPdfTab(
                    context = context,
                    configStore = configStore,
                    localEndpoint = localEndpoint,
                    localToken = localToken,
                    cloudToken = cloudToken,
                    onOpenFullscreen = { openFullscreenPdf = true },
                    onSharePdf = {
                        scope.launch {
                            withContext(Dispatchers.IO) { shareBundledMcpPdf(context) }.onFailure {
                                Toast.makeText(context, it.message ?: "Unable to share PDF.", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                )
                1 -> McpServerControlTab(
                    context = context,
                    controller = controller,
                    configStore = configStore,
                    runtime = runtime,
                    localEnabled = localEnabled,
                    lanExposed = lanExposed,
                    remoteBridgeEnabled = remoteBridgeEnabled,
                    portInput = portInput,
                    localToken = localToken,
                    customLocalTokenInput = customLocalTokenInput,
                    cloudToken = cloudToken,
                    showLocalToken = showLocalToken,
                    showCloudToken = showCloudToken,
                    onToggleLocal = { v ->
                        localEnabled = v
                        configStore.localEnabled = v
                        McpServiceHost.sync(context)
                    },
                    onToggleLan = { v ->
                        lanExposed = v
                        configStore.lanExposed = v
                        McpServiceHost.sync(context)
                    },
                    onToggleBridge = { v ->
                        remoteBridgeEnabled = v
                        configStore.remoteBridgeEnabled = v
                        McpServiceHost.sync(context)
                    },
                    onPortChange = { raw -> if (raw.all { it.isDigit() } && raw.length <= 5) portInput = raw },
                    onApplyPort = {
                        val p = portInput.toIntOrNull()?.coerceIn(1024, 65535)
                        if (p != null) {
                            portInput = p.toString()
                            configStore.port = p
                            McpServiceHost.sync(context)
                            Toast.makeText(context, "MCP Port updated to $p", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Enter port between 1024 and 65535", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onToggleShowLocalTok = { showLocalToken = !showLocalToken },
                    onRotateLocalTok = {
                        localToken = configStore.rotateLocalToken()
                        customLocalTokenInput = ""
                        Toast.makeText(context, "Local MCP token rotated.", Toast.LENGTH_SHORT).show()
                    },
                    onCustomLocalTokenChange = { customLocalTokenInput = it },
                    onApplyCustomLocalToken = {
                        configStore.setCustomLocalToken(customLocalTokenInput)
                            .onSuccess { saved ->
                                localToken = saved
                                customLocalTokenInput = ""
                                Toast.makeText(context, "Custom Local Device Token applied.", Toast.LENGTH_SHORT).show()
                            }
                            .onFailure { err ->
                                Toast.makeText(context, err.message ?: "Invalid token.", Toast.LENGTH_SHORT).show()
                            }
                    },
                    onToggleShowCloudTok = { showCloudToken = !showCloudToken },
                    onOpenAccountSettings = if (controller.session?.isServerVerifiedAdmin == true) null else onOpenAccountSettings,
                    onRunSelfTest = {
                        if (!localEnabled) {
                            localEnabled = true
                            configStore.localEnabled = true
                            McpServiceHost.sync(context)
                        }
                        McpRuntime.selfTesting = true
                        McpRuntime.lastSelfTestReport = "Testing local & cloud MCP..."
                        scope.launch {
                            val res = withContext(Dispatchers.IO) {
                                LocalMcpHttpServer.runSelfTest(
                                    port = configStore.port,
                                    localToken = localToken,
                                    cloudUrl = configStore.cloudMcpUrl(),
                                    cloudToken = cloudToken.ifBlank { null },
                                )
                            }
                            McpRuntime.selfTesting = false
                            McpRuntime.lastSelfTestReport = res.getOrElse { "Self-test failed: ${it.message}" }
                        }
                    },
                )
                2 -> McpAgentsToolsTab(
                    context = context,
                    configStore = configStore,
                    cloudToken = cloudToken,
                    clientTab = clientTab,
                    toolQuery = toolQuery,
                    filteredTools = filteredTools,
                    onSelectClient = { clientTab = it },
                    onQueryChange = { toolQuery = it },
                )
            }
        }
    }

    if (openFullscreenPdf) {
        McpFullscreenPdfDialog { openFullscreenPdf = false }
    }
}

@Composable
private fun McpDocsPdfTab(
    context: Context,
    configStore: McpConfigStore,
    localEndpoint: String,
    localToken: String,
    cloudToken: String,
    onOpenFullscreen: () -> Unit,
    onSharePdf: () -> Unit,
) {
    var pages by remember { mutableStateOf<List<ImageBitmap>>(emptyList()) }
    var loadError by remember { mutableStateOf<String?>(null) }
    val holder = remember { arrayOfNulls<Any>(2) }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { (holder[0] as? PdfRenderer)?.close() }
            runCatching { (holder[1] as? ParcelFileDescriptor)?.close() }
        }
    }

    LaunchedEffect(Unit) {
        val rendered = withContext(Dispatchers.IO) {
            runCatching { renderBundledMcpPdf(context, holder) }
        }
        rendered.onSuccess { pages = it }
            .onFailure { loadError = it.message ?: "Unable to render MCP PDF." }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        McpSectionCard("ENDPOINTS, PROTOCOLS & SHA-256 QUICK COPY") {
            CopyableMetaLine(context, "Cloud Streamable MCP (${McpConfigStore.MCP_PROTOCOL_LATEST})", configStore.cloudMcpUrl())
            CopyableMetaLine(context, "Cloud Legacy SSE (${McpConfigStore.MCP_PROTOCOL_LEGACY})", configStore.cloudSseUrl())
            CopyableMetaLine(context, "Local Device MCP (${McpConfigStore.MCP_PROTOCOL_LATEST})", localEndpoint)
            CopyableMetaLine(context, "Local Device Token", localToken, maskValue = true)
            if (cloudToken.isNotBlank()) {
                CopyableMetaLine(context, "Cloud Bearer Token", cloudToken, maskValue = true)
            }
            CopyableMetaLine(context, "APK Signing Cert SHA-256", McpConfigStore.RELEASE_CERT_SHA256)
            CopyableMetaLine(context, "HTTPS TLS SPKI Pin SHA-256", McpConfigStore.TLS_SPKI_PINS.first())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Box(Modifier.weight(1f)) {
                    McpActionBtn("Zoom Fullscreen PDF", primary = true, onClick = onOpenFullscreen)
                }
                Box(Modifier.weight(1f)) {
                    McpActionBtn("Save / Share PDF", primary = false, onClick = onSharePdf)
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text("OFFICIAL MCP DOCUMENTATION (OFFLINE PDF)", color = Color(0xFF06B6D4), fontSize = 11.sp, fontWeight = FontWeight.Bold)
            if (pages.isNotEmpty()) {
                Text("${pages.size} pages", color = Am.HomeDim, fontSize = 11.sp)
            }
        }

        when {
            loadError != null -> {
                McpSectionCard("PDF PREVIEW NOTICE") {
                    Text(loadError.orEmpty(), color = Color(0xFFEF4444), fontSize = 12.sp)
                }
            }
            pages.isEmpty() -> {
                Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(color = Color(0xFF06B6D4), modifier = Modifier.size(28.dp))
                        Text("Loading MCP Documentation PDF...", color = Am.HomeDim, fontSize = 12.sp)
                    }
                }
            }
            else -> {
                pages.forEachIndexed { idx, bmp ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White)
                            .border(1.dp, Am.HomeLine.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                            .clickable(onClick = onOpenFullscreen),
                    ) {
                        Image(
                            bitmap = bmp,
                            contentDescription = "MCP Documentation Page ${idx + 1}",
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun McpServerControlTab(
    context: Context,
    controller: AiAssistantController,
    configStore: McpConfigStore,
    runtime: McpRuntimeSnapshot,
    localEnabled: Boolean,
    lanExposed: Boolean,
    remoteBridgeEnabled: Boolean,
    portInput: String,
    localToken: String,
    customLocalTokenInput: String,
    cloudToken: String,
    showLocalToken: Boolean,
    showCloudToken: Boolean,
    onToggleLocal: (Boolean) -> Unit,
    onToggleLan: (Boolean) -> Unit,
    onToggleBridge: (Boolean) -> Unit,
    onPortChange: (String) -> Unit,
    onApplyPort: () -> Unit,
    onToggleShowLocalTok: () -> Unit,
    onRotateLocalTok: () -> Unit,
    onCustomLocalTokenChange: (String) -> Unit,
    onApplyCustomLocalToken: () -> Unit,
    onToggleShowCloudTok: () -> Unit,
    onOpenAccountSettings: (() -> Unit)?,
    onRunSelfTest: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        McpSectionCard("ON-DEVICE EMBEDDED MCP SERVER") {
            McpSwitchRow(
                title = "Enable Local MCP Server",
                subtitle = if (runtime.localRunning) "Listening on ${runtime.boundHost}:${runtime.boundPort} • SSE clients: ${runtime.activeSseClients}" else "Starts lightweight HTTP+SSE server on device",
                checked = localEnabled,
                onCheckedChange = onToggleLocal,
            )
            McpSwitchRow(
                title = "Allow Wi-Fi LAN Access (0.0.0.0)",
                subtitle = if (lanExposed && runtime.lanIp.isNotBlank()) "LAN: http://${runtime.lanIp}:${configStore.port}/mcp" else "Off = safe loopback 127.0.0.1 only",
                checked = lanExposed,
                onCheckedChange = onToggleLan,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) {
                    McpInput(value = portInput, hint = "8765", numeric = true, onChange = onPortChange)
                }
                McpActionBtn("Apply Port", primary = false, onClick = onApplyPort)
            }
            Text("Local Bearer Token (AES-GCM Keystore)", color = Am.HomeDim, fontSize = 11.sp)
            Text(
                if (showLocalToken) localToken else "${localToken.take(12)}••••••••••••",
                color = Am.HomeInk,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Box(Modifier.weight(1f)) { McpActionBtn("Copy Token", primary = true) { copyMcpText(context, "Local MCP Token", localToken) } }
                Box(Modifier.weight(1f)) { McpActionBtn(if (showLocalToken) "Hide" else "Reveal", primary = false, onClick = onToggleShowLocalTok) }
                Box(Modifier.weight(1f)) { McpActionBtn("Rotate", primary = false, onClick = onRotateLocalTok) }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) {
                    McpInput(
                        value = customLocalTokenInput,
                        hint = "Custom token (12-128 chars)",
                        numeric = false,
                        onChange = onCustomLocalTokenChange,
                    )
                }
                Box(Modifier.width(124.dp)) {
                    McpActionBtn("Save Custom", primary = false, onClick = onApplyCustomLocalToken)
                }
            }
            if (onOpenAccountSettings != null) {
                McpActionBtn(
                    label = "Account Settings & Connected AI Agents (${McpRuntime.localAgents.size} local)",
                    primary = false,
                    onClick = onOpenAccountSettings,
                )
            }
        }

        McpSectionCard("CLOUD REMOTE MCP & PHONE RELAY BRIDGE") {
            val signedIn = controller.isSignedIn
            McpSwitchRow(
                title = "Enable Live Phone Bridge",
                subtitle = when {
                    !signedIn -> "Sign in on Login screen to connect Cloud Phone Bridge"
                    runtime.bridgeOnline -> "Connected cleanly (${runtime.bridgeStatus})"
                    else -> runtime.bridgeStatus
                },
                checked = remoteBridgeEnabled,
                onCheckedChange = onToggleBridge,
            )
            CopyableMetaLine(context, "Remote Streamable HTTP", configStore.cloudMcpUrl())
            CopyableMetaLine(context, "Remote Legacy SSE", configStore.cloudSseUrl())
            if (cloudToken.isNotBlank()) {
                Text(
                    if (controller.session?.isServerVerifiedAdmin == true) "Active Admin Bearer Token (JWT)" else "Active Cloud Account Token",
                    color = Am.HomeDim,
                    fontSize = 11.sp,
                )
                Text(
                    if (showCloudToken) cloudToken else "${cloudToken.take(14)}••••••••••••${cloudToken.takeLast(6)}",
                    color = Am.HomeInk,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Box(Modifier.weight(1f)) { McpActionBtn("Copy Cloud Token", primary = true) { copyMcpText(context, "Cloud MCP Token", cloudToken) } }
                    Box(Modifier.weight(1f)) { McpActionBtn(if (showCloudToken) "Hide" else "Reveal", primary = false, onClick = onToggleShowCloudTok) }
                }
            }
        }

        McpSectionCard("LIVE SELF-TEST & TELEMETRY") {
            Text(
                "Tools served: ${runtime.requestsServed}" +
                    if (runtime.lastToolName.isNotBlank()) " • Last: ${runtime.lastToolName} (${runtime.lastToolTime})" else "",
                color = Am.HomeInk,
                fontSize = 12.sp,
            )
            if (runtime.lastError.isNotBlank()) {
                Text(runtime.lastError, color = Color(0xFFEF4444), fontSize = 11.sp)
            }
            McpActionBtn(
                label = if (McpRuntime.selfTesting) "Running MCP Handshake Test..." else "Run Live Self-Test (HTTP 200 + 202 + Tools)",
                primary = true,
                enabled = !McpRuntime.selfTesting,
                onClick = onRunSelfTest,
            )
            if (McpRuntime.lastSelfTestReport.isNotBlank()) {
                Text(
                    McpRuntime.lastSelfTestReport,
                    color = if (McpRuntime.lastSelfTestReport.contains("failed", ignoreCase = true)) Color(0xFFEF4444) else Color(0xFF10B981),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun McpAgentsToolsTab(
    context: Context,
    configStore: McpConfigStore,
    cloudToken: String,
    clientTab: String,
    toolQuery: String,
    filteredTools: List<McpToolCatalogItem>,
    onSelectClient: (String) -> Unit,
    onQueryChange: (String) -> Unit,
) {
    val snippet = remember(clientTab, cloudToken, configStore.lanExposed, configStore.port) {
        configStore.buildClientConfigJson(clientTab, cloudToken)
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        McpSectionCard("READY-TO-CONNECT AGENT SNIPPETS") {
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                McpClientChip("Antigravity / Cursor", clientTab == "antigravity") { onSelectClient("antigravity") }
                McpClientChip("Claude Desktop", clientTab == "claude") { onSelectClient("claude") }
                McpClientChip("cURL Verify", clientTab == "curl") { onSelectClient("curl") }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF0B1020))
                    .border(1.dp, Am.HomeLine.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    .padding(10.dp),
            ) {
                Text(
                    snippet,
                    color = Color(0xFFE2E8F0),
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    lineHeight = 14.sp,
                )
            }
            McpActionBtn("Copy Agent Config", primary = true) {
                copyMcpText(context, "MCP Agent Config", snippet)
            }
        }

        McpSectionCard("LIVE MCP TOOLS (${filteredTools.size})") {
            McpInput(value = toolQuery, hint = "Search tools (e.g. project, text, admin)...", numeric = false, onChange = onQueryChange)
            filteredTools.forEachIndexed { idx, tool ->
                if (idx > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Am.HomeLine.copy(alpha = 0.3f)))
                Column(modifier = Modifier.padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(tool.name, color = Am.HomeInk, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                        if (tool.isAdminOnly) McpBadge("ADMIN", Color(0xFFA78BFA))
                        if (tool.requiresConfirm) McpBadge("confirm=true", Color(0xFFF59E0B))
                    }
                    Text(tool.description, color = Am.HomeDim, fontSize = 11.sp, lineHeight = 15.sp)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
fun McpFullscreenPdfDialog(onClose: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var pages by remember { mutableStateOf<List<ImageBitmap>>(emptyList()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    val holder = remember { arrayOfNulls<Any>(2) }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { (holder[0] as? PdfRenderer)?.close() }
            runCatching { (holder[1] as? ParcelFileDescriptor)?.close() }
        }
    }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { runCatching { renderBundledMcpPdf(context, holder) } }
            .onSuccess { pages = it }
            .onFailure { errorMsg = it.message ?: "Unable to open MCP PDF." }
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
                modifier = Modifier.fillMaxWidth().background(Am.Card).padding(horizontal = 14.dp, vertical = 10.dp),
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
                    Text("MCP Documentation PDF", color = Am.HomeInk, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text("Offline Guide • Pinch or double-tap to zoom", color = Color(0xFF06B6D4), fontSize = 11.sp)
                }
                QuickActionPill("Share") {
                    scope.launch {
                        withContext(Dispatchers.IO) { shareBundledMcpPdf(context) }.onFailure {
                            Toast.makeText(context, it.message ?: "Share failed.", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Am.HomeLine.copy(alpha = 0.5f)))

            when {
                errorMsg != null -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(errorMsg.orEmpty(), color = Color(0xFFEF4444), fontSize = 13.sp)
                }
                pages.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color(0xFF06B6D4))
                }
                else -> Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clipToBounds()
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onDoubleTap = {
                                    if (scale > 1.05f) {
                                        scale = 1f; offsetX = 0f; offsetY = 0f
                                    } else {
                                        scale = 2f
                                    }
                                },
                            )
                        }
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val next = (scale * zoom).coerceIn(1f, 4f)
                                scale = next
                                if (next > 1f) {
                                    val maxPan = (next - 1f) * 600f
                                    offsetX = (offsetX + pan.x).coerceIn(-maxPan, maxPan)
                                    offsetY = (offsetY + pan.y).coerceIn(-maxPan, maxPan)
                                } else {
                                    offsetX = 0f; offsetY = 0f
                                }
                            }
                        },
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState(), enabled = scale <= 1.05f)
                            .padding(horizontal = 12.dp, vertical = 14.dp)
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                translationX = offsetX
                                translationY = offsetY
                            },
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        pages.forEachIndexed { idx, bitmap ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.White)
                                    .border(1.dp, Am.HomeLine.copy(alpha = 0.45f), RoundedCornerShape(14.dp)),
                            ) {
                                Image(
                                    bitmap = bitmap,
                                    contentDescription = "MCP Doc page ${idx + 1}",
                                    contentScale = ContentScale.FillWidth,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun renderBundledMcpPdf(context: Context, holder: Array<Any?>): List<ImageBitmap> {
    val outFile = File(context.cacheDir, McpConfigStore.DOCS_ASSET_NAME)
    context.assets.open(McpConfigStore.DOCS_ASSET_NAME).use { input ->
        outFile.outputStream().use { output -> input.copyTo(output) }
    }
    val pfd = ParcelFileDescriptor.open(outFile, ParcelFileDescriptor.MODE_READ_ONLY)
    val renderer = PdfRenderer(pfd)
    holder[0] = renderer
    holder[1] = pfd
    val targetWidth = (context.resources.displayMetrics.widthPixels * 1.5f).toInt().coerceIn(960, 2048)
    val list = ArrayList<ImageBitmap>(renderer.pageCount)
    for (i in 0 until renderer.pageCount) {
        renderer.openPage(i).use { page ->
            val ratio = page.height.toFloat() / page.width.toFloat().coerceAtLeast(1f)
            val width = targetWidth
            val height = (width * ratio).toInt().coerceAtLeast(1)
            val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(android.graphics.Color.WHITE)
            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            list.add(bmp.asImageBitmap())
        }
    }
    return list
}

private fun shareBundledMcpPdf(context: Context): Result<Unit> = runCatching {
    val baseDir = context.getExternalFilesDir(null) ?: error("External files storage unavailable.")
    if (!baseDir.exists()) baseDir.mkdirs()
    val outFile = File(baseDir, McpConfigStore.DOCS_SHARE_FILENAME)
    context.assets.open(McpConfigStore.DOCS_ASSET_NAME).use { input ->
        outFile.outputStream().use { output -> input.copyTo(output) }
    }
    val uri = FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.files", outFile)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "application/pdf"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, "AutoMotion MCP Server Documentation PDF")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val chooser = Intent.createChooser(intent, "Export or Open MCP Documentation PDF").apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(chooser)
}

private fun copyMcpText(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
}

@Composable
private fun QuickLiveChip(label: String, active: Boolean, onClick: () -> Unit) {
    val bg = if (active) Color(0xFF10B981).copy(alpha = 0.2f) else Am.HomeBg
    val fg = if (active) Color(0xFF10B981) else Am.HomeDim
    val border = if (active) Color(0xFF10B981).copy(alpha = 0.6f) else Am.HomeLine.copy(alpha = 0.55f)
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 4.dp),
    ) {
        Text(label, color = fg, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun QuickActionPill(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Am.HomeBg)
            .border(1.dp, Am.HomeLine.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 5.dp),
    ) {
        Text(label, color = Am.HomeInk, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun McpTabButton(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) Color(0xFF06B6D4).copy(alpha = 0.2f) else Am.Card)
            .border(1.dp, if (selected) Color(0xFF06B6D4) else Am.HomeLine.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (selected) Color(0xFF06B6D4) else Am.HomeDim, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun McpClientChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) Am.HomeAccent.copy(alpha = 0.22f) else Am.HomeBg)
            .border(1.dp, if (selected) Am.HomeAccent else Am.HomeLine.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(label, color = if (selected) Am.HomeInk else Am.HomeDim, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun CopyableMetaLine(context: Context, label: String, value: String, maskValue: Boolean = false) {
    val shown = if (maskValue && value.length > 16) "${value.take(10)}••••••${value.takeLast(4)}" else value
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Am.HomeBg)
            .border(1.dp, Am.HomeLine.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
            .clickable { copyMcpText(context, label, value) }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, color = Am.HomeDim, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
            Text(shown, color = Am.HomeInk, fontSize = 11.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        McpBadge("COPY", Color(0xFF06B6D4))
    }
}

@Composable
private fun McpSectionCard(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Am.Card)
            .border(1.dp, Am.HomeLine.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, color = Color(0xFF06B6D4), fontSize = 11.sp, fontWeight = FontWeight.Bold)
        content()
    }
}

@Composable
private fun McpSwitchRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, color = Am.HomeInk, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = Am.HomeDim, fontSize = 11.sp, lineHeight = 15.sp)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun McpInput(value: String, hint: String, numeric: Boolean, onChange: (String) -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Am.HomeBg)
            .border(1.dp, Am.HomeLine.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        if (value.isEmpty()) Text(hint, color = Am.HomeDim, fontSize = 12.sp)
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Text),
            textStyle = TextStyle(color = Am.HomeInk, fontSize = 13.sp),
            cursorBrush = SolidColor(Color(0xFF06B6D4)),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun McpActionBtn(label: String, primary: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (!enabled) Am.HomeLine.copy(alpha = 0.4f) else if (primary) Color(0xFF06B6D4) else Am.HomeBg)
            .border(1.dp, if (primary) Color(0xFF06B6D4) else Am.HomeLine.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (primary) Color.White else Am.HomeInk,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun McpBadge(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.16f))
            .padding(horizontal = 7.dp, vertical = 3.dp),
    ) {
        Text(text, color = color, fontSize = 9.sp, fontWeight = FontWeight.Bold)
    }
}
