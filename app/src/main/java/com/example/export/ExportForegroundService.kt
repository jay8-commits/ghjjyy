package com.example.export

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.example.MainActivity
import com.example.R
import com.example.audio.AudioEnvelopeExtractor
import com.example.audio.OfflineAudioPreMixer
import com.example.data.StudioPreferencesRepository
import com.example.media.AiMemeRepository
import com.example.media.MediaVaultItem
import com.example.media.MediaVaultRepository
import com.example.media.VaultMediaType
import com.example.media.VideoMetadataHelper
import com.example.model.BatchQueueItem
import com.example.model.ExportBitrate
import com.example.model.ExportFrameRate
import com.example.model.ProjectMode
import com.example.parser.RhymeJsonParser
import com.example.util.ActionTraceLogger
import com.example.util.TraceTag
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume

@OptIn(UnstableApi::class)
class ExportForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeTransformer: Transformer? = null

    @Volatile
    private var isCancelled = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL_EXPORT -> {
                isCancelled = true
                activeTransformer?.cancel()
                ExportStateHolder.appendLog("Export cancelled by user.")
                ActionTraceLogger.log(TraceTag.AUDIO_EXPORT, "Export cancelled by user.")
                ExportStateHolder.markAllFinished()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START_EXPORT -> {
                val jobId = intent.getStringExtra(EXTRA_JOB_ID)
                val job = jobId?.let { ExportStateHolder.consumeJob(it) }
                if (job == null || job.items.isEmpty()) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                isCancelled = false
                startForegroundWithNotification("Preparing export…", 0, indeterminate = true)
                runExportBatch(job)
            }
            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        isCancelled = true
        activeTransformer?.cancel()
        ExportStateHolder.appendLog("Foreground service timeout reached.")
        ActionTraceLogger.log(TraceTag.AUDIO_EXPORT, "Foreground service timeout reached.")
        ExportStateHolder.markAllFinished()
        stopSelf()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        activeTransformer?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun runExportBatch(job: ExportStateHolder.ExportJobRequest) {
        serviceScope.launch {
            ExportStateHolder.markExportStarted(job.items.size)
            val total = job.items.size
            val batchHeader = "Starting batch of $total export(s) H.264/AAC ${job.bitrate.label} (${job.frameRate.label})."
            ExportStateHolder.appendLog(batchHeader)
            ActionTraceLogger.log(TraceTag.AUDIO_EXPORT, batchHeader)

            val vaultItems = MediaVaultRepository.loadIndex(applicationContext)
            val studioSettings = StudioPreferencesRepository(applicationContext).settingsFlow.first()
            val freesoundKey = studioSettings.freesoundApiKey
            val cfAccountId = studioSettings.cloudflareAccountId
            val cfApiToken = studioSettings.cloudflareApiToken

            for ((idx, rawItem) in job.items.withIndex()) {
                if (isCancelled) {
                    ExportStateHolder.markItemCancelled(rawItem.id)
                    continue
                }

                // Thermal Guard: pause briefly if device thermal status is severe on API 29+
                waitForThermalCooldownIfNeeded(idx + 1, total)
                if (isCancelled) {
                    ExportStateHolder.markItemCancelled(rawItem.id)
                    continue
                }

                var resolvedProject = rawItem.project
                if (resolvedProject.sourceVideoUri.isNullOrBlank() && !resolvedProject.mediaFilename.isNullOrBlank()) {
                    val found = MediaVaultRepository.findByFilename(
                        vaultItems,
                        resolvedProject.mediaFilename,
                        VaultMediaType.VIDEO
                    )
                    if (found != null) {
                        resolvedProject = resolvedProject.copy(
                            sourceVideoUri = found.uri,
                            sourceVideoLabel = found.displayName,
                            sourceVideoDurationMs = found.durationMs
                        )
                        ExportStateHolder.appendLog("Vault resolved media: ${found.displayName}")
                        ActionTraceLogger.log(TraceTag.VAULT_RESOLVE, "Export linked source video: ${found.displayName}")
                    }
                }
                if (resolvedProject.bgmUri.isNullOrBlank() &&
                    !resolvedProject.bgmFilename.isNullOrBlank() &&
                    !resolvedProject.bgmFilename.equals("AUTO_VAULT", ignoreCase = true)
                ) {
                    val foundBgm = MediaVaultRepository.findByFilename(
                        vaultItems,
                        resolvedProject.bgmFilename,
                        VaultMediaType.AUDIO
                    )
                    if (foundBgm != null) {
                        resolvedProject = resolvedProject.copy(
                            bgmUri = foundBgm.uri,
                            bgmLabel = foundBgm.displayName
                        )
                        ExportStateHolder.appendLog("Vault resolved BGM: ${foundBgm.displayName}")
                        ActionTraceLogger.log(TraceTag.VAULT_RESOLVE, "Export linked BGM: ${foundBgm.displayName}")
                    }
                }
                if (resolvedProject.rankingItems.any { it.videoUri.isNullOrBlank() && !it.mediaFilename.isNullOrBlank() }) {
                    val resolvedRanks = resolvedProject.rankingItems.map { rankItem ->
                        if (rankItem.videoUri.isNullOrBlank() && !rankItem.mediaFilename.isNullOrBlank()) {
                            val match = MediaVaultRepository.findByFilename(vaultItems, rankItem.mediaFilename, VaultMediaType.VIDEO)
                            if (match != null) {
                                ExportStateHolder.appendLog("Vault resolved rank #${rankItem.rank}: ${match.displayName}")
                                rankItem.copy(videoUri = match.uri, videoLabel = match.displayName)
                            } else rankItem
                        } else rankItem
                    }
                    resolvedProject = resolvedProject.copy(rankingItems = resolvedRanks)
                }
                if (resolvedProject.popups.any { it.imageUri.isNullOrBlank() && !it.imageFilename.isNullOrBlank() }) {
                    val resolvedPopups = resolvedProject.popups.map { pop ->
                        if (pop.imageUri.isNullOrBlank() && !pop.imageFilename.isNullOrBlank()) {
                            val matchImg = MediaVaultRepository.findByFilename(vaultItems, pop.imageFilename, VaultMediaType.IMAGE)
                            if (matchImg != null) {
                                ExportStateHolder.appendLog("Vault resolved popup image: ${matchImg.displayName}")
                                pop.copy(imageUri = matchImg.uri)
                            } else pop
                        } else pop
                    }
                    resolvedProject = resolvedProject.copy(popups = resolvedPopups)
                }
                if (AiMemeRepository.hasMemeTargets(resolvedProject)) {
                    resolvedProject = AiMemeRepository.prefetchProjectMemes(
                        context = applicationContext,
                        project = resolvedProject,
                        vaultItems = vaultItems,
                        accountId = cfAccountId,
                        apiToken = cfApiToken
                    )
                    val resolvedCount = resolvedProject.rankingItems.sumOf { r ->
                        r.memeOverlays.count { !it.resolvedUri.isNullOrBlank() } +
                            if (!r.postClipMeme?.resolvedUri.isNullOrBlank()) 1 else 0
                    }
                    val totalTargets = resolvedProject.rankingItems.sumOf { r ->
                        r.memeOverlays.size + if (r.postClipMeme != null) 1 else 0
                    }
                    ExportStateHolder.appendLog("Pre-fetched $resolvedCount/$totalTargets Ranking meme asset(s).")
                }
                val item = rawItem.copy(project = resolvedProject)

                val p = item.project
                val itemLabel = "${p.mode.label} · ${p.title}"
                val videoUriStr = p.sourceVideoUri ?: p.rankingItems.firstOrNull { !it.videoUri.isNullOrBlank() }?.videoUri
                if (videoUriStr.isNullOrBlank()) {
                    val msg = "No source video selected for $itemLabel."
                    ExportStateHolder.appendLog("ERROR: $msg")
                    ActionTraceLogger.log(TraceTag.AUDIO_EXPORT, "ERROR: $msg")
                    ExportStateHolder.markItemFailed(item.id, msg)
                    continue
                }

                val videoUri = Uri.parse(videoUriStr)
                val info = VideoMetadataHelper.inspectMedia(applicationContext, videoUri)
                val aspect = p.outputAspectRatio
                ExportStateHolder.appendLog(
                    "Export ${idx + 1}/$total [$itemLabel]: ${aspect.width}x${aspect.height}, " +
                        "dur=${RhymeJsonParser.formatMsToTimestamp(p.clipDurationMs)} (${info.width}x${info.height} src)."
                )

                val tempOutput = File(cacheDir, "viralcut_${item.id}_${System.currentTimeMillis()}.mp4")
                if (tempOutput.exists()) tempOutput.delete()

                ExportStateHolder.updateItemProgress(item.id, idx + 1, total, itemLabel, 0)
                updateNotification("Exporting ${idx + 1}/$total: ${p.title}", 0, indeterminate = false)

                val result = executeSingleTransform(
                    item = item,
                    videoUri = videoUri,
                    videoWidth = info.width,
                    videoHeight = info.height,
                    bitrate = job.bitrate,
                    frameRate = job.frameRate,
                    outputFile = tempOutput,
                    itemIndex = idx + 1,
                    totalItems = total,
                    vaultItems = vaultItems,
                    freesoundApiKey = freesoundKey,
                    stripExportMetadata = job.stripExportMetadata && resolvedProject.stripExportMetadata
                )

                if (isCancelled) {
                    tempOutput.delete()
                    ExportStateHolder.markItemCancelled(item.id)
                    break
                }

                result.fold(
                    onSuccess = { summary ->
                        val namePrefix = if (p.mode == com.example.model.ProjectMode.RHYME_CHECK) p.emcee else p.mode.jsonValue
                        val safeName = buildOutputFileName(namePrefix, p.title)
                        val savedUri = saveMp4ToMovies(tempOutput, safeName)
                        if (savedUri != null) {
                            ExportStateHolder.appendLog("Saved Movies/ViralCutStudio/$safeName ($summary)")
                            ActionTraceLogger.log(TraceTag.AUDIO_EXPORT, "Saved $safeName ($summary)")
                            if (job.exportSrt) {
                                val srtText = SrtExporter.generateSrt(p)
                                val srtPath = SrtExporter.saveSrtSidecar(applicationContext, safeName, srtText)
                                if (srtPath != null) {
                                    ExportStateHolder.appendLog("Saved SRT sidecar: $srtPath")
                                }
                            }
                            ExportStateHolder.markItemCompleted(item.id, savedUri.toString(), safeName)
                        } else {
                            val err = "Failed to save MP4 to Movies/ViralCutStudio."
                            ExportStateHolder.appendLog("ERROR: $err")
                            ExportStateHolder.markItemFailed(item.id, err)
                        }
                    },
                    onFailure = { err ->
                        tempOutput.delete()
                        val errMsg = err.message ?: "Hardware export error"
                        ExportStateHolder.appendLog("ERROR [$itemLabel]: $errMsg")
                        ExportStateHolder.markItemFailed(item.id, errMsg)
                    }
                )
            }

            ExportStateHolder.markAllFinished()
            val finalState = ExportStateHolder.exportState.value
            val completionText = if (isCancelled) {
                "Export cancelled"
            } else if (finalState.lastCompletedName != null) {
                "Saved to Movies/ViralCutStudio/${finalState.lastCompletedName}"
            } else {
                finalState.lastError ?: "Export finished"
            }
            showCompletionNotification(completionText)
            stopForeground(STOP_FOREGROUND_DETACH)
            stopSelf()
        }
    }

    private suspend fun waitForThermalCooldownIfNeeded(itemIndex: Int, totalItems: Int) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val pm = getSystemService(PowerManager::class.java) ?: return
        var waitedMs = 0L
        while (!isCancelled && pm.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE && waitedMs < 45_000L) {
            if (waitedMs == 0L) {
                ExportStateHolder.appendLog("Thermal Guard: device warm, pausing item $itemIndex/$totalItems to cool down…")
            }
            updateNotification("Thermal Guard cool-down ($itemIndex/$totalItems)…", 0, indeterminate = true)
            delay(5_000L)
            waitedMs += 5_000L
        }
    }

    private suspend fun executeSingleTransform(
        item: BatchQueueItem,
        videoUri: Uri,
        videoWidth: Int,
        videoHeight: Int,
        bitrate: ExportBitrate,
        frameRate: ExportFrameRate,
        outputFile: File,
        itemIndex: Int,
        totalItems: Int,
        vaultItems: List<MediaVaultItem>,
        freesoundApiKey: String,
        stripExportMetadata: Boolean = true
    ): Result<String> {
        val premixedAudioFile = try {
            OfflineAudioPreMixer.premixProjectAudio(
                context = applicationContext,
                project = item.project,
                defaultVideoUri = videoUri,
                vaultItems = vaultItems,
                freesoundApiKey = freesoundApiKey
            )
        } catch (_: Exception) {
            null
        }
        if (premixedAudioFile != null) {
            ExportStateHolder.appendLog("Pre-mixed 48kHz stereo WAV master track ready.")
        }

        val projectForExport = if (item.project.mode == com.example.model.ProjectMode.RHYME_CHECK &&
            (item.project.audioEnvelope.isEmpty() || item.project.spectrumEnvelope.isEmpty())
        ) {
            val envUri = if (item.project.useReplacementAudio && !item.project.replacementAudioUri.isNullOrBlank()) {
                Uri.parse(item.project.replacementAudioUri)
            } else {
                videoUri
            }
            val envStart = if (item.project.useReplacementAudio && !item.project.replacementAudioUri.isNullOrBlank()) {
                item.project.audioStartMs.coerceAtLeast(0L)
            } else {
                item.project.clipStartMs.coerceAtLeast(0L)
            }
            val envDur = (item.project.clipEndMs - item.project.clipStartMs).coerceAtLeast(500L)
            val analysis = AudioEnvelopeExtractor.extractClipAnalysis(
                context = applicationContext,
                uri = envUri,
                clipStartMs = envStart,
                clipEndMs = envStart + envDur
            )
            item.project.copy(
                audioEnvelope = if (item.project.audioEnvelope.isEmpty() && analysis.rmsEnvelope.isNotEmpty()) {
                    analysis.rmsEnvelope
                } else {
                    item.project.audioEnvelope
                },
                spectrumEnvelope = if (item.project.spectrumEnvelope.isEmpty() && analysis.spectrum60Hz.isNotEmpty()) {
                    analysis.spectrum60Hz
                } else {
                    item.project.spectrumEnvelope
                }
            )
        } else if (item.project.mode == com.example.model.ProjectMode.RANKING &&
            item.project.hostMascotEnabled
        ) {
            val enrichedItems = item.project.rankingItems.map { rankItem ->
                val path = rankItem.commentaryTtsPath
                val f = path?.let { File(it) }?.takeIf { it.exists() }
                if (f != null && rankItem.commentaryDurationMs > 0L && rankItem.commentaryEnvelope.isEmpty()) {
                    val env = AudioEnvelopeExtractor.extractClipEnvelope(
                        context = applicationContext,
                        uri = Uri.fromFile(f),
                        clipStartMs = 0L,
                        clipEndMs = rankItem.commentaryDurationMs,
                        binCount = 48
                    )
                    if (env.isNotEmpty()) rankItem.copy(commentaryEnvelope = env) else rankItem
                } else {
                    rankItem
                }
            }
            item.project.copy(rankingItems = enrichedItems)
        } else {
            item.project
        }

        if (projectForExport.mode == com.example.model.ProjectMode.RANKING) {
            val preflight = com.example.parser.RhymeJsonParser.validateRankingPreflight(projectForExport, vaultItems)
            preflight.forEach { warn ->
                ExportStateHolder.appendLog("Pre-flight: $warn")
            }
        } else if (projectForExport.mode == com.example.model.ProjectMode.RHYME_CHECK) {
            val rhymeWarnings = com.example.parser.RhymeTextParser.validateRhymePreFlight(projectForExport)
            rhymeWarnings.forEach { warn ->
                ExportStateHolder.appendLog("Pre-flight: $warn")
            }
        }

        val preparedComposition = ViralCutTransformerExporter.buildCompositionWithCleanup(
            context = applicationContext,
            project = projectForExport,
            sourceVideoUri = videoUri,
            sourceVideoWidth = videoWidth,
            sourceVideoHeight = videoHeight,
            vaultItems = vaultItems,
            freesoundApiKey = freesoundApiKey,
            premixedAudioFile = premixedAudioFile,
            frameRate = frameRate.fps
        )
        val composition = preparedComposition.composition

        return try {
            suspendCancellableCoroutine { cont ->
                val progressHolder = ProgressHolder()
                var progressRunnable: Runnable? = null

                val transformer = ViralCutTransformerExporter.createTransformer(
                    context = applicationContext,
                    bitrate = bitrate,
                    stripExportMetadata = stripExportMetadata,
                    onCompleted = { _, exportResult ->
                        progressRunnable?.let { mainHandler.removeCallbacks(it) }
                        activeTransformer = null
                        val kb = exportResult.fileSizeBytes / 1024L
                        val summary = "${kb}KB, ${exportResult.averageVideoBitrate / 1000}kbps"
                        if (cont.isActive) cont.resume(Result.success(summary))
                    },
                    onError = { _, _, exception ->
                        progressRunnable?.let { mainHandler.removeCallbacks(it) }
                        activeTransformer = null
                        if (cont.isActive) cont.resume(Result.failure(exception))
                    }
                )

                activeTransformer = transformer
                transformer.start(composition, outputFile.absolutePath)

                val poller = object : Runnable {
                    override fun run() {
                        if (isCancelled || activeTransformer == null) return
                        val state = transformer.getProgress(progressHolder)
                        if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                            val pct = progressHolder.progress.coerceIn(0, 100)
                            val label = "${item.project.mode.label} · ${item.project.title}"
                            ExportStateHolder.updateItemProgress(item.id, itemIndex, totalItems, label, pct)
                            updateNotification("Exporting $itemIndex/$totalItems (${frameRate.label}): $pct%", pct, false)
                        }
                        if (state != Transformer.PROGRESS_STATE_NOT_STARTED) {
                            mainHandler.postDelayed(this, 250L)
                        }
                    }
                }
                progressRunnable = poller
                mainHandler.postDelayed(poller, 250L)

                cont.invokeOnCancellation {
                    mainHandler.removeCallbacks(poller)
                    transformer.cancel()
                    activeTransformer = null
                }
            }
        } finally {
            preparedComposition.releaseResources()
            premixedAudioFile?.delete()
            File(cacheDir, "ranking_freeze").deleteRecursively()
        }
    }

    private suspend fun saveMp4ToMovies(sourceFile: File, displayName: String): Uri? = withContext(Dispatchers.IO) {
        if (!sourceFile.exists()) return@withContext null
        return@withContext if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/ViralCutStudio")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val resolver = contentResolver
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return@withContext null
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    sourceFile.inputStream().use { input -> input.copyTo(out) }
                }
                values.clear()
                values.put(MediaStore.Video.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                sourceFile.delete()
                uri
            } catch (_: Exception) {
                resolver.delete(uri, null, null)
                null
            }
        } else {
            val targetDir = File(getExternalFilesDir(Environment.DIRECTORY_MOVIES), "ViralCutStudio")
            if (!targetDir.exists()) targetDir.mkdirs()
            val targetFile = File(targetDir, displayName)
            sourceFile.copyTo(targetFile, overwrite = true)
            sourceFile.delete()
            FileProvider.getUriForFile(applicationContext, "${packageName}.fileprovider", targetFile)
        }
    }

    private fun buildOutputFileName(emcee: String, title: String): String {
        val cleanEmcee = emcee.replace(Regex("[^A-Za-z0-9_-]"), "_").take(18).ifBlank { "ViralCut" }
        val cleanTitle = title.replace(Regex("[^A-Za-z0-9_-]"), "_").take(18).ifBlank { "Clip" }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return "${cleanEmcee}_${cleanTitle}_$stamp.mp4"
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.export_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.export_channel_description)
            }
            mgr.createNotificationChannel(channel)
        }
    }

    private fun startForegroundWithNotification(title: String, progress: Int, indeterminate: Boolean) {
        val notification = buildProgressNotification(title, progress, indeterminate)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(title: String, progress: Int, indeterminate: Boolean) {
        val mgr = getSystemService(NotificationManager::class.java)
        mgr.notify(NOTIFICATION_ID, buildProgressNotification(title, progress, indeterminate))
    }

    private fun buildProgressNotification(title: String, progress: Int, indeterminate: Boolean) =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(title)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, progress, indeterminate)
            .setContentIntent(createLaunchPendingIntent())
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Cancel",
                createCancelPendingIntent()
            )
            .build()

    private fun showCompletionNotification(message: String) {
        val mgr = getSystemService(NotificationManager::class.java)
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(message)
            .setAutoCancel(true)
            .setContentIntent(createLaunchPendingIntent())
            .build()
        mgr.notify(NOTIFICATION_DONE_ID, notification)
    }

    private fun createLaunchPendingIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(
            this,
            100,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun createCancelPendingIntent(): PendingIntent {
        val intent = Intent(this, ExportForegroundService::class.java).apply {
            action = ACTION_CANCEL_EXPORT
        }
        return PendingIntent.getService(
            this,
            101,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        private const val CHANNEL_ID = "rhymecut_export_channel"
        private const val NOTIFICATION_ID = 4101
        private const val NOTIFICATION_DONE_ID = 4102

        const val ACTION_START_EXPORT = "com.example.export.ACTION_START_EXPORT"
        const val ACTION_CANCEL_EXPORT = "com.example.export.ACTION_CANCEL_EXPORT"
        const val EXTRA_JOB_ID = "extra_job_id"

        fun startExport(
            context: Context,
            items: List<BatchQueueItem>,
            bitrate: ExportBitrate,
            frameRate: ExportFrameRate,
            exportSrt: Boolean = false,
            stripExportMetadata: Boolean = true
        ) {
            val jobId = "job_${System.currentTimeMillis()}"
            ExportStateHolder.registerJob(
                ExportStateHolder.ExportJobRequest(
                    jobId = jobId,
                    items = items,
                    bitrate = bitrate,
                    frameRate = frameRate,
                    exportSrt = exportSrt,
                    stripExportMetadata = stripExportMetadata
                )
            )
            val intent = Intent(context, ExportForegroundService::class.java).apply {
                action = ACTION_START_EXPORT
                putExtra(EXTRA_JOB_ID, jobId)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun cancelExport(context: Context) {
            val intent = Intent(context, ExportForegroundService::class.java).apply {
                action = ACTION_CANCEL_EXPORT
            }
            context.startService(intent)
        }
    }
}
