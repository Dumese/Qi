package com.dumese.qi.core.data.backup

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.dumese.qi.core.database.QiDatabase
import com.dumese.qi.core.database.SearchEngineEntity
import com.dumese.qi.core.database.entity.LocationProfileEntity
import com.dumese.qi.core.database.entity.SiteSettingEntity
import com.dumese.qi.core.model.BackupPayload
import com.dumese.qi.core.model.LocationProfile
import com.dumese.qi.core.model.LocationSettings
import com.dumese.qi.core.model.LocationSitePolicy
import com.dumese.qi.core.model.PermissionPolicy
import com.dumese.qi.core.model.ProxyNode
import com.dumese.qi.core.model.ProxySettings
import com.dumese.qi.core.model.ProxySubscription
import com.dumese.qi.core.model.SearchEngine
import com.dumese.qi.core.model.SiteSetting
import com.dumese.qi.core.model.UserSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BackupRestoreServiceTest {
    private lateinit var db: QiDatabase
    private lateinit var service: BackupRestoreService

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            QiDatabase::class.java,
        ).allowMainThreadQueries().build()
        service = BackupRestoreService(
            database = db,
            searchEngineDao = db.searchEngineDao(),
            siteSettingDao = db.siteSettingDao(),
            filterListDao = db.filterListDao(),
            proxyDao = db.proxyDao(),
            locationProfileDao = db.locationProfileDao(),
            ioDispatcher = Dispatchers.IO,
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun restoreReplaceExisting_remapsAllForeignKeyReferences() = runTest {
        db.locationProfileDao().insert(
            LocationProfileEntity(name = "OldProfile", latitude = 1.0, longitude = 1.0),
        )
        db.siteSettingDao().upsert(SiteSettingEntity(host = "old.example"))
        db.searchEngineDao().insert(
            SearchEngineEntity(name = "OldEngine", template = "https://old.example/?q=%s", builtIn = false),
        )

        val payload = BackupPayload(
            schemaVersion = 1,
            settings = UserSettings(
                searchEngineId = 10042L,
                proxy = ProxySettings(selectedNodeId = 99L),
                location = LocationSettings(activeProfileId = 77L),
            ),
            customSearchEngines = listOf(
                SearchEngine(id = 10042L, name = "Custom", template = "https://search.example/?q=%s"),
            ),
            locationProfiles = listOf(
                LocationProfile(
                    id = 77L,
                    name = "Tokyo",
                    latitude = 35.68,
                    longitude = 139.76,
                    accuracy = 12f,
                    altitude = 10.0,
                    timeZone = "Asia/Tokyo",
                    locale = "ja-JP",
                ),
            ),
            siteSettings = listOf(
                SiteSetting(
                    host = "Example.COM",
                    adBlockEnabled = false,
                    locationPolicy = LocationSitePolicy.UseProfile,
                    locationProfileId = 77L,
                    cameraPermission = PermissionPolicy.Allow,
                    microphonePermission = PermissionPolicy.Deny,
                ),
            ),
            proxySubscriptions = listOf(
                ProxySubscription(id = 55L, name = "Sub", url = "https://sub.example/list"),
            ),
            proxyNodes = listOf(
                ProxyNode(
                    id = 99L,
                    subscriptionId = 55L,
                    name = "NodeA",
                    protocol = "SOCKS5",
                    outboundJson = """{"type":"socks","tag":"NodeA","server":"127.0.0.1","server_port":1080}""",
                ),
            ),
        )

        val result = service.restore(payload, replaceExisting = true)

        val profiles = db.locationProfileDao().getAll()
        assertEquals(1, profiles.size)
        val newProfileId = profiles.single().id
        assertNotEquals(77L, newProfileId)
        assertEquals(newProfileId, result.settings.location.activeProfileId)

        val site = db.siteSettingDao().get("example.com")
        assertNotNull(site)
        assertEquals(newProfileId, site!!.locationProfileId)
        assertEquals("Allow", site.cameraPermission)
        assertEquals("Deny", site.microphonePermission)
        assertEquals(null, db.siteSettingDao().get("old.example"))

        val subs = db.proxyDao().getSubscriptions()
        val nodes = db.proxyDao().getNodes()
        assertEquals(1, subs.size)
        assertEquals(1, nodes.size)
        assertEquals(subs.single().id, nodes.single().subscriptionId)
        assertEquals(nodes.single().id, result.settings.proxy.selectedNodeId)

        val engines = db.searchEngineDao().getAll()
        assertEquals(1, engines.size)
        assertEquals(10_000L + engines.single().id, result.settings.searchEngineId)
    }

    @Test
    fun restoreWithInvalidPayload_leavesExistingDatabaseUntouched() = runTest {
        db.siteSettingDao().upsert(SiteSettingEntity(host = "keep.example"))
        val badPayload = BackupPayload(
            schemaVersion = 99,
            siteSettings = listOf(SiteSetting(host = "should-not-exist.example")),
        )

        val failed = runCatching { service.restore(badPayload, replaceExisting = true) }.isFailure
        assertTrue(failed)
        assertNotNull(db.siteSettingDao().get("keep.example"))
        assertEquals(null, db.siteSettingDao().get("should-not-exist.example"))
    }
}
