package app.automotion.adminstudio

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.FileProvider
import app.automotion.BuildConfig
import app.automotion.aiassistant.AuthSessionStore
import app.automotion.aiassistant.FirebaseAuthConfig
import app.automotion.aiassistant.SecurityGuard
import app.automotion.ui.home.AutoMotionUiSlots
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URI
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object BrandStudioStore {
    private const val PREFS_NAME = "automotion_brand_studio"
    private const val KEY_PROFILE_JSON = "brand_profile_json"

    @Volatile
    private var cachedLogoB64: String? = null

    @Volatile
    private var cachedLogoBitmap: ImageBitmap? = null

    fun loadLocal(context: Context): AdminBrandProfile {
        val raw = runCatching {
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_PROFILE_JSON, null)
        }.getOrNull().orEmpty()
        if (raw.isBlank()) return AdminBrandProfile.defaults()
        return runCatching {
            AdminBrandProfile.fromJson(JSONObject(raw))
        }.getOrElse { AdminBrandProfile.defaults() }
    }

    fun applyToRuntime(context: Context, profile: AdminBrandProfile, persist: Boolean = true) {
        if (persist) {
            runCatching {
                context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_PROFILE_JSON, profile.toJson(includeLogo = true).toString())
                    .apply()
            }
        }
        AutoMotionUiSlots.liveBrand = profile.toLiveBrandState()
        val b64 = profile.customLogoBase64.trim()
        if (b64.isEmpty()) {
            cachedLogoB64 = ""
            cachedLogoBitmap = null
            AutoMotionUiSlots.customLogoBitmap = null
        } else if (b64 != cachedLogoB64) {
            val bmp = decodeBase64ImageBitmap(b64)
            cachedLogoB64 = b64
            cachedLogoBitmap = bmp
            AutoMotionUiSlots.customLogoBitmap = bmp
        }
    }

    fun decodeBase64ImageBitmap(b64: String): ImageBitmap? {
        val clean = b64.trim()
        if (clean.isEmpty()) return null
        return runCatching {
            val bytes = Base64.decode(clean, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()
    }

    suspend fun compressLogoUriToBase64(context: Context, uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            } ?: throw IllegalStateException("Could not open selected image.")
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                throw IllegalArgumentException("Selected file is not a valid image.")
            }
            var sample = 1
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            while (maxDim / sample > 512) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: throw IllegalStateException("Failed to decode selected image.")
            try {
                var targetEdge = 256
                var encoded = ""
                while (targetEdge >= 96) {
                    val scale = targetEdge.toFloat() / maxOf(decoded.width, decoded.height).coerceAtLeast(1)
                    val w = (decoded.width * scale).toInt().coerceAtLeast(1)
                    val h = (decoded.height * scale).toInt().coerceAtLeast(1)
                    val scaled = if (decoded.width == w && decoded.height == h) decoded else Bitmap.createScaledBitmap(decoded, w, h, true)
                    val baos = ByteArrayOutputStream()
                    scaled.compress(Bitmap.CompressFormat.PNG, 100, baos)
                    if (scaled !== decoded) scaled.recycle()
                    val candidate = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                    if (candidate.length <= BrandValidationLimits.MAX_LOGO_BASE64) {
                        encoded = candidate
                        break
                    }
                    targetEdge -= 48
                }
                if (encoded.isBlank()) {
                    throw IllegalArgumentException("Logo image is too detailed. Try a simpler PNG or icon.")
                }
                encoded
            } finally {
                decoded.recycle()
            }
        }
    }

    fun applyServerBrandJson(context: Context, brandObj: JSONObject): AdminBrandProfile {
        val local = loadLocal(context)
        val updated = AdminBrandProfile.fromJson(brandObj, local)
        applyToRuntime(context, updated, persist = true)
        return updated
    }

    suspend fun syncPublicBrandConfig(context: Context): Result<AdminBrandProfile> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "${FirebaseAuthConfig.PROXY_BASE_URL.trimEnd('/')}/api/app/config"
            val conn = (URI(url).toURL().openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 12_000
                setRequestProperty("Accept", "application/json")
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    throw IllegalStateException("Failed to fetch app brand config (HTTP $code).")
                }
                val raw = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use(BufferedReader::readText)
                val obj = JSONObject(raw)
                val brandObj = obj.optJSONObject("brand") ?: throw IllegalStateException("Brand config missing.")
                val verObj = obj.optJSONObject("version")
                val local = loadLocal(context)
                var merged = AdminBrandProfile.fromJson(brandObj, local)
                val verName = verObj?.optString("latest_version_name", "")?.trim().orEmpty()
                if (merged.versionLabelOverride.isBlank() && verName.isNotBlank() && verName != BuildConfig.VERSION_NAME) {
                    merged = merged.copy(versionLabelOverride = verName)
                }
                applyToRuntime(context, merged, persist = true)
                merged
            } finally {
                conn.disconnect()
            }
        }
    }

    suspend fun fetchAdminBrand(context: Context, authStore: AuthSessionStore): Result<AdminBrandProfile> = withContext(Dispatchers.IO) {
        val session = authStore.currentSession()
        if (session == null || !session.isServerVerifiedAdmin || SecurityGuard.isCompromised(context)) {
            return@withContext Result.failure(IllegalStateException("Server-verified admin session required."))
        }
        val token = authStore.idToken().orEmpty()
        if (token.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Admin session expired. Please log in again."))
        }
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
                        .ifBlank { "Could not load brand studio config (HTTP $code)." }
                    throw IllegalStateException(msg)
                }
                val obj = JSONObject(text)
                val brandObj = obj.optJSONObject("brand")
                val local = loadLocal(context)
                val loaded = if (brandObj != null) AdminBrandProfile.fromJson(brandObj, local) else local
                applyToRuntime(context, loaded, persist = true)
                loaded
            } finally {
                conn.disconnect()
            }
        }
    }

    suspend fun publishAdminBrand(
        context: Context,
        authStore: AuthSessionStore,
        profile: AdminBrandProfile,
        syncOtaVersion: Boolean = true,
    ): Result<AdminBrandProfile> = withContext(Dispatchers.IO) {
        val err = profile.validate()
        if (err != null) {
            return@withContext Result.failure(IllegalArgumentException(err))
        }
        val session = authStore.currentSession()
        if (session == null || !session.isServerVerifiedAdmin || SecurityGuard.isCompromised(context)) {
            return@withContext Result.failure(IllegalStateException("Server-verified admin session required."))
        }
        val token = authStore.idToken().orEmpty()
        val certHash = SecurityGuard.currentCertSha256(context)
        if (token.isBlank() || certHash.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Admin session or app integrity unavailable."))
        }
        runCatching {
            val url = "${FirebaseAuthConfig.PROXY_BASE_URL.trimEnd('/')}/api/admin/brand"
            val body = JSONObject()
                .put("cert_sha256", certHash)
                .put("syncOtaVersion", syncOtaVersion)
                .put("brand", profile.toJson(includeLogo = true))
                .toString()
            val conn = (URI(url).toURL().openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 20_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Authorization", "Bearer $token")
            }
            try {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
                    it.write(body)
                    it.flush()
                }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val text = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use(BufferedReader::readText) }.orEmpty()
                if (code !in 200..299) {
                    val msg = runCatching { JSONObject(text).optString("message") }.getOrNull().orEmpty()
                        .ifBlank { "Publish failed (HTTP $code)." }
                    throw IllegalStateException(msg)
                }
                val obj = JSONObject(text)
                val saved = obj.optJSONObject("brand")?.let { AdminBrandProfile.fromJson(it, profile) } ?: profile
                applyToRuntime(context, saved, persist = true)
                saved
            } finally {
                conn.disconnect()
            }
        }
    }

    suspend fun resetAdminBrand(context: Context, authStore: AuthSessionStore): Result<AdminBrandProfile> = withContext(Dispatchers.IO) {
        val session = authStore.currentSession()
        if (session == null || !session.isServerVerifiedAdmin || SecurityGuard.isCompromised(context)) {
            return@withContext Result.failure(IllegalStateException("Server-verified admin session required."))
        }
        val token = authStore.idToken().orEmpty()
        val certHash = SecurityGuard.currentCertSha256(context)
        if (token.isBlank() || certHash.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Admin session or app integrity unavailable."))
        }
        runCatching {
            val url = "${FirebaseAuthConfig.PROXY_BASE_URL.trimEnd('/')}/api/admin/brand"
            val body = JSONObject()
                .put("cert_sha256", certHash)
                .put("action", "reset")
                .toString()
            val conn = (URI(url).toURL().openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 20_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Authorization", "Bearer $token")
            }
            try {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
                    it.write(body)
                    it.flush()
                }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val text = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use(BufferedReader::readText) }.orEmpty()
                if (code !in 200..299) {
                    val msg = runCatching { JSONObject(text).optString("message") }.getOrNull().orEmpty()
                        .ifBlank { "Reset failed (HTTP $code)." }
                    throw IllegalStateException(msg)
                }
                val obj = JSONObject(text)
                val defaults = obj.optJSONObject("brand")?.let { AdminBrandProfile.fromJson(it, AdminBrandProfile.defaults()) } ?: AdminBrandProfile.defaults()
                applyToRuntime(context, defaults, persist = true)
                defaults
            } finally {
                conn.disconnect()
            }
        }
    }

    suspend fun exportAndShareBuildSpecZip(context: Context, profile: AdminBrandProfile): Result<File> = withContext(Dispatchers.IO) {
        val validationError = profile.validate()
        if (validationError != null) {
            return@withContext Result.failure(IllegalArgumentException(validationError))
        }
        runCatching {
            val exportRoot = context.getExternalFilesDir("brand_export")
                ?: throw IllegalStateException("External export storage is unavailable.")
            if (!exportRoot.exists()) exportRoot.mkdirs()
            val slug = profile.apkPackageNameDraft.replace('.', '_').ifBlank { "automotion" }
            val outZip = File(exportRoot, "${slug}_build_spec.zip")
            val versionProps = "versionCode=${profile.apkVersionCodeDraft}\nversionName=${profile.apkVersionNameDraft.trim()}\n"
            val gradleCmd = buildString {
                append("./gradlew :app:assembleCompatRelease")
                append(" -PamAppId=\"").append(profile.apkPackageNameDraft.trim()).append('"')
                append(" -PamAppLabel=\"").append(profile.apkLauncherLabelDraft.trim().replace("\"", "\\\"")).append('"')
                append(" -PamVersionCode=").append(profile.apkVersionCodeDraft)
                append(" -PamVersionName=\"").append(profile.apkVersionNameDraft.trim().replace("\"", "\\\"")).append('"')
                append("\n")
            }
            val manifestSpec = JSONObject().apply {
                put("installedPackageName", BuildConfig.APPLICATION_ID)
                put("installedVersionCode", BuildConfig.VERSION_CODE)
                put("installedVersionName", BuildConfig.VERSION_NAME)
                put("targetPackageName", profile.apkPackageNameDraft.trim())
                put("targetLauncherLabel", profile.apkLauncherLabelDraft.trim())
                put("targetVersionCode", profile.apkVersionCodeDraft)
                put("targetVersionName", profile.apkVersionNameDraft.trim())
                put("downloadUrl", profile.apkDownloadUrl.trim())
                put("forceUpdate", profile.apkForceUpdate)
                put("brand", profile.toJson(includeLogo = false))
            }

            ZipOutputStream(BufferedOutputStream(FileOutputStream(outZip))).use { zos ->
                zos.putNextEntry(ZipEntry("brand_spec.json"))
                zos.write(manifestSpec.toString(2).toByteArray(Charsets.UTF_8))
                zos.closeEntry()

                zos.putNextEntry(ZipEntry("version.properties"))
                zos.write(versionProps.toByteArray(Charsets.UTF_8))
                zos.closeEntry()

                zos.putNextEntry(ZipEntry("build_command.txt"))
                zos.write(gradleCmd.toByteArray(Charsets.UTF_8))
                zos.closeEntry()

                val logoB64 = profile.customLogoBase64.trim()
                if (logoB64.isNotEmpty()) {
                    val pngBytes = runCatching { Base64.decode(logoB64, Base64.DEFAULT) }.getOrNull()
                    if (pngBytes != null && pngBytes.isNotEmpty()) {
                        zos.putNextEntry(ZipEntry("custom_logo.png"))
                        zos.write(pngBytes)
                        zos.closeEntry()
                    }
                }
            }

            val shareUri = FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.files", outZip)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/zip"
                putExtra(Intent.EXTRA_STREAM, shareUri)
                putExtra(Intent.EXTRA_SUBJECT, "${profile.appName.trim()} APK Build Spec")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(sendIntent, "Export APK Build Spec").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            outZip
        }
    }
}
