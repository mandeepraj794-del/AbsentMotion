package app.absentmotion.aiassistant

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.net.UnknownServiceException
import javax.net.ssl.SSLException

class GeminiApiException(
    val httpCode: Int,
    val userMessage: String,
) : IllegalStateException(userMessage)

object GeminiErrorMapper {
    fun isNetworkConnected(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun fromThrowable(error: Throwable): String = when (error) {
        is GeminiApiException -> error.userMessage
        is UnknownHostException, is ConnectException ->
            "No internet connection. Please check Wi-Fi or mobile data and try again."
        is SocketTimeoutException ->
            "Request timed out. Your internet connection seems slow — please try again."
        is SSLException, is UnknownServiceException ->
            "Secure connection to Gemini failed. Check your device date, time, and network."
        is IOException ->
            "Network error while reaching Gemini: ${error.localizedMessage ?: "Please try again."}"
        else -> error.message?.takeIf { it.isNotBlank() } ?: "Something went wrong. Please try again."
    }

    fun fromHttp(code: Int, rawBody: String, fallbackMessage: String?): GeminiApiException {
        val parsed = parseGoogleErrorMessage(rawBody)
        val lower = (parsed + " " + rawBody).lowercase()
        val message = when {
            code == 400 && (lower.contains("api_key_invalid") || lower.contains("api key not valid") || lower.contains("invalid_api_key")) ->
                "Invalid API key. Open App Settings → API Settings, check your key, and tap 'Test & Save'."
            code == 401 || code == 403 ->
                if (lower.contains("api key") || lower.contains("permission") || lower.contains("unauthenticated") || lower.contains("unauthorized") || lower.contains("invalid")) {
                    "Invalid or unauthorized API key (HTTP $code). Verify your key and try another backup slot."
                } else {
                    "Access denied by AI API (HTTP $code). ${parsed.ifBlank { fallbackMessage.orEmpty() }}"
                }
            code == 429 || lower.contains("resource_exhausted") || lower.contains("quota") || lower.contains("rate_limit") ->
                "API quota exceeded or rate limit reached (HTTP 429). Add a backup key (Key 2/3) or try again shortly."
            code == 404 ->
                "Selected model was not found or unavailable for this key (HTTP 404). Enable Auto-Select Free Model."
            code in 500..599 ->
                "AI server is temporarily unavailable (HTTP $code). Please try again shortly."
            parsed.isNotBlank() -> "API error (HTTP $code): $parsed"
            !fallbackMessage.isNullOrBlank() -> "API error (HTTP $code): $fallbackMessage"
            else -> "AI request failed with HTTP $code."
        }
        return GeminiApiException(httpCode = code, userMessage = message)
    }

    private fun parseGoogleErrorMessage(rawBody: String): String {
        if (rawBody.isBlank()) return ""
        return runCatching {
            val json = JSONObject(rawBody)
            json.optJSONObject("error")?.optString("message", "")?.trim().orEmpty()
        }.getOrDefault("")
    }
}
