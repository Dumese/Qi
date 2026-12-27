package com.dumese.qi.core.sniffer

import com.dumese.qi.core.model.ResourceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ResourceClassifierTest {
    @Test
    fun `classifies media types and filters ts segments`() {
        assertEquals(ResourceType.M3U8, ResourceClassifier.classify("https://cdn.example.com/live/index.m3u8?token=abc"))
        assertEquals(ResourceType.Video, ResourceClassifier.classify("https://cdn.example.com/video.mp4"))
        assertEquals(ResourceType.Audio, ResourceClassifier.classify("https://cdn.example.com/audio.mp3"))
        assertEquals(ResourceType.Image, ResourceClassifier.classify("https://cdn.example.com/pic.webp"))
        assertNull(ResourceClassifier.classify("https://cdn.example.com/seg001.ts"))
        assertNull(ResourceClassifier.classify("https://cdn.example.com/seg001.m4s"))
        assertNull(ResourceClassifier.classify("blob:https://example.com/uuid"))
    }

    @Test
    fun `parses m3u8 master variants protected and live metadata`() {
        val master = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360
            low/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=2500000,RESOLUTION=1920x1080
            high/index.m3u8
        """.trimIndent()
        val meta = ResourceClassifier.parseM3u8Meta(master, "https://cdn.example.com/video/master.m3u8")
        assertEquals(2, meta.variants.size)
        assertEquals("1920x1080", meta.variants.first().resolution)
        assertEquals("https://cdn.example.com/video/high/index.m3u8", meta.variants.first().url)
        assertEquals(false, meta.isLive)

        val live = "#EXTM3U\n#EXTINF:6.0,\nseg0.ts"
        assertEquals(true, ResourceClassifier.parseM3u8Meta(live, "https://cdn.example.com/live.m3u8").isLive)
        val drm = "#EXTM3U\n#EXT-X-KEY:METHOD=SAMPLE-AES,URI=\"key\"\n#EXT-X-ENDLIST"
        assertEquals(true, ResourceClassifier.parseM3u8Meta(drm, "https://cdn.example.com/drm.m3u8").isProtected)
    }
}
