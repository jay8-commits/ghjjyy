package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

enum class VaultMediaType(val label: String) {
    VIDEO("VIDEO"),
    AUDIO("AUDIO"),
    IMAGE("IMAGE");

    companion object {
        fun fromString(raw: String?): VaultMediaType {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: VIDEO
        }
    }
}

data class MediaVaultItem(
    val uri: String,
    val displayName: String,
    val type: VaultMediaType,
    val durationMs: Long,
    val width: Int = 0,
    val height: Int = 0,
    val thumbnailPath: String? = null,
    val folderTag: String = ""
)

/**
 * Zero-Copy Bulk Reference Vault backed by Android SAF URIs + persisted JSON index (`vault_index.json`).
 * Never copies source video/audio files into internal storage.
 */
object MediaVaultRepository {

    const val BGM_FOLDER_TAG = "RankingBGM"
    private const val INDEX_FILENAME = "vault_index.json"
    private val VIDEO_EXTENSIONS = setOf("mp4", "mov", "mkv", "webm", "m4v")
    private val AUDIO_EXTENSIONS = setOf("mp3", "m4a", "wav", "aac", "ogg", "flac")
    private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")

    suspend fun loadIndex(context: Context): List<MediaVaultItem> = withContext(Dispatchers.IO) {
        val file = File(context.filesDir, INDEX_FILENAME)
        if (!file.exists()) return@withContext emptyList()
        return@withContext try {
            val arr = JSONArray(file.readText())
            val out = mutableListOf<MediaVaultItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val uri = obj.optString("uri")
                val name = obj.optString("displayName")
                if (uri.isBlank() || name.isBlank()) continue
                out += MediaVaultItem(
                    uri = uri,
                    displayName = name,
                    type = VaultMediaType.fromString(obj.optString("type")),
                    durationMs = obj.optLong("durationMs", 0L),
                    width = obj.optInt("width", 0),
                    height = obj.optInt("height", 0),
                    thumbnailPath = obj.optString("thumbnailPath").takeIf { it.isNotBlank() && File(it).exists() },
                    folderTag = obj.optString("folderTag", "").trim()
                )
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun saveIndex(context: Context, items: List<MediaVaultItem>) = withContext(Dispatchers.IO) {
        val arr = JSONArray()
        for (item in items) {
            arr.put(JSONObject().apply {
                put("uri", item.uri)
                put("displayName", item.displayName)
                put("type", item.type.name)
                put("durationMs", item.durationMs)
                put("width", item.width)
                put("height", item.height)
                if (!item.thumbnailPath.isNullOrBlank()) {
                    put("thumbnailPath", item.thumbnailPath)
                }
                if (item.folderTag.isNotBlank()) {
                    put("folderTag", item.folderTag)
                }
            })
        }
        File(context.filesDir, INDEX_FILENAME).writeText(arr.toString(2))
    }

    suspend fun importDocumentUris(context: Context, uris: List<Uri>): List<MediaVaultItem> = withContext(Dispatchers.IO) {
        val existing = loadIndex(context).associateBy { it.uri }.toMutableMap()
        for (uri in uris) {
            val item = inspectAndIndexUri(context, uri, mimeHint = context.contentResolver.getType(uri))
            if (item != null) {
                existing[item.uri] = item
            }
        }
        val merged = existing.values.sortedBy { it.displayName.lowercase() }
        saveIndex(context, merged)
        merged
    }

    suspend fun importBgmFolderTree(context: Context, treeUri: Uri): List<MediaVaultItem> =
        importFolderTree(context, treeUri, explicitFolderTag = BGM_FOLDER_TAG)

    suspend fun importFolderTree(
        context: Context,
        treeUri: Uri,
        explicitFolderTag: String = ""
    ): List<MediaVaultItem> = withContext(Dispatchers.IO) {
        val existing = loadIndex(context).associateBy { it.uri }.toMutableMap()
        val resolver = context.contentResolver
        val rootDocId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (_: Exception) {
            null
        }
        val inferredTag = when {
            explicitFolderTag.isNotBlank() -> explicitFolderTag
            rootDocId?.contains("rankingbgm", ignoreCase = true) == true -> BGM_FOLDER_TAG
            treeUri.toString().contains("rankingbgm", ignoreCase = true) -> BGM_FOLDER_TAG
            else -> ""
        }
        if (!rootDocId.isNullOrBlank()) {
            val queue = ArrayDeque<Pair<String, String>>()
            queue.add(rootDocId to inferredTag)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
            )
            while (queue.isNotEmpty()) {
                val (parentId, parentTag) = queue.removeFirst()
                val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
                try {
                    resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                        val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                        val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                        val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                        while (cursor.moveToNext()) {
                            val docId = if (idIdx >= 0) cursor.getString(idIdx) else null
                            val name = if (nameIdx >= 0) cursor.getString(nameIdx) else null
                            val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else null
                            if (docId.isNullOrBlank() || name.isNullOrBlank()) continue
                            if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                                val dirTag = when {
                                    parentTag.isNotBlank() -> parentTag
                                    name.equals(BGM_FOLDER_TAG, ignoreCase = true) ||
                                        name.contains("rankingbgm", ignoreCase = true) ||
                                        name.equals("bgm", ignoreCase = true) -> BGM_FOLDER_TAG
                                    else -> ""
                                }
                                queue.add(docId to dirTag)
                            } else {
                                val ext = name.substringAfterLast('.', "").lowercase()
                                val isVideo = (mime?.startsWith("video/") == true) || ext in VIDEO_EXTENSIONS
                                val isAudio = (mime?.startsWith("audio/") == true) || ext in AUDIO_EXTENSIONS
                                val isImage = (mime?.startsWith("image/") == true) || ext in IMAGE_EXTENSIONS
                                if (isVideo || isAudio || isImage) {
                                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                                    val item = inspectAndIndexUri(
                                        context = context,
                                        uri = docUri,
                                        nameOverride = name,
                                        mimeHint = mime,
                                        folderTag = if (isAudio) parentTag else ""
                                    )
                                    if (item != null) {
                                        existing[item.uri] = item
                                    }
                                }
                            }
                        }
                    }
                } catch (_: Exception) {
                }
            }
        }
        val merged = existing.values.sortedBy { it.displayName.lowercase() }
        saveIndex(context, merged)
        merged
    }

    suspend fun removeFromIndex(context: Context, uri: String): List<MediaVaultItem> = withContext(Dispatchers.IO) {
        val updated = loadIndex(context).filterNot { it.uri == uri }
        saveIndex(context, updated)
        updated
    }

    suspend fun clearIndex(context: Context): List<MediaVaultItem> = withContext(Dispatchers.IO) {
        File(context.filesDir, INDEX_FILENAME).delete()
        File(context.cacheDir, "vault_thumbs").deleteRecursively()
        emptyList()
    }

    /**
     * Exact-filename lookup with case-insensitive fallback.
     */
    fun findByFilename(
        items: List<MediaVaultItem>,
        filename: String?,
        requiredType: VaultMediaType? = null
    ): MediaVaultItem? {
        val target = filename?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val pool = if (requiredType != null) items.filter { it.type == requiredType } else items
        return pool.firstOrNull { it.displayName == target }
            ?: pool.firstOrNull { it.displayName.equals(target, ignoreCase = true) }
    }

    /**
     * Resolves linked Ranking BGM tracks (`RankingBGM` folder tag or folder URI) deterministically.
     * Deliberately excludes untagged SFX audio files so short sound effects are never picked as BGM.
     */
    fun resolveRankingBgmTracks(items: List<MediaVaultItem>): List<MediaVaultItem> {
        return items
            .filter { item ->
                item.type == VaultMediaType.AUDIO && (
                    item.folderTag.equals(BGM_FOLDER_TAG, ignoreCase = true) ||
                        item.folderTag.contains("bgm", ignoreCase = true) ||
                        item.uri.contains("rankingbgm", ignoreCase = true)
                    )
            }
            .sortedBy { it.displayName.lowercase() }
    }

    fun pickRankingBgmTrack(items: List<MediaVaultItem>, episodeSeed: Long): MediaVaultItem? {
        val tracks = resolveRankingBgmTracks(items)
        if (tracks.isEmpty()) return null
        val idx = ((episodeSeed and Long.MAX_VALUE) % tracks.size.toLong()).toInt()
        return tracks[idx]
    }

    private fun inspectAndIndexUri(
        context: Context,
        uri: Uri,
        nameOverride: String? = null,
        mimeHint: String? = null,
        folderTag: String = ""
    ): MediaVaultItem? {
        val name = nameOverride ?: queryDisplayName(context, uri) ?: return null
        val ext = name.substringAfterLast('.', "").lowercase()
        val type = when {
            mimeHint?.startsWith("audio/") == true -> VaultMediaType.AUDIO
            mimeHint?.startsWith("video/") == true -> VaultMediaType.VIDEO
            mimeHint?.startsWith("image/") == true -> VaultMediaType.IMAGE
            ext in AUDIO_EXTENSIONS -> VaultMediaType.AUDIO
            ext in VIDEO_EXTENSIONS -> VaultMediaType.VIDEO
            ext in IMAGE_EXTENSIONS -> VaultMediaType.IMAGE
            else -> return null
        }

        var durationMs = 0L
        var width = 0
        var height = 0
        var thumbPath: String? = null

        if (type == VaultMediaType.IMAGE) {
            try {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, opts)
                }
                width = opts.outWidth.coerceAtLeast(0)
                height = opts.outHeight.coerceAtLeast(0)
            } catch (_: Exception) {
            }
        } else {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                if (type == VaultMediaType.VIDEO) {
                    val rawW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                    val rawH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                    val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                    if (rot == 90 || rot == 270) {
                        width = rawH
                        height = rawW
                    } else {
                        width = rawW
                        height = rawH
                    }
                    val bmp = retriever.getFrameAtTime(500_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    if (bmp != null) {
                        thumbPath = saveThumbnail(context, uri.toString(), bmp)
                        bmp.recycle()
                    }
                }
            } catch (_: Exception) {
            } finally {
                try {
                    retriever.release()
                } catch (_: Exception) {
                }
            }
        }

        return MediaVaultItem(
            uri = uri.toString(),
            displayName = name,
            type = type,
            durationMs = durationMs.coerceAtLeast(0L),
            width = width,
            height = height,
            thumbnailPath = thumbPath,
            folderTag = folderTag
        )
    }

    private fun saveThumbnail(context: Context, uriKey: String, src: Bitmap): String? {
        return try {
            val dir = File(context.cacheDir, "vault_thumbs").apply { if (!exists()) mkdirs() }
            val hash = MessageDigest.getInstance("SHA-256").digest(uriKey.toByteArray()).joinToString("") { "%02x".format(it) }.take(24)
            val file = File(dir, "$hash.jpg")
            val scaledW = 160
            val scaledH = ((src.height.toFloat() / src.width.coerceAtLeast(1)) * scaledW).toInt().coerceIn(90, 284)
            val scaled = Bitmap.createScaledBitmap(src, scaledW, scaledH, true)
            FileOutputStream(file).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 78, out)
            }
            if (scaled !== src) scaled.recycle()
            file.absolutePath
        } catch (_: Exception) {
            null
        }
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
