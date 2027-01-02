package app.automotion.aiassistant

import android.app.Activity
import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder

data class FirebaseTokenBundle(
    val uid: String,
    val email: String,
    val displayName: String,
    val authProvider: String,
    val idToken: String,
    val refreshToken: String,
    val expiresAtEpochMs: Long,
)

data class PendingEmailVerification(
    val email: String,
    val displayName: String,
    val idToken: String,
    val refreshToken: String,
    val expiresAtEpochMs: Long,
    val sentAtEpochMs: Long,
)

sealed interface AuthActionOutcome {
    data class Authenticated(val session: AuthUserSession) : AuthActionOutcome
    data class VerificationRequired(
        val pending: PendingEmailVerification,
        val notice: String,
    ) : AuthActionOutcome
}

class SecurityRejectionException(message: String) : IllegalStateException(message)

class ExpiredSessionException(message: String) : IllegalStateException(message)

data class AccountSyncPayload(
    val uid: String,
    val email: String,
    val displayName: String,
    val apiKey: String?,
    val apiKeyPrefix: String,
    val dailyUsed: Int,
    val dailyLimit: Int,
    val serverGeminiReady: Boolean,
    val serverOpenAiReady: Boolean,
    val serverClaudeReady: Boolean,
    val role: String = "user",
    val emailVerified: Boolean = true,
    val username: String = "",
    val photoBase64: String = "",
)

data class CloudConnectedAgent(
    val agentId: String,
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
    val connectedAtMs: Long,
    val lastSeenMs: Long,
    val liveSse: Boolean,
)

data class AdminUserSummary(
    val uid: String,
    val email: String,
    val displayName: String,
    val provider: String,
    val dailyUsed: Int,
    val dailyLimit: Int,
    val lastLoginAt: String,
    val username: String = "",
    val lastActiveAtMs: Long = 0L,
    val online: Boolean = false,
    val suspensionStatus: String = "active",
    val suspendedUntilMs: Long = 0L,
    val suspendReason: String = "",
)

data class AdminOverviewPayload(
    val serverTime: String,
    val geminiReady: Boolean,
    val openaiReady: Boolean,
    val claudeReady: Boolean,
    val versionCode: Int,
    val versionName: String,
    val releaseDate: String,
    val downloadUrl: String,
    val forceUpdate: Boolean,
    val appName: String = "",
    val userCount: Int,
    val recentUsers: List<AdminUserSummary>,
)

class FirebaseAuthClient(
    private val context: Context,
    private val sessionStore: AuthSessionStore,
) {
    private val credentialManager by lazy { CredentialManager.create(context) }

    fun savedPendingVerification(): PendingEmailVerification? = sessionStore.loadPendingVerification()

    fun clearPendingVerification() = sessionStore.clearPendingVerification()

    suspend fun signInWithGoogle(activity: Activity): Result<AuthUserSession> {
        if (SecurityGuard.isCompromised(context)) {
            return Result.failure(SecurityRejectionException("App integrity verification failed."))
        }
        if (!GeminiErrorMapper.isNetworkConnected(context)) {
            return Result.failure(IllegalStateException("No internet connection. Please connect and try again."))
        }
        val idTokenResult = runCatching {
            val googleIdOption = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(false)
                .setServerClientId(FirebaseAuthConfig.WEB_CLIENT_ID)
                .setAutoSelectEnabled(false)
                .build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()
            val response = credentialManager.getCredential(activity, request)
            val cred = response.credential
            if (cred is CustomCredential && cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                GoogleIdTokenCredential.createFrom(cred.data).idToken
            } else {
                throw IllegalStateException("Unexpected Google credential type received.")
            }
        }
        val googleIdToken = idTokenResult.getOrElse { err ->
            val msg = when (err) {
                is GetCredentialCancellationException -> "Google Sign-In was cancelled."
                is NoCredentialException -> "No Google account found on this device. Add one in Android Settings or sign in with Email."
                is GoogleIdTokenParsingException -> "Could not read Google account token. Please try again."
                is GetCredentialException -> err.message?.takeIf { it.isNotBlank() } ?: "Google Sign-In failed. Please try again or use Email login."
                else -> err.message ?: "Google Sign-In failed."
            }
            return Result.failure(IllegalStateException(msg, err))
        }

        return withContext(Dispatchers.IO) {
            runCatching {
                val bundle = exchangeGoogleIdToken(googleIdToken)
                val verified = lookupEmailVerified(bundle.idToken)
                if (!verified) {
                    throw SecurityRejectionException("Google account email is not verified.")
                }
                finishSignIn(bundle)
            }.recoverCatching { err ->
                throw normalizeFailure(err)
            }
        }
    }

    suspend fun signInWithEmail(email: String, password: String): Result<AuthActionOutcome> {
        val cleanEmail = email.trim()
        if (cleanEmail.isEmpty() || password.isEmpty()) {
            return Result.failure(IllegalArgumentException("Enter both your email address and password."))
        }
        if (SecurityGuard.isCompromised(context)) {
            return Result.failure(SecurityRejectionException("App integrity verification failed."))
        }
        if (!GeminiErrorMapper.isNetworkConnected(context)) {
            return Result.failure(IllegalStateException("No internet connection. Please connect and try again."))
        }
        return withContext(Dispatchers.IO) {
            if (!cleanEmail.contains("@")) {
                val certHash = SecurityGuard.currentCertSha256(context)
                val backendRes = runCatching { verifyRemoteSession(cleanEmail, password, certHash) }
                val adminSession = backendRes.getOrNull()
                if (adminSession != null) {
                    sessionStore.clearPendingVerification()
                    return@withContext Result.success(AuthActionOutcome.Authenticated(adminSession))
                }
                val backendErr = backendRes.exceptionOrNull()
                if (backendErr is RateLimitAuthException || backendErr is AdminServerException || backendErr is IOException) {
                    val msg = if (backendErr is IOException) {
                        "Unable to reach authentication server. Check your internet connection and try again."
                    } else {
                        backendErr.message ?: "Admin authentication service error."
                    }
                    return@withContext Result.failure(IllegalStateException(msg))
                }
                return@withContext Result.failure(IllegalArgumentException("Please enter a valid email address."))
            }

            if (!isValidEmailSyntax(cleanEmail)) {
                return@withContext Result.failure(IllegalArgumentException("Please enter a valid email address."))
            }

            runCatching {
                var raw = runCatching {
                    postJson(
                        "https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=${FirebaseAuthConfig.FIREBASE_WEB_API_KEY}",
                        JSONObject()
                            .put("email", cleanEmail)
                            .put("password", password)
                            .put("returnSecureToken", true)
                            .toString(),
                    )
                }.getOrElse { err ->
                    val trimmed = password.trim()
                    if (trimmed.isNotEmpty() && trimmed != password) {
                        postJson(
                            "https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=${FirebaseAuthConfig.FIREBASE_WEB_API_KEY}",
                            JSONObject()
                                .put("email", cleanEmail)
                                .put("password", trimmed)
                                .put("returnSecureToken", true)
                                .toString(),
                        )
                    } else {
                        throw err
                    }
                }
                val bundle = parseAuthBundle(JSONObject(raw), "password")
                val refreshed = refreshBundleTokens(bundle)
                val verified = lookupEmailVerified(refreshed.idToken)
                if (verified) {
                    sessionStore.clearPendingVerification()
                    AuthActionOutcome.Authenticated(finishSignIn(refreshed))
                } else {
                    val nowMs = System.currentTimeMillis()
                    val lastSentMs = sessionStore.lastVerificationSentMs(refreshed.email.ifBlank { cleanEmail })
                    val inCooldown = lastSentMs > 0L && (nowMs - lastSentMs) < COOLDOWN_MS
                    var sentMs = lastSentMs
                    var sendNote = ""
                    if (!inCooldown) {
                        val sendErr = runCatching { sendVerificationEmail(refreshed.idToken) }.exceptionOrNull()
                        if (sendErr == null) {
                            sentMs = nowMs
                            sessionStore.recordVerificationSent(refreshed.email.ifBlank { cleanEmail }, sentMs)
                            sendNote = "Verification email sent to ${refreshed.email.ifBlank { cleanEmail }}. Check your Primary Inbox, click the link, then tap 'I Have Verified — Continue'."
                        } else {
                            sendNote = "Email not verified yet. Open the verification link sent to ${refreshed.email.ifBlank { cleanEmail }} in your Primary Inbox, then tap 'I Have Verified — Continue'."
                        }
                    } else {
                        val waitSec = ((COOLDOWN_MS - (nowMs - lastSentMs)) / 1000L).coerceAtLeast(1L)
                        sendNote = "Email not verified yet. A verification link was recently sent to ${refreshed.email.ifBlank { cleanEmail }} (resend in ${waitSec}s). Check your Primary Inbox."
                    }
                    val pending = PendingEmailVerification(
                        email = refreshed.email.ifBlank { cleanEmail },
                        displayName = refreshed.displayName,
                        idToken = refreshed.idToken,
                        refreshToken = refreshed.refreshToken,
                        expiresAtEpochMs = refreshed.expiresAtEpochMs,
                        sentAtEpochMs = sentMs,
                    )
                    sessionStore.savePendingVerification(pending)
                    AuthActionOutcome.VerificationRequired(pending = pending, notice = sendNote)
                }
            }.recoverCatching { err ->
                throw normalizeFailure(err)
            }
        }
    }

    suspend fun signUpWithEmail(email: String, password: String, displayName: String): Result<AuthActionOutcome> {
        val cleanEmail = email.trim()
        val cleanName = displayName.trim()
        if (!isValidEmailSyntax(cleanEmail)) {
            return Result.failure(IllegalArgumentException("Please enter a valid email address."))
        }
        if (password.length < 6) {
            return Result.failure(IllegalArgumentException("Password is too weak. Use at least 6 characters."))
        }
        if (SecurityGuard.isCompromised(context)) {
            return Result.failure(SecurityRejectionException("App integrity verification failed."))
        }
        if (!GeminiErrorMapper.isNetworkConnected(context)) {
            return Result.failure(IllegalStateException("No internet connection. Please connect and try again."))
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                val body = JSONObject()
                    .put("email", cleanEmail)
                    .put("password", password)
                    .put("returnSecureToken", true)
                    .toString()
                val raw = postJson(
                    "https://identitytoolkit.googleapis.com/v1/accounts:signUp?key=${FirebaseAuthConfig.FIREBASE_WEB_API_KEY}",
                    body,
                )
                var bundle = parseAuthBundle(JSONObject(raw), "password")
                if (cleanName.isNotEmpty()) {
                    runCatching {
                        val upd = JSONObject()
                            .put("idToken", bundle.idToken)
                            .put("displayName", cleanName)
                            .put("returnSecureToken", false)
                            .toString()
                        postJson(
                            "https://identitytoolkit.googleapis.com/v1/accounts:update?key=${FirebaseAuthConfig.FIREBASE_WEB_API_KEY}",
                            upd,
                        )
                    }
                    bundle = bundle.copy(displayName = cleanName)
                }
                sendVerificationEmail(bundle.idToken)
                val nowMs = System.currentTimeMillis()
                val targetEmail = bundle.email.ifBlank { cleanEmail }
                sessionStore.recordVerificationSent(targetEmail, nowMs)
                val pending = PendingEmailVerification(
                    email = targetEmail,
                    displayName = bundle.displayName,
                    idToken = bundle.idToken,
                    refreshToken = bundle.refreshToken,
                    expiresAtEpochMs = bundle.expiresAtEpochMs,
                    sentAtEpochMs = nowMs,
                )
                sessionStore.savePendingVerification(pending)
                AuthActionOutcome.VerificationRequired(
                    pending = pending,
                    notice = "Verification link sent to $targetEmail. Open Gmail / your email Primary Inbox, tap the link, then return here.",
                )
            }.recoverCatching { err ->
                throw normalizeFailure(err)
            }
        }
    }

    suspend fun resendVerificationEmail(pending: PendingEmailVerification): Result<PendingEmailVerification> {
        if (!GeminiErrorMapper.isNetworkConnected(context)) {
            return Result.failure(IllegalStateException("No internet connection."))
        }
        val lastSent = maxOf(pending.sentAtEpochMs, sessionStore.lastVerificationSentMs(pending.email))
        val remainingMs = COOLDOWN_MS - (System.currentTimeMillis() - lastSent)
        if (lastSent > 0L && remainingMs > 0L) {
            val sec = ((remainingMs + 999L) / 1000L).coerceAtLeast(1L)
            return Result.failure(IllegalStateException("Please wait ${sec}s before requesting another verification link."))
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                val refreshed = refreshPendingToken(pending)
                sendVerificationEmail(refreshed.idToken)
                val nowMs = System.currentTimeMillis()
                sessionStore.recordVerificationSent(refreshed.email, nowMs)
                val updated = refreshed.copy(sentAtEpochMs = nowMs)
                sessionStore.savePendingVerification(updated)
                updated
            }.recoverCatching { err ->
                throw normalizeFailure(err)
            }
        }
    }

    suspend fun completeVerifiedSignIn(
        pending: PendingEmailVerification,
        silent: Boolean = false,
    ): Result<AuthUserSession> {
        if (SecurityGuard.isCompromised(context)) {
            return Result.failure(SecurityRejectionException("App integrity verification failed."))
        }
        if (!GeminiErrorMapper.isNetworkConnected(context)) {
            return Result.failure(IllegalStateException("No internet connection."))
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                val fresh = refreshPendingTokenStrict(pending)
                val verified = runCatching { lookupEmailVerified(fresh.idToken) }.getOrElse { err ->
                    val msg = err.message.orEmpty()
                    if (msg.contains("expired", ignoreCase = true) || msg.contains("INVALID_ID_TOKEN") || msg.contains("USER_NOT_FOUND")) {
                        sessionStore.clearPendingVerification()
                        throw ExpiredSessionException("Session expired after an account or password update. Please Log In with your password.")
                    }
                    throw err
                }
                if (!verified) {
                    if (silent) throw IllegalStateException("pending")
                    throw IllegalStateException("Email not verified yet. Please click the verification link in your inbox.")
                }
                val bundle = FirebaseTokenBundle(
                    uid = extractUidOrThrow(fresh.idToken),
                    email = fresh.email,
                    displayName = fresh.displayName,
                    authProvider = "password",
                    idToken = fresh.idToken,
                    refreshToken = fresh.refreshToken,
                    expiresAtEpochMs = fresh.expiresAtEpochMs,
                )
                sessionStore.clearPendingVerification()
                finishSignIn(bundle)
            }.recoverCatching { err ->
                if (silent && err.message == "pending") throw err
                throw normalizeFailure(err)
            }
        }
    }

    suspend fun redeemAuthHandoff(code: String): Result<AuthUserSession> {
        val cleanCode = code.trim().lowercase()
        if (cleanCode.isBlank()) {
            return Result.failure(IllegalArgumentException("Missing login handoff code."))
        }
        if (SecurityGuard.isCompromised(context)) {
            return Result.failure(SecurityRejectionException("App integrity verification failed."))
        }
        if (!GeminiErrorMapper.isNetworkConnected(context)) {
            return Result.failure(IllegalStateException("No internet connection. Please connect and try again."))
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                val certHash = SecurityGuard.currentCertSha256(context)
                val url = "${FirebaseAuthConfig.PROXY_BASE_URL.trimEnd('/')}/api/auth/handoff"
                val jsonBody = JSONObject()
                    .put("code", cleanCode)
                    .put("cert_sha256", certHash)
                    .toString()
                val conn = (URI(url).toURL().openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 8_000
                    readTimeout = 15_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("Accept", "application/json")
                }
                try {
                    OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
                        it.write(jsonBody)
                        it.flush()
                    }
                    val respCode = conn.responseCode
                    val stream = if (respCode in 200..299) conn.inputStream else conn.errorStream
                    val text = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use(BufferedReader::readText) }.orEmpty()
                    if (respCode !in 200..299) {
                        val msg = runCatching { JSONObject(text).optString("message") }.getOrNull().orEmpty()
                            .ifBlank { "Auto-login link expired (HTTP $respCode). Log in with your new password." }
                        if (respCode == 401 || respCode == 403) {
                            throw SecurityRejectionException(msg)
                        }
                        throw IllegalStateException(msg)
                    }
                    val obj = JSONObject(text)
                    val idToken = obj.getString("idToken")
                    val refreshToken = obj.getString("refreshToken")
                    val expiresAt = obj.optLong("expiresAtEpochMs", System.currentTimeMillis() + 3_600_000L)
                    val syncObj = obj.getJSONObject("sync")
                    val providers = syncObj.optJSONObject("providers")
                    val payload = AccountSyncPayload(
                        uid = syncObj.optString("uid", ""),
                        email = syncObj.optString("email", ""),
                        displayName = syncObj.optString("displayName", ""),
                        apiKey = syncObj.optString("apiKey", "").takeIf { it.isNotBlank() && it != "null" },
                        apiKeyPrefix = syncObj.optString("apiKeyPrefix", ""),
                        dailyUsed = syncObj.optInt("dailyUsed", 0),
                        dailyLimit = syncObj.optInt("dailyLimit", 100),
                        serverGeminiReady = providers?.optJSONObject("gemini")?.optBoolean("configured", false) == true,
                        serverOpenAiReady = providers?.optJSONObject("openai")?.optBoolean("configured", false) == true,
                        serverClaudeReady = providers?.optJSONObject("claude")?.optBoolean("configured", false) == true,
                        role = syncObj.optString("role", "user"),
                        emailVerified = syncObj.optBoolean("emailVerified", false),
                        username = syncObj.optString("username", ""),
                        photoBase64 = syncObj.optString("photoBase64", ""),
                    )
                    if (!payload.emailVerified) {
                        throw SecurityRejectionException("Email verification is required.")
                    }
                    sessionStore.clearPendingVerification()
                    sessionStore.saveTokens(idToken, refreshToken, expiresAt)
                    applySyncPayload(payload, fallbackProvider = "password")
                } finally {
                    conn.disconnect()
                }
            }.recoverCatching { err ->
                throw normalizeFailure(err)
            }
        }
    }

    private class RateLimitAuthException(message: String) : IllegalStateException(message)

    private class AdminServerException(message: String) : IllegalStateException(message)

    private fun verifyRemoteSession(identifier: String, password: String, certHash: String): AuthUserSession? {
        val payload = JSONObject()
            .put("identifier", identifier)
            .put("password", password)
            .put("cert_sha256", certHash)
            .toString()
        val bases = listOf(FirebaseAuthConfig.PROXY_BASE_URL, FirebaseAuthConfig.PROXY_ALIAS_URL)
            .map { it.trimEnd('/') }
            .filter { it.isNotBlank() }
            .distinct()
        var lastConnErr: IOException? = null
        var lastServerErr: AdminServerException? = null
        for (base in bases) {
            val url = "$base/api/auth/login"
            val conn = try {
                (URI(url).toURL().openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 8_000
                    readTimeout = 15_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("Accept", "application/json")
                }
            } catch (err: IOException) {
                lastConnErr = err
                continue
            }
            try {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
                    it.write(payload)
                    it.flush()
                }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val text = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use(BufferedReader::readText) }.orEmpty()
                if (code == 429) {
                    val msg = runCatching { JSONObject(text).optString("message") }.getOrNull().orEmpty()
                        .ifBlank { "Too many failed attempts. Please wait 15 minutes." }
                    throw RateLimitAuthException(msg)
                }
                if (code == 401 || code == 400) return null
                if (code !in 200..299) {
                    val msg = runCatching { JSONObject(text).optString("message") }.getOrNull().orEmpty()
                        .ifBlank { "Authentication server returned HTTP $code. Try again or update AutoMotion." }
                    lastServerErr = AdminServerException(msg)
                    continue
                }
                val obj = JSONObject(text)
                val role = obj.optString("role", "")
                val token = obj.optString("token", "")
                if (role != "admin" || token.isBlank()) return null
                val expiresAt = obj.optLong("expiresAtEpochMs", System.currentTimeMillis() + 43_200_000L)
                val providers = obj.optJSONObject("providers")
                val apiKey = obj.optString("apiKey", "").takeIf { it.isNotBlank() && it != "null" }
                val apiKeyPrefix = obj.optString("apiKeyPrefix", "").ifBlank { "server-admin-jwt" }
                sessionStore.saveTokens(token, "", expiresAt)
                if (!apiKey.isNullOrBlank()) {
                    sessionStore.saveProxyApiKey(apiKey, apiKeyPrefix)
                }
                sessionStore.saveProfile(
                    uid = obj.optString("uid", "automotion-admin"),
                    email = obj.optString("email", AutoMotionLinks.SUPPORT_EMAIL),
                    displayName = obj.optString("displayName", "AutoMotion Admin"),
                    authProvider = "admin_code",
                    apiKeyPrefix = apiKeyPrefix,
                    dailyUsed = obj.optInt("dailyUsed", 0),
                    dailyLimit = obj.optInt("dailyLimit", 10_000),
                    serverGeminiReady = providers?.optJSONObject("gemini")?.optBoolean("configured", false) == true,
                    serverOpenAiReady = providers?.optJSONObject("openai")?.optBoolean("configured", false) == true,
                    serverClaudeReady = providers?.optJSONObject("claude")?.optBoolean("configured", false) == true,
                    role = role,
                    emailVerified = true,
                    username = obj.optString("username", ""),
                    photoBase64 = obj.optString("photoBase64", ""),
                )
                return sessionStore.currentSession()
            } catch (err: IOException) {
                lastConnErr = err
                continue
            } finally {
                conn.disconnect()
            }
        }
        lastServerErr?.let { throw it }
        lastConnErr?.let { throw it }
        return null
    }

    suspend fun sendPasswordReset(email: String): Result<String> {
        val cleanEmail = email.trim()
        if (!isValidEmailSyntax(cleanEmail)) {
            return Result.failure(IllegalArgumentException("Enter your valid email address first."))
        }
        if (!GeminiErrorMapper.isNetworkConnected(context)) {
            return Result.failure(IllegalStateException("No internet connection."))
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                runCatching {
                    postJson(
                        "${FirebaseAuthConfig.PROXY_BASE_URL.trimEnd('/')}/auth/action/clear-account-flow",
                        JSONObject().put("email", cleanEmail).toString(),
                    )
                }
                val body = JSONObject()
                    .put("requestType", "PASSWORD_RESET")
                    .put("email", cleanEmail)
                    .toString()
                postJson(
                    "https://identitytoolkit.googleapis.com/v1/accounts:sendOobCode?key=${FirebaseAuthConfig.FIREBASE_WEB_API_KEY}",
                    body,
                )
                "Password reset link sent to $cleanEmail. Check your Primary Inbox."
            }.recoverCatching { err ->
                throw normalizeFailure(err)
            }
        }
    }

    suspend fun verifyCurrentPassword(currentPassword: String): Result<Unit> {
        val cur = sessionStore.currentSession()
            ?: return Result.failure(IllegalStateException("Please log in first."))
        if (cur.isServerVerifiedAdmin) {
            return Result.failure(IllegalStateException("Account Settings password flow is for regular users only."))
        }
        if (currentPassword.isEmpty()) {
            return Result.failure(IllegalArgumentException("Enter your current password."))
        }
        if (!GeminiErrorMapper.isNetworkConnected(context)) {
            return Result.failure(IllegalStateException("No internet connection."))
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                val raw = postJson(
                    "https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=${FirebaseAuthConfig.FIREBASE_WEB_API_KEY}",
                    JSONObject()
                        .put("email", cur.email)
                        .put("password", currentPassword)
                        .put("returnSecureToken", true)
                        .toString(),
                )
                val obj = JSONObject(raw)
                val freshId = obj.optString("idToken", "")
                val freshRefresh = obj.optString("refreshToken", "")
                val exp = obj.optString("expiresIn", "3600").toLongOrNull() ?: 3600L
                if (freshId.isNotBlank()) {
                    sessionStore.saveTokens(
                        idToken = freshId,
                        refreshToken = freshRefresh.ifBlank { sessionStore.refreshToken().orEmpty() },
                        expiresAtEpochMs = System.currentTimeMillis() + exp * 1000L,
                    )
                }
                Unit
            }.recoverCatching { err ->
                val rawMsg = err.message.orEmpty()
                if (rawMsg.contains("INVALID_LOGIN_CREDENTIALS", true) || rawMsg.contains("INVALID_PASSWORD", true)) {
                    throw IllegalArgumentException("Current password is incorrect.")
                }
                throw normalizeFailure(err)
            }
        }
    }

    suspend fun sendAccountSettingsResetLink(): Result<String> {
        val cur = sessionStore.currentSession()
            ?: return Result.failure(IllegalStateException("Please log in first."))
        if (cur.isServerVerifiedAdmin) {
            return Result.failure(IllegalStateException("Account Settings password flow is for regular users only."))
        }
        if (!GeminiErrorMapper.isNetworkConnected(context)) {
            return Result.failure(IllegalStateException("No internet connection."))
        }
        val idToken = getValidIdToken()
            ?: return Result.failure(IllegalStateException("Session expired. Please log in again."))
        return withContext(Dispatchers.IO) {
            runCatching {
                val obj = postAuthedBackend("/v1/account/password-reset-request", JSONObject(), idToken)
                obj.optString("message").ifBlank {
                    "Reset email sent to ${cur.email}. Tap the Reset Password link in email to return straight to Step 2."
                }
            }.recoverCatching { err ->
                throw normalizeFailure(err)
            }
        }
    }

    suspend fun completeAccountSettingsOobReset(oobCode: String, newPassword: String): Result<String> {
        val cur = sessionStore.currentSession()
            ?: return Result.failure(IllegalStateException("Please log in first."))
        if (cur.isServerVerifiedAdmin) {
            return Result.failure(IllegalStateException("Account Settings password flow is for regular users only."))
        }
        if (!GeminiErrorMapper.isNetworkConnected(context)) {
            return Result.failure(IllegalStateException("No internet connection."))
        }
        val idToken = getValidIdToken()
            ?: return Result.failure(IllegalStateException("Session expired. Please log in again."))
        return withContext(Dispatchers.IO) {
            runCatching {
                val obj = postAuthedBackend(
                    "/v1/account/password-reset-complete",
                    JSONObject()
                        .put("oobCode", oobCode)
                        .put("newPassword", newPassword),
                    idToken,
                )
                val freshId = obj.optString("idToken", "")
                val freshRefresh = obj.optString("refreshToken", "")
                val exp = obj.optString("expiresIn", "3600").toLongOrNull() ?: 3600L
                if (freshId.isNotBlank()) {
                    sessionStore.saveTokens(
                        idToken = freshId,
                        refreshToken = freshRefresh.ifBlank { sessionStore.refreshToken().orEmpty() },
                        expiresAtEpochMs = System.currentTimeMillis() + exp * 1000L,
                    )
                    sessionStore.saveProfile(
                        uid = cur.uid,
                        email = cur.email,
                        displayName = cur.displayName,
                        authProvider = "password",
                        role = cur.role,
                        emailVerified = cur.emailVerified,
                        username = cur.username,
                    )
                }
                val cleanEmail = cur.email.trim()
                if (cleanEmail.isNotBlank()) {
                    sessionStore.saveVaultCredential(cleanEmail, newPassword, cur.displayName)
                }
                obj.optString("message").ifBlank { "Password updated successfully!" }
            }.recoverCatching { err ->
                throw normalizeFailure(err)
            }
        }
    }

    private fun postAuthedBackend(path: String, body: JSONObject, bearerToken: String): JSONObject {
        val bases = listOf(FirebaseAuthConfig.PROXY_BASE_URL, FirebaseAuthConfig.PROXY_ALIAS_URL)
        var lastError: Throwable? = null
        for (base in bases) {
            val endpoint = "${base.trimEnd('/')}$path"
            val attempt = runCatching {
                val conn = (java.net.URL(endpoint).openConnection() as java.net.HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = AiModelsConfig.CONNECT_TIMEOUT_MS
                    readTimeout = AiModelsConfig.READ_TIMEOUT_MS
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("Authorization", "Bearer $bearerToken")
                }
                conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val raw = (if (code in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream))
                    ?.bufferedReader()?.use { it.readText() }.orEmpty()
                val parsed = runCatching { JSONObject(raw) }.getOrNull() ?: JSONObject()
                if (code !in 200..299) {
                    val msg = parsed.optString("message").ifBlank { parsed.optString("error").ifBlank { "HTTP $code" } }
                    throw IllegalStateException(msg)
                }
                parsed
            }
            if (attempt.isSuccess) return attempt.getOrThrow()
            lastError = attempt.exceptionOrNull()
        }
        throw lastError ?: IllegalStateException("Request failed.")
    }

    suspend fun fetchAdminOverview(): Result<AdminOverviewPayload> {
        val session = sessionStore.currentSession()
        if (session == null || !session.isServerVerifiedAdmin || SecurityGuard.isCompromised(context)) {
            return Result.failure(IllegalStateException("Server-verified admin session required."))
        }
        val token = sessionStore.idToken().orEmpty()
        if (token.isBlank()) {
            return Result.failure(IllegalStateException("Admin session expired. Log in again."))
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                val url = "${FirebaseAuthConfig.PROXY_BASE_URL.trimEnd('/')}/api/admin/overview"
                val conn = (URI(url).toURL().openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8_000
                    readTimeout = 15_000
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("Authorization", "Bearer $token")
                }
                try {
                    val code = conn.responseCode
                    val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                    val text = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use(BufferedReader::readText) }.orEmpty()
                    if (code !in 200..299) {
                        val msg = runCatching { JSONObject(text).optString("message") }.getOrNull().orEmpty()
                            .ifBlank { "Admin overview failed (HTTP $code)." }
                        throw IllegalStateException(msg)
                    }
                    val obj = JSONObject(text)
                    val providers = obj.optJSONObject("providers")
                    val ver = obj.optJSONObject("version")
                    val brandObj = obj.optJSONObject("brand")
                    if (brandObj != null) {
                        app.automotion.adminstudio.BrandStudioStore.applyServerBrandJson(context, brandObj)
                    }
                    val arr = obj.optJSONArray("recentUsers")
                    val list = buildList {
                        if (arr != null) {
                            for (i in 0 until arr.length()) {
                                val u = arr.optJSONObject(i) ?: continue
                                add(
                                    AdminUserSummary(
                                        uid = u.optString("uid", ""),
                                        email = u.optString("email", ""),
                                        displayName = u.optString("displayName", ""),
                                        provider = u.optString("provider", ""),
                                        dailyUsed = u.optInt("dailyUsed", 0),
                                        dailyLimit = u.optInt("dailyLimit", 100),
                                        lastLoginAt = u.optString("lastLoginAt", ""),
                                        username = u.optString("username", ""),
                                        lastActiveAtMs = u.optLong("lastActiveAtMs", 0L),
                                        online = u.optBoolean("online", false),
                                        suspensionStatus = u.optString("suspensionStatus", "active"),
                                        suspendedUntilMs = u.optLong("suspendedUntilMs", 0L),
                                        suspendReason = u.optString("suspendReason", ""),
                                    ),
                                )
                            }
                        }
                    }
                    AdminOverviewPayload(
                        serverTime = obj.optString("serverTime", ""),
                        geminiReady = providers?.optJSONObject("gemini")?.optBoolean("configured", false) == true,
                        openaiReady = providers?.optJSONObject("openai")?.optBoolean("configured", false) == true,
                        claudeReady = providers?.optJSONObject("claude")?.optBoolean("configured", false) == true,
                        versionCode = ver?.optInt("latest_version_code", 82) ?: 82,
                        versionName = ver?.optString("latest_version_name", "6.1.0").orEmpty(),
                        releaseDate = ver?.optString("release_date", "").orEmpty(),
                        downloadUrl = ver?.optString("download_url", "").orEmpty(),
                        forceUpdate = ver?.optBoolean("force_update", false) == true,
                        appName = brandObj?.optString("appName", "")?.trim().orEmpty(),
                        userCount = obj.optInt("userCount", list.size),
                        recentUsers = list,
                    )
                } finally {
                    conn.disconnect()
                }
            }
        }
    }

    suspend fun moderateAdminUser(
        targetUid: String,
        action: String,
        durationMinutes: Long = 0L,
        reason: String = "",
    ): Result<Pair<String, AdminUserSummary>> {
        val session = sessionStore.currentSession()
        if (session == null || !session.isServerVerifiedAdmin || SecurityGuard.isCompromised(context)) {
            return Result.failure(IllegalStateException("Server-verified admin session required."))
        }
        val token = sessionStore.idToken().orEmpty()
        if (token.isBlank()) {
            return Result.failure(IllegalStateException("Admin session expired. Log in again."))
        }
        if (!GeminiErrorMapper.isNetworkConnected(context)) {
            return Result.failure(IllegalStateException("No internet connection."))
        }
        val cert = SecurityGuard.currentCertSha256(context)
        return withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject()
                    .put("targetUid", targetUid)
                    .put("action", action)
                    .put("durationMinutes", durationMinutes)
                    .put("reason", reason.trim())
                    .put("cert_sha256", cert)
                val obj = postAuthedBackend("/api/admin/users/suspend", payload, token)
                val u = obj.optJSONObject("user") ?: JSONObject()
                val updated = AdminUserSummary(
                    uid = u.optString("uid", targetUid),
                    email = u.optString("email", ""),
                    displayName = u.optString("displayName", ""),
                    provider = u.optString("provider", ""),
                    dailyUsed = u.optInt("dailyUsed", 0),
                    dailyLimit = u.optInt("dailyLimit", 100),
                    lastLoginAt = u.optString("lastLoginAt", ""),
                    username = u.optString("username", ""),
                    lastActiveAtMs = u.optLong("lastActiveAtMs", 0L),
                    online = u.optBoolean("online", false),
                    suspensionStatus = u.optString("suspensionStatus", "active"),
                    suspendedUntilMs = u.optLong("suspendedUntilMs", 0L),
                    suspendReason = u.optString("suspendReason", ""),
                )
                obj.optString("message").ifBlank { "Updated user status." } to updated
            }.recoverCatching { err ->
                throw normalizeFailure(err)
            }
        }
    }

    suspend fun updateServerVersionConfig(
        versionCode: Int,
        versionName: String,
        downloadUrl: String,
        forceUpdate: Boolean,
        appName: String = "",
    ): Result<String> {
        val session = sessionStore.currentSession()
        if (session == null || !session.isServerVerifiedAdmin || SecurityGuard.isCompromised(context)) {
            return Result.failure(IllegalStateException("Server-verified admin session required."))
        }
        val token = sessionStore.idToken().orEmpty()
        if (token.isBlank()) {
            return Result.failure(IllegalStateException("Admin session expired. Log in again."))
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                val url = "${FirebaseAuthConfig.PROXY_BASE_URL.trimEnd('/')}/api/admin/version"
                val jsonPayload = JSONObject()
                    .put("latest_version_code", versionCode)
                    .put("latest_version_name", versionName.trim())
                    .put("download_url", downloadUrl.trim())
                    .put("force_update", forceUpdate)
                val cleanAppName = appName.trim()
                if (cleanAppName.length >= 2) {
                    jsonPayload.put("app_name", cleanAppName)
                }
                val jsonBody = jsonPayload.toString()
                val conn = (URI(url).toURL().openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 8_000
                    readTimeout = 15_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("Authorization", "Bearer $token")
                }
                try {
                    OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
                        it.write(jsonBody)
                        it.flush()
                    }
                    val code = conn.responseCode
                    val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                    val text = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use(BufferedReader::readText) }.orEmpty()
                    if (code !in 200..299) {
                        val msg = runCatching { JSONObject(text).optString("message") }.getOrNull().orEmpty()
                            .ifBlank { "Update failed (HTTP $code)." }
                        throw IllegalStateException(msg)
                    }
                    val respObj = runCatching { JSONObject(text) }.getOrNull()
                    respObj?.optJSONObject("brand")?.let { brandJson ->
                        app.automotion.adminstudio.BrandStudioStore.applyServerBrandJson(context, brandJson)
                    }
                    val activeLabel = cleanAppName.ifBlank { app.automotion.ui.home.AutoMotionUiSlots.liveBrand.appName }
                    "Live branding & version saved ($activeLabel v$versionName, code $versionCode)."
                } finally {
                    conn.disconnect()
                }
            }
        }
    }

    suspend fun syncAccount(reissueKey: Boolean = false): Result<AuthUserSession> {
        if (SecurityGuard.isCompromised(context)) {
            sessionStore.clear()
            return Result.failure(SecurityRejectionException("App integrity verification failed."))
        }
        if (!GeminiErrorMapper.isNetworkConnected(context)) {
            return Result.failure(IllegalStateException("No internet connection."))
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                val curSession = sessionStore.currentSession()
                val isAdmin = curSession?.isServerVerifiedAdmin == true
                val idToken = getValidIdToken(forceRefresh = !isAdmin) ?: throw SecurityRejectionException("Please sign in again.")
                if (!isAdmin) {
                    val fbVerified = lookupEmailVerified(idToken)
                    if (!fbVerified) {
                        val email = curSession?.email.orEmpty()
                        val refresh = sessionStore.refreshToken().orEmpty()
                        val prevSent = sessionStore.lastVerificationSentMs(email)
                        if (email.isNotBlank() && refresh.isNotBlank()) {
                            sessionStore.clearSessionKeepPending()
                            sessionStore.savePendingVerification(
                                PendingEmailVerification(
                                    email = email,
                                    displayName = curSession?.displayName.orEmpty(),
                                    idToken = idToken,
                                    refreshToken = refresh,
                                    expiresAtEpochMs = System.currentTimeMillis() + 3_600_000L,
                                    sentAtEpochMs = prevSent,
                                ),
                            )
                        } else {
                            sessionStore.clearSessionKeepPending()
                        }
                        throw SecurityRejectionException("Email verification required.")
                    }
                }
                val payload = callAccountEndpoint(
                    url = "${FirebaseAuthConfig.PROXY_BASE_URL}/v1/account/sync",
                    idToken = idToken,
                    jsonBody = JSONObject()
                        .put("reissue", reissueKey || sessionStore.proxyApiKey().isNullOrBlank())
                        .put("cert_sha256", SecurityGuard.currentCertSha256(context))
                        .toString(),
                )
                if (!payload.emailVerified) {
                    sessionStore.clear()
                    throw SecurityRejectionException("Email verification required.")
                }
                applySyncPayload(payload)
            }
        }
    }

    suspend fun rotateAccountKey(): Result<AuthUserSession> {
        if (SecurityGuard.isCompromised(context)) {
            sessionStore.clear()
            return Result.failure(SecurityRejectionException("App integrity verification failed."))
        }
        if (!GeminiErrorMapper.isNetworkConnected(context)) {
            return Result.failure(IllegalStateException("No internet connection."))
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                val idToken = getValidIdToken() ?: throw SecurityRejectionException("Please sign in again.")
                val payload = callAccountEndpoint(
                    url = "${FirebaseAuthConfig.PROXY_BASE_URL}/v1/account/rotate-key",
                    idToken = idToken,
                    jsonBody = JSONObject()
                        .put("cert_sha256", SecurityGuard.currentCertSha256(context))
                        .toString(),
                )
                applySyncPayload(payload)
            }
        }
    }

    suspend fun fetchAccountProfile(): Result<AuthUserSession> {
        if (SecurityGuard.isCompromised(context)) {
            sessionStore.clear()
            return Result.failure(SecurityRejectionException("App integrity verification failed."))
        }
        if (!GeminiErrorMapper.isNetworkConnected(context)) {
            return Result.failure(IllegalStateException("No internet connection."))
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                val cur = sessionStore.currentSession()
                val idToken = getValidIdToken(forceRefresh = false)
                    ?: throw SecurityRejectionException("Please sign in again.")
                val url = "${FirebaseAuthConfig.PROXY_BASE_URL.trimEnd('/')}/v1/account/profile"
                val conn = (URI(url).toURL().openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8_000
                    readTimeout = 15_000
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("Authorization", "Bearer $idToken")
                }
                try {
                    val code = conn.responseCode
                    val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                    val body = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use(BufferedReader::readText) }.orEmpty()
                    if (code !in 200..299) {
                        val msg = runCatching { JSONObject(body).optString("message") }.getOrNull().orEmpty()
                            .ifBlank { "Unable to fetch profile (HTTP $code)." }
                        if (code == 401 || code == 403) throw SecurityRejectionException(msg)
                        throw IllegalStateException(msg)
                    }
                    val obj = JSONObject(body)
                    val providers = obj.optJSONObject("providers")
                    val payload = AccountSyncPayload(
                        uid = obj.optString("uid", cur?.uid.orEmpty()),
                        email = obj.optString("email", cur?.email.orEmpty()),
                        displayName = obj.optString("displayName", cur?.displayName.orEmpty()),
                        apiKey = null,
                        apiKeyPrefix = obj.optString("apiKeyPrefix", cur?.apiKeyPrefix.orEmpty()),
                        dailyUsed = obj.optInt("dailyUsed", cur?.dailyUsed ?: 0),
                        dailyLimit = obj.optInt("dailyLimit", cur?.dailyLimit ?: 100),
                        serverGeminiReady = providers?.optJSONObject("gemini")?.optBoolean("configured", false)
                            ?: cur?.serverGeminiReady ?: false,
                        serverOpenAiReady = providers?.optJSONObject("openai")?.optBoolean("configured", false)
                            ?: cur?.serverOpenAiReady ?: false,
                        serverClaudeReady = providers?.optJSONObject("claude")?.optBoolean("configured", false)
                            ?: cur?.serverClaudeReady ?: false,
                        role = obj.optString("role", cur?.role ?: "user"),
                        emailVerified = obj.optBoolean("emailVerified", cur?.emailVerified ?: true),
                        username = obj.optString("username", ""),
                        photoBase64 = obj.optString("photoBase64", ""),
                    )
                    applySyncPayload(payload)
                } finally {
                    conn.disconnect()
                }
            }.recoverCatching { err ->
                throw normalizeFailure(err)
            }
        }
    }

    suspend fun updateAccountProfile(
        displayName: String? = null,
        username: String? = null,
        photoBase64: String? = null,
    ): Result<AuthUserSession> {
        if (SecurityGuard.isCompromised(context)) {
            sessionStore.clear()
            return Result.failure(SecurityRejectionException("App integrity verification failed."))
        }
        if (!GeminiErrorMapper.isNetworkConnected(context)) {
            return Result.failure(IllegalStateException("No internet connection."))
        }
        val cleanName = displayName?.trim()
        if (cleanName != null && cleanName.length < 2) {
            return Result.failure(IllegalArgumentException("Display name must be at least 2 characters."))
        }
        val cleanUser = username?.trim()?.lowercase()?.removePrefix("@")
        if (!cleanUser.isNullOrEmpty() && !Regex("^[a-z0-9_.]{3,24}$").matches(cleanUser)) {
            return Result.failure(IllegalArgumentException("Username must be 3-24 characters using a-z, 0-9, _ or ."))
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                val cur = sessionStore.currentSession()
                val idToken = getValidIdToken(forceRefresh = false)
                    ?: throw SecurityRejectionException("Please sign in again.")
                val json = JSONObject().put("cert_sha256", SecurityGuard.currentCertSha256(context))
                if (cleanName != null) json.put("displayName", cleanName)
                if (cleanUser != null) json.put("username", cleanUser)
                if (photoBase64 != null) json.put("photoBase64", photoBase64)
                val url = "${FirebaseAuthConfig.PROXY_BASE_URL.trimEnd('/')}/v1/account/profile"
                val conn = (URI(url).toURL().openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 10_000
                    readTimeout = 20_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("Authorization", "Bearer $idToken")
                }
                try {
                    OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
                        it.write(json.toString())
                        it.flush()
                    }
                    val code = conn.responseCode
                    val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                    val body = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use(BufferedReader::readText) }.orEmpty()
                    if (code !in 200..299) {
                        val msg = runCatching { JSONObject(body).optString("message") }.getOrNull().orEmpty()
                            .ifBlank { "Profile update failed (HTTP $code)." }
                        if (code == 401 || code == 403) throw SecurityRejectionException(msg)
                        throw IllegalStateException(msg)
                    }
                    val obj = JSONObject(body)
                    if (cleanName != null && cur?.authProvider == "password") {
                        runCatching {
                            val upd = JSONObject()
                                .put("idToken", idToken)
                                .put("displayName", cleanName)
                                .put("returnSecureToken", false)
                                .toString()
                            postJson(
                                "https://identitytoolkit.googleapis.com/v1/accounts:update?key=${FirebaseAuthConfig.FIREBASE_WEB_API_KEY}",
                                upd,
                            )
                        }
                    }
                    val providers = obj.optJSONObject("providers")
                    val payload = AccountSyncPayload(
                        uid = obj.optString("uid", cur?.uid.orEmpty()),
                        email = obj.optString("email", cur?.email.orEmpty()),
                        displayName = obj.optString("displayName", cleanName ?: cur?.displayName.orEmpty()),
                        apiKey = null,
                        apiKeyPrefix = obj.optString("apiKeyPrefix", cur?.apiKeyPrefix.orEmpty()),
                        dailyUsed = obj.optInt("dailyUsed", cur?.dailyUsed ?: 0),
                        dailyLimit = obj.optInt("dailyLimit", cur?.dailyLimit ?: 100),
                        serverGeminiReady = providers?.optJSONObject("gemini")?.optBoolean("configured", false)
                            ?: cur?.serverGeminiReady ?: false,
                        serverOpenAiReady = providers?.optJSONObject("openai")?.optBoolean("configured", false)
                            ?: cur?.serverOpenAiReady ?: false,
                        serverClaudeReady = providers?.optJSONObject("claude")?.optBoolean("configured", false)
                            ?: cur?.serverClaudeReady ?: false,
                        role = obj.optString("role", cur?.role ?: "user"),
                        emailVerified = obj.optBoolean("emailVerified", cur?.emailVerified ?: true),
                        username = obj.optString("username", cleanUser ?: ""),
                        photoBase64 = obj.optString("photoBase64", photoBase64 ?: ""),
                    )
                    applySyncPayload(payload)
                } finally {
                    conn.disconnect()
                }
            }.recoverCatching { err ->
                throw normalizeFailure(err)
            }
        }
    }

    suspend fun changeAccountPassword(
        currentPassword: String,
        newPassword: String,
        saveToVault: Boolean = true,
    ): Result<String> {
        if (currentPassword.isBlank()) {
            return Result.failure(IllegalArgumentException("Enter your current password."))
        }
        if (newPassword.length < 6) {
            return Result.failure(IllegalArgumentException("New password must be at least 6 characters."))
        }
        if (SecurityGuard.isCompromised(context)) {
            sessionStore.clear()
            return Result.failure(SecurityRejectionException("App integrity verification failed."))
        }
        if (!GeminiErrorMapper.isNetworkConnected(context)) {
            return Result.failure(IllegalStateException("No internet connection."))
        }
        val cur = sessionStore.currentSession()
            ?: return Result.failure(IllegalStateException("Log in first to change password."))
        if (cur.authProvider == "admin_code") {
            return Result.failure(IllegalStateException("Admin secret credentials are server-managed."))
        }
        if (cur.authProvider == "google.com") {
            return Result.failure(IllegalStateException("Google accounts manage password via Google Account settings, or use Send Reset Link."))
        }
        val email = cur.email.trim()
        if (!isValidEmailSyntax(email)) {
            return Result.failure(IllegalArgumentException("Account email is unavailable."))
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                val verifyBody = JSONObject()
                    .put("email", email)
                    .put("password", currentPassword)
                    .put("returnSecureToken", true)
                    .toString()
                val verifyRaw = postJson(
                    "https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=${FirebaseAuthConfig.FIREBASE_WEB_API_KEY}",
                    verifyBody,
                )
                val verifiedToken = JSONObject(verifyRaw).getString("idToken")
                val updateBody = JSONObject()
                    .put("idToken", verifiedToken)
                    .put("password", newPassword)
                    .put("returnSecureToken", true)
                    .toString()
                val updRaw = postJson(
                    "https://identitytoolkit.googleapis.com/v1/accounts:update?key=${FirebaseAuthConfig.FIREBASE_WEB_API_KEY}",
                    updateBody,
                )
                val updObj = JSONObject(updRaw)
                val nextId = updObj.optString("idToken", verifiedToken)
                val nextRefresh = updObj.optString("refreshToken", sessionStore.refreshToken().orEmpty())
                val expiresSec = updObj.optString("expiresIn", "3600").toLongOrNull() ?: 3600L
                sessionStore.saveTokens(nextId, nextRefresh, System.currentTimeMillis() + expiresSec * 1000L)
                val inVault = sessionStore.loadSavedCredentials().any { it.email.equals(email, ignoreCase = true) }
                if (saveToVault || inVault) {
                    sessionStore.saveVaultCredential(email, newPassword, cur.displayName)
                }
                "Password updated successfully."
            }.recoverCatching { err ->
                throw normalizeFailure(err)
            }
        }
    }

    suspend fun listConnectedCloudAgents(): Result<Pair<Boolean, List<CloudConnectedAgent>>> {
        if (SecurityGuard.isCompromised(context)) {
            sessionStore.clear()
            return Result.failure(SecurityRejectionException("App integrity verification failed."))
        }
        if (!GeminiErrorMapper.isNetworkConnected(context)) {
            return Result.failure(IllegalStateException("No internet connection."))
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                val idToken = getValidIdToken(forceRefresh = false)
                    ?: throw SecurityRejectionException("Please sign in again.")
                val url = "${FirebaseAuthConfig.PROXY_BASE_URL.trimEnd('/')}/api/mcp/agents"
                val conn = (URI(url).toURL().openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8_000
                    readTimeout = 15_000
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("Authorization", "Bearer $idToken")
                }
                try {
                    val code = conn.responseCode
                    val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                    val body = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use(BufferedReader::readText) }.orEmpty()
                    if (code !in 200..299) {
                        val msg = runCatching { JSONObject(body).optString("message") }.getOrNull().orEmpty()
                            .ifBlank { "Unable to load connected agents (HTTP $code)." }
                        throw IllegalStateException(msg)
                    }
                    val obj = JSONObject(body)
                    val bridgeOnline = obj.optJSONObject("bridge")?.optBoolean("online", false) == true
                    val list = parseCloudAgents(obj.optJSONArray("agents"))
                    bridgeOnline to list
                } finally {
                    conn.disconnect()
                }
            }.recoverCatching { err ->
                throw normalizeFailure(err)
            }
        }
    }

    suspend fun manageConnectedCloudAgent(
        action: String,
        agentId: String = "",
        accessMode: String = "",
    ): Result<List<CloudConnectedAgent>> {
        if (SecurityGuard.isCompromised(context)) {
            sessionStore.clear()
            return Result.failure(SecurityRejectionException("App integrity verification failed."))
        }
        if (!GeminiErrorMapper.isNetworkConnected(context)) {
            return Result.failure(IllegalStateException("No internet connection."))
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                val idToken = getValidIdToken(forceRefresh = false)
                    ?: throw SecurityRejectionException("Please sign in again.")
                val payload = JSONObject()
                    .put("action", action)
                    .put("agentId", agentId)
                    .put("accessMode", accessMode)
                    .toString()
                val url = "${FirebaseAuthConfig.PROXY_BASE_URL.trimEnd('/')}/api/mcp/agents/manage"
                val conn = (URI(url).toURL().openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 8_000
                    readTimeout = 15_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("Authorization", "Bearer $idToken")
                }
                try {
                    OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
                        it.write(payload)
                        it.flush()
                    }
                    val code = conn.responseCode
                    val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                    val body = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use(BufferedReader::readText) }.orEmpty()
                    if (code !in 200..299) {
                        val msg = runCatching { JSONObject(body).optString("message") }.getOrNull().orEmpty()
                            .ifBlank { "Unable to manage cloud agent (HTTP $code)." }
                        throw IllegalStateException(msg)
                    }
                    parseCloudAgents(JSONObject(body).optJSONArray("agents"))
                } finally {
                    conn.disconnect()
                }
            }.recoverCatching { err ->
                throw normalizeFailure(err)
            }
        }
    }

    private fun parseCloudAgents(arr: JSONArray?): List<CloudConnectedAgent> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("agentId", "").trim()
                if (id.isBlank()) continue
                add(
                    CloudConnectedAgent(
                        agentId = id,
                        clientName = o.optString("clientName", "Cloud MCP Client"),
                        clientVersion = o.optString("clientVersion", ""),
                        protocolVersion = o.optString("protocolVersion", "2025-03-26"),
                        transport = o.optString("transport", "Cloud HTTP"),
                        remoteIp = o.optString("remoteIp", ""),
                        accessMode = o.optString("accessMode", "full"),
                        status = o.optString("status", "connected"),
                        requestsCount = o.optInt("requestsCount", 0),
                        lastMethod = o.optString("lastMethod", ""),
                        lastTool = o.optString("lastTool", ""),
                        connectedAtMs = o.optLong("connectedAtMs", 0L),
                        lastSeenMs = o.optLong("lastSeenMs", 0L),
                        liveSse = o.optBoolean("liveSse", false),
                    ),
                )
            }
        }.sortedByDescending { it.lastSeenMs }
    }

    suspend fun signOut() {
        runCatching { credentialManager.clearCredentialState(ClearCredentialStateRequest()) }
        sessionStore.clearSessionOnly()
    }

    fun loadSavedCredentials(): List<SavedAccountCredential> = sessionStore.loadSavedCredentials()

    fun saveVaultCredential(email: String, password: String, label: String = "") {
        sessionStore.saveVaultCredential(email, password, label)
    }

    fun deleteVaultCredential(email: String) {
        sessionStore.deleteVaultCredential(email)
    }

    fun clearVaultCredentials() {
        sessionStore.clearVaultCredentials()
    }

    fun getValidIdToken(forceRefresh: Boolean = false): String? {
        val cached = sessionStore.idToken()
        val expiresAt = sessionStore.expiresAtEpochMs()
        if (!forceRefresh && !cached.isNullOrBlank() && System.currentTimeMillis() < expiresAt - 60_000L) {
            return cached
        }
        val refresh = sessionStore.refreshToken() ?: return cached
        return runCatching {
            val form = "grant_type=refresh_token&refresh_token=" + URLEncoder.encode(refresh, "UTF-8")
            val raw = postForm(
                "https://securetoken.googleapis.com/v1/token?key=${FirebaseAuthConfig.FIREBASE_WEB_API_KEY}",
                form,
            )
            val obj = JSONObject(raw)
            val nextId = obj.getString("id_token")
            val nextRefresh = obj.optString("refresh_token", refresh)
            val expiresSec = obj.optString("expires_in", "3600").toLongOrNull() ?: 3600L
            sessionStore.saveTokens(nextId, nextRefresh, System.currentTimeMillis() + expiresSec * 1000L)
            nextId
        }.getOrNull() ?: cached
    }

    private fun refreshBundleTokens(bundle: FirebaseTokenBundle): FirebaseTokenBundle {
        if (bundle.refreshToken.isBlank()) return bundle
        return runCatching {
            val form = "grant_type=refresh_token&refresh_token=" + URLEncoder.encode(bundle.refreshToken, "UTF-8")
            val raw = postForm(
                "https://securetoken.googleapis.com/v1/token?key=${FirebaseAuthConfig.FIREBASE_WEB_API_KEY}",
                form,
            )
            val obj = JSONObject(raw)
            val nextId = obj.getString("id_token")
            val nextRefresh = obj.optString("refresh_token", bundle.refreshToken)
            val expiresSec = obj.optString("expires_in", "3600").toLongOrNull() ?: 3600L
            bundle.copy(
                idToken = nextId,
                refreshToken = nextRefresh,
                expiresAtEpochMs = System.currentTimeMillis() + expiresSec * 1000L,
            )
        }.getOrDefault(bundle)
    }

    private fun refreshPendingToken(pending: PendingEmailVerification): PendingEmailVerification {
        if (pending.refreshToken.isBlank()) return pending
        return runCatching {
            val form = "grant_type=refresh_token&refresh_token=" + URLEncoder.encode(pending.refreshToken, "UTF-8")
            val raw = postForm(
                "https://securetoken.googleapis.com/v1/token?key=${FirebaseAuthConfig.FIREBASE_WEB_API_KEY}",
                form,
            )
            val obj = JSONObject(raw)
            val nextId = obj.getString("id_token")
            val nextRefresh = obj.optString("refresh_token", pending.refreshToken)
            val expiresSec = obj.optString("expires_in", "3600").toLongOrNull() ?: 3600L
            pending.copy(
                idToken = nextId,
                refreshToken = nextRefresh,
                expiresAtEpochMs = System.currentTimeMillis() + expiresSec * 1000L,
            )
        }.getOrDefault(pending)
    }

    private fun refreshPendingTokenStrict(pending: PendingEmailVerification): PendingEmailVerification {
        if (pending.refreshToken.isBlank()) return pending
        val form = "grant_type=refresh_token&refresh_token=" + URLEncoder.encode(pending.refreshToken, "UTF-8")
        val raw = runCatching {
            postForm(
                "https://securetoken.googleapis.com/v1/token?key=${FirebaseAuthConfig.FIREBASE_WEB_API_KEY}",
                form,
            )
        }.getOrElse { err ->
            if (err is IOException) throw err
            val msg = err.message.orEmpty()
            if (msg.contains("TOKEN_EXPIRED", ignoreCase = true) ||
                msg.contains("INVALID_REFRESH_TOKEN", ignoreCase = true) ||
                msg.contains("USER_TOKEN_EXPIRED", ignoreCase = true) ||
                msg.contains("USER_DISABLED", ignoreCase = true) ||
                msg.contains("USER_NOT_FOUND", ignoreCase = true) ||
                msg.contains("expired", ignoreCase = true)
            ) {
                sessionStore.clearPendingVerification()
                throw ExpiredSessionException("Session expired after password or account update. Please Log In with your new password.")
            }
            return pending
        }
        val obj = JSONObject(raw)
        val nextId = obj.getString("id_token")
        val nextRefresh = obj.optString("refresh_token", pending.refreshToken)
        val expiresSec = obj.optString("expires_in", "3600").toLongOrNull() ?: 3600L
        return pending.copy(
            idToken = nextId,
            refreshToken = nextRefresh,
            expiresAtEpochMs = System.currentTimeMillis() + expiresSec * 1000L,
        )
    }

    private fun lookupEmailVerified(idToken: String): Boolean {
        val raw = postJson(
            "https://identitytoolkit.googleapis.com/v1/accounts:lookup?key=${FirebaseAuthConfig.FIREBASE_WEB_API_KEY}",
            JSONObject().put("idToken", idToken).toString(),
        )
        val users = JSONObject(raw).optJSONArray("users") ?: return false
        if (users.length() == 0) return false
        return users.getJSONObject(0).optBoolean("emailVerified", false)
    }

    private fun extractUidOrThrow(idToken: String): String {
        val raw = postJson(
            "https://identitytoolkit.googleapis.com/v1/accounts:lookup?key=${FirebaseAuthConfig.FIREBASE_WEB_API_KEY}",
            JSONObject().put("idToken", idToken).toString(),
        )
        val users = JSONObject(raw).optJSONArray("users")
        val uid = if (users != null && users.length() > 0) users.getJSONObject(0).optString("localId", "") else ""
        if (uid.isBlank()) throw SecurityRejectionException("Account verification could not confirm user ID.")
        return uid
    }

    private fun sendVerificationEmail(idToken: String) {
        val body = JSONObject()
            .put("requestType", "VERIFY_EMAIL")
            .put("idToken", idToken)
            .toString()
        postJson(
            "https://identitytoolkit.googleapis.com/v1/accounts:sendOobCode?key=${FirebaseAuthConfig.FIREBASE_WEB_API_KEY}",
            body,
        )
    }

    private fun finishSignIn(bundle: FirebaseTokenBundle): AuthUserSession {
        if (SecurityGuard.isCompromised(context)) {
            sessionStore.clear()
            throw SecurityRejectionException("App integrity verification failed.")
        }
        val certHash = SecurityGuard.currentCertSha256(context)
        val syncResult = runCatching {
            val needsKey = sessionStore.proxyApiKey().isNullOrBlank()
            callAccountEndpoint(
                url = "${FirebaseAuthConfig.PROXY_BASE_URL}/v1/account/sync",
                idToken = bundle.idToken,
                jsonBody = JSONObject()
                    .put("reissue", needsKey)
                    .put("cert_sha256", certHash)
                    .toString(),
            )
        }.getOrElse { err ->
            sessionStore.clear()
            throw err
        }
        if (!syncResult.emailVerified) {
            sessionStore.clear()
            throw SecurityRejectionException("Email verification is required before signing in.")
        }
        sessionStore.saveTokens(bundle.idToken, bundle.refreshToken, bundle.expiresAtEpochMs)
        return applySyncPayload(syncResult, bundle.authProvider, bundle.displayName)
    }

    private fun applySyncPayload(
        payload: AccountSyncPayload,
        fallbackProvider: String? = null,
        fallbackName: String? = null,
    ): AuthUserSession {
        if (!payload.apiKey.isNullOrBlank()) {
            sessionStore.saveProxyApiKey(payload.apiKey, payload.apiKeyPrefix)
        }
        val prev = sessionStore.currentSession()
        val finalName = payload.displayName.ifBlank { fallbackName ?: prev?.displayName.orEmpty() }
        val finalProvider = fallbackProvider ?: prev?.authProvider?.takeIf { it.isNotBlank() } ?: "password"
        val finalRole = payload.role.takeIf { it.isNotBlank() && it != "user" }
            ?: prev?.role?.takeIf { it == "admin" && finalProvider == "admin_code" }
            ?: payload.role.ifBlank { "user" }
        sessionStore.saveProfile(
            uid = payload.uid,
            email = payload.email,
            displayName = finalName,
            authProvider = finalProvider,
            apiKeyPrefix = payload.apiKeyPrefix.ifBlank { prev?.apiKeyPrefix.orEmpty() },
            dailyUsed = payload.dailyUsed,
            dailyLimit = payload.dailyLimit,
            serverGeminiReady = payload.serverGeminiReady,
            serverOpenAiReady = payload.serverOpenAiReady,
            serverClaudeReady = payload.serverClaudeReady,
            role = finalRole,
            emailVerified = payload.emailVerified,
            username = payload.username,
            photoBase64 = payload.photoBase64,
        )
        return sessionStore.currentSession()!!
    }

    private fun exchangeGoogleIdToken(googleIdToken: String): FirebaseTokenBundle {
        val postBody = "id_token=" + URLEncoder.encode(googleIdToken, "UTF-8") + "&providerId=google.com"
        val body = JSONObject()
            .put("postBody", postBody)
            .put("requestUri", "http://localhost")
            .put("returnIdpCredential", true)
            .put("returnSecureToken", true)
            .toString()
        val raw = postJson(
            "https://identitytoolkit.googleapis.com/v1/accounts:signInWithIdp?key=${FirebaseAuthConfig.FIREBASE_WEB_API_KEY}",
            body,
        )
        return parseAuthBundle(JSONObject(raw), "google.com")
    }

    private fun parseAuthBundle(obj: JSONObject, provider: String): FirebaseTokenBundle {
        val expiresSec = obj.optString("expiresIn", "3600").toLongOrNull() ?: 3600L
        return FirebaseTokenBundle(
            uid = obj.getString("localId"),
            email = obj.optString("email", ""),
            displayName = obj.optString("displayName", ""),
            authProvider = provider,
            idToken = obj.getString("idToken"),
            refreshToken = obj.optString("refreshToken"),
            expiresAtEpochMs = System.currentTimeMillis() + expiresSec * 1000L,
        )
    }

    private fun callAccountEndpoint(url: String, idToken: String, jsonBody: String): AccountSyncPayload {
        val conn = (URI(url).toURL().openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8_000
            readTimeout = 15_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Authorization", "Bearer $idToken")
        }
        try {
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
                it.write(jsonBody)
                it.flush()
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use(BufferedReader::readText) }.orEmpty()
            if (code !in 200..299) {
                val msg = runCatching { JSONObject(body).optString("message") }.getOrNull().orEmpty()
                    .ifBlank { "Account verification failed (HTTP $code)." }
                if (code == 401 || code == 403) {
                    throw SecurityRejectionException(msg)
                }
                throw IllegalStateException(msg)
            }
            val obj = JSONObject(body)
            val providers = obj.optJSONObject("providers")
            return AccountSyncPayload(
                uid = obj.optString("uid", ""),
                email = obj.optString("email", ""),
                displayName = obj.optString("displayName", ""),
                apiKey = obj.optString("apiKey", "").takeIf { it.isNotBlank() && it != "null" },
                apiKeyPrefix = obj.optString("apiKeyPrefix", ""),
                dailyUsed = obj.optInt("dailyUsed", 0),
                dailyLimit = obj.optInt("dailyLimit", 100),
                serverGeminiReady = providers?.optJSONObject("gemini")?.optBoolean("configured", false) == true,
                serverOpenAiReady = providers?.optJSONObject("openai")?.optBoolean("configured", false) == true,
                serverClaudeReady = providers?.optJSONObject("claude")?.optBoolean("configured", false) == true,
                role = obj.optString("role", "user"),
                emailVerified = obj.optBoolean("emailVerified", false),
                username = obj.optString("username", ""),
                photoBase64 = obj.optString("photoBase64", ""),
            )
        } finally {
            conn.disconnect()
        }
    }

    private fun postJson(url: String, jsonBody: String): String {
        val conn = (URI(url).toURL().openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8_000
            readTimeout = 15_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Accept", "application/json")
        }
        return sendAndReadFirebase(conn, jsonBody)
    }

    private fun postForm(url: String, formBody: String): String {
        val conn = (URI(url).toURL().openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8_000
            readTimeout = 15_000
            doOutput = true
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            setRequestProperty("Accept", "application/json")
        }
        return sendAndReadFirebase(conn, formBody)
    }

    private fun sendAndReadFirebase(conn: HttpURLConnection, body: String): String {
        try {
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
                it.write(body)
                it.flush()
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use(BufferedReader::readText) }.orEmpty()
            if (code !in 200..299) {
                throw IllegalStateException(mapFirebaseError(text, code))
            }
            return text
        } finally {
            conn.disconnect()
        }
    }

    private fun isValidEmailSyntax(email: String): Boolean {
        val parts = email.split("@")
        if (parts.size != 2) return false
        val local = parts[0]
        val domain = parts[1]
        return local.isNotBlank() && domain.contains(".") && !domain.startsWith(".") && !domain.endsWith(".")
    }

    private fun normalizeFailure(err: Throwable): Throwable = when (err) {
        is SecurityRejectionException -> err
        is IllegalArgumentException -> err
        is IOException -> IllegalStateException("Network error. Check your internet connection and try again.", err)
        else -> err
    }

    private fun mapFirebaseError(raw: String, code: Int): String {
        val fbCode = runCatching {
            JSONObject(raw).optJSONObject("error")?.optString("message").orEmpty()
        }.getOrDefault("")
        val key = fbCode.substringBefore(" ").trim()
        return when (key) {
            "EMAIL_EXISTS" -> "This email is already in use. Switch to Log In or reset your password."
            "INVALID_EMAIL", "MISSING_EMAIL" -> "Please enter a valid email address."
            "WEAK_PASSWORD" -> "Password is too weak. Use at least 6 characters."
            "INVALID_LOGIN_CREDENTIALS", "INVALID_PASSWORD", "MISSING_PASSWORD" -> "Incorrect email or password."
            "EMAIL_NOT_FOUND" -> "No account found with this email address. Please Sign Up first."
            "USER_DISABLED" -> "This account has been disabled."
            "TOO_MANY_ATTEMPTS_TRY_LATER", "QUOTA_EXCEEDED" -> "Too many requests. Please wait a minute and try again."
            "OPERATION_NOT_ALLOWED" -> "Email/Password sign-in is disabled in Firebase Console."
            "CREDENTIAL_TOO_OLD_LOGIN_AGAIN" -> "Please log in again with your password."
            "TOKEN_EXPIRED", "USER_TOKEN_EXPIRED", "INVALID_REFRESH_TOKEN", "INVALID_ID_TOKEN" -> "Session expired. Please Log In again."
            "INVALID_IDP_RESPONSE", "INVALID_CREDENTIAL" -> "Google Sign-In verification failed. Try again."
            else -> if (fbCode.isNotBlank()) fbCode else "Authentication error (HTTP $code)."
        }
    }

    private companion object {
        const val COOLDOWN_MS = 60_000L
    }
}
