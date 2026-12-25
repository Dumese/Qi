package com.dumese.qi.core.download

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import com.dumese.qi.core.common.dispatcher.IoDispatcher
import com.dumese.qi.core.database.dao.DownloadDao
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@Singleton
class HlsDownloader @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val downloadDao: DownloadDao,
    private val mediaStoreSink: MediaStoreSink,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun download(
        taskId: Long,
        onProgress: (downloadedBytes: Long, totalBytes: Long, speedBytesPerSec: Long) -> Unit,
    ): Unit = withContext(ioDispatcher) {
        val entity = downloadDao.getTask(taskId) ?: return@withContext
        val rawHeaders = runCatching {
            json.decodeFromString<Map<String, String>>(entity.headersJson)
        }.getOrDefault(emptyMap())
        val selectedVariantUrl = rawHeaders[HEADER_SELECTED_VARIANT]
        val headers = rawHeaders.filterKeys { it != HEADER_SELECTED_VARIANT }

        val targetPlaylistUrl = if (!selectedVariantUrl.isNullOrBlank()) selectedVariantUrl else entity.url
        val playlistText = fetchText(targetPlaylistUrl, headers)
        val parsed = HlsParser.parse(playlistText, targetPlaylistUrl)
        if (parsed.isProtected) {
            throw IOException("Protected DRM/SAMPLE-AES stream cannot be downloaded")
        }
        if (parsed.isLive) {
            throw IOException("Live HLS streams are not supported for download yet")
        }

        val mediaPlaylist = if (parsed.isMaster) {
            val best = parsed.variants.firstOrNull() ?: throw IOException("No playable HLS variants found")
            val subText = fetchText(best.url, headers)
            HlsParser.parse(subText, best.url)
        } else {
            parsed
        }

        val segments = mediaPlaylist.segments
        if (segments.isEmpty()) throw IOException("No HLS segments found")

        downloadDao.updateStatus(taskId, "Running")

        val tempDir = File(context.cacheDir, "hls/$taskId").apply { mkdirs() }
        val keyCache = ConcurrentHashMap<String, ByteArray>()

        // Resolve running offsets for EXT-X-BYTERANGE segments without explicit @offset
        val resolvedRanges = resolveByteRanges(segments)

        // Resume-aware initial byte & segment counts
        var existingBytes = 0L
        var existingCount = 0
        segments.forEach { seg ->
            val segFile = File(tempDir, "seg_%05d.bin".format(seg.index))
            if (segFile.exists() && segFile.length() > 0L) {
                existingBytes += segFile.length()
                existingCount++
            }
        }

        val downloadedBytes = AtomicLong(existingBytes)
        val completedCount = AtomicInteger(existingCount)
        if (existingCount > 0) {
            val estimatedTotal = (existingBytes.toFloat() * segments.size / existingCount).toLong()
            onProgress(existingBytes, estimatedTotal, 0L)
        }

        val semaphore = Semaphore(entity.threadCount.coerceIn(1, 8))

        val segmentFiles = coroutineScope {
            segments.map { seg ->
                async(ioDispatcher) {
                    semaphore.withPermit {
                        currentCoroutineContext().ensureActive()
                        val segFile = File(tempDir, "seg_%05d.bin".format(seg.index))
                        if (!segFile.exists() || segFile.length() == 0L) {
                            val raw = fetchBytes(seg.url, headers, resolvedRanges[seg.index])
                            val decrypted = if (seg.key?.method == "AES-128" && !seg.key.uri.isNullOrBlank()) {
                                val keyBytes = keyCache.getOrPut(seg.key.uri) {
                                    fetchBytes(seg.key.uri, headers)
                                }
                                decryptAes128Cbc(
                                    data = raw,
                                    key = keyBytes,
                                    iv = HlsParser.sequenceToIvBytes(seg.sequence, seg.key.ivHex),
                                )
                            } else {
                                raw
                            }
                            segFile.writeBytes(decrypted)
                            val overall = downloadedBytes.addAndGet(decrypted.size.toLong())
                            val done = completedCount.incrementAndGet()
                            val estimatedTotal = (overall.toFloat() * segments.size / done).toLong()
                            downloadDao.updateDownloadedBytes(taskId, overall)
                            onProgress(overall, estimatedTotal, 0L)
                        }
                        segFile
                    }
                }
            }.awaitAll()
        }

        // Merge phase: concatenate segments, then losslessly remux to MP4 via Media3 Transformer
        downloadDao.updateStatus(taskId, "Merging")
        val initUrl = segments.firstOrNull()?.initMapUrl
        val mergedRaw = File(tempDir, if (!initUrl.isNullOrBlank()) "merged.fmp4" else "merged.ts")
        FileOutputStream(mergedRaw).use { out ->
            if (!initUrl.isNullOrBlank()) {
                out.write(fetchBytes(initUrl, headers))
            }
            segmentFiles.forEach { segFile ->
                FileInputStream(segFile).use { it.copyTo(out) }
            }
        }

        val remuxedMp4 = File(tempDir, "output.mp4")
        var fallbackReason: String? = null
        val finalFile: File
        val targetExt: String
        val mime: String

        val remuxResult = runCatching { remuxToMp4(mergedRaw, remuxedMp4) }
        if (remuxResult.isSuccess && remuxedMp4.exists() && remuxedMp4.length() > 0L) {
            finalFile = remuxedMp4
            targetExt = ".mp4"
            mime = "video/mp4"
        } else {
            fallbackReason = "Saved as TS (MP4 remux failed: ${remuxResult.exceptionOrNull()?.message ?: "unknown"})"
            finalFile = mergedRaw
            targetExt = ".ts"
            mime = "video/mp2t"
        }

        val baseName = entity.fileName.ifBlank { "video" }
            .removeSuffix(".m3u8")
            .removeSuffix(".M3U8")
            .removeSuffix(".ts")
            .removeSuffix(".mp4")
            .ifBlank { "video" }
        val resolvedName = DownloadFileNameResolver.sanitize("$baseName$targetExt")

        val destUri = mediaStoreSink.createPendingFile(resolvedName, mime)
        mediaStoreSink.openWritePfd(destUri).use { pfd ->
            FileOutputStream(pfd.fileDescriptor).use { out ->
                FileInputStream(finalFile).use { it.copyTo(out) }
            }
        }
        mediaStoreSink.markCompleted(destUri)

        val finalSize = finalFile.length()
        downloadDao.updateTask(
            entity.copy(
                fileName = resolvedName,
                mime = mime,
                destUri = destUri.toString(),
                totalBytes = finalSize,
                downloadedBytes = finalSize,
                status = "Completed",
                error = fallbackReason,
                completedAt = System.currentTimeMillis(),
            ),
        )
        tempDir.deleteRecursively()
        onProgress(finalSize, finalSize, 0L)
    }

    @OptIn(UnstableApi::class)
    private suspend fun remuxToMp4(inputFile: File, outputFile: File): Unit =
        suspendCancellableCoroutine { cont ->
            val handler = Handler(Looper.getMainLooper())
            handler.post {
                val transformer = Transformer.Builder(context)
                    .addListener(
                        object : Transformer.Listener {
                            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                                if (cont.isActive) cont.resume(Unit)
                            }

                            override fun onError(
                                composition: Composition,
                                exportResult: ExportResult,
                                exportException: ExportException,
                            ) {
                                if (cont.isActive) cont.resumeWithException(exportException)
                            }
                        },
                    )
                    .build()
                val mediaItem = MediaItem.fromUri(Uri.fromFile(inputFile))
                transformer.start(mediaItem, outputFile.absolutePath)
                cont.invokeOnCancellation {
                    handler.post { runCatching { transformer.cancel() } }
                }
            }
        }

    private fun resolveByteRanges(segments: List<HlsSegment>): Map<Int, String> {
        val result = mutableMapOf<Int, String>()
        val lastEndByUrl = mutableMapOf<String, Long>()
        segments.forEach { seg ->
            val raw = seg.byteRange?.trim() ?: return@forEach
            val length = raw.substringBefore('@').toLongOrNull() ?: return@forEach
            val offset = if (raw.contains('@')) {
                raw.substringAfter('@').toLongOrNull() ?: return@forEach
            } else {
                lastEndByUrl[seg.url] ?: 0L
            }
            val end = offset + length - 1L
            lastEndByUrl[seg.url] = end + 1L
            result[seg.index] = "bytes=$offset-$end"
        }
        return result
    }

    private fun fetchText(url: String, headers: Map<String, String>): String =
        fetchBytes(url, headers).toString(Charsets.UTF_8)

    private fun fetchBytes(
        url: String,
        headers: Map<String, String>,
        rangeHeader: String? = null,
    ): ByteArray {
        val builder = Request.Builder().url(url)
        headers.forEach { (k, v) -> if (v.isNotBlank()) builder.header(k, v) }
        if (!rangeHeader.isNullOrBlank()) {
            builder.header("Range", rangeHeader)
        }
        okHttpClient.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful && response.code != 206) {
                throw IOException("HLS HTTP ${response.code} for $url")
            }
            return response.body.bytes()
        }
    }

    private fun decryptAes128Cbc(data: ByteArray, key: ByteArray, iv: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(data)
    }

    companion object {
        const val HEADER_SELECTED_VARIANT = "X-Qi-Hls-Variant"
    }
}
