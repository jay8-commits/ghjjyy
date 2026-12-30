package com.example.audio

import android.content.Context
import android.net.Uri
import com.example.media.MediaVaultItem
import com.example.media.MediaVaultRepository
import com.example.media.VaultMediaType
import com.example.tts.TtsSilenceTrimmer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random

enum class SfxResolutionSource(val label: String) {
    VAULT("Vault"),
    FREESOUND_CACHE("Freesound CC0"),
    SYNTH_FALLBACK("Offline Synth")
}

data class ResolvedSfx(
    val cue: String,
    val uri: Uri,
    val source: SfxResolutionSource
)

object FreesoundSfxRepository {

    private val NAMED_CUE_QUERIES = mapOf(
        "WHOOSH_CUT" to "whoosh transition swish",
        "POP_CALLOUT" to "pop bubble ui click",
        "DING_SUCCESS" to "ding bell chime notification",
        "BUZZ_ERROR" to "wrong error buzzer game show",
        "SUB_BASS_IMPACT" to "sub bass drop impact hit",
        "HEARTBEAT_THUMP" to "heartbeat thump pulse",
        "TENSION_RISER" to "cinematic riser tension build",
        "DRAMATIC_BOOM" to "cinematic boom explosion hit"
    )

    val KNOWN_NAMED_CUES: List<String> = NAMED_CUE_QUERIES.keys.toList()

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    fun sanitizeCueKey(cue: String): String {
        return cue.trim()
            .lowercase()
            .replace(Regex("[^a-z0-9._-]+"), "_")
            .trim('_')
            .ifBlank { "pop_callout" }
            .take(48)
    }

    /**
     * 3-Layer SFX resolution priority:
     * 1) Zero-Copy Media Vault filename match
     * 2) Cached Freesound CC0 MP3 or live Freesound API v2 search+download (if key configured)
     * 3) Offline procedural PCM WAV synthesizer fallback
     */
    suspend fun resolveSfx(
        context: Context,
        cueRaw: String?,
        vaultItems: List<MediaVaultItem>,
        freesoundApiKey: String
    ): ResolvedSfx? = withContext(Dispatchers.IO) {
        val cue = cueRaw?.trim()?.takeIf { it.isNotEmpty() } ?: return@withContext null

        // Layer 1: Zero-Copy Media Vault lookup
        val vaultMatch = MediaVaultRepository.findByFilename(vaultItems, cue, VaultMediaType.AUDIO)
        if (vaultMatch != null) {
            return@withContext ResolvedSfx(
                cue = cue,
                uri = Uri.parse(vaultMatch.uri),
                source = SfxResolutionSource.VAULT
            )
        }

        val cacheDir = File(context.cacheDir, "sfx_cache").apply { if (!exists()) mkdirs() }
        val key = sanitizeCueKey(cue)
        val cachedMp3 = File(cacheDir, "$key.mp3")
        if (cachedMp3.exists() && cachedMp3.length() > 512L) {
            return@withContext ResolvedSfx(
                cue = cue,
                uri = Uri.fromFile(cachedMp3),
                source = SfxResolutionSource.FREESOUND_CACHE
            )
        }

        // Layer 2: Freesound API v2 (CC0, 0.1s..4.0s) if user supplied a key
        val trimmedApiKey = freesoundApiKey.trim()
        if (trimmedApiKey.isNotEmpty()) {
            val downloaded = tryFetchFromFreesound(trimmedApiKey, cue, cachedMp3)
            if (downloaded) {
                return@withContext ResolvedSfx(
                    cue = cue,
                    uri = Uri.fromFile(cachedMp3),
                    source = SfxResolutionSource.FREESOUND_CACHE
                )
            }
        }

        // Layer 3: Offline procedural WAV synthesizer fallback
        val synthFile = File(cacheDir, "${key}_synth.wav")
        if (!synthFile.exists() || synthFile.length() <= 64L) {
            val samples = synthesizeCuePcm16(cue)
            TtsSilenceTrimmer.writeWavFile(synthFile, samples, sampleRate = 44100, channels = 1)
        }
        ResolvedSfx(
            cue = cue,
            uri = Uri.fromFile(synthFile),
            source = SfxResolutionSource.SYNTH_FALLBACK
        )
    }

    private fun tryFetchFromFreesound(apiKey: String, cue: String, outFile: File): Boolean {
        return try {
            val query = NAMED_CUE_QUERIES[cue.uppercase()] ?: cue.replace('_', ' ').replace(Regex("\\.[A-Za-z0-9]{2,4}$"), "")
            val url = "https://freesound.org/apiv2/search/text/".toHttpUrl().newBuilder()
                .addQueryParameter("query", query)
                .addQueryParameter("filter", "license:\"Creative Commons 0\" duration:[0.1 TO 4.0]")
                .addQueryParameter("fields", "id,name,previews,duration")
                .addQueryParameter("page_size", "5")
                .addQueryParameter("token", apiKey)
                .build()

            val searchReq = Request.Builder().url(url).get().build()
            val previewUrl: String? = httpClient.newCall(searchReq).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val bodyStr = resp.body?.string() ?: return@use null
                val results = JSONObject(bodyStr).optJSONArray("results") ?: return@use null
                var found: String? = null
                for (i in 0 until results.length()) {
                    val item = results.optJSONObject(i) ?: continue
                    val previews = item.optJSONObject("previews") ?: continue
                    val urlCandidate = previews.optString("preview-hq-mp3")
                        .ifBlank { previews.optString("preview-lq-mp3") }
                    if (urlCandidate.isNotBlank()) {
                        found = urlCandidate
                        break
                    }
                }
                found
            }
            if (previewUrl.isNullOrBlank()) return false

            val dlReq = Request.Builder().url(previewUrl).get().build()
            httpClient.newCall(dlReq).execute().use { dlResp ->
                if (!dlResp.isSuccessful) return false
                val bytes = dlResp.body?.bytes() ?: return false
                if (bytes.size < 256) return false
                outFile.writeBytes(bytes)
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Generates lightweight 44.1kHz mono 16-bit PCM cue audio offline so SFX cues never fail or crash export.
     */
    fun synthesizeCuePcm16(cue: String, sampleRate: Int = 44100): ShortArray {
        val norm = cue.uppercase()
        return when {
            norm.contains("WHOOSH") || norm.contains("SWISH") -> {
                val durSamples = (sampleRate * 0.36).toInt()
                val rng = Random(42)
                var lp = 0.0
                ShortArray(durSamples) { i ->
                    val t = i.toDouble() / durSamples
                    val env = sin(PI * t)
                    val white = rng.nextDouble(-1.0, 1.0)
                    val alpha = 0.05 + 0.35 * sin(PI * t)
                    lp += alpha * (white - lp)
                    (lp * env * 22000.0).toInt().coerceIn(-32767, 32767).toShort()
                }
            }
            norm.contains("DING") || norm.contains("SUCCESS") || norm.contains("CHIME") -> {
                val durSamples = (sampleRate * 0.65).toInt()
                ShortArray(durSamples) { i ->
                    val tSec = i.toDouble() / sampleRate
                    val env = exp(-6.5 * tSec)
                    val wave = 0.65 * sin(2.0 * PI * 1046.5 * tSec) + 0.35 * sin(2.0 * PI * 1568.0 * tSec)
                    (wave * env * 24000.0).toInt().coerceIn(-32767, 32767).toShort()
                }
            }
            norm.contains("BUZZ") || norm.contains("ERROR") -> {
                val durSamples = (sampleRate * 0.42).toInt()
                ShortArray(durSamples) { i ->
                    val tSec = i.toDouble() / sampleRate
                    val env = if (tSec < 0.02) tSec / 0.02 else exp(-4.0 * (tSec - 0.02))
                    val raw = sin(2.0 * PI * 155.0 * tSec) + 0.5 * sin(2.0 * PI * 232.0 * tSec)
                    val clipped = raw.coerceIn(-0.85, 0.85)
                    (clipped * env * 22000.0).toInt().coerceIn(-32767, 32767).toShort()
                }
            }
            norm.contains("BOOM") || norm.contains("SUB") || norm.contains("IMPACT") -> {
                val durSamples = (sampleRate * 0.80).toInt().coerceAtLeast(1)
                var phaseSub = 0.0
                var phaseHarm = 0.0
                val targetPeak = 27_570.0 // -1.5 dBFS
                val raw = DoubleArray(durSamples)
                var maxAbs = 0.0001
                for (i in 0 until durSamples) {
                    val t = i.toDouble() / durSamples
                    val tSec = i.toDouble() / sampleRate
                    val subFreq = 112.0 * exp(-4.8 * tSec) + 42.0
                    phaseSub += 2.0 * PI * subFreq / sampleRate
                    val rumbleFreq = 195.0 * exp(-2.8 * tSec) + 125.0
                    phaseHarm += 2.0 * PI * rumbleFreq / sampleRate
                    val env = (1.0 - t) * exp(-2.6 * tSec)
                    val sample = tanh((sin(phaseSub) * 1.15 + sin(phaseHarm) * 0.42 + sin(phaseSub * 2.0) * 0.24) * 1.35) * env
                    raw[i] = sample
                    val a = kotlin.math.abs(sample)
                    if (a > maxAbs) maxAbs = a
                }
                ShortArray(durSamples) { i ->
                    ((raw[i] / maxAbs) * targetPeak).toInt().coerceIn(-32767, 32767).toShort()
                }
            }
            norm.contains("HEART") -> {
                val durSamples = (sampleRate * 0.55).toInt()
                ShortArray(durSamples) { i ->
                    val tSec = i.toDouble() / sampleRate
                    val pulse1 = exp(-18.0 * tSec) * sin(2.0 * PI * 62.0 * tSec)
                    val pulse2 = if (tSec >= 0.20) exp(-18.0 * (tSec - 0.20)) * sin(2.0 * PI * 58.0 * (tSec - 0.20)) else 0.0
                    ((pulse1 + pulse2) * 26000.0).toInt().coerceIn(-32767, 32767).toShort()
                }
            }
            norm.contains("RISER") || norm.contains("TENSION") -> {
                val durSamples = (sampleRate * 1.05).toInt().coerceAtLeast(1)
                val rng = Random(9001)
                var subPhase = 0.0
                var lp1 = 0.0
                var lp2 = 0.0
                var hpPrevIn = 0.0
                var hpState = 0.0
                val tailSamples = (sampleRate * 0.035).coerceAtLeast(1.0)
                ShortArray(durSamples) { i ->
                    val t = i.toDouble() / durSamples.toDouble()
                    val riseEnv = 0.12 + 0.88 * (t * t)
                    val tailEnv = ((durSamples - 1 - i) / tailSamples).coerceIn(0.0, 1.0)
                    val env = riseEnv * tailEnv

                    // 1. Bandpass-filtered white-noise riser whoosh (320 Hz -> ~4,160 Hz)
                    val white = rng.nextDouble(-1.0, 1.0)
                    val bpCutoffHz = 320.0 * 13.0.pow(t)
                    val lpAlpha = (2.0 * PI * bpCutoffHz / (2.0 * PI * bpCutoffHz + sampleRate)).coerceIn(0.01, 0.78)
                    val hpCutoffHz = (bpCutoffHz * 0.45).coerceAtLeast(120.0)
                    val hpAlpha = (sampleRate / (2.0 * PI * hpCutoffHz + sampleRate)).coerceIn(0.25, 0.99)
                    hpState = hpAlpha * (hpState + white - hpPrevIn)
                    hpPrevIn = white
                    lp1 += lpAlpha * (hpState - lp1)
                    lp2 += lpAlpha * (lp1 - lp2)
                    val airWhoosh = lp2 * 1.45

                    // 2. Smooth low sub-bass swell (45 Hz -> 115 Hz)
                    val subFreq = 45.0 + 70.0 * (t * t)
                    subPhase += 2.0 * PI * subFreq / sampleRate
                    val subSwell = sin(subPhase) * (0.42 + 0.35 * sin(PI * t))

                    // 3. Soft-clipped mix with clean tail fade
                    val mixed = tanh((airWhoosh * 0.75 + subSwell * 0.55) * env * 1.25)
                    (mixed * 29000.0).toInt().coerceIn(-32767, 32767).toShort()
                }
            }
            else -> {
                // POP_CALLOUT / default crisp pop
                val durSamples = (sampleRate * 0.14).toInt()
                var phase = 0.0
                ShortArray(durSamples) { i ->
                    val t = i.toDouble() / durSamples
                    val tSec = i.toDouble() / sampleRate
                    val freq = 320.0 + 520.0 * (1.0 - t)
                    phase += 2.0 * PI * freq / sampleRate
                    val env = sin(PI * t) * exp(-10.0 * tSec)
                    (sin(phase) * env * 25000.0).toInt().coerceIn(-32767, 32767).toShort()
                }
            }
        }
    }

    /**
     * Generates a 1,000 Hz stereo 48 kHz censor beep PCM buffer of exact [durationMs] length
     * with smooth 15 ms attack/release ramps so edits never click.
     */
    fun synthesizeCensorBeep48kStereoPcm16(
        durationMs: Long,
        sampleRate: Int = 48_000
    ): ShortArray {
        val safeDurMs = durationMs.coerceIn(60L, 15_000L)
        val totalFrames = ((safeDurMs * sampleRate) / 1000L).toInt().coerceAtLeast(1)
        val rampFrames = ((sampleRate * 15L) / 1000L).toInt().coerceIn(1, totalFrames / 2 + 1)
        val out = ShortArray(totalFrames * 2)
        val twoPiFreq = 2.0 * PI * 1000.0
        for (f in 0 until totalFrames) {
            val attackEnv = if (f < rampFrames) f.toFloat() / rampFrames.toFloat() else 1f
            val relIdx = totalFrames - 1 - f
            val releaseEnv = if (relIdx < rampFrames) relIdx.toFloat() / rampFrames.toFloat() else 1f
            val env = minOf(attackEnv, releaseEnv)
            val tSec = f.toDouble() / sampleRate.toDouble()
            val sample = (sin(twoPiFreq * tSec) * env * 18_500.0)
                .toInt()
                .coerceIn(-32767, 32767)
                .toShort()
            out[f * 2] = sample
            out[f * 2 + 1] = sample
        }
        return out
    }

    /**
     * Resolves `censor-beep-1.mp3` from Zero-Copy Vault if present, or caches a 1,000 Hz procedural WAV
     * for ExoPlayer Preview playback during Ranking `bleep_ranges`.
     */
    suspend fun resolveCensorBeepUri(
        context: Context,
        vaultItems: List<MediaVaultItem>
    ): Uri = withContext(Dispatchers.IO) {
        val vaultMatch = MediaVaultRepository.findByFilename(vaultItems, "censor-beep-1.mp3", VaultMediaType.AUDIO)
        if (vaultMatch != null) {
            return@withContext Uri.parse(vaultMatch.uri)
        }
        val cacheDir = File(context.cacheDir, "sfx_cache").apply { if (!exists()) mkdirs() }
        val beepFile = File(cacheDir, "censor_beep_1000hz_synth.wav")
        if (!beepFile.exists() || beepFile.length() <= 64L) {
            val samples = synthesizeCensorBeep48kStereoPcm16(durationMs = 1_500L, sampleRate = 48_000)
            TtsSilenceTrimmer.writeWavFile(beepFile, samples, sampleRate = 48_000, channels = 2)
        }
        Uri.fromFile(beepFile)
    }

    fun getCacheStats(context: Context): Pair<Int, Long> {
        val dir = File(context.cacheDir, "sfx_cache")
        val files = dir.listFiles { f -> f.isFile } ?: return 0 to 0L
        return files.size to files.sumOf { it.length() }
    }

    fun clearCache(context: Context): Int {
        val dir = File(context.cacheDir, "sfx_cache")
        val files = dir.listFiles() ?: return 0
        var deleted = 0
        files.forEach { if (it.delete()) deleted++ }
        return deleted
    }
}
