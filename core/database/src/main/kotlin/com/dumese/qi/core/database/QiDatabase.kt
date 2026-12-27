package com.dumese.qi.core.database

import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.dumese.qi.core.database.dao.BookmarkDao
import com.dumese.qi.core.database.dao.DownloadDao
import com.dumese.qi.core.database.dao.FilterListDao
import com.dumese.qi.core.database.dao.HistoryDao
import com.dumese.qi.core.database.dao.LocationProfileDao
import com.dumese.qi.core.database.dao.ProxyDao
import com.dumese.qi.core.database.dao.SearchEngineDao
import com.dumese.qi.core.database.dao.SiteSettingDao
import com.dumese.qi.core.database.dao.TabDao
import com.dumese.qi.core.database.entity.BookmarkEntity
import com.dumese.qi.core.database.entity.DownloadChunkEntity
import com.dumese.qi.core.database.entity.DownloadTaskEntity
import com.dumese.qi.core.database.entity.FilterListEntity
import com.dumese.qi.core.database.entity.HistoryEntity
import com.dumese.qi.core.database.entity.HistoryFtsEntity
import com.dumese.qi.core.database.entity.LocationProfileEntity
import com.dumese.qi.core.database.entity.ProxyNodeEntity
import com.dumese.qi.core.database.entity.ProxySubscriptionEntity
import com.dumese.qi.core.database.entity.SiteSettingEntity
import com.dumese.qi.core.database.entity.TabEntity

@Entity(tableName = "search_engines")
data class SearchEngineEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val template: String,
    val builtIn: Boolean,
)

@Database(
    entities = [
        SearchEngineEntity::class,
        TabEntity::class,
        BookmarkEntity::class,
        HistoryEntity::class,
        HistoryFtsEntity::class,
        DownloadTaskEntity::class,
        DownloadChunkEntity::class,
        SiteSettingEntity::class,
        FilterListEntity::class,
        ProxySubscriptionEntity::class,
        ProxyNodeEntity::class,
        LocationProfileEntity::class,
    ],
    version = 6,
    exportSchema = true,
)
abstract class QiDatabase : RoomDatabase() {
    abstract fun tabDao(): TabDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun historyDao(): HistoryDao
    abstract fun downloadDao(): DownloadDao
    abstract fun siteSettingDao(): SiteSettingDao
    abstract fun filterListDao(): FilterListDao
    abstract fun proxyDao(): ProxyDao
    abstract fun locationProfileDao(): LocationProfileDao
    abstract fun searchEngineDao(): SearchEngineDao
}

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `tabs` (
                `id` TEXT NOT NULL,
                `url` TEXT NOT NULL,
                `title` TEXT NOT NULL,
                `parentId` TEXT,
                `groupId` TEXT,
                `position` INTEGER NOT NULL,
                `lastActiveAt` INTEGER NOT NULL,
                `stateBlob` BLOB,
                `isDesktopMode` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `bookmarks` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `parentId` INTEGER,
                `isFolder` INTEGER NOT NULL,
                `title` TEXT NOT NULL,
                `url` TEXT NOT NULL,
                `position` INTEGER NOT NULL,
                `createdAt` INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_bookmarks_parentId` ON `bookmarks` (`parentId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_bookmarks_url` ON `bookmarks` (`url`)")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `history` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `url` TEXT NOT NULL,
                `title` TEXT NOT NULL,
                `visitCount` INTEGER NOT NULL,
                `lastVisitAt` INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_history_url` ON `history` (`url`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_history_lastVisitAt` ON `history` (`lastVisitAt`)")
    }
}

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `download_tasks` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `type` TEXT NOT NULL,
                `url` TEXT NOT NULL,
                `fileName` TEXT NOT NULL,
                `mime` TEXT NOT NULL,
                `totalBytes` INTEGER NOT NULL,
                `downloadedBytes` INTEGER NOT NULL,
                `status` TEXT NOT NULL,
                `threadCount` INTEGER NOT NULL,
                `headersJson` TEXT NOT NULL,
                `etag` TEXT,
                `lastModified` TEXT,
                `supportsRange` INTEGER NOT NULL,
                `destUri` TEXT,
                `isIncognito` INTEGER NOT NULL,
                `error` TEXT,
                `createdAt` INTEGER NOT NULL,
                `completedAt` INTEGER
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_download_tasks_status` ON `download_tasks` (`status`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_download_tasks_createdAt` ON `download_tasks` (`createdAt`)")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `download_chunks` (
                `taskId` INTEGER NOT NULL,
                `chunkIndex` INTEGER NOT NULL,
                `startByte` INTEGER NOT NULL,
                `endByte` INTEGER NOT NULL,
                `downloaded` INTEGER NOT NULL,
                PRIMARY KEY(`taskId`, `chunkIndex`)
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_download_chunks_taskId` ON `download_chunks` (`taskId`)")
    }
}

val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `site_settings` (
                `host` TEXT NOT NULL,
                `adBlockEnabled` INTEGER NOT NULL,
                `desktopMode` INTEGER,
                `forceDark` INTEGER,
                `externalAppAllowed` INTEGER NOT NULL,
                `locationPolicy` TEXT NOT NULL,
                `locationProfileId` INTEGER,
                PRIMARY KEY(`host`)
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `filter_lists` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `url` TEXT NOT NULL,
                `enabled` INTEGER NOT NULL,
                `builtIn` INTEGER NOT NULL,
                `etag` TEXT,
                `lastUpdatedAt` INTEGER NOT NULL,
                `ruleCount` INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `proxy_subscriptions` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `url` TEXT NOT NULL,
                `updateIntervalHours` INTEGER NOT NULL,
                `updateViaProxy` INTEGER NOT NULL,
                `lastUpdatedAt` INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `proxy_nodes` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `subscriptionId` INTEGER,
                `name` TEXT NOT NULL,
                `protocol` TEXT NOT NULL,
                `outboundJson` TEXT NOT NULL,
                `latencyMs` INTEGER,
                `position` INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_proxy_nodes_subscriptionId` ON `proxy_nodes` (`subscriptionId`)")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `location_profiles` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `latitude` REAL NOT NULL,
                `longitude` REAL NOT NULL,
                `accuracy` REAL NOT NULL,
                `altitude` REAL NOT NULL,
                `timeZone` TEXT NOT NULL,
                `locale` TEXT NOT NULL
            )
            """.trimIndent(),
        )
    }
}

val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE VIRTUAL TABLE IF NOT EXISTS `history_fts`
            USING FTS4(`title` TEXT NOT NULL, `url` TEXT NOT NULL, content=`history`)
            """.trimIndent(),
        )
        db.execSQL("INSERT INTO `history_fts`(`history_fts`) VALUES('rebuild')")
        db.execSQL(
            "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_history_fts_BEFORE_UPDATE " +
                "BEFORE UPDATE ON `history` BEGIN DELETE FROM `history_fts` WHERE `docid`=OLD.`rowid`; END",
        )
        db.execSQL(
            "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_history_fts_BEFORE_DELETE " +
                "BEFORE DELETE ON `history` BEGIN DELETE FROM `history_fts` WHERE `docid`=OLD.`rowid`; END",
        )
        db.execSQL(
            "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_history_fts_AFTER_UPDATE " +
                "AFTER UPDATE ON `history` BEGIN INSERT INTO `history_fts`(`docid`, `title`, `url`) " +
                "VALUES (NEW.`rowid`, NEW.`title`, NEW.`url`); END",
        )
        db.execSQL(
            "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_history_fts_AFTER_INSERT " +
                "AFTER INSERT ON `history` BEGIN INSERT INTO `history_fts`(`docid`, `title`, `url`) " +
                "VALUES (NEW.`rowid`, NEW.`title`, NEW.`url`); END",
        )
    }
}

val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `site_settings_new` (
                `host` TEXT NOT NULL,
                `adBlockEnabled` INTEGER NOT NULL,
                `desktopMode` INTEGER,
                `forceDark` INTEGER,
                `externalAppAllowed` INTEGER NOT NULL,
                `locationPolicy` TEXT NOT NULL,
                `locationProfileId` INTEGER,
                `cameraPermission` TEXT NOT NULL,
                `microphonePermission` TEXT NOT NULL,
                `notificationPermission` TEXT NOT NULL,
                PRIMARY KEY(`host`)
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            INSERT INTO `site_settings_new` (
                `host`, `adBlockEnabled`, `desktopMode`, `forceDark`, `externalAppAllowed`,
                `locationPolicy`, `locationProfileId`, `cameraPermission`, `microphonePermission`,
                `notificationPermission`
            )
            SELECT
                `host`, `adBlockEnabled`, `desktopMode`, `forceDark`, `externalAppAllowed`,
                `locationPolicy`, `locationProfileId`, 'Ask', 'Ask', 'Ask'
            FROM `site_settings`
            """.trimIndent(),
        )
        db.execSQL("DROP TABLE `site_settings`")
        db.execSQL("ALTER TABLE `site_settings_new` RENAME TO `site_settings`")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `proxy_subscriptions_new` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `url` TEXT NOT NULL,
                `updateIntervalHours` INTEGER NOT NULL,
                `updateViaProxy` INTEGER NOT NULL,
                `lastUpdatedAt` INTEGER NOT NULL,
                `lastAttemptAt` INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            INSERT INTO `proxy_subscriptions_new` (
                `id`, `name`, `url`, `updateIntervalHours`, `updateViaProxy`,
                `lastUpdatedAt`, `lastAttemptAt`
            )
            SELECT
                `id`, `name`, `url`, `updateIntervalHours`, `updateViaProxy`,
                `lastUpdatedAt`, 0
            FROM `proxy_subscriptions`
            """.trimIndent(),
        )
        db.execSQL("DROP TABLE `proxy_subscriptions`")
        db.execSQL("ALTER TABLE `proxy_subscriptions_new` RENAME TO `proxy_subscriptions`")
    }
}
