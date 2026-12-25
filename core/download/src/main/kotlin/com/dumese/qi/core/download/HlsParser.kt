package com.dumese.qi.core.download

import com.dumese.qi.core.model.HlsVariant
import java.net.URI

data class HlsKey(
    val method: String,
    val uri: String? = null,
    val ivHex: String? = null,
)

data class HlsSegment(
    val index: Int,
    val url: String,
    val durationSec: Double = 0.0,
    val byteRange: String? = null,
    val sequence: Long = 0L,
    val key: HlsKey? = null,
    val initMapUrl: String? = null,
)

data class HlsPlaylist(
    val isMaster: Boolean,
    val isLive: Boolean,
    val isProtected: Boolean,
    val variants: List<HlsVariant> = emptyList(),
    val segments: List<HlsSegment> = emptyList(),
)

object HlsParser {
    fun parse(content: String, baseUrl: String): HlsPlaylist {
        val lines = content.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.none { it.startsWith("#EXTM3U") }) {
            return HlsPlaylist(isMaster = false, isLive = false, isProtected = false)
        }

        val isMaster = lines.any { it.startsWith("#EXT-X-STREAM-INF:") }
        val isEndList = lines.any { it.startsWith("#EXT-X-ENDLIST") }
        val isProtected = lines.any { line ->
            val upper = line.uppercase()
            upper.contains("METHOD=SAMPLE-AES") ||
                upper.contains("WIDEVINE") ||
                upper.contains("FAIRPLAY") ||
                upper.contains("PLAYREADY")
        }

        if (isMaster) {
            val variants = mutableListOf<HlsVariant>()
            var pendingBandwidth = 0L
            var pendingResolution = ""
            var pendingCodecs = ""
            for (line in lines) {
                when {
                    line.startsWith("#EXT-X-STREAM-INF:") -> {
                        val attrs = parseAttributes(line.substringAfter(':'))
                        pendingBandwidth = attrs["BANDWIDTH"]?.toLongOrNull() ?: 0L
                        pendingResolution = attrs["RESOLUTION"].orEmpty()
                        pendingCodecs = attrs["CODECS"].orEmpty()
                    }
                    !line.startsWith('#') -> {
                        variants.add(
                            HlsVariant(
                                url = resolveUrl(baseUrl, line),
                                bandwidth = pendingBandwidth,
                                resolution = pendingResolution,
                                codecs = pendingCodecs,
                            ),
                        )
                        pendingBandwidth = 0L
                        pendingResolution = ""
                        pendingCodecs = ""
                    }
                }
            }
            return HlsPlaylist(
                isMaster = true,
                isLive = false,
                isProtected = isProtected,
                variants = variants.sortedByDescending { it.bandwidth },
            )
        }

        val segments = mutableListOf<HlsSegment>()
        var sequence = 0L
        var pendingDuration = 0.0
        var pendingByteRange: String? = null
        var currentKey: HlsKey? = null
        var currentMapUrl: String? = null
        var index = 0

        for (line in lines) {
            when {
                line.startsWith("#EXT-X-MEDIA-SEQUENCE:") -> {
                    sequence = line.substringAfter(':').trim().toLongOrNull() ?: 0L
                }
                line.startsWith("#EXT-X-KEY:") -> {
                    val attrs = parseAttributes(line.substringAfter(':'))
                    val method = attrs["METHOD"]?.uppercase().orEmpty()
                    val keyUri = attrs["URI"]?.let { resolveUrl(baseUrl, it) }
                    currentKey = if (method == "NONE") null else HlsKey(method, keyUri, attrs["IV"])
                }
                line.startsWith("#EXT-X-MAP:") -> {
                    val attrs = parseAttributes(line.substringAfter(':'))
                    currentMapUrl = attrs["URI"]?.let { resolveUrl(baseUrl, it) }
                }
                line.startsWith("#EXTINF:") -> {
                    pendingDuration = line.substringAfter(':').substringBefore(',').trim().toDoubleOrNull() ?: 0.0
                }
                line.startsWith("#EXT-X-BYTERANGE:") -> {
                    pendingByteRange = line.substringAfter(':').trim()
                }
                !line.startsWith('#') -> {
                    segments.add(
                        HlsSegment(
                            index = index++,
                            url = resolveUrl(baseUrl, line),
                            durationSec = pendingDuration,
                            byteRange = pendingByteRange,
                            sequence = sequence++,
                            key = currentKey,
                            initMapUrl = currentMapUrl,
                        ),
                    )
                    pendingDuration = 0.0
                    pendingByteRange = null
                }
            }
        }

        return HlsPlaylist(
            isMaster = false,
            isLive = !isEndList,
            isProtected = isProtected,
            segments = segments,
        )
    }

    fun sequenceToIvBytes(sequence: Long, ivHex: String?): ByteArray {
        if (!ivHex.isNullOrBlank()) {
            val clean = ivHex.removePrefix("0x").removePrefix("0X").padStart(32, '0').takeLast(32)
            return ByteArray(16) { i ->
                clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }
        }
        val iv = ByteArray(16)
        var v = sequence
        for (i in 15 downTo 8) {
            iv[i] = (v and 0xFFL).toByte()
            v = v ushr 8
        }
        return iv
    }

    private fun parseAttributes(raw: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        var i = 0
        while (i < raw.length) {
            while (i < raw.length && (raw[i] == ',' || raw[i].isWhitespace())) i++
            val eq = raw.indexOf('=', i)
            if (eq < 0) break
            val key = raw.substring(i, eq).trim().uppercase()
            i = eq + 1
            val value = if (i < raw.length && raw[i] == '"') {
                val close = raw.indexOf('"', i + 1)
                if (close < 0) {
                    i = raw.length
                    raw.substring(eq + 2)
                } else {
                    val v = raw.substring(i + 1, close)
                    i = close + 1
                    v
                }
            } else {
                val comma = raw.indexOf(',', i)
                if (comma < 0) {
                    val v = raw.substring(i)
                    i = raw.length
                    v
                } else {
                    val v = raw.substring(i, comma)
                    i = comma + 1
                    v
                }
            }
            result[key] = value.trim()
        }
        return result
    }

    internal fun resolveUrl(baseUrl: String, ref: String): String = try {
        URI(baseUrl).resolve(ref).toString()
    } catch (_: Exception) {
        ref
    }
}
