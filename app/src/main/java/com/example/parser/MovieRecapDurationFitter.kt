package com.example.parser

import com.example.model.RecapFitMode
import com.example.model.RecapScene
import kotlin.math.roundToLong

object MovieRecapDurationFitter {

    /**
     * Fits a movie recap scene's trimmed cut to match the synthesized ElevenLabs TTS duration [ttsDurationMs]:
     * - [RecapFitMode.TRIM]: sets `fittedClipEndMs = clipStartMs + ttsDurationMs` (clamped to [sourceVideoDurationMs]
     *   if known, falling back to gentle video slow-down only if source runs out).
     * - [RecapFitMode.SPEED]: keeps `[clipStartMs .. clipEndMs]` and computes video playback speed
     *   in `[0.85f .. 1.20f]` to match [ttsDurationMs], extending/trimming remainder cleanly.
     */
    fun fitSceneToTts(
        scene: RecapScene,
        ttsDurationMs: Long,
        fitMode: RecapFitMode,
        sourceVideoDurationMs: Long = 0L
    ): RecapScene {
        val safeTtsMs = ttsDurationMs.coerceAtLeast(500L)
        val rawClipDur = (scene.clipEndMs - scene.clipStartMs).coerceAtLeast(500L)

        return when (fitMode) {
            RecapFitMode.TRIM -> {
                val desiredEnd = scene.clipStartMs + safeTtsMs
                if (sourceVideoDurationMs > 0L && desiredEnd > sourceVideoDurationMs) {
                    val availableEnd = sourceVideoDurationMs.coerceAtLeast(scene.clipStartMs + 500L)
                    val availableDur = (availableEnd - scene.clipStartMs).coerceAtLeast(500L)
                    val speed = (availableDur.toFloat() / safeTtsMs.toFloat()).coerceIn(0.65f, 1.0f)
                    scene.copy(
                        ttsDurationMs = safeTtsMs,
                        fittedClipEndMs = availableEnd,
                        playbackSpeed = speed
                    )
                } else {
                    scene.copy(
                        ttsDurationMs = safeTtsMs,
                        fittedClipEndMs = desiredEnd,
                        playbackSpeed = 1.0f
                    )
                }
            }
            RecapFitMode.SPEED -> {
                val ratio = (rawClipDur.toFloat() / safeTtsMs.toFloat()).coerceIn(0.85f, 1.20f)
                val targetSourceSpan = (safeTtsMs * ratio).roundToLong().coerceAtLeast(500L)
                val desiredEnd = scene.clipStartMs + targetSourceSpan
                val clampedEnd = if (sourceVideoDurationMs > 0L) {
                    desiredEnd.coerceAtMost(sourceVideoDurationMs)
                } else desiredEnd
                scene.copy(
                    ttsDurationMs = safeTtsMs,
                    fittedClipEndMs = clampedEnd.coerceAtLeast(scene.clipStartMs + 500L),
                    playbackSpeed = ratio
                )
            }
        }
    }

    /**
     * Splits [narration] into clean bottom-safe caption chunks (max ~42 chars per page) timed proportionally
     * across [durationMs].
     */
    fun buildTimedCaptionChunks(narration: String, durationMs: Long): List<Triple<Long, Long, String>> {
        val clean = narration.trim().replace(Regex("\\s+"), " ")
        if (clean.isEmpty()) return emptyList()
        val words = clean.split(" ")
        val chunks = mutableListOf<String>()
        val current = StringBuilder()
        for (word in words) {
            if (current.isNotEmpty() && current.length + 1 + word.length > 44) {
                chunks += current.toString()
                current.clear()
            }
            if (current.isNotEmpty()) current.append(' ')
            current.append(word)
        }
        if (current.isNotEmpty()) chunks += current.toString()

        val totalChars = chunks.sumOf { it.length }.coerceAtLeast(1)
        val safeDur = durationMs.coerceAtLeast(500L)
        var cursorMs = 0L
        return chunks.mapIndexed { idx, text ->
            val share = if (idx == chunks.lastIndex) {
                (safeDur - cursorMs).coerceAtLeast(100L)
            } else {
                ((text.length.toDouble() / totalChars.toDouble()) * safeDur).roundToLong().coerceAtLeast(250L)
            }
            val start = cursorMs
            val end = (start + share).coerceAtMost(safeDur)
            cursorMs = end
            Triple(start, end, text)
        }
    }
}
