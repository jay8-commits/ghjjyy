package com.example.export

import com.example.model.BatchExportStatus
import com.example.model.BatchQueueItem
import com.example.model.ExportBitrate
import com.example.model.ExportFrameRate
import com.example.model.RhymeProject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class ExportUiState(
    val isExporting: Boolean = false,
    val currentTitle: String = "",
    val currentProgress: Int = 0,
    val currentItemIndex: Int = 0,
    val totalItems: Int = 0,
    val lastCompletedUri: String? = null,
    val lastCompletedName: String? = null,
    val lastError: String? = null,
    val diagnosticLog: List<String> = emptyList()
)

object ExportStateHolder {

    private val _exportState = MutableStateFlow(ExportUiState())
    val exportState: StateFlow<ExportUiState> = _exportState.asStateFlow()

    private val _batchQueue = MutableStateFlow<List<BatchQueueItem>>(emptyList())
    val batchQueue: StateFlow<List<BatchQueueItem>> = _batchQueue.asStateFlow()

    private val pendingJobs = ConcurrentHashMap<String, ExportJobRequest>()

    data class ExportJobRequest(
        val jobId: String,
        val items: List<BatchQueueItem>,
        val bitrate: ExportBitrate,
        val frameRate: ExportFrameRate,
        val exportSrt: Boolean = false,
        val stripExportMetadata: Boolean = true
    )

    fun setQueue(projects: List<RhymeProject>) {
        _batchQueue.value = projects.map { BatchQueueItem(project = it) }
    }

    fun addToQueue(project: RhymeProject) {
        _batchQueue.update { it + BatchQueueItem(project = project) }
    }

    fun removeFromQueue(itemId: String) {
        _batchQueue.update { list -> list.filterNot { it.id == itemId } }
    }

    fun clearCompletedFromQueue() {
        _batchQueue.update { list ->
            list.filter { it.status == BatchExportStatus.PENDING || it.status == BatchExportStatus.EXPORTING }
        }
    }

    fun updateQueueProject(projectId: String, updated: RhymeProject) {
        _batchQueue.update { list ->
            list.map { item ->
                if (item.project.id == projectId) item.copy(project = updated) else item
            }
        }
    }

    fun registerJob(request: ExportJobRequest) {
        pendingJobs[request.jobId] = request
    }

    fun consumeJob(jobId: String): ExportJobRequest? = pendingJobs.remove(jobId)

    fun appendLog(message: String) {
        val stamp = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val line = "[$stamp] $message"
        _exportState.update { state ->
            state.copy(diagnosticLog = (state.diagnosticLog + line).takeLast(120))
        }
    }

    fun clearLog() {
        _exportState.update { it.copy(diagnosticLog = emptyList()) }
    }

    fun markExportStarted(totalItems: Int) {
        _exportState.update {
            it.copy(
                isExporting = true,
                currentProgress = 0,
                currentItemIndex = 1,
                totalItems = totalItems,
                lastError = null
            )
        }
    }

    fun updateItemProgress(itemId: String, index1Based: Int, total: Int, title: String, progress: Int) {
        _exportState.update {
            it.copy(
                isExporting = true,
                currentTitle = title,
                currentProgress = progress.coerceIn(0, 100),
                currentItemIndex = index1Based,
                totalItems = total
            )
        }
        _batchQueue.update { list ->
            list.map {
                if (it.id == itemId) it.copy(status = BatchExportStatus.EXPORTING, progress = progress.coerceIn(0, 100))
                else it
            }
        }
    }

    fun markItemCompleted(itemId: String, outputUri: String, displayName: String) {
        _exportState.update {
            it.copy(
                lastCompletedUri = outputUri,
                lastCompletedName = displayName,
                lastError = null
            )
        }
        _batchQueue.update { list ->
            list.map {
                if (it.id == itemId) {
                    it.copy(
                        status = BatchExportStatus.COMPLETED,
                        progress = 100,
                        outputUri = outputUri,
                        outputDisplayName = displayName,
                        errorMessage = null
                    )
                } else it
            }
        }
    }

    fun markItemFailed(itemId: String, error: String) {
        _exportState.update {
            it.copy(lastError = error)
        }
        _batchQueue.update { list ->
            list.map {
                if (it.id == itemId) {
                    it.copy(
                        status = BatchExportStatus.FAILED,
                        errorMessage = error
                    )
                } else it
            }
        }
    }

    fun markItemCancelled(itemId: String) {
        _batchQueue.update { list ->
            list.map {
                if (it.id == itemId) it.copy(status = BatchExportStatus.CANCELLED) else it
            }
        }
    }

    fun markAllFinished() {
        _exportState.update { it.copy(isExporting = false) }
    }
}
