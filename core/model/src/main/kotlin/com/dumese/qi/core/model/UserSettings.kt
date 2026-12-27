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
enum class ProxyDomainPolicy {
    Proxy,
    Direct,
}

@Serializable
data class PinnedShortcut(
    val host: String,
    val url: String,
    val title: String,
)

/** 标签分组色标，顺序与设计系统调色板一一对应。 */
@Serializable
enum class TabGroupColor {
    Blue,
    Teal,
    Green,
    Orange,
    Purple,
    Pink,
    ;

    companion object {
        /** 未手动指定色标时，按分组名稳定分配颜色。 */
        fun defaultFor(groupName: String): TabGroupColor {
            val size = entries.size
            val index = (groupName.hashCode() % size).let { if (it < 0) it + size else it }
            return entries[index]
        }
    }
}

@Serializable
data class LocationSettings(
    val enabled: Boolean = false,
    val activeProfileId: Long? = null,
    val customTiandituKey: String = "",
)

@Serializable
data class UserSettings(
    val searchEngineId: Long = 0L,
    // 默认关闭，避免地址栏输入在未确认前外发给搜索引擎（见 features.md 远程搜索建议）
    val searchSuggestionsEnabled: Boolean = false,
    val restoreTabsOnLaunch: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.System,
    val dynamicColor: Boolean = true,
    val webDarkMode: WebDarkMode = WebDarkMode.FollowApp,
    val toolbarAutoHide: Boolean = true,
    val bottomToolbar: Boolean = false,
    val textZoom: Int = 100,
    val hiddenShortcutHosts: Set<String> = emptySet(),
    val pinnedShortcuts: List<PinnedShortcut> = emptyList(),
    val adBlockEnabled: Boolean = true,
    val trackingProtection: Boolean = true,
    val blockThirdPartyCookies: Boolean = true,
    val safeBrowsing: Boolean = true,
    val webRtcLeakProtection: Boolean = true,
    val incognitoSecureFlag: Boolean = true,
    val incognitoLockEnabled: Boolean = false,
    val clearDataOnExit: Set<ClearDataType> = emptySet(),
    val downloadThreads: Int = 4,
    val maxConcurrentDownloads: Int = 3,
    val proxy: ProxySettings = ProxySettings(),
    val proxyDomainRules: Map<String, ProxyDomainPolicy> = emptyMap(),
    val tabGroupColors: Map<String, TabGroupColor> = emptyMap(),
    val location: LocationSettings = LocationSettings(),
)
