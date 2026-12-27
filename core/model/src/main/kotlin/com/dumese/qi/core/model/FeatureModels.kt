package com.dumese.qi.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class ResourceType {
    Video,
    Audio,
    Image,
    M3U8,
}

@Serializable
data class HlsVariant(
    val url: String,
    val bandwidth: Long = 0L,
    val resolution: String = "",
    val codecs: String = "",
    val audioGroup: String = "",
)

data class SniffedResource(
    val url: String,
    val type: ResourceType,
    val mime: String = "",
    val size: Long = -1L,
    val pageUrl: String = "",
    val referer: String = "",
    val requestHeaders: Map<String, String> = emptyMap(),
    val variants: List<HlsVariant> = emptyList(),
    val isProtected: Boolean = false,
    val isLive: Boolean = false,
    val discoveredAt: Long = System.currentTimeMillis(),
)

@Serializable
enum class PermissionPolicy {
    Ask,
    Allow,
    Deny,
}

@Serializable
enum class LocationSitePolicy {
    UseGlobal,
    UseProfile,
    UseReal,
    Block,
}

@Serializable
data class SiteSetting(
    val host: String,
    val adBlockEnabled: Boolean = true,
    val desktopMode: Boolean? = null,
    val forceDark: Boolean? = null,
    val externalAppAllowed: Boolean = false,
    val locationPolicy: LocationSitePolicy = LocationSitePolicy.UseGlobal,
    val locationProfileId: Long? = null,
    val cameraPermission: PermissionPolicy = PermissionPolicy.Ask,
    val microphonePermission: PermissionPolicy = PermissionPolicy.Ask,
    // Android WebView 无网页通知权限回调，此字段仅为兼容 v6 表结构与备份格式保留
    val notificationPermission: PermissionPolicy = PermissionPolicy.Ask,
)

@Serializable
data class FilterList(
    val id: Long = 0,
    val name: String,
    val url: String,
    val enabled: Boolean = true,
    val builtIn: Boolean = false,
    val etag: String? = null,
    val lastUpdatedAt: Long = 0L,
    val ruleCount: Int = 0,
)

@Serializable
data class ProxySubscription(
    val id: Long = 0,
    val name: String,
    val url: String,
    val updateIntervalHours: Int = 24,
    val updateViaProxy: Boolean = false,
    val lastUpdatedAt: Long = 0L,
    val lastAttemptAt: Long = 0L,
)

@Serializable
data class ProxyNode(
    val id: Long = 0,
    val subscriptionId: Long? = null,
    val name: String,
    val protocol: String,
    val outboundJson: String,
    val latencyMs: Int? = null,
    val position: Int = 0,
)

@Serializable
enum class ProxyRuntimeState {
    Stopped,
    Starting,
    Running,
    Error,
}

@Serializable
data class LocationProfile(
    val id: Long = 0,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val accuracy: Float = 15f,
    val altitude: Double = 0.0,
    val timeZone: String = "",
    val locale: String = "",
)

@Serializable
data class BackupPayload(
    val schemaVersion: Int = 1,
    val exportedAt: Long = System.currentTimeMillis(),
    val settings: UserSettings = UserSettings(),
    val customSearchEngines: List<SearchEngine> = emptyList(),
    val siteSettings: List<SiteSetting> = emptyList(),
    val filterLists: List<FilterList> = emptyList(),
    val proxySubscriptions: List<ProxySubscription> = emptyList(),
    val proxyNodes: List<ProxyNode> = emptyList(),
    val locationProfiles: List<LocationProfile> = emptyList(),
)
