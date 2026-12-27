package com.dumese.qi.core.download

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.dumese.qi.core.database.QiDatabase
import com.dumese.qi.core.database.entity.DownloadChunkEntity
import com.dumese.qi.core.database.entity.DownloadTaskEntity
import kotlinx.coroutines.Dispatchers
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
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class HttpDownloaderTest {
    private lateinit var context: Context
    private lateinit var db: QiDatabase
    private lateinit var sink: MediaStoreSink
    private lateinit var downloader: HttpDownloader
    private val createdUris = mutableListOf<Uri>()
    private var server: LocalHttpServer? = null

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, QiDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        sink = MediaStoreSink(context)
        downloader = HttpDownloader(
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
        db.close()
    }

    @Test
    fun resumeWithMatchingStrongEtag_requestsRemainingRangeAndCompletes() = runTest {
        val payload = ByteArray(100) { idx -> ('a'.code + (idx % 26)).toByte() }
        val srv = LocalHttpServer { _, range ->
            rangeResponse(payload, range, etag = "\"v1\"")
        }.also { server = it }

        val oldUri = sink.createPendingFile("etag_ok.bin", "application/octet-stream")
        createdUris += oldUri
        writeBytes(oldUri, payload.copyOfRange(0, 40))

        val taskId = db.downloadDao().insertTask(
            DownloadTaskEntity(
                url = srv.url("/file.bin"),
                fileName = "etag_ok.bin",
                mime = "application/octet-stream",
                totalBytes = payload.size.toLong(),
                downloadedBytes = 40L,
                status = "Paused",
                threadCount = 1,
                etag = "\"v1\"",
                supportsRange = true,
                destUri = oldUri.toString(),
                createdAt = 1L,
            ),
        )
        db.downloadDao().insertChunks(
            listOf(DownloadChunkEntity(taskId = taskId, chunkIndex = 0, startByte = 0L, endByte = 99L, downloaded = 40L)),
        )

        downloader.download(taskId) { _, _, _ -> }

        assertTrue(srv.ranges.any { it == "bytes=40-99" })
        val task = db.downloadDao().getTask(taskId)!!
        assertEquals("Completed", task.status)
        assertEquals(oldUri.toString(), task.destUri)
        assertArrayEquals(payload, readBytes(Uri.parse(task.destUri)))
    }

    @Test
    fun resumeWithChangedEtag_replacesOldPendingFileAndRedownloads() = runTest {
        val oldPayload = ByteArray(64) { 0x41 }
        val newPayload = ByteArray(64) { 0x42 }
        val srv = LocalHttpServer { _, range ->
            rangeResponse(newPayload, range, etag = "\"v2\"")
        }.also { server = it }

        val oldUri = sink.createPendingFile("changed.bin", "application/octet-stream")
        createdUris += oldUri
        writeBytes(oldUri, oldPayload.copyOfRange(0, 32))

        val taskId = db.downloadDao().insertTask(
            DownloadTaskEntity(
                url = srv.url("/changed.bin"),
                fileName = "changed.bin",
                mime = "application/octet-stream",
                totalBytes = oldPayload.size.toLong(),
                downloadedBytes = 32L,
                status = "Paused",
                threadCount = 1,
                etag = "\"v1\"",
                supportsRange = true,
                destUri = oldUri.toString(),
                createdAt = 1L,
            ),
        )
        db.downloadDao().insertChunks(
            listOf(DownloadChunkEntity(taskId = taskId, chunkIndex = 0, startByte = 0L, endByte = 63L, downloaded = 32L)),
        )

        downloader.download(taskId) { _, _, _ -> }

        val task = db.downloadDao().getTask(taskId)!!
        val finalUri = Uri.parse(task.destUri)
        createdUris += finalUri
        assertEquals("Completed", task.status)
        assertNotEquals(oldUri.toString(), task.destUri)
        assertArrayEquals(newPayload, readBytes(finalUri))
    }

    @Test
    fun resumeWithWeakEtag_doesNotUnsafeResumeAndRedownloads() = runTest {
        val payload = ByteArray(64) { idx -> (idx + 1).toByte() }
        val srv = LocalHttpServer { _, range ->
            rangeResponse(payload, range, etag = "W/\"weak-1\"")
        }.also { server = it }

        val oldUri = sink.createPendingFile("weak.bin", "application/octet-stream")
        createdUris += oldUri
        writeBytes(oldUri, ByteArray(32) { 0x7F })

        val taskId = db.downloadDao().insertTask(
            DownloadTaskEntity(
                url = srv.url("/weak.bin"),
                fileName = "weak.bin",
                mime = "application/octet-stream",
                totalBytes = payload.size.toLong(),
                downloadedBytes = 32L,
                status = "Paused",
                threadCount = 1,
                etag = "W/\"weak-1\"",
                supportsRange = true,
                destUri = oldUri.toString(),
                createdAt = 1L,
            ),
        )
        db.downloadDao().insertChunks(
            listOf(DownloadChunkEntity(taskId = taskId, chunkIndex = 0, startByte = 0L, endByte = 63L, downloaded = 32L)),
        )

        downloader.download(taskId) { _, _, _ -> }

        val task = db.downloadDao().getTask(taskId)!!
        val finalUri = Uri.parse(task.destUri)
        createdUris += finalUri
        assertEquals("Completed", task.status)
        assertNotEquals(oldUri.toString(), task.destUri)
        assertArrayEquals(payload, readBytes(finalUri))
    }

    @Test
    fun rangeIgnored200Response_restartsSequentiallyAndCompletes() = runTest {
        val payload = ByteArray(80) { idx -> ('0'.code + (idx % 10)).toByte() }
        val calls = AtomicInteger(0)
        val srv = LocalHttpServer { _, range ->
            val call = calls.incrementAndGet()
            if (call == 1 && range == "bytes=0-0") {
                rangeResponse(payload, range, etag = "\"v1\"")
            } else {
                full200Response(payload, etag = "\"v1\"")
            }
        }.also { server = it }

        val taskId = db.downloadDao().insertTask(
            DownloadTaskEntity(
                url = srv.url("/fallback.bin"),
                fileName = "fallback.bin",
                mime = "application/octet-stream",
                status = "Queued",
                threadCount = 1,
                createdAt = 1L,
            ),
        )

        downloader.download(taskId) { _, _, _ -> }

        val task = db.downloadDao().getTask(taskId)!!
        val finalUri = Uri.parse(task.destUri)
        createdUris += finalUri
        assertEquals("Completed", task.status)
        assertArrayEquals(payload, readBytes(finalUri))
    }

    @Test
    fun shortPartialResponse_failsWithoutMarkingCompleted() = runTest {
        val payload = ByteArray(100) { 0x5A }
        val srv = LocalHttpServer { _, range ->
            if (range == "bytes=0-0") {
                rangeResponse(payload, range, etag = "\"v1\"")
            } else {
                // 声明返回 0-99/100，但实际只发送 40 字节提前断流
                HttpReply(
                    statusLine = "HTTP/1.1 206 Partial Content",
                    headers = listOf(
                        "Content-Type: application/octet-stream",
                        "Content-Range: bytes 0-99/100",
                        "Content-Length: 40",
                        "ETag: \"v1\"",
                    ),
                    body = payload.copyOfRange(0, 40),
                )
            }
        }.also { server = it }

        val taskId = db.downloadDao().insertTask(
            DownloadTaskEntity(
                url = srv.url("/short.bin"),
                fileName = "short.bin",
                mime = "application/octet-stream",
                status = "Queued",
                threadCount = 1,
                createdAt = 1L,
            ),
        )

        val failed = runCatching { downloader.download(taskId) { _, _, _ -> } }.isFailure
        val task = db.downloadDao().getTask(taskId)!!
        task.destUri?.let { createdUris += Uri.parse(it) }
        assertTrue(failed)
        assertNotEquals("Completed", task.status)
    }

    @Test
    fun resourceChangedTwice_deletesPendingFileAndClearsDestUri() = runTest {
        val srv = LocalHttpServer { _, range ->
            if (range == "bytes=0-0") {
                full200Response(ByteArray(10) { 0x31 }, etag = "")
            } else {
                full200Response(ByteArray(12) { 0x32 }, etag = "")
            }
        }.also { server = it }

        val fileName = "changed_twice_${System.nanoTime()}.txt"
        val taskId = db.downloadDao().insertTask(
            DownloadTaskEntity(
                url = srv.url("/dynamic.txt"),
                fileName = fileName,
                mime = "text/plain",
                status = "Queued",
                threadCount = 1,
                createdAt = 1L,
            ),
        )

        val failed = runCatching { downloader.download(taskId) { _, _, _ -> } }.isFailure
        val task = db.downloadDao().getTask(taskId)!!
        assertTrue(failed)
        assertNull(task.destUri)
        assertEquals(0L, task.downloadedBytes)
        assertEquals(0, countMediaStoreEntries(fileName))
    }

    @Test
    fun nonRangeFailure_deletesPendingFileAndClearsDestUri() = runTest {
        val srv = LocalHttpServer { _, _ ->
            HttpReply(
                statusLine = "HTTP/1.1 200 OK",
                headers = listOf(
                    "Content-Type: application/octet-stream",
                    "Content-Length: 100",
                ),
                body = ByteArray(25) { 0x33 },
            )
        }.also { server = it }

        val fileName = "non_range_fail_${System.nanoTime()}.bin"
        val taskId = db.downloadDao().insertTask(
            DownloadTaskEntity(
                url = srv.url("/broken.bin"),
                fileName = fileName,
                mime = "application/octet-stream",
                status = "Queued",
                threadCount = 1,
                createdAt = 1L,
            ),
        )

        val failed = runCatching { downloader.download(taskId) { _, _, _ -> } }.isFailure
        val task = db.downloadDao().getTask(taskId)!!
        assertTrue(failed)
        assertNull(task.destUri)
        assertEquals(0L, task.downloadedBytes)
        assertEquals(0, countMediaStoreEntries(fileName))
    }

    private fun countMediaStoreEntries(fileName: String): Int {
        val uri = MediaStore.setIncludePending(MediaStore.Downloads.EXTERNAL_CONTENT_URI)
        context.contentResolver.query(
            uri,
            arrayOf(MediaStore.Downloads._ID),
            "${MediaStore.Downloads.DISPLAY_NAME} = ?",
            arrayOf(fileName),
            null,
        )?.use { cursor ->
            return cursor.count
        }
        return 0
    }

    private fun writeBytes(uri: Uri, bytes: ByteArray) {
        ParcelFileDescriptor.AutoCloseOutputStream(sink.openWritePfd(uri)).use { out ->
            out.write(bytes)
            out.flush()
        }
    }

    private fun readBytes(uri: Uri): ByteArray {
        return context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
    }

    private fun rangeResponse(payload: ByteArray, rangeHeader: String?, etag: String): HttpReply {
        if (rangeHeader != null) {
            val match = Regex("^bytes=(\\d+)-(\\d+)$").matchEntire(rangeHeader.trim())
            if (match != null) {
                val start = match.groupValues[1].toInt()
                val end = minOf(match.groupValues[2].toInt(), payload.size - 1)
                val body = payload.copyOfRange(start, end + 1)
                return HttpReply(
                    statusLine = "HTTP/1.1 206 Partial Content",
                    headers = listOf(
                        "Content-Type: application/octet-stream",
                        "Content-Range: bytes $start-$end/${payload.size}",
                        "Content-Length: ${body.size}",
                        "Accept-Ranges: bytes",
                        "ETag: $etag",
                    ),
                    body = body,
                )
            }
        }
        return full200Response(payload, etag)
    }

    private fun full200Response(payload: ByteArray, etag: String): HttpReply = HttpReply(
        statusLine = "HTTP/1.1 200 OK",
        headers = listOf(
            "Content-Type: application/octet-stream",
            "Content-Length: ${payload.size}",
            "ETag: $etag",
        ),
        body = payload,
    )

    private data class HttpReply(
        val statusLine: String,
        val headers: List<String>,
        val body: ByteArray,
    )

    private class LocalHttpServer(
        private val handler: (path: String, rangeHeader: String?) -> HttpReply,
    ) : AutoCloseable {
        private val serverSocket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        private val running = AtomicBoolean(true)
        val ranges = CopyOnWriteArrayList<String>()

        private val thread = Thread {
            while (running.get()) {
                val socket = runCatching { serverSocket.accept() }.getOrNull() ?: break
                handleSocket(socket)
            }
        }.apply {
            isDaemon = true
            start()
        }

        fun url(path: String): String = "http://127.0.0.1:${serverSocket.localPort}$path"

        private fun handleSocket(socket: Socket) {
            socket.use { sock ->
                val reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.ISO_8859_1))
                val requestLine = reader.readLine() ?: return
                val path = requestLine.split(' ').getOrNull(1).orEmpty()
                var rangeHeader: String? = null
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isEmpty()) break
                    if (line.startsWith("Range:", ignoreCase = true)) {
                        rangeHeader = line.substringAfter(':').trim()
                        ranges += rangeHeader
                    }
                }
                val reply = handler(path, rangeHeader)
                val out = sock.getOutputStream()
                val headerText = buildString {
                    append(reply.statusLine).append("\r\n")
                    reply.headers.forEach { append(it).append("\r\n") }
                    append("Connection: close\r\n\r\n")
                }
                out.write(headerText.toByteArray(Charsets.ISO_8859_1))
                out.write(reply.body)
                out.flush()
            }
        }

        override fun close() {
            running.set(false)
            runCatching { serverSocket.close() }
            thread.join(1_000L)
        }
    }
}
