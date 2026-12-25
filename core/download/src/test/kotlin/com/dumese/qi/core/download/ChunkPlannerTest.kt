package com.dumese.qi.core.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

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
