package app.automotion.aiassistant

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Debug
import app.automotion.BuildConfig
import java.io.File
import java.security.MessageDigest

object SecurityGuard {
    private const val BIT_SIGNATURE = 1
    private const val BIT_DEBUGGER = 2
    private const val BIT_HOOK = 4
    private const val BIT_DEX = 8

    @Volatile
    private var nativeReady = false

    init {
        nativeReady = runCatching {
            System.loadLibrary("amengine")
            true
        }.getOrDefault(false)
    }

    external fun nativeVerifyIntegrity(sourceDir: String, certSha256Hex: String): Int

    external fun nativeDexDigest(sourceDir: String): String

    fun checkFlags(context: Context): Int {
        var flags = 0
        if (!BuildConfig.DEBUG) {
            if (Debug.isDebuggerConnected() || Debug.waitingForDebugger()) {
                flags = flags or BIT_DEBUGGER
            }
            if (nativeReady) {
                val certHex = currentCertSha256(context)
                val nativeFlags = runCatching {
                    nativeVerifyIntegrity(context.applicationInfo.sourceDir, certHex)
                }.getOrDefault(BIT_SIGNATURE)
                flags = flags or nativeFlags
            } else {
                flags = flags or BIT_SIGNATURE
            }
            if (detectHookArtifacts()) {
                flags = flags or BIT_HOOK
            }
        }
        return flags
    }

    fun isCompromised(context: Context): Boolean = !BuildConfig.DEBUG && checkFlags(context) != 0

    fun enforceSilently(activity: Activity, authStore: AuthSessionStore): Boolean {
        if (!isCompromised(activity)) return true
        runCatching { authStore.clear() }
        runCatching { activity.finishAffinity() }
        return false
    }

    fun currentDexDigest(context: Context): String {
        if (!nativeReady) return ""
        return runCatching { nativeDexDigest(context.applicationInfo.sourceDir) }.getOrDefault("")
    }

    fun currentCertSha256(context: Context): String = runCatching {
        val pm = context.packageManager
        val pkg = context.packageName
        val bytes = if (Build.VERSION.SDK_INT >= 28) {
            val info = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES)
            info.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES).signatures?.firstOrNull()?.toByteArray()
        } ?: return ""
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }.getOrDefault("")

    private fun detectHookArtifacts(): Boolean {
        val markers = listOf("frida", "xposed", "lsposed", "substrate", "libgadget")
        val mapsText = runCatching { File("/proc/self/maps").readText().lowercase() }.getOrDefault("")
        if (markers.any { mapsText.contains(it) }) return true
        val statusText = runCatching { File("/proc/self/status").readText() }.getOrDefault("")
        val tracer = statusText.lineSequence()
            .firstOrNull { it.startsWith("TracerPid:") }
            ?.substringAfter(":")
            ?.trim()
            ?.toIntOrNull() ?: 0
        return tracer > 0
    }
}
