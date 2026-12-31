package app.automotion.aiassistant

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class SavedAccountCredential(
    val email: String,
    val password: String,
    val label: String = "",
    val savedAtMs: Long = 0L,
)

data class AuthUserSession(
    val uid: String,
    val email: String,
    val displayName: String,
    val authProvider: String,
    val apiKeyPrefix: String,
    val dailyUsed: Int,
    val dailyLimit: Int,
    val serverGeminiReady: Boolean,
    val serverOpenAiReady: Boolean,
    val serverClaudeReady: Boolean,
    val role: String = "user",
    val emailVerified: Boolean = false,
    val username: String = "",
    val photoBase64: String = "",
) {
    val isServerVerifiedAdmin: Boolean
        get() = role == "admin" && authProvider == "admin_code"

    fun isServerReadyFor(provider: AiProviderKind): Boolean = when (provider) {
        AiProviderKind.GEMINI -> serverGeminiReady
        AiProviderKind.OPENAI -> serverOpenAiReady
        AiProviderKind.CLAUDE -> serverClaudeReady
        AiProviderKind.CUSTOM -> false
    }
}

class AuthSessionStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun readVerifiedSeal(): SealedProfile? {
        val raw = decrypt(KEY_SEAL_ENC) ?: return null
        val parts = raw.split("\n")
        if (parts.size != 5) return null
        val uid = parts[0]
        val email = parts[1]
        val provider = parts[2]
        val role = parts[3]
        val verified = parts[4] == "true"
        if (uid.isBlank() || provider.isBlank() || !verified) return null
        return SealedProfile(uid, email, provider, role, verified)
    }

    fun isSignedIn(): Boolean {
        val uid = prefs.getString(KEY_UID, "").orEmpty()
        if (uid.isBlank()) return false
        val seal = readVerifiedSeal() ?: run {
            clear()
            return false
        }
        val storedEmail = prefs.getString(KEY_EMAIL, "").orEmpty()
        val storedProvider = prefs.getString(KEY_AUTH_PROVIDER, "").orEmpty()
        val storedRole = prefs.getString(KEY_ROLE, "user").orEmpty().ifBlank { "user" }
        val storedVerified = prefs.getBoolean(KEY_EMAIL_VERIFIED, false)
        if (seal.uid != uid || seal.email != storedEmail || seal.provider != storedProvider || seal.role != storedRole || !storedVerified) {
            clear()
            return false
        }
        val hasToken = prefs.getString(KEY_REFRESH_ENC, "").orEmpty().isNotBlank() ||
            (seal.provider == "admin_code" &&
                prefs.getString(KEY_ID_ENC, "").orEmpty().isNotBlank() &&
                System.currentTimeMillis() < prefs.getLong(KEY_EXPIRES_AT, 0L))
        if (!hasToken) return false
        return true
    }

    fun currentSession(): AuthUserSession? {
        if (!isSignedIn()) return null
        val seal = readVerifiedSeal() ?: return null
        return AuthUserSession(
            uid = seal.uid,
            email = seal.email,
            displayName = prefs.getString(KEY_DISPLAY_NAME, "").orEmpty(),
            authProvider = seal.provider,
            apiKeyPrefix = prefs.getString(KEY_PROXY_PREFIX, "").orEmpty(),
            dailyUsed = prefs.getInt(KEY_DAILY_USED, 0),
            dailyLimit = prefs.getInt(KEY_DAILY_LIMIT, 100),
            serverGeminiReady = prefs.getBoolean(KEY_SRV_GEMINI, false),
            serverOpenAiReady = prefs.getBoolean(KEY_SRV_OPENAI, false),
            serverClaudeReady = prefs.getBoolean(KEY_SRV_CLAUDE, false),
            role = seal.role,
            emailVerified = seal.verified,
            username = prefs.getString(KEY_USERNAME, "").orEmpty(),
            photoBase64 = prefs.getString(KEY_PHOTO_B64, "").orEmpty(),
        )
    }

    fun saveTokens(idToken: String, refreshToken: String, expiresAtEpochMs: Long) {
        val ed = prefs.edit()
            .putString(KEY_ID_ENC, encrypt(idToken))
            .putLong(KEY_EXPIRES_AT, expiresAtEpochMs)
        if (refreshToken.isNotBlank()) {
            ed.putString(KEY_REFRESH_ENC, encrypt(refreshToken))
        }
        ed.apply()
    }

    fun saveProxyApiKey(rawKey: String, prefix: String) {
        if (rawKey.isBlank()) return
        prefs.edit()
            .putString(KEY_PROXY_ENC, encrypt(rawKey))
            .putString(KEY_PROXY_PREFIX, prefix)
            .apply()
    }

    fun saveProfile(
        uid: String,
        email: String,
        displayName: String,
        authProvider: String,
        apiKeyPrefix: String = prefs.getString(KEY_PROXY_PREFIX, "").orEmpty(),
        dailyUsed: Int = prefs.getInt(KEY_DAILY_USED, 0),
        dailyLimit: Int = prefs.getInt(KEY_DAILY_LIMIT, 100),
        serverGeminiReady: Boolean = prefs.getBoolean(KEY_SRV_GEMINI, false),
        serverOpenAiReady: Boolean = prefs.getBoolean(KEY_SRV_OPENAI, false),
        serverClaudeReady: Boolean = prefs.getBoolean(KEY_SRV_CLAUDE, false),
        role: String = "user",
        emailVerified: Boolean = true,
        username: String = prefs.getString(KEY_USERNAME, "").orEmpty(),
        photoBase64: String? = null,
    ) {
        val cleanUid = uid.replace("\n", "")
        val cleanEmail = email.replace("\n", "")
        val cleanProvider = authProvider.replace("\n", "")
        val cleanRole = role.replace("\n", "").ifBlank { "user" }
        val cleanUsername = username.replace("\n", "").trim().lowercase()
        val sealPayload = "$cleanUid\n$cleanEmail\n$cleanProvider\n$cleanRole\n$emailVerified"
        val ed = prefs.edit()
            .putString(KEY_UID, cleanUid)
            .putString(KEY_EMAIL, cleanEmail)
            .putString(KEY_DISPLAY_NAME, displayName)
            .putString(KEY_AUTH_PROVIDER, cleanProvider)
            .putString(KEY_PROXY_PREFIX, apiKeyPrefix)
            .putInt(KEY_DAILY_USED, dailyUsed)
            .putInt(KEY_DAILY_LIMIT, dailyLimit)
            .putBoolean(KEY_SRV_GEMINI, serverGeminiReady)
            .putBoolean(KEY_SRV_OPENAI, serverOpenAiReady)
            .putBoolean(KEY_SRV_CLAUDE, serverClaudeReady)
            .putString(KEY_ROLE, cleanRole)
            .putBoolean(KEY_EMAIL_VERIFIED, emailVerified)
            .putString(KEY_USERNAME, cleanUsername)
            .putString(KEY_SEAL_ENC, encrypt(sealPayload))
            .remove(KEY_PENDING_ENC)
        if (photoBase64 != null) {
            if (photoBase64.isBlank()) ed.remove(KEY_PHOTO_B64) else ed.putString(KEY_PHOTO_B64, photoBase64)
        }
        ed.apply()
    }

    fun savePendingVerification(pending: PendingEmailVerification) {
        val json = JSONObject()
            .put("email", pending.email)
            .put("displayName", pending.displayName)
            .put("idToken", pending.idToken)
            .put("refreshToken", pending.refreshToken)
            .put("expiresAtEpochMs", pending.expiresAtEpochMs)
            .put("sentAtEpochMs", pending.sentAtEpochMs)
            .toString()
        prefs.edit()
            .putString(KEY_PENDING_ENC, encrypt(json))
            .apply()
    }

    fun loadPendingVerification(): PendingEmailVerification? {
        val raw = decrypt(KEY_PENDING_ENC) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            val email = obj.optString("email", "")
            val idToken = obj.optString("idToken", "")
            val refreshToken = obj.optString("refreshToken", "")
            if (email.isBlank() || (idToken.isBlank() && refreshToken.isBlank())) return null
            PendingEmailVerification(
                email = email,
                displayName = obj.optString("displayName", ""),
                idToken = idToken,
                refreshToken = refreshToken,
                expiresAtEpochMs = obj.optLong("expiresAtEpochMs", 0L),
                sentAtEpochMs = obj.optLong("sentAtEpochMs", 0L),
            )
        }.getOrNull()
    }

    fun clearPendingVerification() {
        prefs.edit().remove(KEY_PENDING_ENC).apply()
    }

    fun lastVerificationSentMs(email: String): Long {
        val norm = email.trim().lowercase()
        if (norm.isBlank()) return 0L
        val storedEmail = prefs.getString(KEY_LAST_VERIFY_EMAIL, "").orEmpty()
        return if (storedEmail == norm) prefs.getLong(KEY_LAST_VERIFY_MS, 0L) else 0L
    }

    fun recordVerificationSent(email: String, atMs: Long = System.currentTimeMillis()) {
        val norm = email.trim().lowercase()
        if (norm.isBlank()) return
        prefs.edit()
            .putString(KEY_LAST_VERIFY_EMAIL, norm)
            .putLong(KEY_LAST_VERIFY_MS, atMs)
            .apply()
    }

    fun updateQuota(dailyUsed: Int, dailyLimit: Int) {
        prefs.edit()
            .putInt(KEY_DAILY_USED, dailyUsed)
            .putInt(KEY_DAILY_LIMIT, dailyLimit)
            .apply()
    }

    fun idToken(): String? = decrypt(KEY_ID_ENC)
    fun refreshToken(): String? = decrypt(KEY_REFRESH_ENC)
    fun proxyApiKey(): String? = decrypt(KEY_PROXY_ENC)
    fun expiresAtEpochMs(): Long = prefs.getLong(KEY_EXPIRES_AT, 0L)

    fun clear() {
        prefs.edit().clear().apply()
    }

    fun clearSessionOnly() {
        prefs.edit()
            .remove(KEY_UID)
            .remove(KEY_EMAIL)
            .remove(KEY_DISPLAY_NAME)
            .remove(KEY_AUTH_PROVIDER)
            .remove(KEY_ID_ENC)
            .remove(KEY_REFRESH_ENC)
            .remove(KEY_EXPIRES_AT)
            .remove(KEY_PROXY_ENC)
            .remove(KEY_PROXY_PREFIX)
            .remove(KEY_DAILY_USED)
            .remove(KEY_DAILY_LIMIT)
            .remove(KEY_SRV_GEMINI)
            .remove(KEY_SRV_OPENAI)
            .remove(KEY_SRV_CLAUDE)
            .remove(KEY_ROLE)
            .remove(KEY_EMAIL_VERIFIED)
            .remove(KEY_USERNAME)
            .remove(KEY_PHOTO_B64)
            .remove(KEY_SEAL_ENC)
            .remove(KEY_PENDING_ENC)
            .remove(KEY_LAST_VERIFY_EMAIL)
            .remove(KEY_LAST_VERIFY_MS)
            .apply()
    }

    fun clearSessionKeepPending() {
        prefs.edit()
            .remove(KEY_UID)
            .remove(KEY_EMAIL)
            .remove(KEY_DISPLAY_NAME)
            .remove(KEY_AUTH_PROVIDER)
            .remove(KEY_ID_ENC)
            .remove(KEY_REFRESH_ENC)
            .remove(KEY_EXPIRES_AT)
            .remove(KEY_PROXY_ENC)
            .remove(KEY_PROXY_PREFIX)
            .remove(KEY_DAILY_USED)
            .remove(KEY_DAILY_LIMIT)
            .remove(KEY_SRV_GEMINI)
            .remove(KEY_SRV_OPENAI)
            .remove(KEY_SRV_CLAUDE)
            .remove(KEY_ROLE)
            .remove(KEY_EMAIL_VERIFIED)
            .remove(KEY_USERNAME)
            .remove(KEY_PHOTO_B64)
            .remove(KEY_SEAL_ENC)
            .apply()
    }

    fun loadSavedCredentials(): List<SavedAccountCredential> {
        val raw = decrypt(KEY_CRED_VAULT_ENC) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val em = o.optString("email", "").trim()
                    val pw = o.optString("password", "")
                    if (em.isNotBlank() && pw.isNotBlank()) {
                        add(
                            SavedAccountCredential(
                                email = em,
                                password = pw,
                                label = o.optString("label", ""),
                                savedAtMs = o.optLong("savedAtMs", 0L),
                            ),
                        )
                    }
                }
            }.sortedByDescending { it.savedAtMs }
        }.getOrDefault(emptyList())
    }

    fun saveVaultCredential(email: String, password: String, label: String = "") {
        val cleanEmail = email.trim()
        if (cleanEmail.isBlank() || password.isBlank()) return
        val existing = loadSavedCredentials()
            .filterNot { it.email.equals(cleanEmail, ignoreCase = true) }
            .toMutableList()
        existing.add(
            0,
            SavedAccountCredential(
                email = cleanEmail,
                password = password,
                label = label.trim(),
                savedAtMs = System.currentTimeMillis(),
            ),
        )
        persistVault(existing.take(20))
    }

    fun deleteVaultCredential(email: String) {
        val cleanEmail = email.trim()
        if (cleanEmail.isBlank()) return
        val filtered = loadSavedCredentials().filterNot { it.email.equals(cleanEmail, ignoreCase = true) }
        persistVault(filtered)
    }

    fun clearVaultCredentials() {
        prefs.edit().remove(KEY_CRED_VAULT_ENC).apply()
    }

    private fun persistVault(items: List<SavedAccountCredential>) {
        if (items.isEmpty()) {
            prefs.edit().remove(KEY_CRED_VAULT_ENC).apply()
            return
        }
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject()
                    .put("email", item.email)
                    .put("password", item.password)
                    .put("label", item.label)
                    .put("savedAtMs", item.savedAtMs),
            )
        }
        prefs.edit().putString(KEY_CRED_VAULT_ENC, encrypt(arr.toString())).apply()
    }

    private fun encrypt(raw: String): String {
        val plain = raw.toByteArray(Charsets.UTF_8)
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
            val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
            val encrypted = Base64.encodeToString(cipher.doFinal(plain), Base64.NO_WRAP)
            "$iv:$encrypted"
        } finally {
            plain.fill(0)
        }
    }

    private fun decrypt(prefKey: String): String? {
        val encoded = prefs.getString(prefKey, null) ?: return null
        return runCatching {
            val parts = encoded.split(":")
            if (parts.size != 2) return null
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val data = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(data), Charsets.UTF_8)
        }.getOrNull()
    }

    private fun getOrCreateSecretKey(): SecretKey {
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

    private data class SealedProfile(
        val uid: String,
        val email: String,
        val provider: String,
        val role: String,
        val verified: Boolean,
    )

    private companion object {
        const val PREFS_NAME = "am_ai_auth_session"
        const val KEY_UID = "uid"
        const val KEY_EMAIL = "email"
        const val KEY_DISPLAY_NAME = "display_name"
        const val KEY_AUTH_PROVIDER = "auth_provider"
        const val KEY_ID_ENC = "id_tok_enc"
        const val KEY_REFRESH_ENC = "refresh_tok_enc"
        const val KEY_EXPIRES_AT = "id_expires_at"
        const val KEY_PROXY_ENC = "proxy_key_enc"
        const val KEY_PROXY_PREFIX = "proxy_key_prefix"
        const val KEY_DAILY_USED = "daily_used"
        const val KEY_DAILY_LIMIT = "daily_limit"
        const val KEY_SRV_GEMINI = "srv_gemini_ready"
        const val KEY_SRV_OPENAI = "srv_openai_ready"
        const val KEY_SRV_CLAUDE = "srv_claude_ready"
        const val KEY_ROLE = "verified_role"
        const val KEY_EMAIL_VERIFIED = "email_verified"
        const val KEY_USERNAME = "username"
        const val KEY_PHOTO_B64 = "photo_b64"
        const val KEY_SEAL_ENC = "profile_seal_enc"
        const val KEY_PENDING_ENC = "pending_verify_enc"
        const val KEY_LAST_VERIFY_EMAIL = "last_verify_email"
        const val KEY_LAST_VERIFY_MS = "last_verify_ms"
        const val KEY_CRED_VAULT_ENC = "cred_vault_enc"
        const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        const val KEY_ALIAS = "automotion_auth_aes"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
