package com.dumese.qi.core.download

import com.dumese.qi.core.model.DownloadChunk
import java.io.IOException
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

object ChunkPlanner {
    const val MIN_CHUNK_BYTES: Long = 1L * 1024L * 1024L // 1 MB

    fun planChunks(taskId: Long, totalBytes: Long, requestedThreads: Int): List<DownloadChunk> {
        val threads = requestedThreads.coerceIn(1, 16)
        if (totalBytes <= 0L) return emptyList()

        val maxChunksBySize = (totalBytes / MIN_CHUNK_BYTES).toInt().coerceAtLeast(1)
        val chunkCount = threads.coerceAtMost(maxChunksBySize)
        if (chunkCount == 1) {
            return listOf(DownloadChunk(taskId = taskId, index = 0, start = 0L, end = totalBytes - 1L))
        }

        val chunkSize = totalBytes / chunkCount
        return List(chunkCount) { index ->
            val start = index * chunkSize
            val end = if (index == chunkCount - 1) totalBytes - 1L else (start + chunkSize - 1L)
            DownloadChunk(taskId = taskId, index = index, start = start, end = end, downloaded = 0L)
        }
    }

    fun parseContentRangeTotal(header: String?): Long? {
        return parseContentRange(header)?.total
    }

    fun parseContentRange(header: String?): ContentRange? {
        if (header.isNullOrBlank()) return null
        val match = CONTENT_RANGE_REGEX.matchEntire(header.trim()) ?: return null
        val start = match.groupValues[1].toLongOrNull() ?: return null
        val end = match.groupValues[2].toLongOrNull() ?: return null
        val totalRaw = match.groupValues[3]
        val total = if (totalRaw == "*") null else totalRaw.toLongOrNull() ?: return null
        if (start < 0L || end < start) return null
        if (total != null && (total <= 0L || end >= total)) return null
        return ContentRange(start = start, end = end, total = total)
    }

    fun validatePartialContent(
        statusCode: Int,
        header: String?,
        expectedStart: Long,
        expectedEnd: Long,
        expectedTotal: Long? = null,
    ): ContentRange {
        if (statusCode != 206) {
            throw IOException("Expected HTTP 206 for byte range, got $statusCode")
        }
        val range = parseContentRange(header)
            ?: throw IOException("Missing or invalid Content-Range: $header")
        if (range.start != expectedStart || range.end != expectedEnd) {
            throw IOException(
                "Content-Range ${range.start}-${range.end} does not match requested $expectedStart-$expectedEnd",
            )
        }
        if (expectedTotal != null && range.total != expectedTotal) {
            throw IOException("Content-Range total ${range.total} does not match expected $expectedTotal")
        }
        return range
    }

    fun chunksCoverTotal(chunks: List<DownloadChunk>, totalBytes: Long): Boolean {
        if (totalBytes <= 0L || chunks.isEmpty()) return false
        var expectedStart = 0L
        for (chunk in chunks.sortedBy { it.index }) {
            if (chunk.start != expectedStart || chunk.end < chunk.start) return false
            val length = chunk.end - chunk.start + 1L
            if (length <= 0L || chunk.downloaded < 0L || chunk.downloaded > length) return false
            if (chunk.end == Long.MAX_VALUE) return false
            expectedStart = chunk.end + 1L
        }
        return expectedStart == totalBytes
    }

    private val CONTENT_RANGE_REGEX =
        Regex("^bytes\\s+(\\d+)-(\\d+)/(\\d+|\\*)$", RegexOption.IGNORE_CASE)
}

data class ContentRange(
    val start: Long,
    val end: Long,
    val total: Long?,
)

object DownloadFileNameResolver {
    private val ILLEGAL_CHARS = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]+")
    private val DISPOSITION_FILENAME_STAR = Regex("filename\\*=UTF-8''([^;]+)", RegexOption.IGNORE_CASE)
    private val DISPOSITION_FILENAME = Regex("filename=\"?([^\";]+)\"?", RegexOption.IGNORE_CASE)

    fun resolve(
        explicitName: String = "",
        contentDisposition: String? = null,
        url: String,
        mimeType: String = "",
    ): String {
        val candidate = when {
            explicitName.isNotBlank() -> explicitName
            !parseContentDisposition(contentDisposition).isNullOrBlank() ->
                parseContentDisposition(contentDisposition).orEmpty()
            else -> extractFromUrl(url)
        }
        val sanitized = sanitize(candidate)
        if (sanitized.isNotBlank()) return sanitized
        val ext = mimeToExtension(mimeType)
        return if (ext.isNotEmpty()) "download.$ext" else "download.bin"
    }

    fun sanitize(raw: String): String {
        val cleaned = raw.trim()
            .replace(ILLEGAL_CHARS, "_")
            .trim('.', ' ')
        return cleaned.take(120)
    }

    fun parseContentDisposition(header: String?): String? {
        if (header.isNullOrBlank()) return null
        DISPOSITION_FILENAME_STAR.find(header)?.groupValues?.get(1)?.let { encoded ->
            return runCatching {
                URLDecoder.decode(encoded.trim(), StandardCharsets.UTF_8.name())
            }.getOrDefault(encoded.trim())
        }
        return DISPOSITION_FILENAME.find(header)?.groupValues?.get(1)?.trim()
    }

    private fun extractFromUrl(url: String): String {
        return try {
            val path = URI(url).path.orEmpty()
            val last = path.substringAfterLast('/')
            if (last.isNotBlank()) {
                URLDecoder.decode(last, StandardCharsets.UTF_8.name())
            } else {
                ""
            }
        } catch (_: Exception) {
            url.substringBefore('?').substringBefore('#').substringAfterLast('/')
        }
    }

    private fun mimeToExtension(mimeType: String): String = when (mimeType.lowercase().substringBefore(';').trim()) {
        "application/pdf" -> "pdf"
        "application/zip" -> "zip"
        "application/vnd.android.package-archive" -> "apk"
        "video/mp4" -> "mp4"
        "video/webm" -> "webm"
        "audio/mpeg" -> "mp3"
        "audio/mp4" -> "m4a"
        "image/jpeg" -> "jpg"
        "image/png" -> "png"
        "image/webp" -> "webp"
        "text/plain" -> "txt"
        "text/html" -> "html"
        else -> ""
    }
}
