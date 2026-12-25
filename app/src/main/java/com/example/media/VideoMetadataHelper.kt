package com.example.media

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class VideoMediaInfo(
    val displayName: String,
    val durationMs: Long,
    val width: Int,
    val height: Int
)

object VideoMetadataHelper {

    suspend fun inspectMedia(context: Context, uri: Uri): VideoMediaInfo = withContext(Dispatchers.IO) {
        val displayName = queryDisplayName(context, uri) ?: "Selected Video.mp4"
        var durationMs = 0L
        var width = 1920
        var height = 1080
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val rawW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 1920
            val rawH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 1080
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0
            if (rotation == 90 || rotation == 270) {
                width = rawH
                height = rawW
            } else {
                width = rawW
                height = rawH
            }
        } catch (_: Exception) {
            // Keep safe defaults if metadata extraction fails
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
        VideoMediaInfo(
            displayName = displayName,
            durationMs = durationMs.coerceAtLeast(0L),
            width = width.coerceAtLeast(16),
            height = height.coerceAtLeast(16)
        )
    }

    suspend fun inspectAudioDurationMs(context: Context, uri: Uri): Pair<String, Long> = withContext(Dispatchers.IO) {
        val displayName = queryDisplayName(context, uri) ?: "Audio Track"
        var durationMs = 0L
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
        displayName to durationMs
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else null
            }
        } catch (_: Exception) {
            null
        }
    }
}
