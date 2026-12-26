package com.dumese.qi.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class ThemeMode {
    System,
    Light,
    Dark,
}

@Serializable
enum class WebDarkMode {
    Off,
    FollowApp,
    ForceDark,
}

@Serializable
enum class ClearDataType {
    History,
    CookiesAndSiteData,
    Cache,
    DownloadRecords,
}

@Serializable
enum class ProxyMode {
    Rule,
    Global,
    Direct,
}

@Serializable
data class ProxySettings(
    val enabled: Boolean = false,
    val mode: ProxyMode = ProxyMode.Rule,
    val selectedNodeId: Long? = null,
    val autoSelect: Boolean = false,
    val allowPinSha256Insecure: Boolean = false,
)

@Serializable
data class LocationSettings(
    val enabled: Boolean = false,
    val activeProfileId: Long? = null,
    val customTiandituKey: String = "",
)

@Serializable
data class UserSettings(
    val searchEngineId: Long = 0L,
    val restoreTabsOnLaunch: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.System,
    val dynamicColor: Boolean = true,
    val webDarkMode: WebDarkMode = WebDarkMode.FollowApp,
    val toolbarAutoHide: Boolean = true,
    val bottomToolbar: Boolean = false,
    val textZoom: Int = 100,
    val hiddenShortcutHosts: Set<String> = emptySet(),
    val adBlockEnabled: Boolean = true,
    val trackingProtection: Boolean = true,
    val blockThirdPartyCookies: Boolean = true,
    val safeBrowsing: Boolean = true,
    val webRtcLeakProtection: Boolean = true,
    val incognitoSecureFlag: Boolean = true,
    val clearDataOnExit: Set<ClearDataType> = emptySet(),
    val downloadThreads: Int = 4,
    val maxConcurrentDownloads: Int = 3,
    val proxy: ProxySettings = ProxySettings(),
    val location: LocationSettings = LocationSettings(),
)
