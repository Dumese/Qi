package com.dumese.qi.core.download

import android.net.Uri
import com.dumese.qi.core.common.dispatcher.IoDispatcher
import com.dumese.qi.core.database.dao.DownloadDao
import com.dumese.qi.core.database.entity.DownloadChunkEntity
import com.dumese.qi.core.database.entity.DownloadTaskEntity
import com.dumese.qi.core.model.DownloadChunk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

data class ProbeResult(
    val totalBytes: Long,
    val supportsRange: Boolean,
    val etag: String?,
    val lastModified: String?,
    val mimeType: String,
    val contentDisposition: String?,
)

@Singleton
class HttpDownloader @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val downloadDao: DownloadDao,
    private val mediaStoreSink: MediaStoreSink,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun download(
        taskId: Long,
        onProgress: (downloadedBytes: Long, totalBytes: Long, speedBytesPerSec: Long) -> Unit,
    ): Unit = downloadInternal(taskId, allowRestart = true, onProgress = onProgress)

    private suspend fun downloadInternal(
        taskId: Long,
        allowRestart: Boolean,
        onProgress: (downloadedBytes: Long, totalBytes: Long, speedBytesPerSec: Long) -> Unit,
    ): Unit = withContext(ioDispatcher) {
        var entity = downloadDao.getTask(taskId) ?: return@withContext
        val headers = decodeHeaders(entity.headersJson)

        val existingChunks = downloadDao.getChunks(taskId)
        val isResuming = entity.destUri != null && entity.supportsRange && existingChunks.isNotEmpty()

        val uri: Uri
        val chunks: List<DownloadChunk>

        if (!isResuming) {
            val probe = probe(entity.url, headers)
            val resolvedMime = probe.mimeType
                .takeIf { it.isNotBlank() && !it.equals("application/octet-stream", ignoreCase = true) }
                ?: entity.mime.ifBlank { probe.mimeType }
            val resolvedName = DownloadFileNameResolver.resolve(
                explicitName = entity.fileName,
                contentDisposition = probe.contentDisposition,
                url = entity.url,
                mimeType = resolvedMime,
            )
            uri = entity.destUri?.let { Uri.parse(it) }
                ?: mediaStoreSink.createPendingFile(resolvedName, resolvedMime)

            chunks = if (probe.supportsRange && probe.totalBytes > 0L) {
                ChunkPlanner.planChunks(taskId, probe.totalBytes, entity.threadCount)
            } else {
                listOf(DownloadChunk(taskId = taskId, index = 0, start = 0L, end = -1L, downloaded = 0L))
            }

            entity = entity.copy(
                fileName = resolvedName,
                mime = resolvedMime,
                totalBytes = probe.totalBytes,
                downloadedBytes = 0L,
                etag = probe.etag,
                lastModified = probe.lastModified,
                supportsRange = probe.supportsRange && probe.totalBytes > 0L,
                destUri = uri.toString(),
                status = "Running",
                error = null,
            )
            downloadDao.updateTask(entity)
            downloadDao.replaceChunks(
                taskId,
                chunks.map {
                    DownloadChunkEntity(
                        taskId = it.taskId,
                        chunkIndex = it.index,
                        startByte = it.start,
                        endByte = it.end,
                        downloaded = it.downloaded,
                    )
                },
            )
        } else {
            uri = Uri.parse(entity.destUri)
            chunks = existingChunks.map {
                DownloadChunk(
                    taskId = it.taskId,
                    index = it.chunkIndex,
                    start = it.startByte,
                    end = it.endByte,
                    downloaded = it.downloaded,
                )
            }
            entity = entity.copy(status = "Running", error = null)
            downloadDao.updateTask(entity)
        }

        val initialDownloaded = chunks.sumOf { it.downloaded }
        val totalDownloaded = AtomicLong(initialDownloaded)
        val totalBytes = entity.totalBytes
        val ifRangeToken = entity.etag?.takeIf { it.isNotBlank() } ?: entity.lastModified
        val speedTracker = SpeedTracker()
        val lastPersistAt = AtomicLong(0L)

        onProgress(initialDownloaded, totalBytes, 0L)

        val pfd = mediaStoreSink.openWritePfd(uri)
        pfd.use { descriptor ->
            val channel = java.io.FileOutputStream(descriptor.fileDescriptor).channel
            channel.use { fileChannel ->
                val restartRequired = try {
                    if (entity.supportsRange) {
                        downloadChunksConcurrently(
                            entity = entity,
                            chunks = chunks,
                            headers = headers,
                            ifRangeToken = ifRangeToken,
                            fileChannel = fileChannel,
                            totalDownloaded = totalDownloaded,
                            speedTracker = speedTracker,
                            lastPersistAt = lastPersistAt,
                            onProgress = onProgress,
                        )
                    } else {
                        downloadSequentially(
                            entity = entity,
                            headers = headers,
                            fileChannel = fileChannel,
                            totalDownloaded = totalDownloaded,
                            speedTracker = speedTracker,
                            lastPersistAt = lastPersistAt,
                            onProgress = onProgress,
                        )
                        false
                    }
                } catch (ce: CancellationException) {
                    downloadDao.updateDownloadedBytes(taskId, totalDownloaded.get())
                    throw ce
                }

                if (restartRequired && allowRestart) {
                    // Server resource changed (returned 200 instead of 206): truncate & restart cleanly
                    runCatching { fileChannel.truncate(0L) }
                    downloadDao.deleteChunks(taskId)
                    downloadDao.updateTask(
                        entity.copy(
                            downloadedBytes = 0L,
                            supportsRange = false,
                            etag = null,
                            lastModified = null,
                        ),
                    )
                    downloadInternal(taskId, allowRestart = false, onProgress = onProgress)
                    return@withContext
                }
            }
        }

        mediaStoreSink.markCompleted(uri)
        val finalBytes = totalDownloaded.get()
        downloadDao.updateTask(
            entity.copy(
                downloadedBytes = finalBytes,
                totalBytes = if (totalBytes > 0L) totalBytes else finalBytes,
                status = "Completed",
                error = null,
                completedAt = System.currentTimeMillis(),
            ),
        )
        onProgress(finalBytes, if (totalBytes > 0L) totalBytes else finalBytes, 0L)
    }

    private suspend fun downloadChunksConcurrently(
        entity: DownloadTaskEntity,
        chunks: List<DownloadChunk>,
        headers: Map<String, String>,
        ifRangeToken: String?,
        fileChannel: FileChannel,
        totalDownloaded: AtomicLong,
        speedTracker: SpeedTracker,
        lastPersistAt: AtomicLong,
        onProgress: (Long, Long, Long) -> Unit,
    ): Boolean = coroutineScope {
        val results = chunks.map { chunk ->
            async(ioDispatcher) {
                downloadSingleChunkWithRetry(
                    taskId = entity.id,
                    url = entity.url,
                    totalBytes = entity.totalBytes,
                    chunk = chunk,
                    headers = headers,
                    ifRangeToken = ifRangeToken,
                    fileChannel = fileChannel,
                    totalDownloaded = totalDownloaded,
                    speedTracker = speedTracker,
                    lastPersistAt = lastPersistAt,
                    onProgress = onProgress,
                )
            }
        }.awaitAll()
        results.any { it }
    }

    /** Returns true if server ignored Range (200 OK) and full restart is required. */
    private suspend fun downloadSingleChunkWithRetry(
        taskId: Long,
        url: String,
        totalBytes: Long,
        chunk: DownloadChunk,
        headers: Map<String, String>,
        ifRangeToken: String?,
        fileChannel: FileChannel,
        totalDownloaded: AtomicLong,
        speedTracker: SpeedTracker,
        lastPersistAt: AtomicLong,
        onProgress: (Long, Long, Long) -> Unit,
    ): Boolean {
        val chunkLength = chunk.end - chunk.start + 1L
        var downloaded = chunk.downloaded
        if (downloaded >= chunkLength) return false

        var attempt = 0
        while (true) {
            try {
                val rangeStart = chunk.start + downloaded
                val reqBuilder = Request.Builder()
                    .url(url)
                    .header("Range", "bytes=$rangeStart-${chunk.end}")
                if (!ifRangeToken.isNullOrBlank()) {
                    reqBuilder.header("If-Range", ifRangeToken)
                }
                headers.forEach { (k, v) -> if (v.isNotBlank()) reqBuilder.header(k, v) }

                okHttpClient.newCall(reqBuilder.build()).execute().use { response ->
                    if (response.code == 200) {
                        return true
                    }
                    if (!response.isSuccessful && response.code != 206) {
                        throw IOException("HTTP ${response.code}")
                    }
                    val body = response.body
                    val input = body.byteStream()
                    val buffer = ByteArray(BUFFER_SIZE)
                    var writePos = rangeStart
                    while (true) {
                        kotlinx.coroutines.currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        val byteBuf = ByteBuffer.wrap(buffer, 0, read)
                        while (byteBuf.hasRemaining()) {
                            writePos += fileChannel.write(byteBuf, writePos)
                        }
                        downloaded += read
                        val overall = totalDownloaded.addAndGet(read.toLong())
                        val speed = speedTracker.record(read.toLong())
                        val now = System.currentTimeMillis()
                        val prev = lastPersistAt.get()
                        if (now - prev >= PERSIST_INTERVAL_MS && lastPersistAt.compareAndSet(prev, now)) {
                            downloadDao.updateChunkProgress(taskId, chunk.index, downloaded)
                            downloadDao.updateDownloadedBytes(taskId, overall)
                            onProgress(overall, totalBytes, speed)
                        }
                    }
                    downloadDao.updateChunkProgress(taskId, chunk.index, downloaded)
                }
                return false
            } catch (ce: CancellationException) {
                downloadDao.updateChunkProgress(taskId, chunk.index, downloaded)
                throw ce
            } catch (e: Exception) {
                attempt++
                if (attempt > MAX_RETRIES) {
                    downloadDao.updateChunkProgress(taskId, chunk.index, downloaded)
                    throw e
                }
                delay(1000L * (1L shl (attempt - 1)))
            }
        }
    }

    private suspend fun downloadSequentially(
        entity: DownloadTaskEntity,
        headers: Map<String, String>,
        fileChannel: FileChannel,
        totalDownloaded: AtomicLong,
        speedTracker: SpeedTracker,
        lastPersistAt: AtomicLong,
        onProgress: (Long, Long, Long) -> Unit,
    ) {
        val reqBuilder = Request.Builder().url(entity.url)
        headers.forEach { (k, v) -> if (v.isNotBlank()) reqBuilder.header(k, v) }
        okHttpClient.newCall(reqBuilder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code}")
            }
            fileChannel.truncate(0L)
            val body = response.body
            val input = body.byteStream()
            val buffer = ByteArray(BUFFER_SIZE)
            var writePos = 0L
            while (true) {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                val read = input.read(buffer)
                if (read == -1) break
                val byteBuf = ByteBuffer.wrap(buffer, 0, read)
                while (byteBuf.hasRemaining()) {
                    writePos += fileChannel.write(byteBuf, writePos)
                }
                val overall = totalDownloaded.addAndGet(read.toLong())
                val speed = speedTracker.record(read.toLong())
                val now = System.currentTimeMillis()
                val prev = lastPersistAt.get()
                if (now - prev >= PERSIST_INTERVAL_MS && lastPersistAt.compareAndSet(prev, now)) {
                    downloadDao.updateDownloadedBytes(entity.id, overall)
                    onProgress(overall, entity.totalBytes, speed)
                }
            }
        }
    }

    private fun probe(url: String, headers: Map<String, String>): ProbeResult {
        val reqBuilder = Request.Builder()
            .url(url)
            .header("Range", "bytes=0-0")
        headers.forEach { (k, v) -> if (v.isNotBlank()) reqBuilder.header(k, v) }

        return okHttpClient.newCall(reqBuilder.build()).execute().use { response ->
            if (!response.isSuccessful && response.code != 206) {
                throw IOException("Probe failed: HTTP ${response.code}")
            }
            val contentRangeTotal = ChunkPlanner.parseContentRangeTotal(response.header("Content-Range"))
            val supportsRange = response.code == 206 && contentRangeTotal != null
            val totalBytes = when {
                supportsRange -> contentRangeTotal
                else -> response.header("Content-Length")?.toLongOrNull() ?: -1L
            }
            ProbeResult(
                totalBytes = totalBytes,
                supportsRange = supportsRange,
                etag = response.header("ETag"),
                lastModified = response.header("Last-Modified"),
                mimeType = response.header("Content-Type").orEmpty().substringBefore(';').trim(),
                contentDisposition = response.header("Content-Disposition"),
            )
        }
    }

    private fun decodeHeaders(headersJson: String): Map<String, String> = runCatching {
        json.decodeFromString<Map<String, String>>(headersJson)
    }.getOrDefault(emptyMap())

    private class SpeedTracker {
        private val windowMs = 3_000L
        private val samples = ArrayDeque<Pair<Long, Long>>()
        private var windowBytes = 0L

        @Synchronized
        fun record(bytes: Long): Long {
            val now = System.currentTimeMillis()
            samples.addLast(now to bytes)
            windowBytes += bytes
            while (samples.isNotEmpty() && now - samples.first().first > windowMs) {
                windowBytes -= samples.removeFirst().second
            }
            val elapsed = if (samples.size <= 1) 1_000L else (now - samples.first().first).coerceAtLeast(250L)
            return windowBytes * 1_000L / elapsed
        }
    }

    companion object {
        private const val BUFFER_SIZE = 32 * 1024
        private const val PERSIST_INTERVAL_MS = 800L
        private const val MAX_RETRIES = 3
    }
}
