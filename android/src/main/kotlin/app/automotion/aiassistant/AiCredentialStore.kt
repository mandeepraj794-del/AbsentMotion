package app.automotion.aiassistant

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class AiCredentialStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    init {
        migrateLegacyGeminiKey()
    }

    fun hasKey(provider: AiProviderKind = AiProviderKind.GEMINI): Boolean =
        (0 until AiModelsConfig.MAX_KEY_SLOTS).any { hasKeySlot(provider, it) }

    fun hasKeySlot(provider: AiProviderKind, slot: Int): Boolean =
        prefs.contains(slotKey(provider, slot))

    fun maskedSuffix(provider: AiProviderKind, slot: Int): String? =
        prefs.getString(suffixKey(provider, slot), null)

    fun activeSlots(provider: AiProviderKind): List<Int> =
        (0 until AiModelsConfig.MAX_KEY_SLOTS).filter { hasKeySlot(provider, it) }

    fun enabledSlots(provider: AiProviderKind): List<Int> =
        activeSlots(provider).filter { isSlotEnabled(provider, it) }

    fun hasEnabledKey(provider: AiProviderKind): Boolean =
        enabledSlots(provider).isNotEmpty()

    fun isSlotEnabled(provider: AiProviderKind, slot: Int): Boolean {
        val safeSlot = slot.coerceIn(0, AiModelsConfig.MAX_KEY_SLOTS - 1)
        return prefs.getBoolean(enabledKey(provider, safeSlot), true)
    }

    fun setSlotEnabled(provider: AiProviderKind, slot: Int, enabled: Boolean) {
        val safeSlot = slot.coerceIn(0, AiModelsConfig.MAX_KEY_SLOTS - 1)
        prefs.edit().putBoolean(enabledKey(provider, safeSlot), enabled).apply()
    }

    fun slotLabel(provider: AiProviderKind, slot: Int): String {
        val safeSlot = slot.coerceIn(0, AiModelsConfig.MAX_KEY_SLOTS - 1)
        return prefs.getString(labelKey(provider, safeSlot), null)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: "${provider.label} Key ${safeSlot + 1}"
    }

    fun setSlotLabel(provider: AiProviderKind, slot: Int, label: String) {
        val safeSlot = slot.coerceIn(0, AiModelsConfig.MAX_KEY_SLOTS - 1)
        val clean = label.trim().take(36)
        if (clean.isEmpty()) {
            prefs.edit().remove(labelKey(provider, safeSlot)).apply()
        } else {
            prefs.edit().putString(labelKey(provider, safeSlot), clean).apply()
        }
    }

    fun readKey(provider: AiProviderKind = AiProviderKind.GEMINI, slot: Int = -1): CharArray? {
        if (slot >= 0) return decryptKey(slotKey(provider, slot))
        for (i in enabledSlots(provider)) {
            val found = decryptKey(slotKey(provider, i))
            if (found != null && found.isNotEmpty()) return found
        }
        return null
    }

    fun saveKey(keyChars: CharArray, provider: AiProviderKind = AiProviderKind.GEMINI, slot: Int = 0) {
        val safeSlot = slot.coerceIn(0, AiModelsConfig.MAX_KEY_SLOTS - 1)
        val raw = String(keyChars).trim()
        val plain = raw.toByteArray(Charsets.UTF_8)
        val suffix = if (raw.length >= 4) "••••${raw.takeLast(4)}" else "••••"
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
            val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
            val encrypted = Base64.encodeToString(cipher.doFinal(plain), Base64.NO_WRAP)
            prefs.edit()
                .putString(slotKey(provider, safeSlot), "$iv:$encrypted")
                .putString(suffixKey(provider, safeSlot), suffix)
                .putBoolean(enabledKey(provider, safeSlot), true)
                .apply()
        } finally {
            plain.fill(0)
        }
    }

    fun clearKey(provider: AiProviderKind = AiProviderKind.GEMINI, slot: Int = -1) {
        val editor = prefs.edit()
        if (slot >= 0) {
            editor
                .remove(slotKey(provider, slot))
                .remove(suffixKey(provider, slot))
                .remove(enabledKey(provider, slot))
                .remove(labelKey(provider, slot))
        } else {
            for (i in 0 until AiModelsConfig.MAX_KEY_SLOTS) {
                editor
                    .remove(slotKey(provider, i))
                    .remove(suffixKey(provider, i))
                    .remove(enabledKey(provider, i))
                    .remove(labelKey(provider, i))
            }
        }
        editor.apply()
    }

    private fun migrateLegacyGeminiKey() {
        val legacy = prefs.getString(LEGACY_GEMINI_KEY, null) ?: return
        val firstSlot = slotKey(AiProviderKind.GEMINI, 0)
        if (!prefs.contains(firstSlot)) {
            prefs.edit()
                .putString(firstSlot, legacy)
                .putString(suffixKey(AiProviderKind.GEMINI, 0), "••••saved")
                .remove(LEGACY_GEMINI_KEY)
                .apply()
        }
    }

    private fun decryptKey(prefName: String): CharArray? {
        val encoded = prefs.getString(prefName, null) ?: return null
        return runCatching {
            val parts = encoded.split(":")
            if (parts.size != 2) return null
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val cipherBytes = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(cipherBytes), Charsets.UTF_8).toCharArray()
        }.getOrNull()
    }

    private fun slotKey(provider: AiProviderKind, slot: Int): String =
        "enc_${provider.id}_slot_$slot"

    private fun suffixKey(provider: AiProviderKind, slot: Int): String =
        "sfx_${provider.id}_slot_$slot"

    private fun enabledKey(provider: AiProviderKind, slot: Int): String =
        "en_${provider.id}_slot_$slot"

    private fun labelKey(provider: AiProviderKind, slot: Int): String =
        "lbl_${provider.id}_slot_$slot"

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

    private companion object {
        const val PREFS_NAME = "am_ai_assistant_secrets"
        const val LEGACY_GEMINI_KEY = "gemini_api_key_enc"
        const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        const val KEY_ALIAS = "automotion_ai_assistant_aes"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
