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
import org.json.JSONObject
import java.io.BufferedReader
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
)

class FirebaseAuthClient(
    private val context: Context,
    private val sessionStore: AuthSessionStore,
) {
    private val credentialManager by lazy { CredentialManager.create(context) }

    suspend fun signInWithGoogle(activity: Activity): Result<AuthUserSession> {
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
                finishSignIn(bundle)
            }
        }
    }

    suspend fun signInWithEmail(email: String, password: String): Result<AuthUserSession> {
        val cleanEmail = email.trim()
        if (cleanEmail.isEmpty() || password.isEmpty()) {
            return Result.failure(IllegalArgumentException("Enter both your email address and password."))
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
                    "https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=${FirebaseAuthConfig.FIREBASE_WEB_API_KEY}",
                    body,
                )
                val bundle = parseAuthBundle(JSONObject(raw), "password")
                finishSignIn(bundle)
            }
        }
    }

    suspend fun signUpWithEmail(email: String, password: String, displayName: String): Result<AuthUserSession> {
        val cleanEmail = email.trim()
        val cleanName = displayName.trim()
        if (cleanEmail.isEmpty() || !cleanEmail.contains("@")) {
            return Result.failure(IllegalArgumentException("Enter a valid email address."))
        }
        if (password.length < 6) {
            return Result.failure(IllegalArgumentException("Password must be at least 6 characters."))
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
                runCatching {
                    val verify = JSONObject()
                        .put("requestType", "VERIFY_EMAIL")
                        .put("idToken", bundle.idToken)
                        .toString()
                    postJson(
                        "https://identitytoolkit.googleapis.com/v1/accounts:sendOobCode?key=${FirebaseAuthConfig.FIREBASE_WEB_API_KEY}",
                        verify,
                    )
                }
                finishSignIn(bundle)
            }
        }
    }

    suspend fun sendPasswordReset(email: String): Result<String> {
        val cleanEmail = email.trim()
        if (cleanEmail.isEmpty() || !cleanEmail.contains("@")) {
            return Result.failure(IllegalArgumentException("Enter your email address first."))
        }
        if (!GeminiErrorMapper.isNetworkConnected(context)) {
            return Result.failure(IllegalStateException("No internet connection."))
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                val body = JSONObject()
                    .put("requestType", "PASSWORD_RESET")
                    .put("email", cleanEmail)
                    .toString()
                postJson(
                    "https://identitytoolkit.googleapis.com/v1/accounts:sendOobCode?key=${FirebaseAuthConfig.FIREBASE_WEB_API_KEY}",
                    body,
                )
                "Password reset link sent to $cleanEmail. Check your inbox (and spam folder)."
            }
        }
    }

    suspend fun signInWithAdminCode(adminCode: String): Result<AuthUserSession> {
        val clean = adminCode.trim()
        if (clean.isEmpty()) {
            return Result.failure(IllegalArgumentException("Enter the admin code."))
        }
        if (SecurityGuard.isCompromised(context)) {
            return Result.failure(IllegalStateException("Unable to sign in right now."))
        }
        if (!GeminiErrorMapper.isNetworkConnected(context)) {
            return Result.failure(IllegalStateException("No internet connection. Please connect and try again."))
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                val certHash = SecurityGuard.currentCertSha256(context)
                val body = JSONObject()
                    .put("admin_code", clean)
                    .put("cert_sha256", certHash)
                    .toString()
                val raw = postJson(
                    "${FirebaseAuthConfig.PROXY_BASE_URL.trimEnd('/')}/api/auth/login",
                    body,
                )
                val obj = JSONObject(raw)
                val token = obj.getString("token")
                val expiresAt = obj.optLong("expiresAtEpochMs", System.currentTimeMillis() + 3_600_000L)
                val role = obj.optString("role", "user")
                if (role != "admin") {
                    throw IllegalStateException("Admin verification failed.")
                }
                val providers = obj.optJSONObject("providers")
                sessionStore.saveTokens(token, "", expiresAt)
                sessionStore.saveProfile(
                    uid = obj.optString("uid", "automotion-admin"),
                    email = obj.optString("email", AutoMotionLinks.SUPPORT_EMAIL),
                    displayName = obj.optString("displayName", "AutoMotion Admin"),
                    authProvider = "admin_code",
                    apiKeyPrefix = "server-admin-jwt",
                    dailyUsed = 0,
                    dailyLimit = 9999,
                    serverGeminiReady = providers?.optJSONObject("gemini")?.optBoolean("configured", false) == true,
                    serverOpenAiReady = providers?.optJSONObject("openai")?.optBoolean("configured", false) == true,
                    serverClaudeReady = providers?.optJSONObject("claude")?.optBoolean("configured", false) == true,
                    role = role,
                )
                sessionStore.currentSession() ?: throw IllegalStateException("Could not save admin session.")
            }
        }
    }

    suspend fun syncAccount(reissueKey: Boolean = false): Result<AuthUserSession> {
        if (!GeminiErrorMapper.isNetworkConnected(context)) {
            return Result.failure(IllegalStateException("No internet connection."))
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                val idToken = getValidIdToken() ?: throw IllegalStateException("Please sign in again.")
                val payload = callAccountEndpoint(
                    url = "${FirebaseAuthConfig.PROXY_BASE_URL}/v1/account/sync",
                    idToken = idToken,
                    jsonBody = JSONObject().put("reissue", reissueKey || sessionStore.proxyApiKey().isNullOrBlank()).toString(),
                )
                applySyncPayload(payload)
            }
        }
    }

    suspend fun rotateAccountKey(): Result<AuthUserSession> {
        if (!GeminiErrorMapper.isNetworkConnected(context)) {
            return Result.failure(IllegalStateException("No internet connection."))
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                val idToken = getValidIdToken() ?: throw IllegalStateException("Please sign in again.")
                val payload = callAccountEndpoint(
                    url = "${FirebaseAuthConfig.PROXY_BASE_URL}/v1/account/rotate-key",
                    idToken = idToken,
                    jsonBody = "{}",
                )
                applySyncPayload(payload)
            }
        }
    }

    suspend fun signOut() {
        runCatching { credentialManager.clearCredentialState(ClearCredentialStateRequest()) }
        sessionStore.clear()
    }

    fun getValidIdToken(): String? {
        val cached = sessionStore.idToken()
        val expiresAt = sessionStore.expiresAtEpochMs()
        if (!cached.isNullOrBlank() && System.currentTimeMillis() < expiresAt - 60_000L) {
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

    private fun finishSignIn(bundle: FirebaseTokenBundle): AuthUserSession {
        sessionStore.saveTokens(bundle.idToken, bundle.refreshToken, bundle.expiresAtEpochMs)
        sessionStore.saveProfile(
            uid = bundle.uid,
            email = bundle.email,
            displayName = bundle.displayName,
            authProvider = bundle.authProvider,
        )
        val syncTry = runCatching {
            val needsKey = sessionStore.proxyApiKey().isNullOrBlank()
            val payload = callAccountEndpoint(
                url = "${FirebaseAuthConfig.PROXY_BASE_URL}/v1/account/sync",
                idToken = bundle.idToken,
                jsonBody = JSONObject().put("reissue", needsKey).toString(),
            )
            applySyncPayload(payload, bundle.authProvider, bundle.displayName)
        }
        return syncTry.getOrElse {
            sessionStore.currentSession() ?: AuthUserSession(
                uid = bundle.uid,
                email = bundle.email,
                displayName = bundle.displayName,
                authProvider = bundle.authProvider,
                apiKeyPrefix = "",
                dailyUsed = 0,
                dailyLimit = 100,
                serverGeminiReady = false,
                serverOpenAiReady = false,
                serverClaudeReady = false,
            )
        }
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
        val finalProvider = fallbackProvider ?: prev?.authProvider.orEmpty()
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
            refreshToken = obj.getString("refreshToken"),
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
                    .ifBlank { "Account sync failed (HTTP $code)." }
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

    private fun mapFirebaseError(raw: String, code: Int): String {
        val fbCode = runCatching {
            JSONObject(raw).optJSONObject("error")?.optString("message").orEmpty()
        }.getOrDefault("")
        val key = fbCode.substringBefore(" ").trim()
        return when (key) {
            "EMAIL_EXISTS" -> "This email is already registered. Switch to Sign In instead."
            "INVALID_LOGIN_CREDENTIALS", "EMAIL_NOT_FOUND", "INVALID_PASSWORD" -> "Incorrect email or password."
            "USER_DISABLED" -> "This account has been disabled."
            "WEAK_PASSWORD" -> "Password is too weak. Use at least 6 characters."
            "INVALID_EMAIL" -> "Please enter a valid email address."
            "TOO_MANY_ATTEMPTS_TRY_LATER" -> "Too many attempts. Wait a minute and try again."
            "OPERATION_NOT_ALLOWED" -> "This sign-in method is currently disabled."
            "INVALID_IDP_RESPONSE", "INVALID_CREDENTIAL" -> "Google Sign-In verification failed. Try again."
            else -> if (fbCode.isNotBlank()) fbCode else "Authentication error (HTTP $code)."
        }
    }
}
