package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.util.Log
import com.example.model.MemeArtStyle
import com.example.model.MemeOverlayStyle
import com.example.model.ProjectMode
import com.example.model.RankingMemeOverlay
import com.example.model.RhymeProject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * Cloudflare Workers AI Meme Generator & SHA-256 disk cache (`cacheDir/ai_memes/`),
 * plus 3-layer Ranking Meme Overlay resolver & <=720px off-draw-thread Bitmap pre-loader.
 */
object AiMemeRepository {

    private const val TAG = "AiMemeRepository"
    const val DEFAULT_BASE_URL = "https://api.cloudflare.com/client/v4"
    const val MODEL_PATH = "@cf/black-forest-labs/flux-1-schnell"
    const val MAX_PREDECODED_WIDTH_PX = 720
    const val CACHE_KEY_VERSION = "v4|"
    const val PORTRAIT_WIDTH = 768
    const val PORTRAIT_HEIGHT = 1024
    const val PORTRAIT_SIZE_TAG = "${PORTRAIT_WIDTH}x${PORTRAIT_HEIGHT}"
    const val DEFAULT_RETRY_DELAY_MS = 1500L
    const val ZERO_TEXT_STYLE_SUFFIX =
        "completely clean visual, strictly no text, no letters, no digits, no numbers, no captions, no speech bubbles, no watermark, clean fingers and faces, zero distortion"
    private val STANDALONE_MEME_WORD_REGEX = Regex("\\bmemes?\\b", RegexOption.IGNORE_CASE)
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    private val defaultClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    fun cacheDir(context: Context): File =
        File(context.cacheDir, "ai_memes").apply { if (!exists()) mkdirs() }

    fun episodeSeedTitle(project: RhymeProject): String =
        project.rankingTitleLine1.ifBlank { project.title }

    fun resolveEffectiveArtStyle(
        requested: MemeArtStyle,
        slotIndex: Int = 0,
        episodeTitle: String = ""
    ): MemeArtStyle {
        if (requested != MemeArtStyle.AUTO) return requested
        val pool = MemeArtStyle.NAMED_STYLES
        val raw = slotIndex + episodeTitle.hashCode()
        val idx = ((raw % pool.size) + pool.size) % pool.size
        return pool[idx]
    }

    fun normalizePrompt(prompt: String): String =
        prompt.replace(STANDALONE_MEME_WORD_REGEX, " ")
            .trim()
            .lowercase()
            .replace(Regex("\\s+"), " ")

    fun buildZeroTextStyledPrompt(
        prompt: String,
        artStyle: MemeArtStyle = MemeArtStyle.AUTO,
        slotIndex: Int = 0,
        episodeTitle: String = ""
    ): String {
        val cleaned = normalizePrompt(prompt).ifBlank { "expressive reaction" }
        val resolvedStyle = resolveEffectiveArtStyle(artStyle, slotIndex, episodeTitle)
        return "$cleaned, ${resolvedStyle.promptFragment}, $ZERO_TEXT_STYLE_SUFFIX"
    }

    fun promptSha256(
        prompt: String,
        artStyle: MemeArtStyle = MemeArtStyle.AUTO,
        slotIndex: Int = 0,
        episodeTitle: String = ""
    ): String {
        val resolvedStyle = resolveEffectiveArtStyle(artStyle, slotIndex, episodeTitle)
        val norm = normalizePrompt(prompt)
        val versioned = "$CACHE_KEY_VERSION${resolvedStyle.jsonValue}|$norm|$PORTRAIT_SIZE_TAG"
        val digest = MessageDigest.getInstance("SHA-256").digest(versioned.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun cacheFileForPrompt(
        context: Context,
        prompt: String,
        artStyle: MemeArtStyle = MemeArtStyle.AUTO,
        slotIndex: Int = 0,
        episodeTitle: String = ""
    ): File =
        File(cacheDir(context), "${promptSha256(prompt, artStyle, slotIndex, episodeTitle)}.jpg")

    fun getCacheStats(context: Context): Pair<Int, Long> {
        val dir = File(context.cacheDir, "ai_memes")
        if (!dir.exists()) return 0 to 0L
        val files = dir.listFiles()?.filter { it.isFile && !it.name.endsWith(".tmp") } ?: emptyList()
        return files.size to files.sumOf { it.length() }
    }

    fun clearCache(context: Context): Long {
        val dir = File(context.cacheDir, "ai_memes")
        if (!dir.exists()) return 0L
        var freed = 0L
        dir.listFiles()?.forEach { f ->
            if (f.isFile) {
                freed += f.length()
                f.delete()
            }
        }
        return freed
    }

    suspend fun testConnection(
        accountId: String,
        apiToken: String,
        client: OkHttpClient = defaultClient,
        baseUrl: String = DEFAULT_BASE_URL
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanAccount = accountId.trim()
        val cleanToken = apiToken.trim()
        if (cleanAccount.isEmpty() || cleanToken.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Enter both Cloudflare Account ID and Workers AI API Token."))
        }
        val cleanBase = baseUrl.trimEnd('/')
        try {
            val searchReq = Request.Builder()
                .url("$cleanBase/accounts/$cleanAccount/ai/models/search?search=flux-1-schnell")
                .header("Authorization", "Bearer $cleanToken")
                .get()
                .build()
            client.newCall(searchReq).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (resp.isSuccessful) {
                    val obj = runCatching { JSONObject(raw) }.getOrNull()
                    if (obj == null || obj.optBoolean("success", true)) {
                        return@withContext Result.success("Connected! Workers AI Flux-1-Schnell ready.")
                    }
                    return@withContext Result.failure(IllegalStateException(extractCloudflareError(raw, resp.code)))
                }
                // Run-only tokens may return 403 on model catalog search; verify directly on run endpoint if needed.
                if (resp.code == 403) {
                    val pingBody = JSONObject().apply {
                        put("prompt", "minimal studio test")
                        put("steps", 1)
                    }.toString().toRequestBody(JSON_MEDIA)
                    val runReq = Request.Builder()
                        .url("$cleanBase/accounts/$cleanAccount/ai/run/$MODEL_PATH")
                        .header("Authorization", "Bearer $cleanToken")
                        .post(pingBody)
                        .build()
                    client.newCall(runReq).execute().use { runResp ->
                        if (runResp.isSuccessful) {
                            return@withContext Result.success("Connected! Workers AI Flux-1-Schnell active.")
                        }
                        val runErr = runResp.body?.string().orEmpty()
                        return@withContext Result.failure(
                            IllegalStateException(extractCloudflareError(runErr, runResp.code))
                        )
                    }
                }
                Result.failure(IllegalStateException(extractCloudflareError(raw, resp.code)))
            }
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.message ?: "Network error connecting to Cloudflare"))
        }
    }

    suspend fun regenerateMemeImage(
        context: Context,
        prompt: String,
        artStyle: MemeArtStyle = MemeArtStyle.AUTO,
        slotIndex: Int = 0,
        episodeTitle: String = "",
        accountId: String,
        apiToken: String,
        client: OkHttpClient = defaultClient,
        baseUrl: String = DEFAULT_BASE_URL,
        retryDelayMs: Long = DEFAULT_RETRY_DELAY_MS
    ): Result<File> = fetchOrGetCachedMeme(
        context = context,
        prompt = prompt,
        accountId = accountId,
        apiToken = apiToken,
        client = client,
        baseUrl = baseUrl,
        artStyle = artStyle,
        slotIndex = slotIndex,
        episodeTitle = episodeTitle,
        forceRegenerate = true,
        seed = Random.nextInt(1, Int.MAX_VALUE),
        retryDelayMs = retryDelayMs
    )

    suspend fun fetchOrGetCachedMeme(
        context: Context,
        prompt: String,
        accountId: String,
        apiToken: String,
        client: OkHttpClient = defaultClient,
        baseUrl: String = DEFAULT_BASE_URL,
        artStyle: MemeArtStyle = MemeArtStyle.AUTO,
        slotIndex: Int = 0,
        episodeTitle: String = "",
        forceRegenerate: Boolean = false,
        seed: Int? = null,
        retryDelayMs: Long = DEFAULT_RETRY_DELAY_MS
    ): Result<File> = withContext(Dispatchers.IO) {
        val cleanPrompt = normalizePrompt(prompt)
        if (cleanPrompt.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Meme prompt is blank"))
        }
        val targetFile = cacheFileForPrompt(context, cleanPrompt, artStyle, slotIndex, episodeTitle)
        if (forceRegenerate && targetFile.exists()) {
            targetFile.delete()
        }
        if (!forceRegenerate && targetFile.exists() && targetFile.length() > 64L) {
            return@withContext Result.success(targetFile)
        }

        val cleanAccount = accountId.trim()
        val cleanToken = apiToken.trim()
        if (cleanAccount.isEmpty() || cleanToken.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("Cloudflare credentials not configured"))
        }

        val cleanBase = baseUrl.trimEnd('/')
        val styledPrompt = buildZeroTextStyledPrompt(prompt, artStyle, slotIndex, episodeTitle)

        fun buildRequestJson(includePortraitDims: Boolean): String = JSONObject().apply {
            put("prompt", styledPrompt)
            put("steps", 4)
            if (includePortraitDims) {
                put("width", PORTRAIT_WIDTH)
                put("height", PORTRAIT_HEIGHT)
            }
            if (seed != null) {
                put("seed", seed)
            }
        }.toString()

        var attempt = 0
        var includePortraitDims = true
        while (attempt <= 1) {
            val requestJson = buildRequestJson(includePortraitDims)
            val req = Request.Builder()
                .url("$cleanBase/accounts/$cleanAccount/ai/run/$MODEL_PATH")
                .header("Authorization", "Bearer $cleanToken")
                .header("Content-Type", "application/json")
                .post(requestJson.toRequestBody(JSON_MEDIA))
                .build()

            try {
                client.newCall(req).execute().use { resp ->
                    val rawBytes = resp.body?.bytes() ?: ByteArray(0)
                    if (!resp.isSuccessful) {
                        val errText = String(rawBytes, Charsets.UTF_8)
                        val isDimensionValidationErr = includePortraitDims &&
                            (resp.code == 400 || resp.code == 422) &&
                            (errText.contains("width", ignoreCase = true) ||
                                errText.contains("height", ignoreCase = true) ||
                                errText.contains("validation", ignoreCase = true))
                        if (isDimensionValidationErr) {
                            includePortraitDims = false
                            attempt++
                            return@use
                        }
                        val isTransient = resp.code == 429 || resp.code in 500..599
                        if (isTransient && attempt == 0) {
                            attempt++
                            if (retryDelayMs > 0L) delay(retryDelayMs)
                            return@use
                        }
                        return@withContext Result.failure(
                            IllegalStateException(extractCloudflareError(errText, resp.code))
                        )
                    }

                    val contentType = resp.header("Content-Type").orEmpty().lowercase()
                    val imageBytes = decodeImageBytesFromResponse(rawBytes, contentType)
                        ?: return@withContext Result.failure(
                            IllegalStateException("Cloudflare response did not contain valid image data")
                        )

                    val tmpFile = File(cacheDir(context), "${targetFile.name}.${Thread.currentThread().id}.tmp")
                    tmpFile.writeBytes(imageBytes)
                    if (targetFile.exists()) targetFile.delete()
                    if (!tmpFile.renameTo(targetFile)) {
                        tmpFile.copyTo(targetFile, overwrite = true)
                        tmpFile.delete()
                    }
                    return@withContext Result.success(targetFile)
                }
            } catch (ioe: IOException) {
                if (attempt == 0) {
                    attempt++
                    if (retryDelayMs > 0L) delay(retryDelayMs)
                } else {
                    Log.w(TAG, "Cloudflare meme generation network failure: ${ioe.message}")
                    return@withContext Result.failure(ioe)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Cloudflare meme generation failed: ${e.message}")
                return@withContext Result.failure(e)
            }
        }
        Result.failure(IllegalStateException("Cloudflare meme generation failed after retry"))
    }

    internal fun decodeImageBytesFromResponse(rawBytes: ByteArray, contentType: String = ""): ByteArray? {
        if (rawBytes.isEmpty()) return null
        val looksLikeJson = contentType.contains("json") || rawBytes.firstOrNull { !it.toInt().toChar().isWhitespace() } == '{'.code.toByte()
        if (looksLikeJson) {
            val obj = runCatching { JSONObject(String(rawBytes, Charsets.UTF_8)) }.getOrNull() ?: return null
            if (obj.has("success") && !obj.optBoolean("success", true)) return null
            val b64Raw = obj.optJSONObject("result")?.optString("image", "").orEmpty()
                .ifBlank { obj.optString("image", "") }
                .trim()
            if (b64Raw.isBlank()) return null
            val cleanB64 = b64Raw.substringAfter("base64,", b64Raw).trim()
            val decoded = runCatching { Base64.decode(cleanB64, Base64.DEFAULT) }.getOrNull() ?: return null
            return decoded.takeIf { it.size > 32 }
        }
        return rawBytes.takeIf { it.size > 32 }
    }

    private fun extractCloudflareError(rawBody: String, httpCode: Int): String {
        val parsed = runCatching {
            val obj = JSONObject(rawBody)
            val errors = obj.optJSONArray("errors")
            val firstMsg = errors?.optJSONObject(0)?.optString("message", "").orEmpty()
            if (firstMsg.isNotBlank()) "Cloudflare ($httpCode): $firstMsg" else null
        }.getOrNull()
        return parsed ?: "Cloudflare HTTP $httpCode"
    }

    fun hasMemeTargets(project: RhymeProject): Boolean {
        if (project.mode != ProjectMode.RANKING) return false
        return project.rankingItems.any { item ->
            item.memeOverlays.isNotEmpty() || item.postClipMeme != null
        }
    }

    /**
     * 3-Layer Overlay Resolution:
     * 1) Local Zero-Copy Vault filename match (`img`)
     * 2) Cloudflare Workers AI prompt (`prompt`, checking SHA-256 disk cache first)
     * 3) Null URI -> clean offline procedural comic burst + emoji fallback in ViralCutCanvasDrawer
     */
    suspend fun prefetchProjectMemes(
        context: Context,
        project: RhymeProject,
        vaultItems: List<MediaVaultItem>,
        accountId: String,
        apiToken: String,
        client: OkHttpClient = defaultClient,
        baseUrl: String = DEFAULT_BASE_URL,
        retryDelayMs: Long = DEFAULT_RETRY_DELAY_MS
    ): RhymeProject = withContext(Dispatchers.IO) {
        if (!hasMemeTargets(project)) return@withContext project

        val limiter = Semaphore(2)
        val epTitle = episodeSeedTitle(project)
        val updatedItems = project.rankingItems.mapIndexed { itemIdx, item ->
            val postMeme = item.postClipMeme
            if (item.memeOverlays.isEmpty() && postMeme == null) {
                item
            } else {
                val updatedOverlaysDeferred = if (item.memeOverlays.isNotEmpty()) {
                    item.memeOverlays.mapIndexed { ovIdx, overlay ->
                        async {
                            resolveSingleOverlay(
                                context = context,
                                overlay = overlay,
                                vaultItems = vaultItems,
                                accountId = accountId,
                                apiToken = apiToken,
                                limiter = limiter,
                                client = client,
                                baseUrl = baseUrl,
                                slotIndex = itemIdx + ovIdx,
                                episodeTitle = epTitle,
                                retryDelayMs = retryDelayMs
                            )
                        }
                    }
                } else {
                    emptyList()
                }
                val updatedPostMemeDeferred = postMeme?.let { pm ->
                    async {
                        val synthetic = RankingMemeOverlay(
                            img = pm.img,
                            prompt = pm.prompt,
                            style = MemeOverlayStyle.CUTAWAY_FULL,
                            artStyle = pm.artStyle,
                            resolvedUri = pm.resolvedUri
                        )
                        val resolved = resolveSingleOverlay(
                            context = context,
                            overlay = synthetic,
                            vaultItems = vaultItems,
                            accountId = accountId,
                            apiToken = apiToken,
                            limiter = limiter,
                            client = client,
                            baseUrl = baseUrl,
                            slotIndex = itemIdx,
                            episodeTitle = epTitle,
                            retryDelayMs = retryDelayMs
                        )
                        pm.copy(resolvedUri = resolved.resolvedUri)
                    }
                }
                item.copy(
                    memeOverlays = updatedOverlaysDeferred.awaitAll(),
                    postClipMeme = updatedPostMemeDeferred?.await()
                )
            }
        }
        project.copy(rankingItems = updatedItems)
    }

    private suspend fun resolveSingleOverlay(
        context: Context,
        overlay: RankingMemeOverlay,
        vaultItems: List<MediaVaultItem>,
        accountId: String,
        apiToken: String,
        limiter: Semaphore,
        client: OkHttpClient,
        baseUrl: String,
        slotIndex: Int = 0,
        episodeTitle: String = "",
        retryDelayMs: Long = DEFAULT_RETRY_DELAY_MS
    ): RankingMemeOverlay {
        if (overlay.style == MemeOverlayStyle.HOST_CUTAWAY_POP) {
            return overlay.copy(resolvedUri = null)
        }
        // Layer 1: Local Vault Image match
        if (overlay.img.isNotBlank()) {
            val match = MediaVaultRepository.findByFilename(vaultItems, overlay.img, VaultMediaType.IMAGE)
            if (match != null) {
                return overlay.copy(resolvedUri = match.uri)
            }
        }
        // Layer 2: Cloudflare Workers AI + SHA-256 disk cache
        if (overlay.prompt.isNotBlank()) {
            val fetched = limiter.withPermit {
                fetchOrGetCachedMeme(
                    context = context,
                    prompt = overlay.prompt,
                    accountId = accountId,
                    apiToken = apiToken,
                    client = client,
                    baseUrl = baseUrl,
                    artStyle = overlay.artStyle,
                    slotIndex = slotIndex,
                    episodeTitle = episodeTitle,
                    retryDelayMs = retryDelayMs
                )
            }
            val file = fetched.getOrNull()
            if (file != null && file.exists()) {
                return overlay.copy(resolvedUri = Uri.fromFile(file).toString())
            }
        }
        // Keep existing resolvedUri only if it still points to a valid cached local file when prompt matches
        val existingUri = overlay.resolvedUri
        if (!existingUri.isNullOrBlank() && overlay.img.isBlank() && existingUri.startsWith("file://")) {
            val f = runCatching { File(Uri.parse(existingUri).path.orEmpty()) }.getOrNull()
            if (f != null && f.exists() && f.length() > 64L) {
                return overlay
            }
        }
        // Layer 3: Offline procedural comic burst + emoji fallback
        return overlay.copy(resolvedUri = null)
    }

    /**
     * Synchronously pre-decodes all resolved meme overlay URIs downscaled to <= 720px width
     * BEFORE Preview or Media3 Export draw frames begin so Canvas draw() never touches disk/network.
     */
    suspend fun predecodeMemeBitmaps(
        context: Context,
        project: RhymeProject,
        maxWidthPx: Int = MAX_PREDECODED_WIDTH_PX
    ): Map<String, Bitmap> = withContext(Dispatchers.IO) {
        if (project.mode != ProjectMode.RANKING) return@withContext emptyMap()
        val overlayUris = project.rankingItems
            .asSequence()
            .flatMap { it.memeOverlays.asSequence() }
            .mapNotNull { it.resolvedUri?.trim()?.takeIf(String::isNotEmpty) }
        val postMemeUris = project.rankingItems
            .asSequence()
            .mapNotNull { it.postClipMeme?.resolvedUri?.trim()?.takeIf(String::isNotEmpty) }
        val uris = (overlayUris + postMemeUris)
            .distinct()
            .toList()
        if (uris.isEmpty()) return@withContext emptyMap()

        val result = LinkedHashMap<String, Bitmap>(uris.size)
        for (uriStr in uris) {
            decodeScaledBitmap(context, uriStr, maxWidthPx)?.let { bmp ->
                result[uriStr] = bmp
            }
        }
        result
    }

    fun decodeScaledBitmap(
        context: Context,
        uriStr: String,
        maxWidthPx: Int = MAX_PREDECODED_WIDTH_PX
    ): Bitmap? {
        return try {
            val uri = Uri.parse(uriStr)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            openUriStream(context, uri, uriStr)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sample = 1
            while ((bounds.outWidth / sample) > maxWidthPx * 2) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val raw = openUriStream(context, uri, uriStr)?.use { BitmapFactory.decodeStream(it, null, opts) }
                ?: return null

            if (raw.width > maxWidthPx) {
                val aspect = raw.height.toFloat() / raw.width.coerceAtLeast(1).toFloat()
                val targetH = (maxWidthPx * aspect).toInt().coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(raw, maxWidthPx, targetH, true)
                if (scaled !== raw) raw.recycle()
                scaled
            } else {
                raw
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed pre-decoding meme bitmap $uriStr: ${e.message}")
            null
        }
    }

    private fun openUriStream(context: Context, uri: Uri, raw: String) =
        when (uri.scheme?.lowercase()) {
            "content", "android.resource" -> context.contentResolver.openInputStream(uri)
            "file" -> uri.path?.let { File(it).takeIf(File::exists)?.inputStream() }
            null -> File(raw).takeIf(File::exists)?.inputStream()
            else -> context.contentResolver.openInputStream(uri)
        }
}
