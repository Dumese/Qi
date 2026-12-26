package com.dumese.qi.core.download

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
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
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private data class ByteRangeRequest(
    val start: Long,
    val end: Long,
    val totalBytes: Long? = null,
) {
    val length: Long get() = end - start + 1L
}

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
        var entity = downloadDao.getTask(taskId) ?: return@withContext
        entity.destUri?.let { oldUri ->
            mediaStoreSink.deleteFile(Uri.parse(oldUri))
            downloadDao.clearDestUri(taskId)
        }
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
            val best = parsed.variants.firstOrNull()
                ?: throw IOException("No playable HLS variants found")
            if (HlsParser.requiresSeparateAudio(parsed, best)) {
                throw IOException("HLS streams with separate audio playlists are not supported for download")
            }
            val subText = fetchText(best.url, headers)
            val actual = HlsParser.parse(subText, best.url)
            if (actual.isMaster) {
                throw IOException("Nested HLS master playlists are not supported")
            }
            if (actual.isProtected) {
                throw IOException("Protected DRM/SAMPLE-AES stream cannot be downloaded")
            }
            if (actual.isLive) {
                throw IOException("Live HLS streams are not supported for download yet")
            }
            actual
        } else {
            parsed
        }

        val segments = mediaPlaylist.segments
        if (segments.isEmpty()) throw IOException("No HLS segments found")
        val initMapUrls = segments.mapNotNull { it.initMapUrl }.distinct()
        if (initMapUrls.size > 1) {
            throw IOException("Changing EXT-X-MAP initialization segments are not supported")
        }

        downloadDao.updateStatus(taskId, "Running")

        val tempDir = File(context.cacheDir, "hls/$taskId").apply { mkdirs() }
        val resolvedRanges = resolveByteRanges(segments)
        cleanStaleArtifacts(tempDir, segments)

        val fingerprints = segments.associate { seg ->
            seg.index to segmentFingerprint(seg, resolvedRanges[seg.index])
        }
        val reusableLengths = mutableMapOf<Int, Long>()
        var existingBytes = 0L
        segments.forEach { seg ->
            val length = reusableSegmentLength(
                tempDir = tempDir,
                index = seg.index,
                expectedFingerprint = fingerprints.getValue(seg.index),
            )
            if (length != null) {
                reusableLengths[seg.index] = length
                existingBytes += length
            }
        }
        val existingCount = reusableLengths.size

        val downloadedBytes = AtomicLong(existingBytes)
        val completedCount = AtomicInteger(existingCount)
        if (existingCount > 0) {
            val estimatedTotal = (existingBytes.toFloat() * segments.size / existingCount).toLong()
            onProgress(existingBytes, estimatedTotal, 0L)
        }

        val neededKeyUris = segments
            .filter { it.index !in reusableLengths && it.key?.method == "AES-128" }
            .mapNotNull { it.key?.uri?.takeIf(String::isNotBlank) }
            .distinct()
        val keyCache = mutableMapOf<String, ByteArray>()
        neededKeyUris.forEach { keyUri ->
            keyCache[keyUri] = fetchBytes(keyUri, headers)
        }

        val semaphore = Semaphore(entity.threadCount.coerceIn(1, 8))
        coroutineScope {
            segments.map { seg ->
                async(ioDispatcher) {
                    semaphore.withPermit {
                        currentCoroutineContext().ensureActive()
                        if (seg.index in reusableLengths) return@withPermit
                        val segFile = File(tempDir, segmentFileName(seg.index))
                        val raw = fetchBytes(seg.url, headers, resolvedRanges[seg.index])
                        val decrypted = if (seg.key?.method == "AES-128" && !seg.key.uri.isNullOrBlank()) {
                            val keyBytes = keyCache[seg.key.uri]
                                ?: throw IOException("Missing AES key for segment ${seg.index}")
                            decryptAes128Cbc(
                                data = raw,
                                key = keyBytes,
                                iv = HlsParser.sequenceToIvBytes(seg.sequence, seg.key.ivHex),
                            )
                        } else {
                            raw
                        }
                        writeSegmentAtomically(
                            target = segFile,
                            marker = markerFile(tempDir, seg.index),
                            data = decrypted,
                            fingerprint = fingerprints.getValue(seg.index),
                        )
                        val overall = downloadedBytes.addAndGet(decrypted.size.toLong())
                        val done = completedCount.incrementAndGet()
                        val estimatedTotal = (overall.toFloat() * segments.size / done).toLong()
                        downloadDao.updateDownloadedBytes(taskId, overall)
                        onProgress(overall, estimatedTotal, 0L)
                    }
                }
            }.awaitAll()
        }

        val segmentFiles = segments.map { seg ->
            val file = File(tempDir, segmentFileName(seg.index))
            verifyCompletedSegment(
                tempDir = tempDir,
                index = seg.index,
                expectedFingerprint = fingerprints.getValue(seg.index),
            )
            file
        }

        downloadDao.updateStatus(taskId, "Merging")
        val initUrl = initMapUrls.firstOrNull()
        val initBytes = initUrl?.let { fetchBytes(it, headers) }
        val expectedMergedBytes = (initBytes?.size?.toLong() ?: 0L) +
            segmentFiles.sumOf { it.length() }
        val mergedRaw = File(
            tempDir,
            if (!initUrl.isNullOrBlank()) "merged.fmp4" else "merged.ts",
        )
        FileOutputStream(mergedRaw).use { out ->
            if (initBytes != null) {
                writeBytesCancellable(out, initBytes)
            }
            segmentFiles.forEach { segFile ->
                FileInputStream(segFile).use { input ->
                    copyStreamCancellable(input, out)
                }
            }
            out.flush()
            out.fd.sync()
        }
        if (mergedRaw.length() != expectedMergedBytes) {
            throw IOException(
                "Merged HLS stream size ${mergedRaw.length()} does not match expected $expectedMergedBytes",
            )
        }

        val remuxedMp4 = File(tempDir, "output.mp4")
        var fallbackReason: String? = null
        val remuxSucceeded = try {
            remuxToMp4(mergedRaw, remuxedMp4)
            remuxedMp4.exists() && remuxedMp4.length() > 0L && looksLikeMp4(remuxedMp4)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            fallbackReason = "MP4 remux failed: ${e.message ?: "unknown error"}"
            false
        }

        val isFragmentedMp4 = !initUrl.isNullOrBlank()
        val finalFile: File
        val targetExt: String
        val mime: String
        if (remuxSucceeded) {
            finalFile = remuxedMp4
            targetExt = ".mp4"
            mime = "video/mp4"
        } else {
            if (remuxedMp4.exists()) remuxedMp4.delete()
            if (fallbackReason.isNullOrBlank()) {
                fallbackReason = "MP4 remux produced an invalid output"
            }
            finalFile = mergedRaw
            targetExt = if (isFragmentedMp4) ".mp4" else ".ts"
            mime = if (isFragmentedMp4) "video/mp4" else "video/mp2t"
        }

        val baseName = entity.fileName.ifBlank { "video" }
            .removeSuffix(".m3u8")
            .removeSuffix(".M3U8")
            .removeSuffix(".ts")
            .removeSuffix(".mp4")
            .ifBlank { "video" }
        val resolvedName = DownloadFileNameResolver.sanitize("$baseName$targetExt")
        val finalSize = finalFile.length()
        if (finalSize <= 0L) throw IOException("Final HLS output is empty")

        var pendingDestUri: Uri? = null
        try {
            val destUri = mediaStoreSink.createPendingFile(resolvedName, mime)
            pendingDestUri = destUri
            val mergingEntity = entity.copy(
                fileName = resolvedName,
                mime = mime,
                destUri = destUri.toString(),
                totalBytes = finalSize,
                downloadedBytes = 0L,
                status = "Merging",
                error = fallbackReason,
                completedAt = null,
            )
            downloadDao.updateTask(mergingEntity)

            val pfd = mediaStoreSink.openWritePfd(destUri)
            ParcelFileDescriptor.AutoCloseOutputStream(pfd).use { out ->
                FileInputStream(finalFile).use { input ->
                    val copied = copyStreamCancellable(input, out)
                    if (copied != finalSize) {
                        throw IOException("Copied $copied bytes, expected $finalSize")
                    }
                    out.flush()
                    out.fd.sync()
                }
            }
            mediaStoreSink.markCompleted(destUri)
            downloadDao.updateTask(
                mergingEntity.copy(
                    downloadedBytes = finalSize,
                    status = "Completed",
                    completedAt = System.currentTimeMillis(),
                ),
            )
            pendingDestUri = null
            onProgress(finalSize, finalSize, 0L)
        } catch (ce: CancellationException) {
            cleanupFailedPendingOutput(taskId, pendingDestUri)
            throw ce
        } catch (t: Throwable) {
            cleanupFailedPendingOutput(taskId, pendingDestUri)
            throw t
        }
        tempDir.deleteRecursively()
    }

    private suspend fun cleanupFailedPendingOutput(taskId: Long, uri: Uri?) {
        withContext(NonCancellable) {
            uri?.let { mediaStoreSink.deleteFile(it) }
            downloadDao.clearDestUri(taskId)
        }
    }

    @OptIn(UnstableApi::class)
    private suspend fun remuxToMp4(inputFile: File, outputFile: File): Unit =
        suspendCancellableCoroutine { cont ->
            val handler = Handler(Looper.getMainLooper())
            handler.post {
                if (!cont.isActive) return@post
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
                cont.invokeOnCancellation {
                    handler.post { runCatching { transformer.cancel() } }
                }
                runCatching {
                    val mediaItem = MediaItem.fromUri(Uri.fromFile(inputFile))
                    transformer.start(mediaItem, outputFile.absolutePath)
                }.onFailure { error ->
                    if (cont.isActive) cont.resumeWithException(error)
                }
            }
        }

    private fun resolveByteRanges(segments: List<HlsSegment>): Map<Int, ByteRangeRequest> {
        val result = mutableMapOf<Int, ByteRangeRequest>()
        val nextOffsetByUrl = mutableMapOf<String, Long>()
        segments.forEach { seg ->
            val raw = seg.byteRange?.trim()?.takeIf { it.isNotEmpty() } ?: return@forEach
            val lengthPart = raw.substringBefore('@').trim()
            val length = lengthPart.toLongOrNull()
                ?: throw IOException("Invalid EXT-X-BYTERANGE: $raw")
            if (length <= 0L) throw IOException("Invalid EXT-X-BYTERANGE length: $raw")
            val offset = if (raw.contains('@')) {
                raw.substringAfter('@').trim().toLongOrNull()
                    ?: throw IOException("Invalid EXT-X-BYTERANGE offset: $raw")
            } else {
                nextOffsetByUrl[seg.url]
                    ?: throw IOException("EXT-X-BYTERANGE without offset has no preceding range")
            }
            if (offset < 0L || length > Long.MAX_VALUE - offset) {
                throw IOException("EXT-X-BYTERANGE is out of range: $raw")
            }
            val end = offset + length - 1L
            nextOffsetByUrl[seg.url] = end + 1L
            result[seg.index] = ByteRangeRequest(start = offset, end = end)
        }
        return result
    }

    private suspend fun fetchText(url: String, headers: Map<String, String>): String =
        fetchBytes(url, headers).toString(Charsets.UTF_8)

    private suspend fun fetchBytes(
        url: String,
        headers: Map<String, String>,
        byteRange: ByteRangeRequest? = null,
    ): ByteArray = suspendCancellableCoroutine { cont ->
        val builder = Request.Builder().url(url)
        headers.forEach { (key, value) ->
            if (value.isNotBlank() &&
                !key.equals("Range", ignoreCase = true) &&
                !key.equals("Accept-Encoding", ignoreCase = true)
            ) {
                builder.header(key, value)
            }
        }
        builder.header("Accept-Encoding", "identity")
        if (byteRange != null) {
            builder.header("Range", "bytes=${byteRange.start}-${byteRange.end}")
        }
        val call = okHttpClient.newCall(builder.build())
        cont.invokeOnCancellation { runCatching { call.cancel() } }
        call.enqueue(
            object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    try {
                        response.use {
                            if (byteRange != null) {
                                ChunkPlanner.validatePartialContent(
                                    statusCode = response.code,
                                    header = response.header("Content-Range"),
                                    expectedStart = byteRange.start,
                                    expectedEnd = byteRange.end,
                                    expectedTotal = byteRange.totalBytes,
                                )
                                val contentLength = response.body.contentLength()
                                if (contentLength >= 0L && contentLength != byteRange.length) {
                                    throw IOException(
                                        "HLS byte range Content-Length $contentLength does not match ${byteRange.length}",
                                    )
                                }
                                val bytes = response.body.bytes()
                                if (bytes.size.toLong() != byteRange.length) {
                                    throw IOException(
                                        "HLS byte range returned ${bytes.size} bytes, expected ${byteRange.length}",
                                    )
                                }
                                if (cont.isActive) cont.resume(bytes)
                            } else {
                                if (!response.isSuccessful) {
                                    throw IOException("HLS HTTP ${response.code} for $url")
                                }
                                val bytes = response.body.bytes()
                                if (cont.isActive) cont.resume(bytes)
                            }
                        }
                    } catch (t: Throwable) {
                        if (cont.isActive) cont.resumeWithException(t)
                    }
                }
            },
        )
    }

    private fun cleanStaleArtifacts(tempDir: File, segments: List<HlsSegment>) {
        val expectedNames = buildSet {
            segments.forEach { seg ->
                add(segmentFileName(seg.index))
                add(markerFileName(seg.index))
            }
        }
        tempDir.listFiles()?.forEach { file ->
            val name = file.name
            when {
                name.endsWith(".part") -> file.delete()
                name == "merged.ts" || name == "merged.fmp4" || name == "output.mp4" -> file.delete()
                name.startsWith("seg_") && name !in expectedNames -> file.delete()
            }
        }
    }

    private fun reusableSegmentLength(
        tempDir: File,
        index: Int,
        expectedFingerprint: String,
    ): Long? {
        val segFile = File(tempDir, segmentFileName(index))
        val marker = markerFile(tempDir, index)
        if (!segFile.exists() || !segFile.isFile || segFile.length() <= 0L || !marker.exists()) {
            deleteSegmentArtifacts(tempDir, index)
            return null
        }
        val markerText = runCatching { marker.readText().trim() }.getOrNull()
        val separator = markerText?.lastIndexOf(':') ?: -1
        if (markerText == null || separator <= 0) {
            deleteSegmentArtifacts(tempDir, index)
            return null
        }
        val actualFingerprint = markerText.substring(0, separator)
        val recordedLength = markerText.substring(separator + 1).toLongOrNull()
        if (actualFingerprint != expectedFingerprint ||
            recordedLength != segFile.length() ||
            segFile.length() <= 0L
        ) {
            deleteSegmentArtifacts(tempDir, index)
            return null
        }
        return segFile.length()
    }

    private fun verifyCompletedSegment(
        tempDir: File,
        index: Int,
        expectedFingerprint: String,
    ) {
        val length = reusableSegmentLength(tempDir, index, expectedFingerprint)
            ?: throw IOException("HLS segment $index is missing or incomplete")
        if (length <= 0L) throw IOException("HLS segment $index is empty")
    }

    private fun writeSegmentAtomically(
        target: File,
        marker: File,
        data: ByteArray,
        fingerprint: String,
    ) {
        if (marker.exists() && !marker.delete()) {
            throw IOException("Unable to reset HLS segment marker ${marker.name}")
        }
        writeFileAtomically(target, data)
        writeFileAtomically(marker, "$fingerprint:${data.size}".toByteArray(Charsets.UTF_8))
    }

    private fun writeFileAtomically(target: File, data: ByteArray) {
        val temp = File(target.parentFile, "${target.name}.part")
        FileOutputStream(temp).use { output ->
            output.write(data)
            output.flush()
            output.fd.sync()
        }
        if (target.exists() && !target.delete()) {
            temp.delete()
            throw IOException("Unable to replace ${target.name}")
        }
        if (!temp.renameTo(target)) {
            temp.delete()
            throw IOException("Unable to finalize ${target.name}")
        }
    }

    private fun deleteSegmentArtifacts(tempDir: File, index: Int) {
        File(tempDir, segmentFileName(index)).delete()
        markerFile(tempDir, index).delete()
        File(tempDir, "${segmentFileName(index)}.part").delete()
    }

    private fun markerFile(tempDir: File, index: Int): File =
        File(tempDir, markerFileName(index))

    private fun segmentFileName(index: Int): String = "seg_%05d.bin".format(index)

    private fun markerFileName(index: Int): String = "seg_%05d.done".format(index)

    private fun segmentFingerprint(seg: HlsSegment, range: ByteRangeRequest?): String {
        val material = buildString {
            append(seg.url)
            append('|').append(range?.start).append('-').append(range?.end)
            append('|').append(seg.sequence)
            append('|').append(seg.key?.method).append('|').append(seg.key?.uri)
            append('|').append(seg.key?.ivHex)
            append('|').append(seg.initMapUrl)
        }
        return MessageDigest.getInstance("SHA-256")
            .digest(material.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    private suspend fun copyStreamCancellable(
        input: FileInputStream,
        output: FileOutputStream,
    ): Long {
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            currentCoroutineContext().ensureActive()
            val read = input.read(buffer)
            if (read == -1) break
            if (read == 0) continue
            output.write(buffer, 0, read)
            total += read
        }
        return total
    }

    private suspend fun writeBytesCancellable(output: FileOutputStream, data: ByteArray) {
        var offset = 0
        while (offset < data.size) {
            currentCoroutineContext().ensureActive()
            val length = minOf(64 * 1024, data.size - offset)
            output.write(data, offset, length)
            offset += length
        }
    }

    private fun looksLikeMp4(file: File): Boolean {
        if (!file.exists() || file.length() < 12L) return false
        return runCatching {
            FileInputStream(file).use { input ->
                val header = ByteArray(12)
                if (input.read(header) != header.size) return false
                header[4] == 'f'.code.toByte() &&
                    header[5] == 't'.code.toByte() &&
                    header[6] == 'y'.code.toByte() &&
                    header[7] == 'p'.code.toByte()
            }
        }.getOrDefault(false)
    }

    private fun decryptAes128Cbc(data: ByteArray, key: ByteArray, iv: ByteArray): ByteArray {
        if (key.size != 16) {
            throw IOException("AES-128 HLS key must be 16 bytes, got ${key.size}")
        }
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(data)
    }

    companion object {
        const val HEADER_SELECTED_VARIANT = "X-Qi-Hls-Variant"
    }
}
