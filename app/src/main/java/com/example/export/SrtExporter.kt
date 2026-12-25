package com.example.export

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.model.ProjectMode
import com.example.model.RhymeProject
import com.example.parser.MovieRecapDurationFitter
import com.example.parser.RhymeTextParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

object SrtExporter {

    fun generateSrt(project: RhymeProject): String {
        val entries = mutableListOf<Triple<Long, Long, String>>()
        when (project.mode) {
            ProjectMode.RHYME_CHECK -> {
                val introMs = if (!project.optionalIntroTtsPath.isNullOrBlank() && project.optionalIntroDurationMs > 0L) {
                    entries += Triple(0L, project.optionalIntroDurationMs, project.optionalIntroNarration.trim())
                    project.optionalIntroDurationMs
                } else 0L

                for (page in project.pages) {
                    for (line in page.lines) {
                        val clean = RhymeTextParser.stripTags(line.rawText).trim()
                        if (clean.isNotEmpty()) {
                            entries += Triple(introMs + line.startMs, introMs + line.endMs, clean)
                        }
                    }
                }
            }
            ProjectMode.MOVIE_RECAP -> {
                var cursorMs = 0L
                for (scene in project.scenes) {
                    val chunks = MovieRecapDurationFitter.buildTimedCaptionChunks(
                        narration = scene.narration,
                        durationMs = scene.activeDurationMs
                    )
                    for ((s, e, txt) in chunks) {
                        entries += Triple(cursorMs + s, cursorMs + e, txt)
                    }
                    cursorMs += scene.activeDurationMs
                }
            }
            ProjectMode.RANKING -> {
                val slots = com.example.render.RankingTimelineHelper.buildTimeline(project)
                for (slot in slots) {
                    val text = if (slot.item.commentary.isNotBlank()) {
                        "#${slot.item.rank} ${slot.item.label}: ${slot.item.commentary}"
                    } else {
                        "#${slot.item.rank} ${slot.item.label}"
                    }
                    entries += Triple(slot.slotStartMs, slot.slotEndMs, text)
                }
            }
            ProjectMode.REACTION -> {
                if (project.title.isNotBlank()) {
                    entries += Triple(0L, project.clipDurationMs, project.title)
                }
            }
        }

        if (entries.isEmpty()) return ""
        return buildString {
            entries.forEachIndexed { idx, (startMs, endMs, text) ->
                val safeEnd = endMs.coerceAtLeast(startMs + 200L)
                append(idx + 1).append('\n')
                append(formatSrtTime(startMs)).append(" --> ").append(formatSrtTime(safeEnd)).append('\n')
                append(text).append("\n\n")
            }
        }
    }

    fun formatSrtTime(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val hours = safe / 3_600_000L
        val mins = (safe % 3_600_000L) / 60_000L
        val secs = (safe % 60_000L) / 1000L
        val millis = safe % 1000L
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", hours, mins, secs, millis)
    }

    suspend fun saveSrtSidecar(
        context: Context,
        mp4FileName: String,
        srtContent: String
    ): String? = withContext(Dispatchers.IO) {
        if (srtContent.isBlank()) return@withContext null
        val srtName = mp4FileName.removeSuffix(".mp4") + ".srt"
        return@withContext try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, srtName)
                    put(MediaStore.Downloads.MIME_TYPE, "application/x-subrip")
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/ViralCutStudio")
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return@withContext null
                resolver.openOutputStream(uri)?.use { out ->
                    out.write(srtContent.toByteArray(Charsets.UTF_8))
                }
                "Downloads/ViralCutStudio/$srtName"
            } else {
                val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS), "ViralCutStudio").apply {
                    if (!exists()) mkdirs()
                }
                File(dir, srtName).writeText(srtContent, Charsets.UTF_8)
                "Documents/ViralCutStudio/$srtName"
            }
        } catch (_: Exception) {
            null
        }
    }
}
