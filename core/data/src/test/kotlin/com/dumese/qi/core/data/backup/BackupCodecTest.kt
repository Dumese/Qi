package com.dumese.qi.core.data.backup

import com.dumese.qi.core.model.BackupPayload
import com.dumese.qi.core.model.Bookmark
import com.dumese.qi.core.model.LocationProfile
import com.dumese.qi.core.model.UserSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCodecTest {
    @Test
    fun `netscape bookmark export and import roundtrip`() {
        val original = listOf(
            Bookmark(id = 1, title = "Example & Docs", url = "https://example.com/?a=1&b=2", createdAt = 1_700_000_000_000L),
            Bookmark(id = 2, title = "Qi Browser", url = "https://qi.dev", createdAt = 1_700_000_001_000L),
        )
        val html = NetscapeBookmarkCodec.export(original)
        assertTrue(html.contains("NETSCAPE-Bookmark-file-1"))
        val imported = NetscapeBookmarkCodec.import(html)
        assertEquals(2, imported.size)
        assertEquals("https://example.com/?a=1&b=2", imported[0].url)
        assertEquals("Example & Docs", imported[0].title)
        assertEquals("https://qi.dev", imported[1].url)
    }

    @Test
    fun `json backup encode and decode roundtrip`() {
        val payload = BackupPayload(
            schemaVersion = 1,
            settings = UserSettings(downloadThreads = 8, adBlockEnabled = false),
            locationProfiles = listOf(
                LocationProfile(id = 1, name = "Beijing", latitude = 39.9087, longitude = 116.3975, timeZone = "Asia/Shanghai"),
            ),
        )
        val encoded = JsonBackupCodec.encode(payload)
        val decoded = JsonBackupCodec.decode(encoded)
        assertEquals(8, decoded.settings.downloadThreads)
        assertEquals(false, decoded.settings.adBlockEnabled)
        assertEquals("Beijing", decoded.locationProfiles.single().name)
    }
}
