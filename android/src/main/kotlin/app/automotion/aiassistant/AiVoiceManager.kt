package app.automotion.aiassistant

import android.content.Context
import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URI
import java.util.Locale

class AiVoiceManager(
    private val context: Context,
    private val credentials: AiCredentialStore,
    private val prefs: AiAssistantPrefs,
) {
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var player: MediaPlayer? = null

    fun ensureDeviceTts(onReady: (() -> Unit)? = null) {
        if (tts != null) {
            if (ttsReady) onReady?.invoke()
            return
        }
        tts = TextToSpeech(context.applicationContext) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady) onReady?.invoke()
        }
    }

    suspend fun speak(
        rawText: String,
        force: Boolean = false,
        proxyApiKey: String? = null,
        proxyBaseUrl: String = "",
    ) {
        if (!force && !prefs.voiceRepliesEnabled) return
        val text = cleanForSpeech(rawText).take(900)
        if (text.isBlank()) return
        stop()

        if (prefs.useGeminiNeuralVoice) {
            if (credentials.hasEnabledKey(AiProviderKind.GEMINI)) {
                val played = tryGeminiNeuralTts(text)
                if (played) return
            } else if (!proxyApiKey.isNullOrBlank() && proxyBaseUrl.isNotBlank()) {
                val wavBytes = withContext(Dispatchers.IO) {
                    requestGeminiWav(
                        apiKey = proxyApiKey,
                        voiceName = prefs.voiceName,
                        text = text,
                        overrideUrl = "${proxyBaseUrl.trimEnd('/')}/v1/ai/gemini/generate?model=${AiModelsConfig.GEMINI_TTS_MODEL}",
                        useBearer = true,
                    )
                }
                if (wavBytes != null && wavBytes.size > 44) {
                    val played = withContext(Dispatchers.Main) { playWavBytes(wavBytes) }
                    if (played) return
                }
            }
        }
        speakWithBestDeviceVoice(text)
    }

    fun stop() {
        runCatching {
            player?.stop()
            player?.release()
        }
        player = null
        runCatching { tts?.stop() }
    }

    fun release() {
        stop()
        runCatching { tts?.shutdown() }
        tts = null
        ttsReady = false
    }

    private suspend fun tryGeminiNeuralTts(text: String): Boolean {
        val slots = credentials.enabledSlots(AiProviderKind.GEMINI)
        if (slots.isEmpty()) return false
        val voice = prefs.voiceName
        for (slot in slots) {
            val keyChars = credentials.readKey(AiProviderKind.GEMINI, slot) ?: continue
            val apiKey = String(keyChars)
            keyChars.fill('\u0000')
            val wavBytes = withContext(Dispatchers.IO) {
                requestGeminiWav(apiKey, voice, text)
            }
            if (wavBytes != null && wavBytes.size > 44) {
                return withContext(Dispatchers.Main) {
                    playWavBytes(wavBytes)
                }
            }
        }
        return false
    }

    private fun requestGeminiWav(
        apiKey: String,
        voiceName: String,
        text: String,
        overrideUrl: String? = null,
        useBearer: Boolean = false,
    ): ByteArray? = runCatching {
        val url = overrideUrl ?: AiModelsConfig.geminiGenerateEndpoint(AiModelsConfig.GEMINI_TTS_MODEL)
        val body = JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject().put(
                        "parts",
                        JSONArray().put(
                            JSONObject()
                                .put("text", text)
                                .put(
                                    "speech_metadata",
                                    JSONObject().put("style", "warm, natural, friendly, conversational, not robotic"),
                                ),
                        ),
                    ),
                ),
            )
            put(
                "generationConfig",
                JSONObject()
                    .put("responseModalities", JSONArray().put("AUDIO"))
                    .put(
                        "speechConfig",
                        JSONObject().put(
                            "voiceConfig",
                            JSONObject().put(
                                "prebuiltVoiceConfig",
                                JSONObject().put("voiceName", voiceName),
                            ),
                        ),
                    ),
            )
        }
        val conn = (URI(url).toURL().openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 10_000
            readTimeout = 20_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            if (useBearer) {
                setRequestProperty("Authorization", "Bearer ${apiKey.trim()}")
            } else {
                setRequestProperty("x-goog-api-key", apiKey.trim())
            }
        }
        try {
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
                it.write(body.toString())
                it.flush()
            }
            if (conn.responseCode !in 200..299) return null
            val raw = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
            val parts = JSONObject(raw)
                .optJSONArray("candidates")
                ?.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")
                ?: return null
            for (i in 0 until parts.length()) {
                val inline = parts.optJSONObject(i)?.optJSONObject("inlineData") ?: continue
                val b64 = inline.optString("data", "")
                if (b64.isNotBlank()) return Base64.decode(b64, Base64.DEFAULT)
            }
            null
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    private fun playWavBytes(wav: ByteArray): Boolean = runCatching {
        val file = File(context.cacheDir, "ai_tts_reply.wav")
        file.writeBytes(wav)
        val mp = MediaPlayer()
        mp.setDataSource(file.absolutePath)
        mp.setOnCompletionListener {
            it.release()
            if (player === it) player = null
        }
        mp.setOnErrorListener { failed, _, _ ->
            failed.release()
            if (player === failed) player = null
            true
        }
        mp.prepare()
        mp.start()
        player = mp
        true
    }.getOrDefault(false)

    private fun speakWithBestDeviceVoice(text: String) {
        val launch = {
            val engine = tts
            if (engine != null) {
                val hasDevanagari = text.any { it in '\u0900'..'\u097F' }
                val targetLocale = if (hasDevanagari) {
                    Locale.forLanguageTag("hi-IN")
                } else {
                    Locale.forLanguageTag("en-IN")
                }
                val bestVoice = pickBestVoice(engine, targetLocale)
                if (bestVoice != null) {
                    engine.voice = bestVoice
                } else {
                    engine.language = targetLocale
                }
                engine.setPitch(0.98f)
                engine.setSpeechRate(0.96f)
                engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "am_ai_reply")
            }
        }
        if (ttsReady) {
            launch()
        } else {
            ensureDeviceTts { launch() }
        }
    }

    private fun pickBestVoice(engine: TextToSpeech, target: Locale): Voice? {
        val voices = runCatching { engine.voices }.getOrNull().orEmpty()
        if (voices.isEmpty()) return null
        return voices
            .filter { !it.isNetworkConnectionRequired || GeminiErrorMapper.isNetworkConnected(context) }
            .maxByOrNull { v ->
                var score = 0
                if (v.locale.language == target.language && v.locale.country == target.country) score += 100
                else if (v.locale.language == target.language) score += 60
                else if (v.locale.language == "en" && v.locale.country == "IN") score += 40
                score += v.quality / 10
                if (v.isNetworkConnectionRequired) score += 25
                if (v.name.lowercase().contains("neural") || v.name.lowercase().contains("wavenet")) score += 40
                if (v.name.lowercase().contains("sm") || v.name.lowercase().contains("x-")) score += 10
                score
            }
    }

    private fun cleanForSpeech(raw: String): String = raw
        .replace(Regex("```[\\s\\S]*?```"), "")
        .replace(Regex("[*_`#>]+"), " ")
        .replace(Regex("https?://\\S+"), "")
        .replace(Regex("\\s+"), " ")
        .trim()
}
