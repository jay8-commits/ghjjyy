package com.example.parser

import com.example.model.RhymeBucket
import com.example.model.RhymeLine
import com.example.model.RhymePage
import com.example.model.RhymeProject
import com.example.model.RhymeToken
import java.util.Locale
import kotlin.math.roundToLong

object RhymeTextParser {

    // Matches 4-bucket inline tags:
    // Bucket 1 Exact:    [1]text[/1] or [1@0.95]text[/1]
    // Bucket 2 Slant:    [1~]text[/1] or [1~@0.95]text[/1~]
    // Bucket 3 Holorime: [h1]phrase[/h1] or [h1@0.95]phrase[/h1]
    // Bucket 4 Callback: [1+]text[/1] or [1+@0.95]text[/1+]
    private val TAG_REGEX = Regex("""\[(h)?(1[0-2]|[1-9])([~+])?(?:@(\d+(?:\.\d+)?))?](.*?)\[(/(?:h)?\2[~+]?)]""")
    private val ORPHAN_TAG_REGEX = Regex("""\[/?[hH]?(?:1[0-2]|[1-9])?[~+]?(?:@[^\]]*)?]""")
    private val NUMBER_TOKEN_REGEX = Regex("""\b\d+\b""")

    private data class RawSegment(
        val text: String,
        val groupIndex: Int?,
        val explicitSec: Double?,
        val bucket: RhymeBucket,
        val tagInstanceId: Int
    )

    private fun resolveBucket(holorimePrefix: String, modifier: String): RhymeBucket {
        return when {
            holorimePrefix.equals("h", ignoreCase = true) -> RhymeBucket.HOLORIME
            modifier == "~" -> RhymeBucket.SLANT
            modifier == "+" -> RhymeBucket.CALLBACK
            else -> RhymeBucket.EXACT
        }
    }

    /**
     * Parses tagged lyrics into Words -> Syllables/Tokens with dual-precision timing:
     * 1) Explicit `@sec` overrides trigger at `(sec * 1000).roundToLong()`
     * 2) Untagged `[N]...[/N]` syllables auto-interpolate smoothly across `[lineStartSec..lineEndSec]`
     * 3) Adjacent non-whitespace tokens receive identical [wordGroupId] so inline multi-color
     *    syllables within one word never split mid-word on line wrap.
     * 4) Holorime `[hN]...[/hN]` tags share a single [tagInstanceId] across all tokens (including spaces)
     *    so multi-word phrase underlines render continuously and count as one phrase.
     */
    fun parseLine(
        rawText: String,
        lineStartSec: Double,
        lineEndSec: Double
    ): List<RhymeToken> {
        val segments = mutableListOf<RawSegment>()
        var cursor = 0
        var nextTagInstanceId = 1
        for (match in TAG_REGEX.findAll(rawText)) {
            if (match.range.first > cursor) {
                segments += RawSegment(
                    text = rawText.substring(cursor, match.range.first),
                    groupIndex = null,
                    explicitSec = null,
                    bucket = RhymeBucket.EXACT,
                    tagInstanceId = 0
                )
            }
            val holorimePrefix = match.groupValues[1]
            val group = match.groupValues[2].toIntOrNull()?.coerceIn(1, 12)
            val modifier = match.groupValues[3]
            val sec = match.groupValues[4].takeIf { it.isNotBlank() }?.toDoubleOrNull()
            val innerText = match.groupValues[5]
            val bucket = resolveBucket(holorimePrefix, modifier)
            if (innerText.isNotEmpty()) {
                segments += RawSegment(
                    text = innerText,
                    groupIndex = group,
                    explicitSec = sec,
                    bucket = bucket,
                    tagInstanceId = nextTagInstanceId++
                )
            }
            cursor = match.range.last + 1
        }
        if (cursor < rawText.length) {
            segments += RawSegment(
                text = rawText.substring(cursor),
                groupIndex = null,
                explicitSec = null,
                bucket = RhymeBucket.EXACT,
                tagInstanceId = 0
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
                    val isHolorimeSpace = seg.groupIndex != null && seg.bucket == RhymeBucket.HOLORIME
                    val spaceExplicitMs = if (isHolorimeSpace) {
                        seg.explicitSec?.let { (it * 1000.0).roundToLong().coerceAtLeast(0L) }
                    } else null
                    splitTokens += RhymeToken(
                        text = seg.text.substring(i, j),
                        groupIndex = if (isHolorimeSpace) seg.groupIndex else null,
                        triggerMs = spaceExplicitMs ?: -1L,
                        hasExplicitTimestamp = spaceExplicitMs != null,
                        isWhitespace = true,
                        wordGroupId = currentWordId,
                        bucket = if (isHolorimeSpace) RhymeBucket.HOLORIME else RhymeBucket.EXACT,
                        tagInstanceId = if (isHolorimeSpace) seg.tagInstanceId else 0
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
                        wordGroupId = currentWordId,
                        bucket = seg.bucket,
                        tagInstanceId = if (seg.groupIndex != null) seg.tagInstanceId else 0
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
        return TAG_REGEX.replace(rawText) { it.groupValues[5] }
    }

    fun countTaggedSyllables(rawText: String): Int = TAG_REGEX.findAll(rawText).count()

    private fun formatTagWithTimestamp(match: MatchResult, timestampSec: Double): String {
        val hPrefix = match.groupValues[1]
        val group = match.groupValues[2]
        val modifier = match.groupValues[3]
        val inner = match.groupValues[5]
        val closing = match.groupValues[6]
        val formattedSec = String.format(Locale.US, "%.2f", timestampSec.coerceAtLeast(0.0))
        return "[$hPrefix$group$modifier@$formattedSec]$inner[$closing]"
    }

    /**
     * Stamps an explicit `@sec` timestamp onto the [targetTagOrdinal]-th rhyme tag in [rawText],
     * preserving 4-bucket syntax (`[1]`, `[1~]`, `[h1]`, `[1+]`).
     */
    fun stampTaggedSyllable(rawText: String, targetTagOrdinal: Int, timestampSec: Double): String {
        val matches = TAG_REGEX.findAll(rawText).toList()
        if (targetTagOrdinal !in matches.indices) return rawText
        val match = matches[targetTagOrdinal]
        val replacement = formatTagWithTimestamp(match, timestampSec)
        return rawText.replaceRange(match.range, replacement)
    }

    /**
     * Updates the [targetTagOrdinal]-th rhyme tag's `@sec` timestamp within `[lineStartSec..lineEndSec]`
     * and enforces strictly monotonic timestamps across all explicit tags on the same line.
     */
    fun snapPillTimestampMonotonic(
        rawText: String,
        targetTagOrdinal: Int,
        timestampSec: Double,
        lineStartSec: Double,
        lineEndSec: Double
    ): String {
        val matches = TAG_REGEX.findAll(rawText).toList()
        if (targetTagOrdinal !in matches.indices) return rawText
        val minSec = lineStartSec.coerceAtLeast(0.0)
        val maxSec = maxOf(minSec + 0.05, lineEndSec)
        val targetSnapped = roundSec2(timestampSec.coerceIn(minSec, maxSec))

        // Build list of explicit indices plus targetTagOrdinal (even if target previously had no @sec)
        val trackedIndices = matches.indices
            .filter { it == targetTagOrdinal || matches[it].groupValues[4].isNotBlank() }
        val targetPos = trackedIndices.indexOf(targetTagOrdinal)
        if (targetPos < 0) return rawText

        val times = DoubleArray(trackedIndices.size) { k ->
            val matchIdx = trackedIndices[k]
            if (matchIdx == targetTagOrdinal) {
                targetSnapped
            } else {
                val parsed = matches[matchIdx].groupValues[4].toDoubleOrNull() ?: minSec
                roundSec2(parsed.coerceIn(minSec, maxSec))
            }
        }

        // Clamp outward from targetPos so target stays near user tap while preserving monotonic order
        for (k in targetPos - 1 downTo 0) {
            if (times[k] >= times[k + 1]) {
                times[k] = roundSec2((times[k + 1] - 0.02).coerceAtLeast(minSec))
            }
        }
        for (k in targetPos + 1 until times.size) {
            if (times[k] <= times[k - 1]) {
                times[k] = roundSec2((times[k - 1] + 0.02).coerceAtMost(maxSec))
            }
        }
        // Final forward/backward guarantee within [minSec..maxSec]
        for (k in 1 until times.size) {
            if (times[k] <= times[k - 1]) {
                times[k] = roundSec2((times[k - 1] + 0.01).coerceAtMost(maxSec))
            }
        }
        for (k in times.size - 2 downTo 0) {
            if (times[k] >= times[k + 1]) {
                times[k] = roundSec2((times[k + 1] - 0.01).coerceAtLeast(minSec))
            }
        }

        val timeByMatchIndex = HashMap<Int, Double>(trackedIndices.size)
        trackedIndices.forEachIndexed { k, mIdx -> timeByMatchIndex[mIdx] = times[k] }

        val sb = StringBuilder()
        var cursor = 0
        matches.forEachIndexed { mIdx, match ->
            sb.append(rawText, cursor, match.range.first)
            val newSec = timeByMatchIndex[mIdx]
            if (newSec == null) {
                sb.append(match.value)
            } else {
                sb.append(formatTagWithTimestamp(match, newSec))
            }
            cursor = match.range.last + 1
        }
        sb.append(rawText, cursor, rawText.length)
        return sb.toString()
    }

    /**
     * Shifts a line's start/end and any explicit `@sec` tags inside [line] by [deltaSec] (e.g. -0.10 or +0.10).
     */
    fun shiftLineTimestamps(line: RhymeLine, deltaSec: Double): RhymeLine {
        val newStart = (line.startSec + deltaSec).coerceAtLeast(0.0)
        val newEnd = (line.endSec + deltaSec).coerceAtLeast(newStart + 0.2)
        val updatedRaw = TAG_REGEX.replace(line.rawText) { match ->
            val secStr = match.groupValues[4]
            if (secStr.isBlank()) {
                match.value
            } else {
                val shifted = ((secStr.toDoubleOrNull() ?: 0.0) + deltaSec).coerceAtLeast(0.0)
                formatTagWithTimestamp(match, shifted)
            }
        }
        return line.copy(
            startSec = newStart,
            endSec = newEnd,
            rawText = updatedRaw,
            tokens = parseLine(updatedRaw, newStart, newEnd)
        )
    }

    private fun roundSec2(sec: Double): Double = (sec * 100.0).roundToLong() / 100.0

    /**
     * Shifts all line starts/ends and inline `[group@sec]` timestamps inside [page] by [deltaSec],
     * clamping every timestamp within `[page.startSec..page.endSec]` and keeping explicit tag
     * timestamps strictly monotonic.
     */
    fun nudgePageWithinBounds(page: RhymePage, deltaSec: Double): RhymePage {
        val pageMin = page.startSec.coerceAtLeast(0.0)
        val pageMax = maxOf(pageMin + 0.1, page.endSec)
        val updatedLines = page.lines.map { line ->
            val maxStart = (pageMax - 0.1).coerceAtLeast(pageMin)
            val newStart = roundSec2((line.startSec + deltaSec).coerceIn(pageMin, maxStart))
            val newEnd = roundSec2((line.endSec + deltaSec).coerceIn(newStart + 0.1, pageMax))

            val allMatches = TAG_REGEX.findAll(line.rawText).toList()
            val explicitIndices = allMatches.indices.filter { allMatches[it].groupValues[4].isNotBlank() }
            val updatedRaw = if (explicitIndices.isEmpty()) {
                line.rawText
            } else {
                val shiftedTimes = DoubleArray(explicitIndices.size) { k ->
                    val rawSec = allMatches[explicitIndices[k]].groupValues[4].toDoubleOrNull() ?: line.startSec
                    roundSec2((rawSec + deltaSec).coerceIn(newStart, newEnd))
                }
                for (k in 1 until shiftedTimes.size) {
                    if (shiftedTimes[k] <= shiftedTimes[k - 1]) {
                        shiftedTimes[k] = roundSec2((shiftedTimes[k - 1] + 0.01).coerceAtMost(newEnd))
                    }
                }
                for (k in shiftedTimes.size - 2 downTo 0) {
                    if (shiftedTimes[k] >= shiftedTimes[k + 1]) {
                        shiftedTimes[k] = roundSec2((shiftedTimes[k + 1] - 0.01).coerceAtLeast(newStart))
                    }
                }
                val sb = StringBuilder()
                var cursor = 0
                var explicitPos = 0
                for (match in allMatches) {
                    sb.append(line.rawText, cursor, match.range.first)
                    val secStr = match.groupValues[4]
                    if (secStr.isBlank()) {
                        sb.append(match.value)
                    } else {
                        sb.append(formatTagWithTimestamp(match, shiftedTimes[explicitPos]))
                        explicitPos++
                    }
                    cursor = match.range.last + 1
                }
                sb.append(line.rawText, cursor, line.rawText.length)
                sb.toString()
            }

            line.copy(
                startSec = newStart,
                endSec = newEnd,
                rawText = updatedRaw,
                tokens = parseLine(updatedRaw, newStart, newEnd)
            )
        }
        return page.copy(lines = updatedLines)
    }

    /**
     * Adjusts Rhyme Check `clip_end` by [deltaMs] while clamping `pages[last].end`, any `beat_breaks[i].end`
     * exceeding the new duration, and `popups[last].end_sec` (preserving >= 0.2s clearance before end).
     */
    fun trimRhymeClipTail(project: RhymeProject, deltaMs: Long): RhymeProject {
        val minEndMs = project.clipStartMs + 500L
        val maxEndMs = if (project.sourceVideoDurationMs > minEndMs) project.sourceVideoDurationMs else Long.MAX_VALUE
        val newClipEndMs = (project.clipEndMs + deltaMs).coerceIn(minEndMs, maxEndMs)
        val newDurSec = roundSec2(((newClipEndMs - project.clipStartMs).coerceAtLeast(500L)) / 1000.0)

        val updatedPages = if (project.pages.isEmpty()) {
            project.pages
        } else {
            val lastIdx = project.pages.lastIndex
            project.pages.mapIndexed { idx, page ->
                if (idx == lastIdx && page.endSec > newDurSec) {
                    val clampedStart = roundSec2(minOf(page.startSec, (newDurSec - 0.2).coerceAtLeast(0.0)))
                    val clampedPage = page.copy(startSec = clampedStart, endSec = newDurSec)
                    nudgePageWithinBounds(clampedPage, 0.0)
                } else {
                    page
                }
            }
        }

        val updatedBreaks = project.beatBreaks.map { brk ->
            if (brk.endSec > newDurSec) {
                val clampedStart = roundSec2(minOf(brk.startSec, (newDurSec - 0.1).coerceAtLeast(0.0)))
                brk.copy(startSec = clampedStart, endSec = newDurSec)
            } else {
                brk
            }
        }

        val maxPopupEnd = roundSec2((newDurSec - 0.2).coerceAtLeast(0.2))
        val updatedPopups = if (project.popups.isEmpty()) {
            project.popups
        } else {
            val lastIdx = project.popups.lastIndex
            project.popups.mapIndexed { idx, pop ->
                if (idx == lastIdx && pop.endSec > maxPopupEnd) {
                    val clampedStart = roundSec2(minOf(pop.startSec, (maxPopupEnd - 0.2).coerceAtLeast(0.0)))
                    pop.copy(startSec = clampedStart, endSec = maxPopupEnd)
                } else {
                    pop
                }
            }
        }

        return project.copy(
            clipEndMs = newClipEndMs,
            pages = updatedPages,
            beatBreaks = updatedBreaks,
            popups = updatedPopups
        )
    }

    /**
     * Sub-50ms Pre-Flight Validator for Rhyme Check scripts:
     * detects unclosed/orphan tags, out-of-bounds lines/pills, non-monotonic `@sec`,
     * overlapping popups, page timing gaps (>0.3s) or overlaps, >7 colors/page,
     * static count mismatches in hook_banner/outro_cta, and optional end-of-clip vocal spikes.
     */
    fun validateRhymePreFlight(
        project: RhymeProject,
        audioTailSpikeDetected: Boolean = false
    ): List<String> {
        val warnings = mutableListOf<String>()
        val clipDurSec = ((project.clipEndMs - project.clipStartMs).coerceAtLeast(500L)) / 1000.0
        val sortedPages = project.pages.sortedBy { it.startSec }

        for (pIdx in sortedPages.indices) {
            val page = sortedPages[pIdx]
            if (page.endSec <= page.startSec) {
                warnings += "Page ${pIdx + 1}: end (${format2(page.endSec)}s) <= start (${format2(page.startSec)}s)."
            }
            if (page.endSec > clipDurSec + 0.15) {
                warnings += "Page ${pIdx + 1}: end (${format2(page.endSec)}s) exceeds clip duration (${format2(clipDurSec)}s)."
            }
            if (pIdx > 0) {
                val prev = sortedPages[pIdx - 1]
                val gap = page.startSec - prev.endSec
                if (gap > 0.30) {
                    warnings += "Page gap: ${format2(gap)}s blank gap between Page $pIdx and Page ${pIdx + 1}."
                } else if (gap < -0.05) {
                    warnings += "Page overlap: Page $pIdx ends (${format2(prev.endSec)}s) after Page ${pIdx + 1} starts (${format2(page.startSec)}s)."
                }
            }

            val pageGroups = HashSet<Int>()
            for (lIdx in page.lines.indices) {
                val line = page.lines[lIdx]
                val remainder = TAG_REGEX.replace(line.rawText, "")
                val orphan = ORPHAN_TAG_REGEX.find(remainder)
                if (orphan != null) {
                    warnings += "Page ${pIdx + 1} Line ${lIdx + 1}: unclosed or orphan tag '${orphan.value}'."
                }
                if (line.endSec <= line.startSec) {
                    warnings += "Page ${pIdx + 1} Line ${lIdx + 1}: line end <= start."
                }
                if (line.startSec < page.startSec - 0.05 || line.endSec > page.endSec + 0.05) {
                    warnings += "Page ${pIdx + 1} Line ${lIdx + 1}: timestamps [${format2(line.startSec)}..${format2(line.endSec)}s] fall outside Page ${pIdx + 1} [${format2(page.startSec)}..${format2(page.endSec)}s]."
                }

                var prevExplicit = -1.0
                for (match in TAG_REGEX.findAll(line.rawText)) {
                    val g = match.groupValues[2].toIntOrNull()
                    if (g != null) pageGroups += g
                    val sec = match.groupValues[4].toDoubleOrNull()
                    if (sec != null) {
                        if (sec < prevExplicit - 0.001) {
                            warnings += "Page ${pIdx + 1} Line ${lIdx + 1}: non-monotonic @${format2(sec)}s after @${format2(prevExplicit)}s."
                            break
                        }
                        if (sec < line.startSec - 0.08 || sec > line.endSec + 0.08) {
                            warnings += "Page ${pIdx + 1} Line ${lIdx + 1}: tag @${format2(sec)}s outside line bounds [${format2(line.startSec)}..${format2(line.endSec)}s]."
                        }
                        prevExplicit = sec
                    }
                }
            }
            if (pageGroups.size > 7) {
                warnings += "Page ${pIdx + 1}: uses ${pageGroups.size} rhyme colors (> 7 max recommended per page)."
            }
        }

        val sortedPopups = project.popups.sortedBy { it.startSec }
        for (i in sortedPopups.indices) {
            val pop = sortedPopups[i]
            if (pop.endSec > clipDurSec + 0.15) {
                warnings += "Popup '${pop.title.ifBlank { "#${i + 1}" }}': ends after clip duration (${format2(clipDurSec)}s)."
            }
            if (i > 0 && pop.startSec < sortedPopups[i - 1].endSec - 0.05) {
                warnings += "Popups overlap around ${format2(pop.startSec)}s."
            }
        }

        val summary = project.computeRhymeCountSummary()
        checkStaticCountBanner("hook_banner", project.hookBanner, summary.exactHits, summary.totalHits, summary.multiGroups, warnings)
        checkStaticCountBanner("outro_cta", project.outroCta, summary.exactHits, summary.totalHits, summary.multiGroups, warnings)

        if (audioTailSpikeDetected) {
            warnings += "Audio tail spike detected in final 0.8s (mid-word cut risk) — extend clip_end (+0.3s/+0.5s) in Timing Fine-Tune."
        }
        return warnings.distinct()
    }

    private fun checkStaticCountBanner(
        fieldName: String,
        rawText: String,
        exactHits: Int,
        totalHits: Int,
        multiGroups: Int,
        warnings: MutableList<String>
    ) {
        if (rawText.isBlank() || exactHits <= 0) return
        if (rawText.contains("{SYLLABLE_COUNT}") || rawText.contains("{TOTAL_HITS}") || rawText.contains("{MULTI_COUNT}")) return
        val nums = NUMBER_TOKEN_REGEX.findAll(rawText).mapNotNull { it.value.toIntOrNull() }.toList()
        for (n in nums) {
            if (n >= 10 && n != exactHits && n != totalHits && n != multiGroups) {
                warnings += "$fieldName has static number '$n' while counted rhymes = $exactHits — use {SYLLABLE_COUNT}."
                break
            }
        }
    }

    private fun format2(v: Double): String = String.format(Locale.US, "%.2f", v)
}
