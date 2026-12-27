package com.dumese.qi.feature.browser

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
data object BrowserNavKey : NavKey

fun EntryProviderScope<NavKey>.browserEntries(
    isSystemBarsActive: () -> Boolean = { true },
    onOpenTabs: () -> Unit = {},
    onOpenBookmarks: () -> Unit = {},
    onOpenHistory: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onOpenSniffer: () -> Unit = {},
    onOpenProxy: () -> Unit = {},
    onOpenLocation: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenSiteSettings: () -> Unit = {},
) {
    entry<BrowserNavKey> {
        BrowserRoute(
            isSystemBarsActive = isSystemBarsActive(),
            onOpenTabs = onOpenTabs,
            onOpenBookmarks = onOpenBookmarks,
            onOpenHistory = onOpenHistory,
            onOpenDownloads = onOpenDownloads,
            onOpenSniffer = onOpenSniffer,
            onOpenProxy = onOpenProxy,
            onOpenLocation = onOpenLocation,
            onOpenSettings = onOpenSettings,
            onOpenSiteSettings = onOpenSiteSettings,
        )
    }
}
