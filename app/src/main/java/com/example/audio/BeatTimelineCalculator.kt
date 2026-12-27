package com.example.audio

import com.example.model.BeatBreak
import kotlin.math.min

/**
 * Shared deterministic Beat Timeline math used by both Compose Preview (`ExoPlayer` dual-player)
 * and `OfflineAudioPreMixer` (chunked 48kHz PCM streaming export).
 */
object BeatTimelineCalculator {

    const val BREAK_FADE_SEC: Double = 0.050 // 50ms smooth ramp into and out of BeatBreaks
    const val TAPE_STOP_WINDOW_SEC: Double = 0.280 // 280ms vinyl platter slow-down into break.start
    const val TAPE_STOP_TAIL_FADE_SEC: Double = 0.040 // 40ms tail fade to zero right before break.start

    data class BeatPlaybackState(
        val isMutedByBreak: Boolean,
        val breakGain: Float,
        val beatSourcePosSec: Double,
        val completedBreakCount: Int,
        val activeBreakIndex: Int,
        val isTapeStopping: Boolean = false,
        val tapeStopSpeedFactor: Float = 1.0f
    )

    fun evaluate(
        clipTimeSec: Double,
        beatDurationSec: Double,
        beatSpeed: Float = 1.0f,
        beatOffsetMs: Long = 0L,
        beatBreaks: List<BeatBreak> = emptyList()
    ): BeatPlaybackState {
        val safeTimeSec = clipTimeSec.coerceAtLeast(0.0)
        val safeSpeed = beatSpeed.coerceIn(0.85f, 1.15f).toDouble()

        val sortedBreaks = if (beatBreaks.size <= 1) {
            beatBreaks.filter { it.endSec > it.startSec }
        } else {
            beatBreaks.filter { it.endSec > it.startSec }.sortedBy { it.startSec }
        }

        var activeBreakIdx = -1
        var completedCount = 0
        var lastCompletedBreak: BeatBreak? = null
        var breakGain = 1.0f
        var isTapeStopping = false
        var tapeStopSpeedFactor = 1.0f

        for (i in sortedBreaks.indices) {
            val brk = sortedBreaks[i]
            val fadeDur = min(BREAK_FADE_SEC, (brk.endSec - brk.startSec) * 0.45).coerceAtLeast(0.005)
            when {
                safeTimeSec >= brk.endSec -> {
                    completedCount++
                    lastCompletedBreak = brk
                    val sinceEnd = safeTimeSec - brk.endSec
                    if (sinceEnd < fadeDur) {
                        val fadeIn = (sinceEnd / fadeDur).toFloat().coerceIn(0f, 1f)
                        breakGain = min(breakGain, fadeIn)
                    }
                }
                safeTimeSec >= brk.startSec -> {
                    activeBreakIdx = i
                    breakGain = 0.0f
                }
                else -> {
                    val toStart = brk.startSec - safeTimeSec
                    if (brk.isTapeStop && brk.startSec > 0.005) {
                        val tapeWindow = min(TAPE_STOP_WINDOW_SEC, brk.startSec)
                        if (toStart < tapeWindow) {
                            isTapeStopping = true
                            val progress = (1.0 - (toStart / tapeWindow)).coerceIn(0.0, 1.0)
                            val speedCurve = (1.0 - 0.95 * progress * progress).toFloat().coerceIn(0.05f, 1.0f)
                            if (speedCurve < tapeStopSpeedFactor) {
                                tapeStopSpeedFactor = speedCurve
                            }
                            val tailFadeDur = min(TAPE_STOP_TAIL_FADE_SEC, tapeWindow * 0.5).coerceAtLeast(0.005)
                            if (toStart < tailFadeDur) {
                                val tailFade = (toStart / tailFadeDur).toFloat().coerceIn(0f, 1f)
                                breakGain = min(breakGain, tailFade)
                            }
                        }
                    } else if (toStart < fadeDur) {
                        val fadeOut = (toStart / fadeDur).toFloat().coerceIn(0f, 1f)
                        breakGain = min(breakGain, fadeOut)
                    }
                }
            }
        }

        val isMuted = activeBreakIdx >= 0
        if (isMuted) {
            breakGain = 0.0f
            isTapeStopping = false
            tapeStopSpeedFactor = 1.0f
        }

        val rawPosSec = if (lastCompletedBreak == null) {
            (beatOffsetMs.coerceIn(-2000L, 2000L) / 1000.0) + (safeTimeSec * safeSpeed)
        } else {
            val elapsedSinceResume = (safeTimeSec - lastCompletedBreak.endSec).coerceAtLeast(0.0)
            lastCompletedBreak.resumeAtSec.coerceAtLeast(0.0) + (elapsedSinceResume * safeSpeed)
        }

        val wrappedPosSec = if (beatDurationSec > 0.001) {
            val mod = rawPosSec % beatDurationSec
            if (mod < 0.0) mod + beatDurationSec else mod
        } else {
            rawPosSec.coerceAtLeast(0.0)
        }

        return BeatPlaybackState(
            isMutedByBreak = isMuted,
            breakGain = breakGain.coerceIn(0f, 1f),
            beatSourcePosSec = wrappedPosSec,
            completedBreakCount = completedCount,
            activeBreakIndex = activeBreakIdx,
            isTapeStopping = isTapeStopping,
            tapeStopSpeedFactor = tapeStopSpeedFactor
        )
    }

    /**
     * Circular distance in milliseconds on a looping track of length [durationMs].
     */
    fun circularDriftMs(actualMs: Long, expectedMs: Long, durationMs: Long): Long {
        if (durationMs <= 0L) return kotlin.math.abs(actualMs - expectedMs)
        val a = ((actualMs % durationMs) + durationMs) % durationMs
        val b = ((expectedMs % durationMs) + durationMs) % durationMs
        val diff = kotlin.math.abs(a - b)
        return min(diff, durationMs - diff)
    }
}
