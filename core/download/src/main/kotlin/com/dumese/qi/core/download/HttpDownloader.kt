package com.dumese.qi.core.download

import android.net.Uri
import android.os.ParcelFileDescriptor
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
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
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

private class ResourceChangedException(message: String) : IOException(message)

private class HttpStatusException(val code: Int, message: String) : IOException(message)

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
        val oldChunks = downloadDao.getChunks(taskId).map { it.toDomain() }

        var resuming = false
        var probeForFresh: ProbeResult? = null
        var activeProbe: ProbeResult?
        if (entity.destUri != null && entity.supportsRange && oldChunks.isNotEmpty()) {
            val candidateProbe = probe(entity.url, headers)
            probeForFresh = candidateProbe
            resuming = canResume(entity, oldChunks, candidateProbe)
        }

        val uri: Uri
        val chunks: List<DownloadChunk>
        if (!resuming) {
            val probe = probeForFresh ?: probe(entity.url, headers)
            activeProbe = probe
            val resolvedMime = probe.mimeType
                .takeIf { it.isNotBlank() && !it.equals("application/octet-stream", ignoreCase = true) }
                ?: entity.mime.ifBlank { probe.mimeType }
            val resolvedName = DownloadFileNameResolver.resolve(
                explicitName = entity.fileName,
                contentDisposition = probe.contentDisposition,
                url = entity.url,
                mimeType = resolvedMime,
            )
            entity.destUri?.let { oldUri ->
                mediaStoreSink.deleteFile(Uri.parse(oldUri))
            }
            uri = mediaStoreSink.createPendingFile(resolvedName, resolvedMime)
            val supportsRange = probe.supportsRange && probe.totalBytes > 0L
            chunks = if (supportsRange) {
                ChunkPlanner.planChunks(taskId, probe.totalBytes, entity.threadCount)
            } else {
                listOf(DownloadChunk(taskId = taskId, index = 0, start = 0L, end = -1L))
            }

            entity = entity.copy(
                fileName = resolvedName,
                mime = resolvedMime,
                totalBytes = probe.totalBytes,
                downloadedBytes = 0L,
                etag = probe.etag,
                lastModified = probe.lastModified,
                supportsRange = supportsRange,
                destUri = uri.toString(),
                status = "Running",
                error = null,
                completedAt = null,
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
                        downloaded = 0L,
                    )
                },
            )
        } else {
            activeProbe = probeForFresh
            uri = Uri.parse(entity.destUri)
            chunks = oldChunks
            entity = entity.copy(status = "Running", error = null, completedAt = null)
            downloadDao.updateTask(entity)
        }

        val initialDownloaded = chunks.sumOf { it.downloaded }
        val totalDownloaded = AtomicLong(initialDownloaded)
        val totalBytes = entity.totalBytes
        val ifRangeToken = strongEtag(activeProbe?.etag)
            ?: activeProbe?.lastModified?.takeIf { it.isNotBlank() }
        val speedTracker = SpeedTracker()
        val lastPersistAt = AtomicLong(0L)

        onProgress(initialDownloaded, totalBytes, 0L)

        var restartRequired = false
        var failedError: Throwable? = null
        try {
            val pfd = mediaStoreSink.openWritePfd(uri)
            ParcelFileDescriptor.AutoCloseOutputStream(pfd).use { output ->
                val fileChannel = output.channel
                if (resuming) {
                    if (fileChannel.size() > totalBytes) {
                        fileChannel.truncate(totalBytes)
                    }
                } else {
                    fileChannel.truncate(0L)
                }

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
                    if (totalDownloaded.get() != totalBytes) {
                        throw IOException(
                            "Download incomplete: received ${totalDownloaded.get()} of $totalBytes bytes",
                        )
                    }
                    if (fileChannel.size() != totalBytes) {
                        throw IOException(
                            "Downloaded file size ${fileChannel.size()} does not match expected $totalBytes",
                        )
                    }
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
                }
                fileChannel.force(false)
            }
        } catch (ce: CancellationException) {
            persistDownloaded(taskId, totalDownloaded.get())
            throw ce
        } catch (rce: ResourceChangedException) {
            persistDownloaded(taskId, totalDownloaded.get())
            restartRequired = true
        } catch (t: Throwable) {
            failedError = t
        }

        if (failedError != null) {
            val currentDownloaded = totalDownloaded.get()
            if (!entity.supportsRange || currentDownloaded == 0L) {
                cleanupPendingFile(entity, uri)
            } else {
                persistDownloaded(taskId, currentDownloaded)
            }
            throw failedError
        }

        if (restartRequired) {
            downloadDao.deleteChunks(taskId)
            if (!allowRestart) {
                cleanupPendingFile(entity, uri)
                throw ResourceChangedException("Remote resource changed during download")
            }
            // 重试前先删除旧 pending 文件，避免递归 probe 失败时遗留孤儿文件。
            mediaStoreSink.deleteFile(uri)
            downloadDao.updateTask(
                entity.copy(
                    destUri = null,
                    downloadedBytes = 0L,
                    totalBytes = 0L,
                    supportsRange = false,
                    etag = null,
                    lastModified = null,
                    status = "Running",
                    error = null,
                ),
            )
            downloadInternal(taskId, allowRestart = false, onProgress = onProgress)
            return@withContext
        }

        val finalBytes = totalDownloaded.get()
        if (totalBytes > 0L && finalBytes != totalBytes) {
            if (!entity.supportsRange || finalBytes == 0L) {
                cleanupPendingFile(entity, uri)
            }
            throw IOException("Download incomplete: received $finalBytes of $totalBytes bytes")
        }
        mediaStoreSink.markCompleted(uri)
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
    ) = coroutineScope {
        chunks.forEach { chunk ->
            launch(ioDispatcher) {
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
        }
    }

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
    ) {
        val chunkLength = chunk.end - chunk.start + 1L
        var downloaded = chunk.downloaded
        if (downloaded >= chunkLength) return

        var attempt = 0
        while (true) {
            try {
                val rangeStart = chunk.start + downloaded
                val expectedLength = chunk.end - rangeStart + 1L
                val reqBuilder = Request.Builder().url(url)
                applyHeaders(reqBuilder, headers)
                reqBuilder.header("Range", "bytes=$rangeStart-${chunk.end}")
                reqBuilder.header("Accept-Encoding", "identity")
                if (!ifRangeToken.isNullOrBlank()) {
                    reqBuilder.header("If-Range", ifRangeToken)
                }

                okHttpClient.newCall(reqBuilder.build()).execute().use { response ->
                    when (response.code) {
                        200 -> throw ResourceChangedException(
                            "Server ignored Range request for bytes=$rangeStart-${chunk.end}",
                        )
                        416 -> throw ResourceChangedException("Requested range is no longer satisfiable")
                        206 -> Unit
                        else -> {
                            if (!response.isSuccessful) {
                                throw HttpStatusException(response.code, "HTTP ${response.code}")
                            }
                            throw IOException("Unexpected HTTP ${response.code} for range request")
                        }
                    }
                    ChunkPlanner.validatePartialContent(
                        statusCode = response.code,
                        header = response.header("Content-Range"),
                        expectedStart = rangeStart,
                        expectedEnd = chunk.end,
                        expectedTotal = totalBytes,
                    )
                    val body = response.body
                    val contentLength = body.contentLength()
                    if (contentLength >= 0L && contentLength != expectedLength) {
                        throw IOException(
                            "Content-Length $contentLength does not match expected range length $expectedLength",
                        )
                    }

                    val input = body.byteStream()
                    val buffer = ByteArray(BUFFER_SIZE)
                    var remaining = expectedLength
                    var writePos = rangeStart
                    while (remaining > 0L) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                        if (read == -1) break
                        if (read == 0) continue
                        val byteBuf = ByteBuffer.wrap(buffer, 0, read)
                        while (byteBuf.hasRemaining()) {
                            writePos += fileChannel.write(byteBuf, writePos)
                        }
                        downloaded += read
                        remaining -= read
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
                    if (remaining != 0L) {
                        throw IOException(
                            "Short range response: missing $remaining bytes for chunk ${chunk.index}",
                        )
                    }
                    if (input.read() != -1) {
                        throw IOException("Range response exceeded requested $expectedLength bytes")
                    }
                    downloadDao.updateChunkProgress(taskId, chunk.index, downloaded)
                    downloadDao.updateDownloadedBytes(taskId, totalDownloaded.get())
                }
                return
            } catch (ce: CancellationException) {
                downloadDao.updateChunkProgress(taskId, chunk.index, downloaded)
                downloadDao.updateDownloadedBytes(taskId, totalDownloaded.get())
                throw ce
            } catch (rce: ResourceChangedException) {
                downloadDao.updateChunkProgress(taskId, chunk.index, downloaded)
                downloadDao.updateDownloadedBytes(taskId, totalDownloaded.get())
                throw rce
            } catch (e: Exception) {
                downloadDao.updateChunkProgress(taskId, chunk.index, downloaded)
                downloadDao.updateDownloadedBytes(taskId, totalDownloaded.get())
                attempt++
                val retryableStatus = e !is HttpStatusException ||
                    e.code == 408 || e.code == 429 || e.code >= 500
                if (attempt > MAX_RETRIES || !retryableStatus) {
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
        applyHeaders(reqBuilder, headers)
        reqBuilder.header("Accept-Encoding", "identity")
        okHttpClient.newCall(reqBuilder.build()).execute().use { response ->
            if (response.code != 200) {
                throw HttpStatusException(response.code, "HTTP ${response.code}")
            }
            val responseEtag = strongEtag(response.header("ETag"))
            val expectedEtag = strongEtag(entity.etag)
            if (expectedEtag != null && responseEtag != null && expectedEtag != responseEtag) {
                throw ResourceChangedException("ETag changed between probe and download")
            }
            val responseModified = response.header("Last-Modified")
            if (expectedEtag == null && !entity.lastModified.isNullOrBlank() &&
                !responseModified.isNullOrBlank() && entity.lastModified != responseModified
            ) {
                throw ResourceChangedException("Last-Modified changed between probe and download")
            }

            val body = response.body
            val declaredLength = body.contentLength()
            if (entity.totalBytes > 0L && declaredLength >= 0L && entity.totalBytes != declaredLength) {
                throw ResourceChangedException(
                    "Content length changed from ${entity.totalBytes} to $declaredLength",
                )
            }

            fileChannel.truncate(0L)
            val input = body.byteStream()
            val buffer = ByteArray(BUFFER_SIZE)
            var writePos = 0L
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = input.read(buffer)
                if (read == -1) break
                if (read == 0) continue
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
            if (declaredLength >= 0L && writePos != declaredLength) {
                throw IOException("Short response: expected $declaredLength bytes, received $writePos")
            }
            if (entity.totalBytes > 0L && writePos != entity.totalBytes) {
                if (declaredLength < 0L) {
                    throw ResourceChangedException(
                        "Content length changed from ${entity.totalBytes} to $writePos",
                    )
                }
                throw IOException("Received $writePos bytes, expected ${entity.totalBytes}")
            }
            downloadDao.updateDownloadedBytes(entity.id, writePos)
        }
    }

    private fun probe(url: String, headers: Map<String, String>): ProbeResult {
        val reqBuilder = Request.Builder().url(url)
        applyHeaders(reqBuilder, headers)
        reqBuilder.header("Range", "bytes=0-0")
        reqBuilder.header("Accept-Encoding", "identity")

        return okHttpClient.newCall(reqBuilder.build()).execute().use { response ->
            when (response.code) {
                206 -> {
                    val range = ChunkPlanner.validatePartialContent(
                        statusCode = response.code,
                        header = response.header("Content-Range"),
                        expectedStart = 0L,
                        expectedEnd = 0L,
                    )
                    ProbeResult(
                        totalBytes = range.total ?: -1L,
                        supportsRange = range.total != null && range.total > 0L,
                        etag = response.header("ETag"),
                        lastModified = response.header("Last-Modified"),
                        mimeType = response.header("Content-Type").orEmpty().substringBefore(';').trim(),
                        contentDisposition = response.header("Content-Disposition"),
                    )
                }
                200 -> {
                    val total = response.header("Content-Length")?.toLongOrNull() ?: -1L
                    ProbeResult(
                        totalBytes = total,
                        supportsRange = false,
                        etag = response.header("ETag"),
                        lastModified = response.header("Last-Modified"),
                        mimeType = response.header("Content-Type").orEmpty().substringBefore(';').trim(),
                        contentDisposition = response.header("Content-Disposition"),
                    )
                }
                else -> throw HttpStatusException(response.code, "Probe failed: HTTP ${response.code}")
            }
        }
    }

    private fun canResume(
        entity: DownloadTaskEntity,
        chunks: List<DownloadChunk>,
        probe: ProbeResult,
    ): Boolean {
        if (!probe.supportsRange || probe.totalBytes <= 0L) return false
        if (entity.totalBytes != probe.totalBytes) return false
        if (!ChunkPlanner.chunksCoverTotal(chunks, entity.totalBytes)) return false
        val storedStrongEtag = strongEtag(entity.etag)
        val currentStrongEtag = strongEtag(probe.etag)
        if (storedStrongEtag != null || currentStrongEtag != null) {
            return storedStrongEtag != null && storedStrongEtag == currentStrongEtag
        }
        val storedModified = entity.lastModified?.takeIf { it.isNotBlank() } ?: return false
        val currentModified = probe.lastModified?.takeIf { it.isNotBlank() } ?: return false
        return storedModified == currentModified
    }

    private fun strongEtag(value: String?): String? = value?.trim()
        ?.takeIf { it.isNotEmpty() && !it.startsWith("W/", ignoreCase = true) }

    private suspend fun persistDownloaded(taskId: Long, downloaded: Long) {
        downloadDao.updateDownloadedBytes(taskId, downloaded)
    }

    private suspend fun cleanupPendingFile(entity: DownloadTaskEntity, uri: Uri) {
        mediaStoreSink.deleteFile(uri)
        downloadDao.updateTask(
            entity.copy(
                destUri = null,
                downloadedBytes = 0L,
            ),
        )
    }

    private fun applyHeaders(builder: Request.Builder, headers: Map<String, String>) {
        headers.forEach { (key, value) ->
            if (value.isNotBlank() && !key.equals("Range", ignoreCase = true) &&
                !key.equals("If-Range", ignoreCase = true) &&
                !key.equals("Accept-Encoding", ignoreCase = true)
            ) {
                builder.header(key, value)
            }
        }
    }

    private fun decodeHeaders(headersJson: String): Map<String, String> = runCatching {
        json.decodeFromString<Map<String, String>>(headersJson)
    }.getOrDefault(emptyMap())

    private fun DownloadChunkEntity.toDomain() = DownloadChunk(
        taskId = taskId,
        index = chunkIndex,
        start = startByte,
        end = endByte,
        downloaded = downloaded,
    )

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
