package com.dumese.qi.core.download

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.dumese.qi.core.database.QiDatabase
import com.dumese.qi.core.database.entity.DownloadTaskEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(AndroidJUnit4::class)
class HlsDownloaderTest {
    private lateinit var context: Context
    private lateinit var db: QiDatabase
    private lateinit var sink: MediaStoreSink
    private lateinit var downloader: HlsDownloader
    private val createdUris = mutableListOf<Uri>()
    private val tempTaskIds = mutableListOf<Long>()
    private var server: HlsTestServer? = null

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, QiDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        sink = MediaStoreSink(context)
        downloader = HlsDownloader(
            context = context,
            okHttpClient = OkHttpClient(),
            downloadDao = db.downloadDao(),
            mediaStoreSink = sink,
            ioDispatcher = Dispatchers.IO,
        )
    }

    @After
    fun tearDown() {
        server?.close()
        server = null
        createdUris.forEach { sink.deleteFile(it) }
        tempTaskIds.forEach { File(context.cacheDir, "hls/$it").deleteRecursively() }
        db.close()
    }

    @Test
    fun masterWithLiveVariant_isRejected() = runTest {
        val srv = HlsTestServer { path, _ ->
            when (path) {
                "/master.m3u8" -> textReply(
                    """
                    #EXTM3U
                    #EXT-X-STREAM-INF:BANDWIDTH=800000
                    live.m3u8
                    """.trimIndent(),
                )
                "/live.m3u8" -> textReply(
                    """
                    #EXTM3U
                    #EXT-X-TARGETDURATION:6
                    #EXTINF:6.0,
                    seg0.ts
                    """.trimIndent(),
                )
                else -> notFound()
            }
        }.also { server = it }

        val taskId = insertHlsTask(srv.url("/master.m3u8"), "live_video")
        val error = runCatching { downloader.download(taskId) { _, _, _ -> } }.exceptionOrNull()

        assertTrue("Expected live rejection error, got $error", error?.message?.contains("Live") == true)
        assertNull(db.downloadDao().getTask(taskId)!!.destUri)
    }

    @Test
    fun masterWithProtectedVariant_isRejected() = runTest {
        val srv = HlsTestServer { path, _ ->
            when (path) {
                "/master.m3u8" -> textReply(
                    """
                    #EXTM3U
                    #EXT-X-STREAM-INF:BANDWIDTH=800000
                    drm.m3u8
                    """.trimIndent(),
                )
                "/drm.m3u8" -> textReply(
                    """
                    #EXTM3U
                    #EXT-X-TARGETDURATION:6
                    #EXT-X-KEY:METHOD=SAMPLE-AES,URI="https://license.example/key"
                    #EXTINF:6.0,
                    seg0.ts
                    #EXT-X-ENDLIST
                    """.trimIndent(),
                )
                else -> notFound()
            }
        }.also { server = it }

        val taskId = insertHlsTask(srv.url("/master.m3u8"), "drm_video")
        val error = runCatching { downloader.download(taskId) { _, _, _ -> } }.exceptionOrNull()

        assertTrue(
            "Expected DRM rejection error, got $error",
            error?.message?.contains("Protected") == true || error?.message?.contains("DRM") == true,
        )
        assertNull(db.downloadDao().getTask(taskId)!!.destUri)
    }

    @Test
    fun masterWithSeparateAudioTrack_isRejected() = runTest {
        val srv = HlsTestServer { path, _ ->
            if (path == "/master.m3u8") {
                textReply(
                    """
                    #EXTM3U
                    #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="Main",DEFAULT=YES,URI="audio.m3u8"
                    #EXT-X-STREAM-INF:BANDWIDTH=1200000,AUDIO="aud"
                    video.m3u8
                    """.trimIndent(),
                )
            } else {
                notFound()
            }
        }.also { server = it }

        val taskId = insertHlsTask(srv.url("/master.m3u8"), "audio_sep")
        val error = runCatching { downloader.download(taskId) { _, _, _ -> } }.exceptionOrNull()

        assertTrue(
            "Expected separate audio rejection error, got $error",
            error?.message?.contains("separate audio", ignoreCase = true) == true,
        )
    }

    @Test
    fun byteRangeReturning200FullBody_isRejected() = runTest {
        val srv = HlsTestServer { path, _ ->
            when (path) {
                "/range.m3u8" -> textReply(
                    """
                    #EXTM3U
                    #EXT-X-TARGETDURATION:6
                    #EXTINF:6.0,
                    #EXT-X-BYTERANGE:16@0
                    stream.ts
                    #EXT-X-ENDLIST
                    """.trimIndent(),
                )
                "/stream.ts" -> bytesReply("HTTP/1.1 200 OK", ByteArray(64) { 0x33 })
                else -> notFound()
            }
        }.also { server = it }

        val taskId = insertHlsTask(srv.url("/range.m3u8"), "range_bad")
        val error = runCatching { downloader.download(taskId) { _, _, _ -> } }.exceptionOrNull()
        val task = db.downloadDao().getTask(taskId)!!

        assertTrue("Expected HTTP 206 validation error, got $error", error?.message?.contains("206") == true)
        assertNotEquals("Completed", task.status)
        assertNull(task.destUri)
    }

    @Test
    fun segmentWithoutDoneMarker_isNotReusedAndIsRedownloaded() = runTest {
        val seg0 = ByteArray(16) { 0x11 }
        val seg1 = ByteArray(16) { 0x22 }
        val srv = HlsTestServer { path, _ ->
            when (path) {
                "/vod.m3u8" -> textReply(
                    """
                    #EXTM3U
                    #EXT-X-TARGETDURATION:6
                    #EXTINF:6.0,
                    seg0.ts
                    #EXTINF:6.0,
                    seg1.ts
                    #EXT-X-ENDLIST
                    """.trimIndent(),
                )
                "/seg0.ts" -> bytesReply("HTTP/1.1 200 OK", seg0)
                "/seg1.ts" -> bytesReply("HTTP/1.1 200 OK", seg1)
                else -> notFound()
            }
        }.also { server = it }

        val taskId = insertHlsTask(srv.url("/vod.m3u8"), "resume_hls")
        // 模拟上次分片写入中断：存在残缺 seg_00000.bin 但缺少对应的 .done 标记
        val tempDir = File(context.cacheDir, "hls/$taskId").apply { mkdirs() }
        File(tempDir, "seg_00000.bin").writeBytes(ByteArray(8) { 0x7F })

        downloader.download(taskId) { _, _, _ -> }

        val task = db.downloadDao().getTask(taskId)!!
        val finalUri = Uri.parse(task.destUri)
        createdUris += finalUri

        assertTrue("Expected seg0.ts to be re-fetched", srv.paths.contains("/seg0.ts"))
        assertTrue("Expected seg1.ts to be fetched", srv.paths.contains("/seg1.ts"))
        assertEquals("Completed", task.status)
        assertArrayEquals(seg0 + seg1, context.contentResolver.openInputStream(finalUri)!!.use { it.readBytes() })
    }

    @Test
    fun cancelDuringSegmentDownload_throwsCancellationAndLeavesNoDestUri() = runTest {
        val segRequested = CountDownLatch(1)
        val releaseServer = CountDownLatch(1)
        val srv = HlsTestServer { path, _ ->
            when (path) {
                "/slow.m3u8" -> textReply(
                    """
                    #EXTM3U
                    #EXT-X-TARGETDURATION:6
                    #EXTINF:6.0,
                    seg0.ts
                    #EXT-X-ENDLIST
                    """.trimIndent(),
                )
                "/seg0.ts" -> {
                    segRequested.countDown()
                    releaseServer.await(5, TimeUnit.SECONDS)
                    bytesReply("HTTP/1.1 200 OK", ByteArray(32) { 0x44 })
                }
                else -> notFound()
            }
        }.also { server = it }

        val taskId = insertHlsTask(srv.url("/slow.m3u8"), "cancel_hls")
        var caughtCancellation = false
        val job = launch(Dispatchers.IO) {
            try {
                downloader.download(taskId) { _, _, _ -> }
            } catch (ce: CancellationException) {
                caughtCancellation = true
                throw ce
            }
        }

        assertTrue("Timed out waiting for segment request", segRequested.await(5, TimeUnit.SECONDS))
        job.cancel()
        releaseServer.countDown()
        job.join()

        val task = db.downloadDao().getTask(taskId)!!
        assertTrue("Expected CancellationException to propagate", caughtCancellation)
        assertNotEquals("Completed", task.status)
        assertNull(task.destUri)
    }

    private suspend fun insertHlsTask(url: String, fileName: String): Long {
        val id = db.downloadDao().insertTask(
            DownloadTaskEntity(
                url = url,
                fileName = fileName,
                mime = "application/vnd.apple.mpegurl",
                status = "Queued",
                threadCount = 1,
                createdAt = 1L,
            ),
        )
        tempTaskIds += id
        return id
    }

    private fun textReply(body: String): HlsReply = HlsReply(
        statusLine = "HTTP/1.1 200 OK",
        contentType = "application/vnd.apple.mpegurl",
        body = body.toByteArray(Charsets.UTF_8),
    )

    private fun bytesReply(statusLine: String, body: ByteArray): HlsReply = HlsReply(
        statusLine = statusLine,
        contentType = "video/mp2t",
        body = body,
    )

    private fun notFound(): HlsReply = HlsReply(
        statusLine = "HTTP/1.1 404 Not Found",
        contentType = "text/plain",
        body = ByteArray(0),
    )

    private data class HlsReply(
        val statusLine: String,
        val contentType: String,
        val body: ByteArray,
    )

    private class HlsTestServer(
        private val handler: (path: String, rangeHeader: String?) -> HlsReply,
    ) : AutoCloseable {
        private val serverSocket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        private val running = AtomicBoolean(true)
        val paths = CopyOnWriteArrayList<String>()

        private val thread = Thread {
            while (running.get()) {
                val socket = runCatching { serverSocket.accept() }.getOrNull() ?: break
                Thread { handleSocket(socket) }.apply {
                    isDaemon = true
                    start()
                }
            }
        }.apply {
            isDaemon = true
            start()
        }

        fun url(path: String): String = "http://127.0.0.1:${serverSocket.localPort}$path"

        private fun handleSocket(socket: Socket) {
            socket.use { sock ->
                runCatching {
                    val reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.ISO_8859_1))
                    val requestLine = reader.readLine() ?: return
                    val path = requestLine.split(' ').getOrNull(1).orEmpty()
                    paths += path
                    var rangeHeader: String? = null
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                        if (line.startsWith("Range:", ignoreCase = true)) {
                            rangeHeader = line.substringAfter(':').trim()
                        }
                    }
                    val reply = handler(path, rangeHeader)
                    val out = sock.getOutputStream()
                    val headers = buildString {
                        append(reply.statusLine).append("\r\n")
                        append("Content-Type: ").append(reply.contentType).append("\r\n")
                        append("Content-Length: ").append(reply.body.size).append("\r\n")
                        append("Connection: close\r\n\r\n")
                    }
                    out.write(headers.toByteArray(Charsets.ISO_8859_1))
                    out.write(reply.body)
                    out.flush()
                }
            }
        }

        override fun close() {
            running.set(false)
            runCatching { serverSocket.close() }
            thread.join(1_000L)
        }
    }
}
