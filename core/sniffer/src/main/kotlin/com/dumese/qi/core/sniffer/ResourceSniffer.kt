package com.dumese.qi.core.sniffer

import com.dumese.qi.core.common.dispatcher.IoDispatcher
import com.dumese.qi.core.model.HlsVariant
import com.dumese.qi.core.model.ResourceType
import com.dumese.qi.core.model.SniffedResource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

object ResourceClassifier {
    private val M3U8_EXT = setOf("m3u8")
    private val VIDEO_EXT = setOf("mp4", "webm", "mkv", "mov", "flv", "avi", "wmv", "m4v", "3gp")
    private val AUDIO_EXT = setOf("mp3", "m4a", "aac", "ogg", "oga", "flac", "wav", "opus", "weba")
    private val IMAGE_EXT = setOf("jpg", "jpeg", "png", "webp", "gif", "avif", "bmp")
    private val IGNORED_SEGMENT_EXT = setOf("ts", "m4s")
    const val MIN_IMAGE_BYTES = 10L * 1024L

    fun classify(url: String, mimeType: String = ""): ResourceType? {
        if (!url.startsWith("http://", ignoreCase = true) &&
            !url.startsWith("https://", ignoreCase = true)
        ) {
            return null
        }

        val mime = mimeType.lowercase().substringBefore(';').trim()
        val ext = extractExtension(url)

        // Filter HLS segments so only playlists are shown
        if (ext in IGNORED_SEGMENT_EXT) return null

        return when {
            ext in M3U8_EXT ||
                mime == "application/vnd.apple.mpegurl" ||
                mime == "application/x-mpegurl" ||
                mime == "audio/mpegurl" -> ResourceType.M3U8
            ext in VIDEO_EXT || mime.startsWith("video/") -> ResourceType.Video
            ext in AUDIO_EXT || mime.startsWith("audio/") -> ResourceType.Audio
            ext in IMAGE_EXT || (mime.startsWith("image/") && !mime.contains("svg") && !mime.contains("icon")) ->
                ResourceType.Image
            else -> null
        }
    }

    fun normalizeUrl(url: String): String = url.substringBefore('#').trim()

    fun extractExtension(url: String): String = try {
        val path = URI(url).path.orEmpty()
        val last = path.substringAfterLast('/')
        if (last.contains('.')) last.substringAfterLast('.').lowercase() else ""
    } catch (_: Exception) {
        val clean = url.substringBefore('?').substringBefore('#').substringAfterLast('/')
        if (clean.contains('.')) clean.substringAfterLast('.').lowercase() else ""
    }

    fun extractDisplayName(url: String): String = try {
        val path = URI(url).path.orEmpty()
        path.substringAfterLast('/').ifBlank { URI(url).host.orEmpty() }.ifBlank { url }
    } catch (_: Exception) {
        url.substringBefore('?').substringAfterLast('/').ifBlank { url }
    }

    data class M3u8Meta(
        val variants: List<HlsVariant> = emptyList(),
        val isProtected: Boolean = false,
        val isLive: Boolean = false,
    )

    fun parseM3u8Meta(content: String, baseUrl: String): M3u8Meta {
        val lines = content.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.none { it.startsWith("#EXTM3U") }) return M3u8Meta()
        val isMaster = lines.any { it.startsWith("#EXT-X-STREAM-INF:") }
        val isEndList = lines.any { it.startsWith("#EXT-X-ENDLIST") }
        val isProtected = lines.any { line ->
            val u = line.uppercase()
            u.contains("METHOD=SAMPLE-AES") || u.contains("WIDEVINE") ||
                u.contains("FAIRPLAY") || u.contains("PLAYREADY")
        }
        if (!isMaster) {
            return M3u8Meta(isProtected = isProtected, isLive = !isEndList)
        }
        val variants = mutableListOf<HlsVariant>()
        var bandwidth = 0L
        var resolution = ""
        var codecs = ""
        for (line in lines) {
            if (line.startsWith("#EXT-X-STREAM-INF:")) {
                val attrs = line.substringAfter(':')
                bandwidth = Regex("BANDWIDTH=(\\d+)", RegexOption.IGNORE_CASE)
                    .find(attrs)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                resolution = Regex("RESOLUTION=([^,\\s]+)", RegexOption.IGNORE_CASE)
                    .find(attrs)?.groupValues?.get(1).orEmpty()
                codecs = Regex("CODECS=\"([^\"]+)\"", RegexOption.IGNORE_CASE)
                    .find(attrs)?.groupValues?.get(1).orEmpty()
            } else if (!line.startsWith('#')) {
                val resolved = runCatching { URI(baseUrl).resolve(line).toString() }.getOrDefault(line)
                variants.add(HlsVariant(url = resolved, bandwidth = bandwidth, resolution = resolution, codecs = codecs))
                bandwidth = 0L
                resolution = ""
                codecs = ""
            }
        }
        return M3u8Meta(
            variants = variants.sortedByDescending { it.bandwidth },
            isProtected = isProtected,
            isLive = false,
        )
    }
}

interface ResourceSniffer {
    fun observeResources(tabId: String): StateFlow<List<SniffedResource>>
    fun observeActiveCount(tabId: String): Int
    fun observeRequest(
        tabId: String,
        url: String,
        mimeType: String = "",
        pageUrl: String = "",
        referer: String = "",
        headers: Map<String, String> = emptyMap(),
    )
    fun clearTab(tabId: String)
    fun removeTab(tabId: String)
}

@Singleton
class DefaultResourceSniffer @Inject constructor(
    private val okHttpClient: OkHttpClient,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ResourceSniffer {
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val probeSemaphore = Semaphore(2)
    private val perTabFlows = ConcurrentHashMap<String, MutableStateFlow<List<SniffedResource>>>()
    private val perTabSeen = ConcurrentHashMap<String, MutableSet<String>>()
    private val perTabBuffer = ConcurrentHashMap<String, MutableList<SniffedResource>>()
    private val perTabFlushJobs = ConcurrentHashMap<String, Job>()
    private val perTabGeneration = ConcurrentHashMap<String, AtomicLong>()
    private val perTabUnknownProbes = ConcurrentHashMap<String, MutableSet<String>>()

    override fun observeResources(tabId: String): StateFlow<List<SniffedResource>> =
        flowFor(tabId).asStateFlow()

    override fun observeActiveCount(tabId: String): Int =
        perTabFlows[tabId]?.value?.size ?: 0

    override fun observeRequest(
        tabId: String,
        url: String,
        mimeType: String,
        pageUrl: String,
        referer: String,
        headers: Map<String, String>,
    ) {
        val type = ResourceClassifier.classify(url, mimeType)
        val normalized = ResourceClassifier.normalizeUrl(url)
        if (normalized.isEmpty()) return
        if (type == null) {
            maybeProbeUnknown(tabId, normalized, pageUrl, referer, headers)
            return
        }
        recordResource(tabId, normalized, type, mimeType, pageUrl, referer, headers)
    }

    private fun recordResource(
        tabId: String,
        normalized: String,
        type: ResourceType,
        mimeType: String,
        pageUrl: String,
        referer: String,
        headers: Map<String, String>,
        size: Long = -1L,
    ) {
        // Avoid noisy tiny tracking pixel names
        val lower = normalized.lowercase()
        if (type == ResourceType.Image &&
            (lower.contains("favicon") || lower.contains("1x1") || lower.contains("pixel."))
        ) {
            return
        }

        val seen = perTabSeen.getOrPut(tabId) { ConcurrentHashMap.newKeySet() }
        if (!seen.add(normalized)) return

        val resource = SniffedResource(
            url = normalized,
            type = type,
            mime = mimeType,
            size = size,
            pageUrl = pageUrl,
            referer = referer,
            requestHeaders = headers,
        )
        val generation = generation(tabId)
        enqueueBuffered(tabId, resource)

        if (type == ResourceType.M3U8) {
            enrichM3u8Async(tabId, resource, generation)
        } else if (size <= 0L) {
            probeHeadAsync(tabId, resource, generation)
        }
    }

    private fun enqueueBuffered(tabId: String, resource: SniffedResource) {
        val generation = generation(tabId)
        val buf = perTabBuffer.getOrPut(tabId) { mutableListOf() }
        synchronized(buf) {
            if (buf.size < 200) buf.add(0, resource)
        }
        val existingJob = perTabFlushJobs[tabId]
        if (existingJob?.isActive == true) return
        val job = scope.launch {
            delay(FLUSH_THROTTLE_MS)
            if (!isCurrentGeneration(tabId, generation)) return@launch
            val batch = synchronized(buf) {
                if (buf.isEmpty()) return@launch
                val copy = buf.toList()
                buf.clear()
                copy
            }
            val flow = perTabFlows[tabId] ?: return@launch
            flow.update { current ->
                (batch + current).take(200)
            }
        }
        perTabFlushJobs[tabId] = job
    }

    private fun maybeProbeUnknown(
        tabId: String,
        url: String,
        pageUrl: String,
        referer: String,
        headers: Map<String, String>,
    ) {
        if (!url.startsWith("http://", ignoreCase = true) &&
            !url.startsWith("https://", ignoreCase = true)
        ) {
            return
        }
        val extension = ResourceClassifier.extractExtension(url)
        if (extension in NON_MEDIA_EXTENSIONS) return
        val accept = headers.entries
            .firstOrNull { it.key.equals("Accept", ignoreCase = true) }
            ?.value
            ?.lowercase()
            .orEmpty()
        if (NON_MEDIA_ACCEPT_MARKERS.any { accept.contains(it) }) return

        val probes = perTabUnknownProbes.getOrPut(tabId) { ConcurrentHashMap.newKeySet() }
        if (!probes.add(url)) return
        val generation = generation(tabId)
        scope.launch {
            try {
                probeSemaphore.withPermit {
                    if (!isCurrentGeneration(tabId, generation)) return@withPermit
                    runCatching {
                        val req = buildRequest(url, referer, headers).head().build()
                        okHttpClient.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful || !isCurrentGeneration(tabId, generation)) {
                                return@use
                            }
                            val mime = resp.header("Content-Type").orEmpty().substringBefore(';').trim()
                            val size = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                            val resourceType = ResourceClassifier.classify(url, mime) ?: return@use
                            if (resourceType == ResourceType.Image &&
                                size in 1 until ResourceClassifier.MIN_IMAGE_BYTES
                            ) {
                                return@use
                            }
                            recordResource(
                                tabId = tabId,
                                normalized = url,
                                type = resourceType,
                                mimeType = mime,
                                pageUrl = pageUrl,
                                referer = referer,
                                headers = headers,
                                size = size,
                            )
                        }
                    }
                }
            } finally {
                perTabUnknownProbes[tabId]?.remove(url)
            }
        }
    }

    private fun enrichM3u8Async(tabId: String, resource: SniffedResource, generation: Long) {
        scope.launch {
            probeSemaphore.withPermit {
                if (!isCurrentGeneration(tabId, generation)) return@withPermit
                runCatching {
                    val req = buildRequest(resource.url, resource.referer, resource.requestHeaders).build()
                    okHttpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful || !isCurrentGeneration(tabId, generation)) return@use
                        val body = resp.body.string()
                        val bodyLength = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                        val meta = ResourceClassifier.parseM3u8Meta(body, resource.url)
                        updateResource(tabId, resource.url) { cur ->
                            cur.copy(
                                size = if (cur.size > 0L) cur.size else bodyLength,
                                variants = meta.variants,
                                isProtected = meta.isProtected,
                                isLive = meta.isLive,
                            )
                        }
                    }
                }
            }
        }
    }

    private fun probeHeadAsync(tabId: String, resource: SniffedResource, generation: Long) {
        scope.launch {
            probeSemaphore.withPermit {
                if (!isCurrentGeneration(tabId, generation)) return@withPermit
                runCatching {
                    val req = buildRequest(resource.url, resource.referer, resource.requestHeaders)
                        .head()
                        .build()
                    okHttpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful || !isCurrentGeneration(tabId, generation)) return@use
                        val len = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                        val mime = resp.header("Content-Type").orEmpty().substringBefore(';').trim()
                        if (resource.type == ResourceType.Image && len in 1 until ResourceClassifier.MIN_IMAGE_BYTES) {
                            removeResource(tabId, resource.url)
                        } else if (len > 0L || mime.isNotBlank()) {
                            updateResource(tabId, resource.url) { cur ->
                                cur.copy(
                                    size = if (len > 0L) len else cur.size,
                                    mime = mime.ifBlank { cur.mime },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    private fun buildRequest(url: String, referer: String, headers: Map<String, String>): Request.Builder {
        val builder = Request.Builder().url(url)
        headers.forEach { (k, v) ->
            if (v.isNotBlank() && !k.equals("Host", ignoreCase = true) && !k.equals("Content-Length", ignoreCase = true)) {
                builder.header(k, v)
            }
        }
        if (referer.isNotBlank()) builder.header("Referer", referer)
        return builder
    }

    private fun updateResource(tabId: String, url: String, transform: (SniffedResource) -> SniffedResource) {
        val flow = perTabFlows[tabId] ?: return
        flow.update { list -> list.map { if (it.url == url) transform(it) else it } }
        perTabBuffer[tabId]?.let { buf ->
            synchronized(buf) {
                for (i in buf.indices) {
                    if (buf[i].url == url) buf[i] = transform(buf[i])
                }
            }
        }
    }

    private fun removeResource(tabId: String, url: String) {
        perTabFlows[tabId]?.update { list -> list.filterNot { it.url == url } }
        perTabBuffer[tabId]?.let { buf ->
            synchronized(buf) { buf.removeAll { it.url == url } }
        }
    }

    override fun clearTab(tabId: String) {
        bumpGeneration(tabId)
        perTabFlushJobs.remove(tabId)?.cancel()
        perTabBuffer[tabId]?.let { synchronized(it) { it.clear() } }
        perTabSeen[tabId]?.clear()
        perTabFlows[tabId]?.value = emptyList()
        perTabUnknownProbes.remove(tabId)
    }

    override fun removeTab(tabId: String) {
        bumpGeneration(tabId)
        perTabGeneration.remove(tabId)
        perTabFlushJobs.remove(tabId)?.cancel()
        perTabBuffer.remove(tabId)
        perTabSeen.remove(tabId)
        perTabFlows.remove(tabId)
        perTabUnknownProbes.remove(tabId)
    }

    private fun flowFor(tabId: String): MutableStateFlow<List<SniffedResource>> =
        perTabFlows.getOrPut(tabId) { MutableStateFlow(emptyList()) }

    private fun generation(tabId: String): Long =
        perTabGeneration.computeIfAbsent(tabId) { AtomicLong(0L) }.get()

    private fun bumpGeneration(tabId: String) {
        perTabGeneration.computeIfAbsent(tabId) { AtomicLong(0L) }.incrementAndGet()
    }

    private fun isCurrentGeneration(tabId: String, generation: Long): Boolean =
        perTabGeneration[tabId]?.get() == generation

    companion object {
        private const val FLUSH_THROTTLE_MS = 300L
        private val NON_MEDIA_EXTENSIONS = setOf(
            "html", "htm", "js", "mjs", "css", "json", "xml", "map", "svg", "ico",
            "woff", "woff2", "ttf", "otf", "txt", "pdf",
        )
        private val NON_MEDIA_ACCEPT_MARKERS = setOf(
            "text/html", "text/css", "javascript", "application/json", "image/",
        )
        const val DOM_SCAN_JS = """
            (function() {
                if (window.__qiSnifferInstalled) return;
                window.__qiSnifferInstalled = true;
                var sent = new Set();
                function report(url, kind) {
                    if (!url || url.indexOf('http') !== 0 || sent.has(url)) return;
                    sent.add(url);
                    try {
                        if (window.qiSniffer && window.qiSniffer.postMessage) {
                            window.qiSniffer.postMessage(JSON.stringify({ url: url, kind: kind }));
                        }
                    } catch (e) {}
                }
                function scan() {
                    document.querySelectorAll('video,audio,source,img').forEach(function(el) {
                        var tag = el.tagName.toLowerCase();
                        var src = el.currentSrc || el.src;
                        if (src) report(src, tag);
                    });
                }
                if (document.readyState === 'loading') {
                    document.addEventListener('DOMContentLoaded', scan);
                } else {
                    scan();
                }
                var obs = new MutationObserver(scan);
                obs.observe(document.documentElement || document, { childList: true, subtree: true });
            })();
        """
    }
}
