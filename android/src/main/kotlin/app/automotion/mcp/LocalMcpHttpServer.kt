package app.automotion.mcp

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class LocalMcpHttpServer(
    private val configStore: McpConfigStore,
    private val engine: AutoMotionMcpEngine,
    private val onStatusChanged: () -> Unit = {},
) {
    private val running = AtomicBoolean(false)
    private val rng = SecureRandom()
    private val sseSessions = ConcurrentHashMap<String, SseSession>()
    private val sessionMeta = ConcurrentHashMap<String, ClientSessionMeta>()
    private val localAgentsMap = ConcurrentHashMap<String, ConnectedAgentRecord>()
    private var serverSocket: ServerSocket? = null
    private var executor: ExecutorService? = null

    private data class ClientSessionMeta(
        val clientName: String,
        val clientVersion: String,
        val protocolVersion: String,
    )

    private class SseSession(
        val id: String,
        val agentId: String,
        val queue: LinkedBlockingQueue<String> = LinkedBlockingQueue(256),
        val open: AtomicBoolean = AtomicBoolean(true),
    )

    private data class ParsedHttpRequest(
        val method: String,
        val path: String,
        val query: Map<String, String>,
        val headers: Map<String, String>,
        val body: String,
        val remoteIp: String,
    )

    val isRunning: Boolean
        get() = running.get()

    init {
        configStore.loadPersistedLocalAgents().forEach { record ->
            localAgentsMap[record.agentId] = record
        }
        publishAgentsList()
    }

    @Synchronized
    fun start(bindHost: String, port: Int) {
        stop()
        val socket = ServerSocket(port, 32, InetAddress.getByName(bindHost)).apply {
            reuseAddress = true
        }
        val pool = Executors.newCachedThreadPool()
        serverSocket = socket
        executor = pool
        running.set(true)
        McpRuntime.snapshot = McpRuntime.snapshot.copy(
            localRunning = true,
            boundHost = bindHost,
            boundPort = port,
            lanIp = configStore.resolveLanIpv4(),
            activeSseClients = 0,
            lastError = "",
            toolCount = engine.visibleToolCount(),
        )
        publishAgentsList()
        onStatusChanged()
        pool.execute {
            while (running.get() && !socket.isClosed) {
                try {
                    val client = socket.accept()
                    pool.execute { handleClient(client) }
                } catch (err: Exception) {
                    if (running.get()) {
                        McpRuntime.snapshot = McpRuntime.snapshot.copy(
                            lastError = err.message ?: "Accept error",
                        )
                    }
                }
            }
        }
    }

    @Synchronized
    fun stop() {
        running.set(false)
        sseSessions.values.forEach { session ->
            session.open.set(false)
            session.queue.offer("")
        }
        sseSessions.clear()
        runCatching { serverSocket?.close() }
        serverSocket = null
        runCatching { executor?.shutdownNow() }
        executor = null
        McpRuntime.snapshot = McpRuntime.snapshot.copy(
            localRunning = false,
            activeSseClients = 0,
        )
        publishAgentsList()
        onStatusChanged()
    }

    fun setAgentMode(agentId: String, mode: String) {
        configStore.setLocalAgentMode(agentId, mode)
        if (mode == ConnectedAgentRecord.MODE_PAUSED || mode == ConnectedAgentRecord.MODE_REVOKED) {
            closeSessionsForAgent(agentId)
        }
        localAgentsMap[agentId]?.let { existing ->
            val liveSse = sseSessions.values.any { it.open.get() && it.agentId == agentId }
            localAgentsMap[agentId] = existing.copy(
                accessMode = mode,
                status = McpConfigStore.statusForMode(mode, liveSse),
                liveSse = liveSse,
            )
            configStore.savePersistedLocalAgents(localAgentsMap.values.toList())
        }
        publishAgentsList()
    }

    fun disconnectAgent(agentId: String) {
        setAgentMode(agentId, ConnectedAgentRecord.MODE_REVOKED)
    }

    fun disconnectAllAgents() {
        localAgentsMap.keys.toList().forEach { id ->
            configStore.setLocalAgentMode(id, ConnectedAgentRecord.MODE_REVOKED)
            closeSessionsForAgent(id)
            localAgentsMap[id]?.let { existing ->
                localAgentsMap[id] = existing.copy(
                    accessMode = ConnectedAgentRecord.MODE_REVOKED,
                    status = "Disconnected",
                    liveSse = false,
                )
            }
        }
        configStore.savePersistedLocalAgents(localAgentsMap.values.toList())
        publishAgentsList()
    }

    fun removeAgent(agentId: String) {
        closeSessionsForAgent(agentId)
        configStore.clearLocalAgentPolicy(agentId)
        localAgentsMap.remove(agentId)
        configStore.savePersistedLocalAgents(localAgentsMap.values.toList())
        publishAgentsList()
    }

    private fun closeSessionsForAgent(agentId: String) {
        sseSessions.entries.forEach { (sid, session) ->
            if (session.agentId == agentId) {
                session.open.set(false)
                session.queue.offer("")
                sseSessions.remove(sid)
            }
        }
        updateSseCount()
    }

    private fun handleClient(socket: Socket) {
        socket.use { sock ->
            sock.soTimeout = 30_000
            sock.tcpNoDelay = true
            val input = BufferedInputStream(sock.getInputStream())
            val output = sock.getOutputStream()
            val remoteIp = sock.inetAddress?.hostAddress.orEmpty().ifBlank { "127.0.0.1" }
            val req = readHttpRequest(input, remoteIp) ?: return

            if (req.method == "OPTIONS") {
                writeEmpty(output, 204, "No Content", null)
                return
            }

            if (req.method == "GET" && req.path == "/mcp/health") {
                val health = JSONObject()
                    .put("ok", true)
                    .put("server", "automotion-device-mcp")
                    .put("protocols", JSONArray().put(McpConfigStore.MCP_PROTOCOL_LATEST).put(McpConfigStore.MCP_PROTOCOL_LEGACY))
                    .put("port", McpRuntime.snapshot.boundPort)
                    .put("host", McpRuntime.snapshot.boundHost)
                    .put("lanIp", configStore.resolveLanIpv4())
                    .put("toolCount", engine.visibleToolCount())
                    .put("requestsServed", McpRuntime.snapshot.requestsServed)
                    .put("connectedAgents", localAgentsMap.size)
                writeJson(output, 200, "OK", health.toString(), null)
                return
            }

            val token = extractAuthToken(req)
            if (!configStore.verifyLocalToken(token)) {
                val err = JSONObject()
                    .put("jsonrpc", "2.0")
                    .put("id", JSONObject.NULL)
                    .put("error", JSONObject().put("code", -32001).put("message", "Missing or invalid local MCP bearer token."))
                writeJson(output, 401, "Unauthorized", err.toString(), null, extraHeaders = mapOf("WWW-Authenticate" to "Bearer realm=\"AutoMotion Device MCP\""))
                return
            }

            when {
                req.method == "GET" && (req.path == "/sse" || req.path == "/mcp") -> {
                    serveSseStream(sock, output, req)
                }
                req.method == "POST" && req.path == "/mcp" -> {
                    val sid = req.headers["mcp-session-id"]?.takeIf { it.isNotBlank() } ?: nextSessionId()
                    val agentId = agentIdForRequest(req, sid, "Local Streamable HTTP", "")
                    val mode = configStore.getLocalAgentMode(agentId)
                    val reply = engine.handlePayload(
                        rawBody = req.body,
                        agentAccessMode = mode,
                    ) { method, cName, cVer, pVer, toolName ->
                        recordAgentActivity(
                            sid = sid,
                            req = req,
                            transport = "Local Streamable HTTP",
                            method = method,
                            explicitName = cName,
                            clientVersion = cVer,
                            protocolVersion = pVer,
                            toolName = toolName,
                        )
                    }
                    if (reply == null) {
                        writeEmpty(output, 202, "Accepted", sid)
                    } else {
                        writeJson(output, 200, "OK", reply, sid)
                    }
                }
                req.method == "POST" && req.path == "/messages" -> {
                    val sid = req.query["sessionId"].orEmpty().ifBlank { req.headers["mcp-session-id"].orEmpty() }
                    val agentId = agentIdForRequest(req, sid, "Local Legacy SSE", "")
                    val mode = configStore.getLocalAgentMode(agentId)
                    val reply = engine.handlePayload(
                        rawBody = req.body,
                        agentAccessMode = mode,
                    ) { method, cName, cVer, pVer, toolName ->
                        recordAgentActivity(
                            sid = sid,
                            req = req,
                            transport = "Local Legacy SSE",
                            method = method,
                            explicitName = cName,
                            clientVersion = cVer,
                            protocolVersion = pVer,
                            toolName = toolName,
                        )
                    }
                    val targetSession = if (sid.isNotBlank()) sseSessions[sid] else null
                    if (targetSession != null && targetSession.open.get()) {
                        if (reply != null) {
                            targetSession.queue.offer("event: message\ndata: $reply\n\n")
                        }
                        writeEmpty(output, 202, "Accepted", sid)
                    } else if (reply == null) {
                        writeEmpty(output, 202, "Accepted", sid.ifBlank { null })
                    } else {
                        writeJson(output, 200, "OK", reply, sid.ifBlank { null })
                    }
                }
                req.method == "DELETE" && req.path == "/mcp" -> {
                    val sid = req.headers["mcp-session-id"].orEmpty()
                    if (sid.isNotBlank()) {
                        sseSessions.remove(sid)?.let {
                            it.open.set(false)
                            it.queue.offer("")
                            updateSseCount()
                        }
                    }
                    writeJson(output, 200, "OK", JSONObject().put("ok", true).toString(), sid.ifBlank { null })
                }
                else -> {
                    writeJson(output, 404, "Not Found", JSONObject().put("error", "not_found").toString(), null)
                }
            }
        }
    }

    private fun serveSseStream(socket: Socket, output: OutputStream, req: ParsedHttpRequest) {
        val sid = req.headers["mcp-session-id"]?.takeIf { it.isNotBlank() } ?: nextSessionId()
        val transport = if (req.path == "/sse") "Local Legacy SSE" else "Local Streamable SSE"
        val agentId = recordAgentActivity(
            sid = sid,
            req = req,
            transport = transport,
            method = "sse_open",
            explicitName = "",
            clientVersion = "",
            protocolVersion = McpConfigStore.MCP_PROTOCOL_LATEST,
            toolName = "",
        )
        val mode = configStore.getLocalAgentMode(agentId)
        if (mode == ConnectedAgentRecord.MODE_REVOKED || mode == ConnectedAgentRecord.MODE_PAUSED) {
            val err = JSONObject()
                .put("jsonrpc", "2.0")
                .put("id", JSONObject.NULL)
                .put("error", JSONObject().put("code", -32003).put("message", "Agent access blocked in Account Settings."))
            writeJson(output, 403, "Forbidden", err.toString(), null)
            return
        }
        socket.soTimeout = 0
        val session = SseSession(id = sid, agentId = agentId)
        sseSessions[sid] = session
        updateSseCount()
        publishAgentsList()
        try {
            val head = buildString {
                append("HTTP/1.1 200 OK\r\n")
                append("Content-Type: text/event-stream; charset=utf-8\r\n")
                append("Cache-Control: no-cache, no-transform\r\n")
                append("Connection: keep-alive\r\n")
                append("X-Accel-Buffering: no\r\n")
                append("Mcp-Session-Id: $sid\r\n")
                append("Access-Control-Allow-Origin: *\r\n")
                append("\r\n")
            }
            output.write(head.toByteArray(Charsets.US_ASCII))
            if (req.path == "/sse") {
                val hostHeader = req.headers["host"]
                val endpoint = if (!hostHeader.isNullOrBlank()) {
                    "http://$hostHeader/messages?sessionId=$sid"
                } else {
                    "/messages?sessionId=$sid"
                }
                output.write("event: endpoint\ndata: $endpoint\n\n".toByteArray(Charsets.UTF_8))
            } else {
                output.write(": connected $sid\n\n".toByteArray(Charsets.UTF_8))
            }
            output.flush()
            while (running.get() && session.open.get() && !socket.isClosed) {
                val nextEvent = session.queue.poll(15, TimeUnit.SECONDS)
                if (!running.get() || !session.open.get()) break
                if (nextEvent == null) {
                    output.write(": ping\n\n".toByteArray(Charsets.UTF_8))
                    output.flush()
                } else if (nextEvent.isNotEmpty()) {
                    output.write(nextEvent.toByteArray(Charsets.UTF_8))
                    output.flush()
                }
            }
        } catch (_: Exception) {
        } finally {
            session.open.set(false)
            sseSessions.remove(sid)
            updateSseCount()
            publishAgentsList()
        }
    }

    private fun classifyClientName(req: ParsedHttpRequest, explicitName: String): String {
        val clean = explicitName.trim()
        if (clean.isNotEmpty()) return clean.take(48)
        req.headers["x-mcp-client"]?.trim()?.takeIf { it.isNotEmpty() }?.let { return it.take(48) }
        val ua = req.headers["user-agent"].orEmpty().lowercase()
        return when {
            ua.contains("automotion-self-test") -> "AutoMotion Self-Test"
            ua.contains("claude") -> "Claude Desktop"
            ua.contains("cursor") -> "Cursor"
            ua.contains("antigravity") -> "Antigravity"
            ua.contains("windsurf") -> "Windsurf"
            ua.contains("vscode") -> "VS Code"
            ua.contains("mcp-remote") -> "MCP Remote Bridge"
            ua.contains("curl") -> "cURL CLI"
            ua.contains("python") || ua.contains("httpx") -> "Python Agent"
            ua.contains("node") || ua.contains("undici") -> "Node Agent"
            ua.contains("dalvik") || ua.contains("okhttp") -> "Android MCP Client"
            ua.isNotBlank() -> ua.substringBefore('/').substringBefore(' ').take(32)
            else -> "Local AI Agent"
        }
    }

    private fun agentIdForRequest(req: ParsedHttpRequest, sid: String, transport: String, explicitName: String): String {
        val cached = if (sid.isNotBlank()) sessionMeta[sid] else null
        val name = classifyClientName(req, explicitName.ifBlank { cached?.clientName.orEmpty() })
        val raw = "${name.lowercase()}|$transport|${req.remoteIp}"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }

    private fun recordAgentActivity(
        sid: String,
        req: ParsedHttpRequest,
        transport: String,
        method: String,
        explicitName: String,
        clientVersion: String,
        protocolVersion: String,
        toolName: String,
    ): String {
        if (sid.isNotBlank() && explicitName.isNotBlank()) {
            sessionMeta[sid] = ClientSessionMeta(
                clientName = explicitName,
                clientVersion = clientVersion,
                protocolVersion = protocolVersion.ifBlank { McpConfigStore.MCP_PROTOCOL_LATEST },
            )
        }
        val cached = if (sid.isNotBlank()) sessionMeta[sid] else null
        val name = classifyClientName(req, explicitName.ifBlank { cached?.clientName.orEmpty() })
        if (name == "AutoMotion Self-Test") {
            return "self_test"
        }
        val agentId = agentIdForRequest(req, sid, transport, name)
        val mode = configStore.getLocalAgentMode(agentId)
        val now = System.currentTimeMillis()
        val prev = localAgentsMap[agentId]
        val liveSse = sseSessions.values.any { it.open.get() && it.agentId == agentId }
        val next = ConnectedAgentRecord(
            agentId = agentId,
            source = "Local",
            clientName = name,
            clientVersion = clientVersion.ifBlank { cached?.clientVersion.orEmpty() }.ifBlank { prev?.clientVersion.orEmpty() },
            protocolVersion = protocolVersion.ifBlank { cached?.protocolVersion.orEmpty() }.ifBlank { prev?.protocolVersion ?: McpConfigStore.MCP_PROTOCOL_LATEST },
            transport = transport,
            remoteIp = req.remoteIp,
            sessionId = sid.ifBlank { prev?.sessionId.orEmpty() },
            accessMode = mode,
            status = McpConfigStore.statusForMode(mode, liveSse),
            requestsCount = (prev?.requestsCount ?: 0) + if (method != "sse_open") 1 else 0,
            lastMethod = method.ifBlank { prev?.lastMethod.orEmpty() },
            lastTool = toolName.ifBlank { prev?.lastTool.orEmpty() },
            connectedAtMs = prev?.connectedAtMs?.takeIf { it > 0L } ?: now,
            lastSeenMs = now,
            liveSse = liveSse,
        )
        localAgentsMap[agentId] = next
        configStore.savePersistedLocalAgents(localAgentsMap.values.toList())
        publishAgentsList()
        return agentId
    }

    private fun publishAgentsList() {
        val list = localAgentsMap.values
            .map { a ->
                val mode = configStore.getLocalAgentMode(a.agentId)
                val live = sseSessions.values.any { it.open.get() && it.agentId == a.agentId }
                a.copy(accessMode = mode, liveSse = live, status = McpConfigStore.statusForMode(mode, live))
            }
            .sortedByDescending { it.lastSeenMs }
        McpRuntime.localAgents = list
    }

    private fun updateSseCount() {
        McpRuntime.snapshot = McpRuntime.snapshot.copy(activeSseClients = sseSessions.size)
        onStatusChanged()
    }

    private fun nextSessionId(): String {
        val b = ByteArray(12)
        rng.nextBytes(b)
        return "local_${b.joinToString("") { "%02x".format(it) }}"
    }

    private fun extractAuthToken(req: ParsedHttpRequest): String {
        val auth = req.headers["authorization"].orEmpty()
        if (auth.startsWith("Bearer ", ignoreCase = true)) {
            return auth.substring(7).trim()
        }
        req.headers["x-mcp-token"]?.takeIf { it.isNotBlank() }?.let { return it.trim() }
        req.headers["x-api-key"]?.takeIf { it.isNotBlank() }?.let { return it.trim() }
        return req.query["token"].orEmpty().trim()
    }

    private fun writeJson(
        output: OutputStream,
        status: Int,
        reason: String,
        body: String,
        sessionId: String?,
        extraHeaders: Map<String, String> = emptyMap(),
    ) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val header = buildString {
            append("HTTP/1.1 $status $reason\r\n")
            append("Content-Type: application/json; charset=UTF-8\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Access-Control-Allow-Methods: GET, POST, DELETE, OPTIONS\r\n")
            append("Access-Control-Allow-Headers: Authorization, Content-Type, Accept, Mcp-Session-Id, Last-Event-ID, X-MCP-Token, X-API-Key, X-MCP-Client\r\n")
            append("Access-Control-Expose-Headers: Mcp-Session-Id\r\n")
            if (!sessionId.isNullOrBlank()) {
                append("Mcp-Session-Id: $sessionId\r\n")
            }
            extraHeaders.forEach { (k, v) -> append("$k: $v\r\n") }
            append("\r\n")
        }
        output.write(header.toByteArray(Charsets.US_ASCII))
        output.write(bytes)
        output.flush()
    }

    private fun writeEmpty(output: OutputStream, status: Int, reason: String, sessionId: String?) {
        val header = buildString {
            append("HTTP/1.1 $status $reason\r\n")
            append("Content-Length: 0\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Access-Control-Allow-Methods: GET, POST, DELETE, OPTIONS\r\n")
            append("Access-Control-Allow-Headers: Authorization, Content-Type, Accept, Mcp-Session-Id, Last-Event-ID, X-MCP-Token, X-API-Key, X-MCP-Client\r\n")
            append("Access-Control-Expose-Headers: Mcp-Session-Id\r\n")
            if (!sessionId.isNullOrBlank()) {
                append("Mcp-Session-Id: $sessionId\r\n")
            }
            append("\r\n")
        }
        output.write(header.toByteArray(Charsets.US_ASCII))
        output.flush()
    }

    private fun readHttpRequest(input: BufferedInputStream, remoteIp: String): ParsedHttpRequest? {
        val requestLine = readLineAscii(input) ?: return null
        val parts = requestLine.trim().split(" ")
        if (parts.size < 2) return null
        val method = parts[0].uppercase()
        val target = parts[1]
        val qIdx = target.indexOf('?')
        val rawPath = if (qIdx >= 0) target.substring(0, qIdx) else target
        val rawQuery = if (qIdx >= 0) target.substring(qIdx + 1) else ""
        val queryMap = LinkedHashMap<String, String>()
        if (rawQuery.isNotEmpty()) {
            rawQuery.split("&").forEach { pair ->
                val eq = pair.indexOf('=')
                if (eq > 0) {
                    val k = runCatching { URLDecoder.decode(pair.substring(0, eq), "UTF-8") }.getOrDefault(pair.substring(0, eq))
                    val v = runCatching { URLDecoder.decode(pair.substring(eq + 1), "UTF-8") }.getOrDefault(pair.substring(eq + 1))
                    queryMap[k] = v
                }
            }
        }
        val headers = LinkedHashMap<String, String>()
        var headerCount = 0
        while (headerCount < 64) {
            val line = readLineAscii(input) ?: break
            if (line.isEmpty()) break
            headerCount++
            val colon = line.indexOf(':')
            if (colon > 0) {
                val key = line.substring(0, colon).trim().lowercase()
                val value = line.substring(colon + 1).trim()
                headers[key] = value
            }
        }
        val bodyText = when {
            headers["transfer-encoding"]?.contains("chunked", ignoreCase = true) == true -> {
                readChunkedBody(input)
            }
            else -> {
                val len = headers["content-length"]?.toIntOrNull()?.coerceIn(0, 2_097_152) ?: 0
                if (len > 0) {
                    val buf = ByteArray(len)
                    var offset = 0
                    while (offset < len) {
                        val read = input.read(buf, offset, len - offset)
                        if (read < 0) break
                        offset += read
                    }
                    String(buf, 0, offset, Charsets.UTF_8)
                } else {
                    ""
                }
            }
        }
        return ParsedHttpRequest(method = method, path = rawPath, query = queryMap, headers = headers, body = bodyText, remoteIp = remoteIp)
    }

    private fun readLineAscii(input: BufferedInputStream): String? {
        val baos = ByteArrayOutputStream(128)
        while (baos.size() < 32_768) {
            val b = input.read()
            if (b < 0) return if (baos.size() == 0) null else baos.toString("US-ASCII").trimEnd('\r')
            if (b == '\n'.code) return baos.toString("US-ASCII").trimEnd('\r')
            baos.write(b)
        }
        return baos.toString("US-ASCII").trimEnd('\r')
    }

    private fun readChunkedBody(input: BufferedInputStream): String {
        val out = ByteArrayOutputStream()
        while (out.size() < 2_097_152) {
            val sizeLine = readLineAscii(input) ?: break
            val hex = sizeLine.substringBefore(';').trim()
            val chunkLen = hex.toIntOrNull(16) ?: break
            if (chunkLen <= 0) {
                readLineAscii(input)
                break
            }
            val buf = ByteArray(chunkLen.coerceAtMost(2_097_152 - out.size()))
            var readTotal = 0
            while (readTotal < buf.size) {
                val n = input.read(buf, readTotal, buf.size - readTotal)
                if (n < 0) break
                readTotal += n
            }
            out.write(buf, 0, readTotal)
            readLineAscii(input)
        }
        return String(out.toByteArray(), Charsets.UTF_8)
    }

    companion object {
        fun runSelfTest(port: Int, localToken: String, cloudUrl: String?, cloudToken: String?): Result<String> = runCatching {
            val started = System.currentTimeMillis()
            val initPayload = JSONObject()
                .put("jsonrpc", "2.0")
                .put("id", 1)
                .put("method", "initialize")
                .put(
                    "params",
                    JSONObject()
                        .put("protocolVersion", McpConfigStore.MCP_PROTOCOL_LATEST)
                        .put("capabilities", JSONObject())
                        .put("clientInfo", JSONObject().put("name", "automotion-self-test").put("version", "1.0")),
                )
                .toString()

            val initConn = (URI("http://127.0.0.1:$port/mcp").toURL().openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 4_000
                readTimeout = 8_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("User-Agent", "automotion-self-test")
                setRequestProperty("Authorization", "Bearer $localToken")
            }
            val sid: String
            try {
                initConn.outputStream.use { it.write(initPayload.toByteArray(Charsets.UTF_8)) }
                val code = initConn.responseCode
                val raw = (if (code in 200..299) initConn.inputStream else initConn.errorStream)?.readBytes()?.toString(Charsets.UTF_8).orEmpty()
                if (code !in 200..299) error("Local initialize HTTP $code: $raw")
                sid = initConn.getHeaderField("Mcp-Session-Id").orEmpty()
            } finally {
                initConn.disconnect()
            }

            val notifConn = (URI("http://127.0.0.1:$port/mcp").toURL().openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 4_000
                readTimeout = 8_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("User-Agent", "automotion-self-test")
                setRequestProperty("Authorization", "Bearer $localToken")
                if (sid.isNotBlank()) setRequestProperty("Mcp-Session-Id", sid)
            }
            val notifCode = try {
                notifConn.outputStream.use {
                    it.write("""{"jsonrpc":"2.0","method":"notifications/initialized","params":{}}""".toByteArray(Charsets.UTF_8))
                }
                notifConn.responseCode
            } finally {
                notifConn.disconnect()
            }
            if (notifCode != 202 && notifCode != 200) error("Local notification HTTP $notifCode")

            val toolsConn = (URI("http://127.0.0.1:$port/mcp").toURL().openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 4_000
                readTimeout = 8_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("User-Agent", "automotion-self-test")
                setRequestProperty("Authorization", "Bearer $localToken")
                if (sid.isNotBlank()) setRequestProperty("Mcp-Session-Id", sid)
            }
            val toolCount: Int
            try {
                toolsConn.outputStream.use {
                    it.write("""{"jsonrpc":"2.0","id":2,"method":"tools/list","params":{}}""".toByteArray(Charsets.UTF_8))
                }
                val code = toolsConn.responseCode
                val raw = (if (code in 200..299) toolsConn.inputStream else toolsConn.errorStream)?.readBytes()?.toString(Charsets.UTF_8).orEmpty()
                if (code !in 200..299) error("Local tools/list HTTP $code: $raw")
                val toolsArr = JSONObject(raw).optJSONObject("result")?.optJSONArray("tools")
                toolCount = toolsArr?.length() ?: 0
            } finally {
                toolsConn.disconnect()
            }

            val localMs = (System.currentTimeMillis() - started).coerceAtLeast(1L)
            var cloudNote = ""
            if (!cloudUrl.isNullOrBlank() && !cloudToken.isNullOrBlank()) {
                val cStart = System.currentTimeMillis()
                val remoteTry = runCatching {
                    val conn = (URI(cloudUrl).toURL().openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        connectTimeout = 6_000
                        readTimeout = 10_000
                        doOutput = true
                        setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                        setRequestProperty("Authorization", "Bearer $cloudToken")
                    }
                    try {
                        conn.outputStream.use {
                            it.write("""{"jsonrpc":"2.0","id":3,"method":"tools/list","params":{}}""".toByteArray(Charsets.UTF_8))
                        }
                        val c = conn.responseCode
                        val body = (if (c in 200..299) conn.inputStream else conn.errorStream)?.readBytes()?.toString(Charsets.UTF_8).orEmpty()
                        if (c !in 200..299) error("HTTP $c")
                        val count = JSONObject(body).optJSONObject("result")?.optJSONArray("tools")?.length() ?: 0
                        val ms = (System.currentTimeMillis() - cStart).coerceAtLeast(1L)
                        "Cloud MCP OK (${count} tools, ${ms}ms)"
                    } finally {
                        conn.disconnect()
                    }
                }
                cloudNote = " | " + remoteTry.getOrElse { "Cloud MCP check: ${it.message}" }
            }
            "Local MCP OK (${toolCount} tools, ${localMs}ms, 202 ack verified)$cloudNote"
        }
    }
}
