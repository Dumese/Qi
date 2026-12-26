package com.dumese.qi.core.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class ChunkPlannerTest {
    @Test
    fun `splits large file across requested threads`() {
        val total = 10L * 1024L * 1024L // 10 MB
        val chunks = ChunkPlanner.planChunks(taskId = 1L, totalBytes = total, requestedThreads = 4)
        assertEquals(4, chunks.size)
        assertEquals(0L, chunks.first().start)
        assertEquals(total - 1L, chunks.last().end)
        val covered = chunks.sumOf { it.end - it.start + 1L }
        assertEquals(total, covered)
    }

    @Test
    fun `limits chunk count for small files`() {
        val small = 1500L * 1024L // 1.5 MB -> min 1 MB per chunk -> 1 chunk
        val chunks = ChunkPlanner.planChunks(taskId = 1L, totalBytes = small, requestedThreads = 8)
        assertEquals(1, chunks.size)
        assertEquals(0L, chunks[0].start)
        assertEquals(small - 1L, chunks[0].end)
    }

    @Test
    fun `parses content range total length`() {
        assertEquals(123456L, ChunkPlanner.parseContentRangeTotal("bytes 0-0/123456"))
        assertNull(ChunkPlanner.parseContentRangeTotal("bytes 0-0/*"))
        assertNull(ChunkPlanner.parseContentRangeTotal(null))
    }

    @Test
    fun `validates partial content responses and range layout`() {
        val parsed = ChunkPlanner.parseContentRange("bytes 10-19/100")
        assertEquals(10L, parsed?.start)
        assertEquals(19L, parsed?.end)
        assertEquals(100L, parsed?.total)
        assertNull(ChunkPlanner.parseContentRange("bytes 20-10/100"))
        assertNull(ChunkPlanner.parseContentRange("bytes 0-100/100"))
        assertNull(ChunkPlanner.parseContentRange("bytes */100"))

        assertThrows(IOException::class.java) {
            ChunkPlanner.validatePartialContent(200, "bytes 0-9/10", 0L, 9L, 10L)
        }
        assertThrows(IOException::class.java) {
            ChunkPlanner.validatePartialContent(206, "bytes 0-8/10", 0L, 9L, 10L)
        }
        assertThrows(IOException::class.java) {
            ChunkPlanner.validatePartialContent(206, "bytes 0-9/99", 0L, 9L, 10L)
        }
        assertThrows(IOException::class.java) {
            ChunkPlanner.validatePartialContent(206, "bytes 0-9/*", 0L, 9L, 10L)
        }

        val chunks = ChunkPlanner.planChunks(1L, totalBytes = 10L * 1024L * 1024L, requestedThreads = 4)
        assertTrue(ChunkPlanner.chunksCoverTotal(chunks, 10L * 1024L * 1024L))
        assertFalse(ChunkPlanner.chunksCoverTotal(chunks.dropLast(1), 10L * 1024L * 1024L))
        assertFalse(
            ChunkPlanner.chunksCoverTotal(
                listOf(chunks[0].copy(downloaded = chunks[0].end - chunks[0].start + 2L)) + chunks.drop(1),
                10L * 1024L * 1024L,
            ),
        )
    }

    @Test
    fun `resolves and sanitizes download filenames`() {
        assertEquals(
            "report.pdf",
            DownloadFileNameResolver.resolve(
                contentDisposition = "attachment; filename=\"report.pdf\"",
                url = "https://example.com/file",
            ),
        )
        assertEquals(
            "测试文件.zip",
            DownloadFileNameResolver.resolve(
                contentDisposition = "attachment; filename*=UTF-8''%E6%B5%8B%E8%AF%95%E6%96%87%E4%BB%B6.zip",
                url = "https://example.com/file",
            ),
        )
        assertEquals("a_b_c.mp4", DownloadFileNameResolver.sanitize("a/b:c.mp4"))
    }
}
