package com.example.tts

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class ElevenLabsConfig(
    val apiKey: String = "",
    val voiceId: String = DEFAULT_VOICE_ID,
    val modelId: String = DEFAULT_MODEL_ID,
    val speed: Float = 1.0f,
    val pronunciationDict: Map<String, String> = emptyMap()
) {
    companion object {
        const val DEFAULT_VOICE_ID = "21m00Tcm4TlvDq8ikWAM"
        const val DEFAULT_MODEL_ID = "eleven_multilingual_v2"
        val SUPPORTED_MODELS = listOf(
            "eleven_multilingual_v2",
            "eleven_v4",
            "eleven_v4_turbo"
        )
    }
}

data class TtsSynthesisResult(
    val file: File,
    val durationMs: Long,
    val fromCache: Boolean,
    val trimmedDeadAir: Boolean = false
)

object ElevenLabsClient {

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    fun parsePronunciationDictionary(raw: String): Map<String, String> {
        val map = linkedMapOf<String, String>()
        raw.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) return@forEach
            val sep = trimmed.indexOf('=').takeIf { it > 0 } ?: trimmed.indexOf("->").takeIf { it > 0 } ?: -1
            if (sep > 0) {
                val key = trimmed.substring(0, sep).trim()
                val value = trimmed.substring(if (trimmed[sep] == '=') sep + 1 else sep + 2).trim()
                if (key.isNotEmpty() && value.isNotEmpty()) {
                    map[key] = value
                }
            }
        }
        return map
    }

    fun applyPronunciationDictionary(text: String, dictionary: Map<String, String>): String {
        var out = text
        for ((word, phonetic) in dictionary) {
            val regex = Regex("\\b${Regex.escape(word)}\\b", RegexOption.IGNORE_CASE)
            out = regex.replace(out, phonetic)
        }
        return out
    }

    suspend fun synthesizeOrGetCached(
        context: Context,
        rawText: String,
        config: ElevenLabsConfig
    ): Result<TtsSynthesisResult> = withContext(Dispatchers.IO) {
        val trimmedKey = config.apiKey.trim()
        if (trimmedKey.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("ElevenLabs API Key is not set in Settings."))
        }
        val cleanText = rawText.trim()
        if (cleanText.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Narration text is empty."))
        }

        val processedText = applyPronunciationDictionary(cleanText, config.pronunciationDict)
        val cacheDir = File(context.cacheDir, "tts_cache").apply { if (!exists()) mkdirs() }
        val hashKey = sha256("${config.voiceId}|${config.modelId}|${config.speed}|v38_35ms_rms|$processedText")
        val trimmedWavFile = File(cacheDir, "${hashKey}_trimmed.wav")
        val rawMp3File = File(cacheDir, "$hashKey.mp3")

        if (trimmedWavFile.exists() && trimmedWavFile.length() > 128L) {
            val dur = measureAudioDurationMs(trimmedWavFile)
            if (dur > 0L) {
                return@withContext Result.success(
                    TtsSynthesisResult(trimmedWavFile, dur, fromCache = true, trimmedDeadAir = true)
                )
            }
        }
        if (rawMp3File.exists() && rawMp3File.length() > 512L) {
            val maybeTrimmed = trimMp3ToWavIfPossible(rawMp3File, trimmedWavFile)
            if (maybeTrimmed != null) {
                val dur = measureAudioDurationMs(maybeTrimmed).coerceAtLeast(350L)
                return@withContext Result.success(
                    TtsSynthesisResult(maybeTrimmed, dur, fromCache = true, trimmedDeadAir = true)
                )
            }
            val dur = measureAudioDurationMs(rawMp3File)
            if (dur > 0L) {
                return@withContext Result.success(
                    TtsSynthesisResult(rawMp3File, dur, fromCache = true, trimmedDeadAir = false)
                )
            }
        }

        val voiceId = config.voiceId.ifBlank { ElevenLabsConfig.DEFAULT_VOICE_ID }
        val modelId = config.modelId.ifBlank { ElevenLabsConfig.DEFAULT_MODEL_ID }
        val clampedSpeed = config.speed.coerceIn(0.85f, 1.15f)

        val payload = JSONObject().apply {
            put("text", processedText)
            put("model_id", modelId)
            put(
                "voice_settings",
                JSONObject().apply {
                    put("stability", 0.5)
                    put("similarity_boost", 0.75)
                    put("speed", clampedSpeed.toDouble())
                }
            )
        }

        val request = Request.Builder()
            .url("https://api.elevenlabs.io/v1/text-to-speech/$voiceId")
            .addHeader("xi-api-key", trimmedKey)
            .addHeader("Accept", "audio/mpeg")
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        try {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val errBody = response.body?.string()?.take(240) ?: "HTTP ${response.code}"
                    return@withContext Result.failure(IllegalStateException("ElevenLabs error (${response.code}): $errBody"))
                }
                val bytes = response.body?.bytes()
                if (bytes == null || bytes.size < 256) {
                    return@withContext Result.failure(IllegalStateException("Empty audio response from ElevenLabs."))
                }
                rawMp3File.writeBytes(bytes)
                val trimmedFile = trimMp3ToWavIfPossible(rawMp3File, trimmedWavFile)
                if (trimmedFile != null) {
                    rawMp3File.delete()
                    val dur = measureAudioDurationMs(trimmedFile).coerceAtLeast(350L)
                    Result.success(
                        TtsSynthesisResult(trimmedFile, dur, fromCache = false, trimmedDeadAir = true)
                    )
                } else {
                    val dur = measureAudioDurationMs(rawMp3File).coerceAtLeast(500L)
                    Result.success(
                        TtsSynthesisResult(rawMp3File, dur, fromCache = false, trimmedDeadAir = false)
                    )
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun trimMp3ToWavIfPossible(mp3File: File, wavOutFile: File): File? {
        return try {
            val decoded = decodeAudioToPcm16(mp3File) ?: return null
            val (pcmSamples, sampleRate, channels) = decoded
            val trimmed = TtsSilenceTrimmer.trimSilencePcm16(
                samples = pcmSamples,
                sampleRate = sampleRate,
                channels = channels,
                thresholdDbfs = TtsSilenceTrimmer.DEFAULT_THRESHOLD_DBFS,
                padMs = TtsSilenceTrimmer.DEFAULT_PAD_MS
            )
            if (trimmed.isEmpty()) return null
            val normalized = TtsSilenceTrimmer.normalizeRmsPcm16(trimmed)
            TtsSilenceTrimmer.writeWavFile(wavOutFile, normalized, sampleRate, channels)
            if (wavOutFile.exists() && wavOutFile.length() > 64L) wavOutFile else null
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeAudioToPcm16(file: File): Triple<ShortArray, Int, Int>? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        return try {
            extractor.setDataSource(file.absolutePath)
            var audioTrackIndex = -1
            var trackFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME)
                if (mime?.startsWith("audio/") == true) {
                    audioTrackIndex = i
                    trackFormat = fmt
                    break
                }
            }
            if (audioTrackIndex < 0 || trackFormat == null) return null
            extractor.selectTrack(audioTrackIndex)

            val mime = trackFormat.getString(MediaFormat.KEY_MIME) ?: return null
            var sampleRate = if (trackFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                trackFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            } else 44100
            var channels = if (trackFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                trackFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            } else 1

            val decoder = MediaCodec.createDecoderByType(mime)
            codec = decoder
            decoder.configure(trackFormat, null, null, 0)
            decoder.start()

            val pcmOut = ByteArrayOutputStream()
            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var safetyCycles = 0

            while (!outputDone && safetyCycles < 10_000) {
                safetyCycles++
                if (!inputDone) {
                    val inIdx = decoder.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = decoder.getInputBuffer(inIdx)
                        val sampleSize = if (inBuf != null) extractor.readSampleData(inBuf, 0) else -1
                        if (sampleSize < 0) {
                            decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                val outIdx = decoder.dequeueOutputBuffer(bufferInfo, 10_000L)
                when {
                    outIdx >= 0 -> {
                        val outBuf = decoder.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0) {
                            val chunk = ByteArray(bufferInfo.size)
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            outBuf.get(chunk)
                            pcmOut.write(chunk)
                        }
                        decoder.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = decoder.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                    }
                }
            }

            val rawBytes = pcmOut.toByteArray()
            if (rawBytes.size < 4) return null
            val shorts = TtsSilenceTrimmer.pcmBytesToShortArray(rawBytes)
            Triple(shorts, sampleRate.coerceAtLeast(8000), channels.coerceIn(1, 2))
        } catch (_: Exception) {
            null
        } finally {
            try {
                codec?.stop()
                codec?.release()
            } catch (_: Exception) {
            }
            try {
                extractor.release()
            } catch (_: Exception) {
            }
        }
    }

    fun measureAudioDurationMs(file: File): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    fun getCacheStats(context: Context): Pair<Int, Long> {
        val dir = File(context.cacheDir, "tts_cache")
        val files = dir.listFiles { f -> f.isFile } ?: return 0 to 0L
        return files.size to files.sumOf { it.length() }
    }

    fun clearCache(context: Context): Int {
        val dir = File(context.cacheDir, "tts_cache")
        val files = dir.listFiles() ?: return 0
        var deleted = 0
        files.forEach { if (it.delete()) deleted++ }
        return deleted
    }

    private fun sha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
