package com.example.parser

import com.example.model.RhymeLine
import com.example.model.RhymeToken
import java.util.Locale
import kotlin.math.roundToLong

object RhymeTextParser {

    // Matches [1]text[/1] or [1@0.95]text[/1] for groups 1..12
    private val TAG_REGEX = Regex("""\[(1[0-2]|[1-9])(?:@(\d+(?:\.\d+)?))?](.*?)\[/\1]""")

    private data class RawSegment(
        val text: String,
        val groupIndex: Int?,
        val explicitSec: Double?
    )

    /**
     * Parses tagged lyrics into Words -> Syllables/Tokens with dual-precision timing:
     * 1) Explicit `@sec` overrides trigger at `(sec * 1000).roundToLong()`
     * 2) Untagged `[N]...[/N]` syllables auto-interpolate smoothly across `[lineStartSec..lineEndSec]`
     * 3) Adjacent non-whitespace tokens receive identical [wordGroupId] so inline multi-color
     *    syllables within one word never split mid-word on line wrap.
     */
    fun parseLine(
        rawText: String,
        lineStartSec: Double,
        lineEndSec: Double
    ): List<RhymeToken> {
        val segments = mutableListOf<RawSegment>()
        var cursor = 0
        for (match in TAG_REGEX.findAll(rawText)) {
            if (match.range.first > cursor) {
                segments += RawSegment(
                    text = rawText.substring(cursor, match.range.first),
                    groupIndex = null,
                    explicitSec = null
                )
            }
            val group = match.groupValues[1].toIntOrNull()?.coerceIn(1, 12)
            val sec = match.groupValues[2].takeIf { it.isNotBlank() }?.toDoubleOrNull()
            val innerText = match.groupValues[3]
            if (innerText.isNotEmpty()) {
                segments += RawSegment(
                    text = innerText,
                    groupIndex = group,
                    explicitSec = sec
                )
            }
            cursor = match.range.last + 1
        }
        if (cursor < rawText.length) {
            segments += RawSegment(
                text = rawText.substring(cursor),
                groupIndex = null,
                explicitSec = null
            )
        }

        val splitTokens = mutableListOf<RhymeToken>()
        var currentWordId = 1
        var prevWasSpace = true

        for (seg in segments) {
            var i = 0
            while (i < seg.text.length) {
                val ch = seg.text[i]
                if (ch.isWhitespace()) {
                    var j = i + 1
                    while (j < seg.text.length && seg.text[j].isWhitespace()) j++
                    currentWordId++
                    splitTokens += RhymeToken(
                        text = seg.text.substring(i, j),
                        groupIndex = null,
                        triggerMs = -1L,
                        hasExplicitTimestamp = false,
                        isWhitespace = true,
                        wordGroupId = currentWordId
                    )
                    prevWasSpace = true
                    i = j
                } else {
                    var j = i + 1
                    while (j < seg.text.length && !seg.text[j].isWhitespace()) j++
                    if (prevWasSpace) currentWordId++
                    val explicitMs = if (seg.groupIndex != null) {
                        seg.explicitSec?.let { (it * 1000.0).roundToLong().coerceAtLeast(0L) }
                    } else null
                    splitTokens += RhymeToken(
                        text = seg.text.substring(i, j),
                        groupIndex = seg.groupIndex,
                        triggerMs = explicitMs ?: -1L,
                        hasExplicitTimestamp = explicitMs != null,
                        isWhitespace = false,
                        wordGroupId = currentWordId
                    )
                    prevWasSpace = false
                    i = j
                }
            }
        }

        val startMs = (lineStartSec * 1000.0).roundToLong().coerceAtLeast(0L)
        val endMs = (lineEndSec * 1000.0).roundToLong().coerceAtLeast(startMs + 100L)
        val durationMs = (endMs - startMs).coerceAtLeast(100L)

        val totalChars = splitTokens.sumOf { it.text.length }.coerceAtLeast(1)
        val charCenters = IntArray(splitTokens.size)
        var runningChars = 0
        for (idx in splitTokens.indices) {
            val len = splitTokens[idx].text.length
            charCenters[idx] = runningChars + (len / 2)
            runningChars += len
        }

        return splitTokens.mapIndexed { idx, token ->
            if (token.groupIndex == null || token.hasExplicitTimestamp) {
                token
            } else {
                val ratio = (charCenters[idx].toDouble() / totalChars.toDouble()).coerceIn(0.0, 1.0)
                val interpolated = startMs + (durationMs * (0.04 + 0.88 * ratio)).roundToLong()
                token.copy(triggerMs = interpolated.coerceIn(startMs, endMs))
            }
        }
    }

    fun stripTags(rawText: String): String {
        return TAG_REGEX.replace(rawText) { it.groupValues[3] }
    }

    fun countTaggedSyllables(rawText: String): Int = TAG_REGEX.findAll(rawText).count()

    /**
     * Stamps an explicit `@sec` timestamp onto the [targetTagOrdinal]-th `[N]...[/N]` tag in [rawText].
     */
    fun stampTaggedSyllable(rawText: String, targetTagOrdinal: Int, timestampSec: Double): String {
        val matches = TAG_REGEX.findAll(rawText).toList()
        if (targetTagOrdinal !in matches.indices) return rawText
        val match = matches[targetTagOrdinal]
        val group = match.groupValues[1]
        val inner = match.groupValues[3]
        val formattedSec = String.format(Locale.US, "%.2f", timestampSec.coerceAtLeast(0.0))
        val replacement = "[$group@$formattedSec]$inner[/$group]"
        return rawText.replaceRange(match.range, replacement)
    }

    /**
     * Shifts a line's start/end and any explicit `@sec` tags inside [line] by [deltaSec] (e.g. -0.10 or +0.10).
     */
    fun shiftLineTimestamps(line: RhymeLine, deltaSec: Double): RhymeLine {
        val newStart = (line.startSec + deltaSec).coerceAtLeast(0.0)
        val newEnd = (line.endSec + deltaSec).coerceAtLeast(newStart + 0.2)
        val updatedRaw = TAG_REGEX.replace(line.rawText) { match ->
            val group = match.groupValues[1]
            val secStr = match.groupValues[2]
            val inner = match.groupValues[3]
            if (secStr.isBlank()) {
                match.value
            } else {
                val shifted = ((secStr.toDoubleOrNull() ?: 0.0) + deltaSec).coerceAtLeast(0.0)
                val formatted = String.format(Locale.US, "%.2f", shifted)
                "[$group@$formatted]$inner[/$group]"
            }
        }
        return line.copy(
            startSec = newStart,
            endSec = newEnd,
            rawText = updatedRaw,
            tokens = parseLine(updatedRaw, newStart, newEnd)
        )
    }
}
