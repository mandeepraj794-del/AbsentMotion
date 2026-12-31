package app.automotion.mcp

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.automotion.aiassistant.AuthUserSession
import app.automotion.aiassistant.FirebaseAuthConfig
import app.automotion.aiassistant.SecurityGuard
import org.json.JSONArray
import org.json.JSONObject
import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class McpRuntimeSnapshot(
    val localRunning: Boolean = false,
    val boundHost: String = "127.0.0.1",
    val boundPort: Int = McpConfigStore.DEFAULT_PORT,
    val lanIp: String = "",
    val activeSseClients: Int = 0,
    val bridgeOnline: Boolean = false,
    val bridgeStatus: String = "Off",
    val requestsServed: Int = 0,
    val lastToolName: String = "",
    val lastToolTime: String = "",
    val lastError: String = "",
    val toolCount: Int = 0,
)

data class ConnectedAgentRecord(
    val agentId: String,
    val source: String,
    val clientName: String,
    val clientVersion: String = "",
    val protocolVersion: String = McpConfigStore.MCP_PROTOCOL_LATEST,
    val transport: String = "HTTP",
    val remoteIp: String = "",
    val sessionId: String = "",
    val accessMode: String = MODE_FULL,
    val status: String = "Connected",
    val requestsCount: Int = 0,
    val lastMethod: String = "",
    val lastTool: String = "",
    val connectedAtMs: Long = 0L,
    val lastSeenMs: Long = 0L,
    val liveSse: Boolean = false,
) {
    companion object {
        const val MODE_FULL = "full"
        const val MODE_READ_ONLY = "read_only"
        const val MODE_PAUSED = "paused"
        const val MODE_REVOKED = "revoked"
    }
}

object McpRuntime {
    var snapshot by mutableStateOf(McpRuntimeSnapshot())
    var selfTesting by mutableStateOf(false)
    var lastSelfTestReport by mutableStateOf("")
    var localAgents by mutableStateOf<List<ConnectedAgentRecord>>(emptyList())
}

class McpConfigStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val rng = SecureRandom()

    var localEnabled: Boolean
        get() = prefs.getBoolean(KEY_LOCAL_ENABLED, true)
        set(value) {
            prefs.edit().putBoolean(KEY_LOCAL_ENABLED, value).apply()
        }

    var lanExposed: Boolean
        get() = prefs.getBoolean(KEY_LAN_EXPOSED, false)
        set(value) {
            prefs.edit().putBoolean(KEY_LAN_EXPOSED, value).apply()
        }

    var port: Int
        get() = prefs.getInt(KEY_PORT, DEFAULT_PORT).coerceIn(1024, 65535)
        set(value) {
            prefs.edit().putInt(KEY_PORT, value.coerceIn(1024, 65535)).apply()
        }

    var remoteBridgeEnabled: Boolean
        get() = prefs.getBoolean(KEY_REMOTE_BRIDGE, false)
        set(value) {
            prefs.edit().putBoolean(KEY_REMOTE_BRIDGE, value).apply()
        }

    fun getOrCreateLocalToken(): String {
        val existing = decrypt(KEY_LOCAL_TOKEN_ENC)?.trim().orEmpty()
        if (existing.length >= 12) {
            return existing
        }
        return rotateLocalToken()
    }

    fun rotateLocalToken(): String {
        val bytes = ByteArray(24)
        rng.nextBytes(bytes)
        val hex = bytes.joinToString("") { "%02x".format(it) }
        val fresh = "am_local_$hex"
        prefs.edit().putString(KEY_LOCAL_TOKEN_ENC, encrypt(fresh)).apply()
        return fresh
    }

    fun setCustomLocalToken(rawToken: String): Result<String> = runCatching {
        val clean = rawToken.trim()
        require(clean.length in 12..128) { "Token must be 12 to 128 characters long." }
        require(clean.none { it.isWhitespace() || it.code < 33 || it.code > 126 }) {
            "Token must contain printable ASCII characters without spaces."
        }
        prefs.edit().putString(KEY_LOCAL_TOKEN_ENC, encrypt(clean)).apply()
        clean
    }

    fun verifyLocalToken(presented: String): Boolean {
        val clean = presented.trim()
        if (clean.isEmpty()) return false
        val expected = getOrCreateLocalToken()
        val a = sha256Bytes(clean)
        val b = sha256Bytes(expected)
        return MessageDigest.isEqual(a, b)
    }

    fun getLocalAgentMode(agentId: String): String {
        val stored = prefs.getString("$KEY_AGENT_MODE_PREFIX$agentId", ConnectedAgentRecord.MODE_FULL).orEmpty()
        return if (stored in setOf(
                ConnectedAgentRecord.MODE_FULL,
                ConnectedAgentRecord.MODE_READ_ONLY,
                ConnectedAgentRecord.MODE_PAUSED,
                ConnectedAgentRecord.MODE_REVOKED,
            )
        ) stored else ConnectedAgentRecord.MODE_FULL
    }

    fun setLocalAgentMode(agentId: String, mode: String) {
        prefs.edit().putString("$KEY_AGENT_MODE_PREFIX$agentId", mode).apply()
    }

    fun clearLocalAgentPolicy(agentId: String) {
        prefs.edit().remove("$KEY_AGENT_MODE_PREFIX$agentId").apply()
    }

    fun loadPersistedLocalAgents(): List<ConnectedAgentRecord> {
        val raw = prefs.getString(KEY_LOCAL_AGENTS_JSON, "").orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("agentId", "").trim()
                    if (id.isEmpty()) continue
                    val mode = getLocalAgentMode(id)
                    add(
                        ConnectedAgentRecord(
                            agentId = id,
                            source = "Local",
                            clientName = o.optString("clientName", "Local Agent"),
                            clientVersion = o.optString("clientVersion", ""),
                            protocolVersion = o.optString("protocolVersion", MCP_PROTOCOL_LATEST),
                            transport = o.optString("transport", "Local HTTP"),
                            remoteIp = o.optString("remoteIp", "127.0.0.1"),
                            sessionId = o.optString("sessionId", ""),
                            accessMode = mode,
                            status = statusForMode(mode, liveSse = false),
                            requestsCount = o.optInt("requestsCount", 0),
                            lastMethod = o.optString("lastMethod", ""),
                            lastTool = o.optString("lastTool", ""),
                            connectedAtMs = o.optLong("connectedAtMs", 0L),
                            lastSeenMs = o.optLong("lastSeenMs", 0L),
                            liveSse = false,
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun savePersistedLocalAgents(list: List<ConnectedAgentRecord>) {
        val arr = JSONArray()
        list.take(24).forEach { a ->
            arr.put(
                JSONObject()
                    .put("agentId", a.agentId)
                    .put("clientName", a.clientName)
                    .put("clientVersion", a.clientVersion)
                    .put("protocolVersion", a.protocolVersion)
                    .put("transport", a.transport)
                    .put("remoteIp", a.remoteIp)
                    .put("sessionId", a.sessionId)
                    .put("requestsCount", a.requestsCount)
                    .put("lastMethod", a.lastMethod)
                    .put("lastTool", a.lastTool)
                    .put("connectedAtMs", a.connectedAtMs)
                    .put("lastSeenMs", a.lastSeenMs),
            )
        }
        prefs.edit().putString(KEY_LOCAL_AGENTS_JSON, arr.toString()).apply()
    }

    fun bindHost(): String = if (lanExposed) "0.0.0.0" else "127.0.0.1"

    fun resolveLanIpv4(): String {
        return runCatching {
            val candidates = mutableListOf<Pair<Int, String>>()
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching ""
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val name = iface.name.lowercase()
                val score = when {
                    name.startsWith("wlan") -> 100
                    name.startsWith("ap") -> 90
                    name.startsWith("eth") -> 85
                    name.contains("tun") || name.contains("rmnet") || name.contains("ccmni") -> 10
                    else -> 50
                }
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val host = addr.hostAddress.orEmpty()
                        if (host.isNotBlank()) {
                            candidates += score to host
                        }
                    }
                }
            }
            candidates.maxByOrNull { it.first }?.second.orEmpty()
        }.getOrDefault("")
    }

    fun cloudBaseUrl(): String = FirebaseAuthConfig.PROXY_BASE_URL.trimEnd('/')

    fun cloudMcpUrl(): String = "${cloudBaseUrl()}/mcp"

    fun cloudMirrorMcpUrl(): String = "${FirebaseAuthConfig.PROXY_ALIAS_URL.trimEnd('/')}/mcp"

    fun cloudSseUrl(): String = "${cloudBaseUrl()}/sse"

    fun cloudMessagesUrl(): String = "${cloudBaseUrl()}/messages"

    fun loopbackMcpUrl(): String = "http://127.0.0.1:$port/mcp"

    fun loopbackSseUrl(): String = "http://127.0.0.1:$port/sse"

    fun loopbackHealthUrl(): String = "http://127.0.0.1:$port/mcp/health"

    fun lanMcpUrl(): String {
        val ip = resolveLanIpv4()
        return if (ip.isNotBlank()) "http://$ip:$port/mcp" else loopbackMcpUrl()
    }

    fun certSha256(): String = SecurityGuard.currentCertSha256(appContext)

    fun buildClientConfigJson(clientKind: String, cloudToken: String): String {
        val localTok = getOrCreateLocalToken()
        val deviceUrl = if (lanExposed) lanMcpUrl() else loopbackMcpUrl()
        val effectiveCloudTok = cloudToken.trim().ifBlank { "<YOUR_CLOUD_TOKEN_OR_ADMIN_JWT>" }
        return when (clientKind) {
            "antigravity", "cursor" -> {
                JSONObject().put(
                    "mcpServers",
                    JSONObject()
                        .put(
                            "automotion-cloud",
                            JSONObject()
                                .put("type", "http")
                                .put("url", cloudMcpUrl())
                                .put("headers", JSONObject().put("Authorization", "Bearer $effectiveCloudTok")),
                        )
                        .put(
                            "automotion-device",
                            JSONObject()
                                .put("type", "http")
                                .put("url", deviceUrl)
                                .put("headers", JSONObject().put("Authorization", "Bearer $localTok")),
                        ),
                ).toString(2)
            }
            "claude" -> {
                JSONObject().put(
                    "mcpServers",
                    JSONObject().put(
                        "automotion",
                        JSONObject()
                            .put("command", "npx")
                            .put(
                                "args",
                                JSONArray()
                                    .put("-y")
                                    .put("mcp-remote")
                                    .put(cloudSseUrl())
                                    .put("--header")
                                    .put("Authorization: Bearer $effectiveCloudTok"),
                            ),
                    ),
                ).toString(2)
            }
            else -> {
                buildString {
                    appendLine("# 1. Initialize Cloud Remote MCP (${MCP_PROTOCOL_LATEST})")
                    appendLine("curl -sS -X POST ${cloudMcpUrl()} \\")
                    appendLine("  -H \"Authorization: Bearer $effectiveCloudTok\" \\")
                    appendLine("  -H \"Content-Type: application/json\" \\")
                    appendLine("  -d '{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"${MCP_PROTOCOL_LATEST}\",\"capabilities\":{},\"clientInfo\":{\"name\":\"agent\",\"version\":\"1.0\"}}}'")
                    appendLine()
                    appendLine("# 2. List On-Device Tools ($deviceUrl)")
                    appendLine("curl -sS -X POST $deviceUrl \\")
                    appendLine("  -H \"Authorization: Bearer $localTok\" \\")
                    appendLine("  -H \"Content-Type: application/json\" \\")
                    appendLine("  -d '{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\",\"params\":{}}'")
                }
            }
        }
    }

    fun effectiveCloudToken(
        session: AuthUserSession?,
        proxyApiKey: String?,
        idToken: String?,
    ): String {
        if (session?.isServerVerifiedAdmin == true && !idToken.isNullOrBlank()) {
            return idToken
        }
        return proxyApiKey?.takeIf { it.isNotBlank() } ?: idToken.orEmpty()
    }

    private fun sha256Bytes(text: String): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))

    private fun encrypt(value: String): String {
        val plain = value.toByteArray(Charsets.UTF_8)
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
            val data = Base64.encodeToString(cipher.doFinal(plain), Base64.NO_WRAP)
            "$iv:$data"
        } finally {
            plain.fill(0)
        }
    }

    private fun decrypt(key: String): String? {
        val raw = prefs.getString(key, null) ?: return null
        return runCatching {
            val parts = raw.split(":")
            if (parts.size != 2) return null
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val data = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(data), Charsets.UTF_8)
        }.getOrNull()
    }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null)
        if (existing is SecretKey) return existing
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        gen.init(spec)
        return gen.generateKey()
    }

    companion object {
        const val DEFAULT_PORT = 8765
        const val MCP_PROTOCOL_LATEST = "2025-03-26"
        const val MCP_PROTOCOL_LEGACY = "2024-11-05"
        const val RELEASE_CERT_SHA256 = "60a02903c2b6ecc65c96123672d825d1f798d80a043e5f0337763a90258f8dd7"
        val TLS_SPKI_PINS = listOf(
            "hxqRlPTu1bMS/0DITB1SSu0vd4u/8l8TjPgfaAp63Gc=",
            "YPtHaftLw6/0vnc2BnNKGF54xiCA28WFcccjkA4ypCM=",
            "mEflZT5enoR1FuXLgYYGqnVEoZvmf9c2bVBpiOjYQ0c=",
            "CLOmM1/OXvSPjw5UOYbAf9GKOxImEp9hhku9W90fHMk=",
        )
        const val DOCS_ASSET_NAME = "automotion_mcp_docs.pdf"
        const val DOCS_SHARE_FILENAME = "AutoMotion-MCP-Documentation.pdf"

        private const val PREFS_NAME = "automotion_mcp_prefs"
        private const val KEY_LOCAL_ENABLED = "mcp_local_enabled"
        private const val KEY_LAN_EXPOSED = "mcp_lan_exposed"
        private const val KEY_PORT = "mcp_port"
        private const val KEY_REMOTE_BRIDGE = "mcp_remote_bridge"
        private const val KEY_LOCAL_TOKEN_ENC = "mcp_local_token_enc"
        private const val KEY_AGENT_MODE_PREFIX = "mcp_agent_mode_"
        private const val KEY_LOCAL_AGENTS_JSON = "mcp_local_agents_v1"
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "automotion_mcp_aes"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"

        fun statusForMode(mode: String, liveSse: Boolean): String = when (mode) {
            ConnectedAgentRecord.MODE_REVOKED -> "Disconnected"
            ConnectedAgentRecord.MODE_PAUSED -> "Paused"
            ConnectedAgentRecord.MODE_READ_ONLY -> if (liveSse) "Active SSE (Read-Only)" else "Connected (Read-Only)"
            else -> if (liveSse) "Active SSE" else "Connected"
        }
    }
}
