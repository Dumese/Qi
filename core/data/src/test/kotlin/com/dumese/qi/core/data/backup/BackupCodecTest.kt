package com.dumese.qi.core.data.backup

import com.dumese.qi.core.model.BackupPayload
import com.dumese.qi.core.model.Bookmark
import com.dumese.qi.core.model.LocationProfile
import com.dumese.qi.core.model.ProxyNode
import com.dumese.qi.core.model.SearchEngine
import com.dumese.qi.core.model.UserSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
    fun `netscape bookmark export and import preserves folder hierarchy`() {
        val original = listOf(
            Bookmark(id = 1, parentId = null, isFolder = true, title = "Dev & Tools", position = 0, createdAt = 1_700_000_000_000L),
            Bookmark(id = 2, parentId = 1, isFolder = true, title = "Android", position = 0, createdAt = 1_700_000_001_000L),
            Bookmark(id = 3, parentId = 2, isFolder = false, title = "Docs", url = "https://developer.android.com", position = 0, createdAt = 1_700_000_002_000L),
            Bookmark(id = 4, parentId = null, isFolder = false, title = "Root Link", url = "https://example.org", position = 1, createdAt = 1_700_000_003_000L),
        )
        val html = NetscapeBookmarkCodec.export(original)
        assertTrue(html.contains("<H3"))
        val tree = NetscapeBookmarkCodec.importTree(html)
        assertEquals(2, tree.size)
        val devFolder = tree.first { it.isFolder }
        assertEquals("Dev & Tools", devFolder.title)
        val androidFolder = devFolder.children.single()
        assertTrue(androidFolder.isFolder)
        assertEquals("Android", androidFolder.title)
        assertEquals("https://developer.android.com", androidFolder.children.single().url)
        val rootLink = tree.first { !it.isFolder }
        assertEquals("https://example.org", rootLink.url)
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

    @Test
    fun `json backup rejects malformed and unsupported schema documents`() {
        expectInvalidBackup("not json")
        expectInvalidBackup("[]")
        expectInvalidBackup("{}")
        expectInvalidBackup("""{"schemaVersion":null}""")
        expectInvalidBackup("""{"schemaVersion":true}""")
        expectInvalidBackup("""{"schemaVersion":1.5}""")
        expectInvalidBackup("""{"schemaVersion":[]}""")
        expectInvalidBackup("""{"schemaVersion":{}}""")
        expectInvalidBackup("""{"schemaVersion":2}""")
        expectInvalidBackup("""{"schemaVersion":"1"}""")
    }

    @Test
    fun `json backup validates duplicate identifiers and proxy outbound json`() {
        val duplicateEngineId = BackupPayload(
            customSearchEngines = listOf(
                SearchEngine(id = 1, name = "One", template = "https://example.com/?q=%s"),
                SearchEngine(id = 1, name = "Two", template = "https://example.org/?q=%s"),
            ),
        )
        val duplicateNodeId = BackupPayload(
            proxyNodes = listOf(
                validProxyNode(id = 3),
                validProxyNode(id = 3).copy(name = "Other"),
            ),
        )
        val invalidOutbound = BackupPayload(
            proxyNodes = listOf(validProxyNode(id = 4).copy(outboundJson = "{]")),
        )
        val nonObjectOutbound = BackupPayload(
            proxyNodes = listOf(validProxyNode(id = 5).copy(outboundJson = "[]")),
        )
        val blankTypeOutbound = BackupPayload(
            proxyNodes = listOf(
                validProxyNode(id = 6).copy(outboundJson = """{"type":"","server":"127.0.0.1"}"""),
            ),
        )
        val numericTypeOutbound = BackupPayload(
            proxyNodes = listOf(
                validProxyNode(id = 7).copy(outboundJson = """{"type":1,"server":"127.0.0.1"}"""),
            ),
        )

        expectInvalidBackup(JsonBackupCodec.encode(duplicateEngineId))
        expectInvalidBackup(JsonBackupCodec.encode(duplicateNodeId))
        expectInvalidBackup(JsonBackupCodec.encode(invalidOutbound))
        expectInvalidBackup(JsonBackupCodec.encode(nonObjectOutbound))
        expectInvalidBackup(JsonBackupCodec.encode(blankTypeOutbound))
        expectInvalidBackup(JsonBackupCodec.encode(numericTypeOutbound))
    }

    @Test
    fun `json backup validates location profile ranges and tags`() {
        val invalidLatitude = BackupPayload(
            locationProfiles = listOf(
                LocationProfile(id = 1, name = "Out of range", latitude = 91.0, longitude = 0.0),
            ),
        )
        val invalidTimeZone = BackupPayload(
            locationProfiles = listOf(
                LocationProfile(id = 3, name = "Bad zone", latitude = 0.0, longitude = 0.0, timeZone = "Mars/Olympus"),
            ),
        )
        val invalidLocale = BackupPayload(
            locationProfiles = listOf(
                LocationProfile(id = 4, name = "Bad locale", latitude = 0.0, longitude = 0.0, locale = "not_a_locale"),
            ),
        )

        expectInvalidBackup(JsonBackupCodec.encode(invalidLatitude))
        expectInvalidBackup(JsonBackupCodec.encode(invalidTimeZone))
        expectInvalidBackup(JsonBackupCodec.encode(invalidLocale))

        val valid = BackupPayload(
            locationProfiles = listOf(
                LocationProfile(id = 2, name = "Infinite altitude", latitude = 0.0, longitude = 0.0),
            ),
        )
        val encoded = JsonBackupCodec.encode(valid)
        expectInvalidBackup(encoded.replace("\"altitude\": 0.0", "\"altitude\": 1e309"))
    }

    private fun validProxyNode(id: Long) = ProxyNode(
        id = id,
        name = "Node $id",
        protocol = "socks",
        outboundJson = """{"type":"socks","tag":"node-$id","server":"127.0.0.1","server_port":1080}""",
    )

    private fun expectInvalidBackup(raw: String) {
        val error = runCatching { JsonBackupCodec.decode(raw) }.exceptionOrNull()
        assertNotNull(error)
        assertTrue(error is IllegalArgumentException)
    }
}
