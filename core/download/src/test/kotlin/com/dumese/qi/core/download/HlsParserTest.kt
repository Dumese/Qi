package com.dumese.qi.core.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HlsParserTest {
    @Test
    fun `parses master playlist variants sorted by bandwidth`() {
        val master = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360
            low/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=2800000,RESOLUTION=1280x720
            high/index.m3u8
        """.trimIndent()
        val parsed = HlsParser.parse(master, "https://cdn.example.com/vod/master.m3u8")
        assertTrue(parsed.isMaster)
        assertEquals(2, parsed.variants.size)
        assertEquals("https://cdn.example.com/vod/high/index.m3u8", parsed.variants[0].url)
        assertEquals("1280x720", parsed.variants[0].resolution)
    }

    @Test
    fun `parses encrypted vod media playlist and derives IV`() {
        val media = """
            #EXTM3U
            #EXT-X-MEDIA-SEQUENCE:5
            #EXT-X-KEY:METHOD=AES-128,URI="key.bin"
            #EXTINF:6.0,
            seg5.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        val parsed = HlsParser.parse(media, "https://cdn.example.com/hls/index.m3u8")
        assertFalse(parsed.isMaster)
        assertFalse(parsed.isLive)
        assertFalse(parsed.isProtected)
        assertEquals(1, parsed.segments.size)
        assertEquals("https://cdn.example.com/hls/key.bin", parsed.segments[0].key?.uri)
        val iv = HlsParser.sequenceToIvBytes(5L, null)
        assertEquals(5.toByte(), iv[15])
    }

    @Test
    fun `detects sample-aes protected stream`() {
        val drm = """
            #EXTM3U
            #EXT-X-KEY:METHOD=SAMPLE-AES,URI="skd://license"
            #EXTINF:4.0,
            seg0.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        assertTrue(HlsParser.parse(drm, "https://cdn.example.com/drm.m3u8").isProtected)
    }

    @Test
    fun `parses independent audio tracks and detects them for selected variant`() {
        val master = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="audio",NAME="English",LANGUAGE="en",DEFAULT=YES,AUTOSELECT=YES,URI="audio/en.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=2000000,AUDIO="audio",RESOLUTION=1280x720
            video/index.m3u8
        """.trimIndent()
        val parsed = HlsParser.parse(master, "https://cdn.example.com/master.m3u8")
        assertEquals(1, parsed.audioRenditions.size)
        assertTrue(parsed.audioRenditions[0].hasUri)
        assertEquals("https://cdn.example.com/audio/en.m3u8", parsed.audioRenditions[0].url)
        assertEquals("audio", parsed.variants[0].audioGroup)
        assertTrue(HlsParser.requiresSeparateAudio(parsed, parsed.variants[0]))

        val muxedMaster = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="audio",NAME="English",DEFAULT=YES
            #EXT-X-STREAM-INF:BANDWIDTH=2000000,AUDIO="audio"
            video/index.m3u8
        """.trimIndent()
        val muxed = HlsParser.parse(muxedMaster, "https://cdn.example.com/master.m3u8")
        assertFalse(muxed.audioRenditions[0].hasUri)
        assertFalse(HlsParser.requiresSeparateAudio(muxed, muxed.variants[0]))
    }

    @Test
    fun `marks live playlists and unsupported encryption methods`() {
        val live = """
            #EXTM3U
            #EXT-X-MEDIA-SEQUENCE:7
            #EXT-X-KEY:METHOD=AES-256,URI="key"
            #EXTINF:4.0,
            seg7.ts
        """.trimIndent()
        val parsed = HlsParser.parse(live, "https://cdn.example.com/live.m3u8")
        assertTrue(parsed.isLive)
        assertTrue(parsed.isProtected)
    }
}
