package com.dumese.qi.core.download

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.datastore.core.DataStore
import com.dumese.qi.core.common.dispatcher.IoDispatcher
import com.dumese.qi.core.database.dao.DownloadDao
import com.dumese.qi.core.database.entity.DownloadTaskEntity
import com.dumese.qi.core.model.DownloadStatus
import com.dumese.qi.core.model.DownloadTask
import com.dumese.qi.core.model.DownloadType
import com.dumese.qi.core.model.NewDownloadRequest
import com.dumese.qi.core.model.UserSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

interface DownloadManager {
    val tasks: StateFlow<List<DownloadTask>>
    suspend fun enqueue(request: NewDownloadRequest): Long
    fun pause(taskId: Long)
    fun resume(taskId: Long)
    fun cancel(taskId: Long)
    fun retry(taskId: Long)
    fun delete(taskId: Long, deleteFile: Boolean)
    fun deleteMany(taskIds: List<Long>, deleteFiles: Boolean)
    fun clearCompleted(sinceTimestamp: Long = 0L)
    fun pauseAllActive()
    fun clearIncognitoRecords()
}

private data class LiveProgress(
    val downloadedBytes: Long,
    val totalBytes: Long,
    val speedBytesPerSec: Long,
)

@Singleton
class DefaultDownloadManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val downloadDao: DownloadDao,
    private val httpDownloader: HttpDownloader,
    private val hlsDownloader: HlsDownloader,
    private val mediaStoreSink: MediaStoreSink,
    private val userSettingsDataStore: DataStore<UserSettings>,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : DownloadManager {

    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val json = Json { ignoreUnknownKeys = true }
    private val scheduleMutex = Mutex()
    private val activeJobs = mutableMapOf<Long, Job>()
    private val liveProgress = MutableStateFlow<Map<Long, LiveProgress>>(emptyMap())

    @Volatile
    private var maxConcurrentDownloads = 3

    override val tasks: StateFlow<List<DownloadTask>> = combine(
        downloadDao.observeAllTasks(),
        liveProgress,
    ) { entities, progressMap ->
        entities.map { entity ->
            val live = progressMap[entity.id]
            entity.toDomain(
                liveDownloaded = live?.downloadedBytes,
                liveTotal = live?.totalBytes,
                liveSpeed = if (entity.status == "Running") live?.speedBytesPerSec ?: 0L else 0L,
            )
        }
    }.stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList(),
    )

    init {
        scope.launch {
            userSettingsDataStore.data.collect { settings ->
                maxConcurrentDownloads = settings.maxConcurrentDownloads.coerceIn(1, 8)
                scheduleNext()
            }
        }
        scope.launch {
            downloadDao.resetRunningToQueued()
            scheduleNext()
        }
    }

    override suspend fun enqueue(request: NewDownloadRequest): Long {
        val fileName = if (request.suggestedFileName.isNotBlank()) {
            DownloadFileNameResolver.sanitize(request.suggestedFileName)
        } else {
            ""
        }
        val type = if (request.url.substringBefore('?').endsWith(".m3u8", ignoreCase = true) ||
            request.mimeType.contains("mpegurl", ignoreCase = true)
        ) {
            DownloadType.HLS
        } else {
            DownloadType.HTTP
        }
        val id = downloadDao.insertTask(
            DownloadTaskEntity(
                type = type.name,
                url = request.url,
                fileName = fileName,
                mime = request.mimeType,
                totalBytes = request.contentLength,
                downloadedBytes = 0L,
                status = DownloadStatus.Queued.name,
                threadCount = request.threadCount.coerceIn(1, 16),
                headersJson = json.encodeToString(request.headers),
                isIncognito = request.isIncognito,
                createdAt = System.currentTimeMillis(),
            ),
        )
        scheduleNext()
        return id
    }

    override fun pause(taskId: Long) {
        scope.launch {
            scheduleMutex.withLock {
                activeJobs.remove(taskId)?.cancel()
            }
            liveProgress.update { it - taskId }
            downloadDao.updateStatus(taskId, DownloadStatus.Paused.name)
            scheduleNext()
        }
    }

    override fun resume(taskId: Long) {
        scope.launch {
            downloadDao.updateStatus(taskId, DownloadStatus.Queued.name, error = null)
            scheduleNext()
        }
    }

    override fun cancel(taskId: Long) {
        scope.launch {
            scheduleMutex.withLock {
                activeJobs.remove(taskId)?.cancel()
            }
            liveProgress.update { it - taskId }
            val entity = downloadDao.getTask(taskId)
            entity?.destUri?.let { mediaStoreSink.deleteFile(Uri.parse(it)) }
            java.io.File(context.cacheDir, "hls/$taskId").deleteRecursively()
            downloadDao.deleteChunks(taskId)
            downloadDao.updateStatus(taskId, DownloadStatus.Cancelled.name)
            scheduleNext()
        }
    }

    override fun retry(taskId: Long) {
        scope.launch {
            downloadDao.updateStatus(taskId, DownloadStatus.Queued.name, error = null)
            scheduleNext()
        }
    }

    override fun delete(taskId: Long, deleteFile: Boolean) {
        scope.launch {
            scheduleMutex.withLock {
                activeJobs.remove(taskId)?.cancel()
            }
            liveProgress.update { it - taskId }
            val entity = downloadDao.getTask(taskId)
            if (deleteFile) {
                entity?.destUri?.let { mediaStoreSink.deleteFile(Uri.parse(it)) }
            }
            java.io.File(context.cacheDir, "hls/$taskId").deleteRecursively()
            downloadDao.deleteChunks(taskId)
            downloadDao.deleteTask(taskId)
            scheduleNext()
        }
    }

    override fun deleteMany(taskIds: List<Long>, deleteFiles: Boolean) {
        if (taskIds.isEmpty()) return
        scope.launch {
            taskIds.forEach { taskId ->
                scheduleMutex.withLock {
                    activeJobs.remove(taskId)?.cancel()
                }
                liveProgress.update { it - taskId }
                val entity = downloadDao.getTask(taskId)
                if (deleteFiles) {
                    entity?.destUri?.let { mediaStoreSink.deleteFile(Uri.parse(it)) }
                }
                java.io.File(context.cacheDir, "hls/$taskId").deleteRecursively()
                downloadDao.deleteChunks(taskId)
                downloadDao.deleteTask(taskId)
            }
            scheduleNext()
        }
    }

    override fun clearCompleted(sinceTimestamp: Long) {
        scope.launch {
            tasks.value
                .filter { !it.isActive && it.createdAt >= sinceTimestamp }
                .forEach { task ->
                    downloadDao.deleteChunks(task.id)
                    downloadDao.deleteTask(task.id)
                }
        }
    }

    override fun pauseAllActive() {
        scope.launch {
            val runningIds = scheduleMutex.withLock {
                val ids = activeJobs.keys.toList()
                activeJobs.values.forEach { it.cancel() }
                activeJobs.clear()
                ids
            }
            runningIds.forEach { id ->
                downloadDao.updateStatus(id, DownloadStatus.Paused.name)
            }
            liveProgress.value = emptyMap()
        }
    }

    override fun clearIncognitoRecords() {
        scope.launch {
            tasks.value.filter { it.isIncognito && !it.isActive }.forEach { task ->
                downloadDao.deleteChunks(task.id)
                downloadDao.deleteTask(task.id)
            }
        }
    }

    private suspend fun scheduleNext() {
        scheduleMutex.withLock {
            val available = maxConcurrentDownloads - activeJobs.size
            if (available > 0) {
                val queued = downloadDao.getQueuedTasks()
                    .filter { it.id !in activeJobs }
                    .take(available)
                queued.forEach { task ->
                    startTaskLocked(task.id)
                }
            }
            if (activeJobs.isNotEmpty()) {
                startForegroundService()
            }
        }
    }

    private fun startTaskLocked(taskId: Long) {
        val job = scope.launch {
            try {
                val task = downloadDao.getTask(taskId) ?: return@launch
                val onProgress: (Long, Long, Long) -> Unit = { downloaded, total, speed ->
                    liveProgress.update { map ->
                        map + (taskId to LiveProgress(downloaded, total, speed))
                    }
                }
                if (task.type == DownloadType.HLS.name) {
                    hlsDownloader.download(taskId, onProgress)
                } else {
                    httpDownloader.download(taskId, onProgress)
                }
            } catch (_: CancellationException) {
                // Handled by pause/cancel callers
            } catch (e: Exception) {
                downloadDao.updateStatus(
                    id = taskId,
                    status = DownloadStatus.Failed.name,
                    error = e.message ?: "Download failed",
                )
            } finally {
                liveProgress.update { it - taskId }
                scheduleMutex.withLock {
                    activeJobs.remove(taskId)
                }
                scheduleNext()
            }
        }
        activeJobs[taskId] = job
    }

    private fun startForegroundService() {
        runCatching {
            val intent = Intent(context, DownloadService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }
    }
}

private fun DownloadTaskEntity.toDomain(
    liveDownloaded: Long?,
    liveTotal: Long?,
    liveSpeed: Long,
) = DownloadTask(
    id = id,
    type = runCatching { DownloadType.valueOf(type) }.getOrDefault(DownloadType.HTTP),
    url = url,
    fileName = fileName.ifBlank { url.substringBefore('?').substringAfterLast('/').ifBlank { "download" } },
    mime = mime,
    totalBytes = liveTotal ?: totalBytes,
    downloadedBytes = liveDownloaded ?: downloadedBytes,
    status = runCatching { DownloadStatus.valueOf(status) }.getOrDefault(DownloadStatus.Queued),
    threadCount = threadCount,
    supportsRange = supportsRange,
    destUri = destUri,
    isIncognito = isIncognito,
    error = error,
    speedBytesPerSec = liveSpeed,
    createdAt = createdAt,
    completedAt = completedAt,
)
