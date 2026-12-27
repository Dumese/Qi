package com.dumese.qi.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "tabs")
data class TabEntity(
    @PrimaryKey val id: String,
    val url: String,
    val title: String,
    val parentId: String? = null,
    val groupId: String? = null,
    val position: Int = 0,
    val lastActiveAt: Long = 0,
    @ColumnInfo(typeAffinity = ColumnInfo.BLOB)
    val stateBlob: ByteArray? = null,
    val isDesktopMode: Boolean = false,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TabEntity) return false
        return id == other.id &&
            url == other.url &&
            title == other.title &&
            parentId == other.parentId &&
            groupId == other.groupId &&
            position == other.position &&
            lastActiveAt == other.lastActiveAt &&
            isDesktopMode == other.isDesktopMode &&
            stateBlob.contentEquals(other.stateBlob)
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + url.hashCode()
        result = 31 * result + title.hashCode()
        result = 31 * result + (parentId?.hashCode() ?: 0)
        result = 31 * result + (groupId?.hashCode() ?: 0)
        result = 31 * result + position
        result = 31 * result + lastActiveAt.hashCode()
        result = 31 * result + (stateBlob?.contentHashCode() ?: 0)
        result = 31 * result + isDesktopMode.hashCode()
        return result
    }
}

@Entity(
    tableName = "bookmarks",
    indices = [
        Index(value = ["parentId"]),
        Index(value = ["url"]),
    ],
)
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val parentId: Long? = null,
    val isFolder: Boolean = false,
    val title: String,
    val url: String = "",
    val position: Int = 0,
    val createdAt: Long = 0,
)

@Entity(
    tableName = "history",
    indices = [
        Index(value = ["url"], unique = true),
        Index(value = ["lastVisitAt"]),
    ],
)
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val url: String,
    val title: String,
    val visitCount: Int = 1,
    val lastVisitAt: Long = 0,
)

@Fts4(contentEntity = HistoryEntity::class)
@Entity(tableName = "history_fts")
data class HistoryFtsEntity(
    val title: String,
    val url: String,
)

@Entity(
    tableName = "download_tasks",
    indices = [
        Index(value = ["status"]),
        Index(value = ["createdAt"]),
    ],
)
data class DownloadTaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String = "HTTP",
    val url: String,
    val fileName: String,
    val mime: String = "",
    val totalBytes: Long = -1L,
    val downloadedBytes: Long = 0L,
    val status: String = "Queued",
    val threadCount: Int = 4,
    val headersJson: String = "{}",
    val etag: String? = null,
    val lastModified: String? = null,
    val supportsRange: Boolean = false,
    val destUri: String? = null,
    val isIncognito: Boolean = false,
    val error: String? = null,
    val createdAt: Long = 0,
    val completedAt: Long? = null,
)

@Entity(
    tableName = "download_chunks",
    primaryKeys = ["taskId", "chunkIndex"],
    indices = [Index(value = ["taskId"])],
)
data class DownloadChunkEntity(
    val taskId: Long,
    val chunkIndex: Int,
    val startByte: Long,
    val endByte: Long,
    val downloaded: Long = 0L,
)

@Entity(tableName = "site_settings")
data class SiteSettingEntity(
    @PrimaryKey val host: String,
    val adBlockEnabled: Boolean = true,
    val desktopMode: Boolean? = null,
    val forceDark: Boolean? = null,
    val externalAppAllowed: Boolean = false,
    val locationPolicy: String = "UseGlobal",
    val locationProfileId: Long? = null,
    val cameraPermission: String = "Ask",
    val microphonePermission: String = "Ask",
    val notificationPermission: String = "Ask",
)

@Entity(tableName = "filter_lists")
data class FilterListEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val url: String,
    val enabled: Boolean = true,
    val builtIn: Boolean = false,
    val etag: String? = null,
    val lastUpdatedAt: Long = 0L,
    val ruleCount: Int = 0,
)

@Entity(tableName = "proxy_subscriptions")
data class ProxySubscriptionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val url: String,
    val updateIntervalHours: Int = 24,
    val updateViaProxy: Boolean = false,
    val lastUpdatedAt: Long = 0L,
    val lastAttemptAt: Long = 0L,
)

@Entity(
    tableName = "proxy_nodes",
    indices = [Index(value = ["subscriptionId"])],
)
data class ProxyNodeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val subscriptionId: Long? = null,
    val name: String,
    val protocol: String,
    val outboundJson: String,
    val latencyMs: Int? = null,
    val position: Int = 0,
)

@Entity(tableName = "location_profiles")
data class LocationProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val accuracy: Float = 15f,
    val altitude: Double = 0.0,
    val timeZone: String = "",
    val locale: String = "",
)
