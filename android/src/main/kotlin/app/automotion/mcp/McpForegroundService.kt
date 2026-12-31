package app.automotion.mcp

import android.app.Activity
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.automotion.MainActivity
import app.automotion.R
import app.automotion.aiassistant.AiAssistantController
import app.automotion.aiassistant.SecurityGuard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URI

object McpServiceHost {
    @Volatile
    var controller: AiAssistantController? = null
        private set

    @Volatile
    var engine: AutoMotionMcpEngine? = null
        private set

    @Volatile
    private var fallbackServer: LocalMcpHttpServer? = null

    @Volatile
    internal var serviceServer: LocalMcpHttpServer? = null

    private fun currentServer(): LocalMcpHttpServer? = serviceServer ?: fallbackServer

    fun attach(context: Context, ctrl: AiAssistantController) {
        val appCtx = context.applicationContext
        controller = ctrl
        val cfg = McpConfigStore(appCtx)
        val eng = AutoMotionMcpEngine(ctrl, cfg)
        engine = eng
        McpRuntime.localAgents = cfg.loadPersistedLocalAgents()
        McpRuntime.snapshot = McpRuntime.snapshot.copy(
            boundPort = cfg.port,
            boundHost = cfg.bindHost(),
            lanIp = cfg.resolveLanIpv4(),
            toolCount = eng.visibleToolCount(),
        )
        sync(appCtx)
    }

    fun refreshToolsMetadata(context: Context) {
        val eng = engine ?: return
        val cfg = McpConfigStore(context.applicationContext)
        McpRuntime.snapshot = McpRuntime.snapshot.copy(
            boundPort = cfg.port,
            boundHost = cfg.bindHost(),
            lanIp = cfg.resolveLanIpv4(),
            toolCount = eng.visibleToolCount(),
        )
    }

    fun ensureFallbackServer(context: Context) {
        val appCtx = context.applicationContext
        val cfg = McpConfigStore(appCtx)
        val eng = engine ?: return
        if (!cfg.localEnabled) {
            fallbackServer?.stop()
            fallbackServer = null
            return
        }
        val current = fallbackServer
        if (current != null && current.isRunning &&
            McpRuntime.snapshot.boundHost == cfg.bindHost() &&
            McpRuntime.snapshot.boundPort == cfg.port
        ) {
            return
        }
        current?.stop()
        val server = LocalMcpHttpServer(cfg, eng)
        runCatching {
            server.start(cfg.bindHost(), cfg.port)
            fallbackServer = server
        }.onFailure { err ->
            McpRuntime.snapshot = McpRuntime.snapshot.copy(
                localRunning = false,
                lastError = err.message ?: "Unable to start local MCP port ${cfg.port}.",
            )
        }
    }

    fun stopFallbackServer() {
        fallbackServer?.stop()
        fallbackServer = null
    }

    fun sync(context: Context) {
        val appCtx = context.applicationContext
        val cfg = McpConfigStore(appCtx)
        if (SecurityGuard.isCompromised(appCtx)) {
            stop(appCtx)
            return
        }
        if (cfg.localEnabled || cfg.remoteBridgeEnabled) {
            val intent = Intent(appCtx, McpForegroundService::class.java).setAction(ACTION_SYNC)
            val started = runCatching {
                ContextCompat.startForegroundService(appCtx, intent)
                true
            }.getOrDefault(false)
            if (!started && cfg.localEnabled) {
                ensureFallbackServer(appCtx)
            }
        } else {
            stop(appCtx)
        }
    }

    fun stop(context: Context) {
        val appCtx = context.applicationContext
        stopFallbackServer()
        runCatching { appCtx.stopService(Intent(appCtx, McpForegroundService::class.java)) }
        McpRuntime.snapshot = McpRuntime.snapshot.copy(
            localRunning = false,
            bridgeOnline = false,
            bridgeStatus = "Off",
            activeSseClients = 0,
        )
    }

    fun setLocalAgentMode(context: Context, agentId: String, mode: String) {
        val srv = currentServer()
        if (srv != null) {
            srv.setAgentMode(agentId, mode)
            return
        }
        val cfg = McpConfigStore(context.applicationContext)
        cfg.setLocalAgentMode(agentId, mode)
        val updated = cfg.loadPersistedLocalAgents().map { a ->
            if (a.agentId == agentId) a.copy(accessMode = mode, status = McpConfigStore.statusForMode(mode, false)) else a
        }
        cfg.savePersistedLocalAgents(updated)
        McpRuntime.localAgents = updated
    }

    fun disconnectLocalAgent(context: Context, agentId: String) {
        setLocalAgentMode(context, agentId, ConnectedAgentRecord.MODE_REVOKED)
    }

    fun disconnectAllLocalAgents(context: Context) {
        val srv = currentServer()
        if (srv != null) {
            srv.disconnectAllAgents()
            return
        }
        val cfg = McpConfigStore(context.applicationContext)
        val updated = cfg.loadPersistedLocalAgents().map { a ->
            cfg.setLocalAgentMode(a.agentId, ConnectedAgentRecord.MODE_REVOKED)
            a.copy(accessMode = ConnectedAgentRecord.MODE_REVOKED, status = "Disconnected", liveSse = false)
        }
        cfg.savePersistedLocalAgents(updated)
        McpRuntime.localAgents = updated
    }

    fun removeLocalAgent(context: Context, agentId: String) {
        val srv = currentServer()
        if (srv != null) {
            srv.removeAgent(agentId)
            return
        }
        val cfg = McpConfigStore(context.applicationContext)
        cfg.clearLocalAgentPolicy(agentId)
        val updated = cfg.loadPersistedLocalAgents().filterNot { it.agentId == agentId }
        cfg.savePersistedLocalAgents(updated)
        McpRuntime.localAgents = updated
    }

    fun detach(activity: Activity) {
        if (activity.isChangingConfigurations) return
        stop(activity.applicationContext)
        controller = null
        engine = null
    }

    const val ACTION_SYNC = "app.automotion.mcp.SYNC"
    const val ACTION_STOP = "app.automotion.mcp.STOP"
}

class McpForegroundService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var localServer: LocalMcpHttpServer? = null
    private var bridgeJob: Job? = null
    private var lastRegisteredToken: String = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == McpServiceHost.ACTION_STOP) {
            shutdownAll()
            stopSelf()
            return START_NOT_STICKY
        }
        val cfg = McpConfigStore(applicationContext)
        if (!cfg.localEnabled && !cfg.remoteBridgeEnabled) {
            shutdownAll()
            stopSelf()
            return START_NOT_STICKY
        }
        ensureForegroundNotification(cfg)
        applyConfiguration(cfg)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        shutdownAll()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun ensureForegroundNotification(cfg: McpConfigStore) {
        runCatching {
            NotificationManagerCompat.from(this).createNotificationChannel(
                NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW)
                    .setName("AutoMotion MCP Server")
                    .setDescription("Keeps AutoMotion's local MCP server and Cloud AI Bridge responsive.")
                    .build(),
            )
            val notif = buildNotification(cfg)
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(NOTIF_ID, notif)
            }
        }
    }

    private fun buildNotification(cfg: McpConfigStore): Notification {
        val rt = McpRuntime.snapshot
        val summary = buildString {
            if (cfg.localEnabled) {
                val url = if (cfg.lanExposed) cfg.lanMcpUrl() else cfg.loopbackMcpUrl()
                append("Local: $url")
            } else {
                append("Local: OFF")
            }
            if (cfg.remoteBridgeEnabled) {
                append(" • Bridge: ${if (rt.bridgeOnline) "LIVE" else "Syncing"}")
            }
        }
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, McpForegroundService::class.java).setAction(McpServiceHost.ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("AutoMotion MCP Active (${rt.toolCount} tools)")
            .setContentText(summary)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openIntent)
            .addAction(0, "Stop MCP", stopIntent)
            .build()
    }

    private fun refreshNotification() {
        val cfg = McpConfigStore(applicationContext)
        runCatching {
            NotificationManagerCompat.from(this).notify(NOTIF_ID, buildNotification(cfg))
        }
    }

    private fun applyConfiguration(cfg: McpConfigStore) {
        val eng = McpServiceHost.engine
        if (eng == null) {
            stopSelf()
            return
        }
        McpServiceHost.stopFallbackServer()
        if (cfg.localEnabled) {
            val desiredHost = cfg.bindHost()
            val desiredPort = cfg.port
            val current = localServer
            val needsRestart = current == null || !current.isRunning ||
                McpRuntime.snapshot.boundHost != desiredHost ||
                McpRuntime.snapshot.boundPort != desiredPort
            if (needsRestart) {
                current?.stop()
                McpServiceHost.serviceServer = null
                val created = LocalMcpHttpServer(cfg, eng) { refreshNotification() }
                runCatching {
                    created.start(desiredHost, desiredPort)
                    localServer = created
                    McpServiceHost.serviceServer = created
                }.onFailure { err ->
                    McpRuntime.snapshot = McpRuntime.snapshot.copy(
                        localRunning = false,
                        lastError = err.message ?: "Port $desiredPort unavailable.",
                    )
                }
            }
        } else {
            localServer?.stop()
            localServer = null
            McpServiceHost.serviceServer = null
        }

        if (cfg.remoteBridgeEnabled) {
            startBridgeLoop(cfg, eng)
        } else {
            stopBridgeLoop(cfg)
        }
        refreshNotification()
    }

    private fun startBridgeLoop(cfg: McpConfigStore, eng: AutoMotionMcpEngine) {
        if (bridgeJob?.isActive == true) return
        bridgeJob = serviceScope.launch {
            while (isActive) {
                val liveCfg = McpConfigStore(applicationContext)
                if (!liveCfg.remoteBridgeEnabled) break
                val ctrl = McpServiceHost.controller
                val token = ctrl?.let {
                    liveCfg.effectiveCloudToken(it.session, it.authStore.proxyApiKey(), it.authStore.idToken())
                }.orEmpty()
                if (token.isBlank()) {
                    McpRuntime.snapshot = McpRuntime.snapshot.copy(
                        bridgeOnline = false,
                        bridgeStatus = "Sign in to link Cloud Bridge",
                    )
                    delay(4_000L)
                    continue
                }
                if (lastRegisteredToken != token || !McpRuntime.snapshot.bridgeOnline) {
                    val regRes = registerBridge(liveCfg, token, online = true, screen = ctrl?.host?.currentScreenName().orEmpty())
                    if (regRes.isSuccess) {
                        lastRegisteredToken = token
                        McpRuntime.snapshot = McpRuntime.snapshot.copy(
                            bridgeOnline = true,
                            bridgeStatus = "Connected to Cloud Run",
                        )
                        refreshNotification()
                    } else {
                        McpRuntime.snapshot = McpRuntime.snapshot.copy(
                            bridgeOnline = false,
                            bridgeStatus = regRes.exceptionOrNull()?.message ?: "Bridge connect retrying",
                        )
                        delay(4_000L)
                        continue
                    }
                }
                val pollRes = pollBridgeJobs(liveCfg, token, ctrl?.host?.currentScreenName().orEmpty())
                if (pollRes.isFailure) {
                    McpRuntime.snapshot = McpRuntime.snapshot.copy(
                        bridgeOnline = false,
                        bridgeStatus = pollRes.exceptionOrNull()?.message ?: "Reconnecting",
                    )
                    delay(3_500L)
                    continue
                }
                val jobs = pollRes.getOrDefault(emptyList())
                if (jobs.isEmpty()) {
                    delay(1_800L)
                } else {
                    for (job in jobs) {
                        val argsObj = runCatching { JSONObject(job.argsJson) }.getOrElse { JSONObject() }
                        val step = eng.executeBridgeTool(job.tool, argsObj)
                        postBridgeResult(liveCfg, token, job.jobId, step.success, step.message)
                    }
                    delay(250L)
                }
            }
        }
    }

    private fun stopBridgeLoop(cfg: McpConfigStore) {
        bridgeJob?.cancel()
        bridgeJob = null
        val tok = lastRegisteredToken
        lastRegisteredToken = ""
        if (tok.isNotBlank()) {
            serviceScope.launch {
                runCatching { registerBridge(cfg, tok, online = false, screen = "") }
            }
        }
        McpRuntime.snapshot = McpRuntime.snapshot.copy(
            bridgeOnline = false,
            bridgeStatus = "Off",
        )
    }

    private fun shutdownAll() {
        bridgeJob?.cancel()
        bridgeJob = null
        localServer?.stop()
        localServer = null
        McpServiceHost.serviceServer = null
        McpRuntime.snapshot = McpRuntime.snapshot.copy(
            localRunning = false,
            bridgeOnline = false,
            bridgeStatus = "Off",
            activeSseClients = 0,
        )
    }

    private data class QueuedBridgeJob(
        val jobId: String,
        val tool: String,
        val argsJson: String,
    )

    private suspend fun registerBridge(
        cfg: McpConfigStore,
        token: String,
        online: Boolean,
        screen: String,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "${cfg.cloudBaseUrl()}/api/mcp/bridge/register"
            val payload = JSONObject()
                .put("online", online)
                .put("deviceLabel", "${Build.MANUFACTURER} ${Build.MODEL}".trim())
                .put("activeScreen", screen)
                .put("localUrl", if (cfg.lanExposed) cfg.lanMcpUrl() else cfg.loopbackMcpUrl())
                .toString()
            val conn = (URI(url).toURL().openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 6_000
                readTimeout = 8_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Authorization", "Bearer $token")
            }
            try {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
                    it.write(payload)
                    it.flush()
                }
                val code = conn.responseCode
                if (code !in 200..299) error("HTTP $code")
            } finally {
                conn.disconnect()
            }
        }
    }

    private suspend fun pollBridgeJobs(
        cfg: McpConfigStore,
        token: String,
        screen: String,
    ): Result<List<QueuedBridgeJob>> = withContext(Dispatchers.IO) {
        runCatching {
            val encodedScreen = java.net.URLEncoder.encode(screen, "UTF-8")
            val url = "${cfg.cloudBaseUrl()}/api/mcp/bridge/poll?screen=$encodedScreen"
            val conn = (URI(url).toURL().openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6_000
                readTimeout = 10_000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Authorization", "Bearer $token")
            }
            try {
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val raw = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use(BufferedReader::readText) }.orEmpty()
                if (code !in 200..299) error("Bridge poll HTTP $code")
                val obj = JSONObject(raw)
                val arr = obj.optJSONArray("jobs") ?: return@runCatching emptyList()
                buildList {
                    for (i in 0 until arr.length()) {
                        val j = arr.optJSONObject(i) ?: continue
                        val jid = j.optString("jobId", "").trim()
                        val tool = j.optString("tool", "").trim()
                        if (jid.isNotEmpty() && tool.isNotEmpty()) {
                            add(QueuedBridgeJob(jobId = jid, tool = tool, argsJson = j.optString("argsJson", "{}")))
                        }
                    }
                }
            } finally {
                conn.disconnect()
            }
        }
    }

    private suspend fun postBridgeResult(
        cfg: McpConfigStore,
        token: String,
        jobId: String,
        ok: Boolean,
        resultText: String,
    ) {
        withContext(Dispatchers.IO) {
            runCatching {
                val url = "${cfg.cloudBaseUrl()}/api/mcp/bridge/result"
                val payload = JSONObject()
                    .put("jobId", jobId)
                    .put("ok", ok)
                    .put("isError", !ok)
                    .put("resultText", resultText)
                    .toString()
                val conn = (URI(url).toURL().openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 6_000
                    readTimeout = 10_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("Authorization", "Bearer $token")
                }
                try {
                    OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
                        it.write(payload)
                        it.flush()
                    }
                    conn.responseCode
                } finally {
                    conn.disconnect()
                }
            }
        }
    }

    private companion object {
        const val CHANNEL_ID = "automotion_mcp_service"
        const val NOTIF_ID = 9402
    }
}
