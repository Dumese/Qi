package com.dumese.qi.feature.proxy

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
data object ProxyNavKey : NavKey

fun EntryProviderScope<NavKey>.proxyEntries(
    onBack: () -> Unit = {},
) {
    entry<ProxyNavKey> {
        ProxyRoute(onBack = onBack)
    }
}
