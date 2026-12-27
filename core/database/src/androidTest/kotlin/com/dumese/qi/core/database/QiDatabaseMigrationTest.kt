package com.dumese.qi.core.database

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class QiDatabaseMigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        QiDatabase::class.java,
    )

    @Test
    fun migrateAllVersionsFrom1To6_validatesSchema() {
        helper.createDatabase(TEST_DB_PREFIX + "1_6", 1).close()

        Room.databaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            QiDatabase::class.java,
            TEST_DB_PREFIX + "1_6",
        )
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
            .build()
            .apply {
                openHelper.writableDatabase.close()
                close()
            }
    }

    @Test
    fun migrate4To5_createsFtsSyncTriggersAndSyncsChanges() {
        val dbName = TEST_DB_PREFIX + "4_5"
        helper.createDatabase(dbName, 4).use { db ->
            db.execSQL(
                """
                INSERT INTO history (id, url, title, visitCount, lastVisitAt)
                VALUES (1, 'https://alpha.example', 'Alpha Initial', 1, 1000)
                """.trimIndent(),
            )
        }

        helper.runMigrationsAndValidate(dbName, 5, true, MIGRATION_4_5).use { db ->
            assertEquals(1, countFtsMatches(db, "Alpha"))

            db.execSQL(
                """
                INSERT INTO history (id, url, title, visitCount, lastVisitAt)
                VALUES (2, 'https://beta.example', 'Beta Added', 1, 2000)
                """.trimIndent(),
            )
            assertEquals(1, countFtsMatches(db, "Beta"))

            db.execSQL("UPDATE history SET title = 'Alpha Updated' WHERE id = 1")
            assertEquals(0, countFtsMatches(db, "Initial"))
            assertEquals(1, countFtsMatches(db, "Updated"))

            db.execSQL("DELETE FROM history WHERE id = 2")
            assertEquals(0, countFtsMatches(db, "Beta"))
        }
    }

    @Test
    fun migrate5To6_preservesExistingDataAndSetsDefaults() {
        val dbName = TEST_DB_PREFIX + "5_6"
        helper.createDatabase(dbName, 5).use { db ->
            db.execSQL(
                """
                INSERT INTO site_settings (
                    host, adBlockEnabled, desktopMode, forceDark,
                    externalAppAllowed, locationPolicy, locationProfileId
                ) VALUES ('example.com', 0, 1, 0, 1, 'UseProfile', 7)
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO proxy_subscriptions (
                    id, name, url, updateIntervalHours, updateViaProxy, lastUpdatedAt
                ) VALUES (3, 'SubA', 'https://sub.example/list', 12, 1, 9999)
                """.trimIndent(),
            )
        }

        helper.runMigrationsAndValidate(dbName, 6, true, MIGRATION_5_6).use { db ->
            db.query(
                """
                SELECT host, adBlockEnabled, externalAppAllowed, locationProfileId,
                       cameraPermission, microphonePermission, notificationPermission
                FROM site_settings
                WHERE host = 'example.com'
                """.trimIndent(),
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("example.com", cursor.getString(0))
                assertEquals(0, cursor.getInt(1))
                assertEquals(1, cursor.getInt(2))
                assertEquals(7L, cursor.getLong(3))
                assertEquals("Ask", cursor.getString(4))
                assertEquals("Ask", cursor.getString(5))
                assertEquals("Ask", cursor.getString(6))
            }

            db.query(
                "SELECT id, name, lastUpdatedAt, lastAttemptAt FROM proxy_subscriptions WHERE id = 3",
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(3L, cursor.getLong(0))
                assertEquals("SubA", cursor.getString(1))
                assertEquals(9999L, cursor.getLong(2))
                assertEquals(0L, cursor.getLong(3))
            }
        }
    }

    private fun countFtsMatches(db: androidx.sqlite.db.SupportSQLiteDatabase, query: String): Int {
        db.query("SELECT COUNT(*) FROM history_fts WHERE history_fts MATCH ?", arrayOf(query)).use { c ->
            assertTrue(c.moveToFirst())
            return c.getInt(0)
        }
    }

    companion object {
        private const val TEST_DB_PREFIX = "qi_migration_test_"
    }
}
