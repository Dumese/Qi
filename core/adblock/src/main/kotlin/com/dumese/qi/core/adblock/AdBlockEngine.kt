package com.dumese.qi.core.adblock

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

interface AdBlockEngine {
    val enabled: StateFlow<Boolean>
    val trackingProtectionEnabled: StateFlow<Boolean>
    val ruleCount: StateFlow<Int>

    fun setEnabled(value: Boolean)
    fun setTrackingProtectionEnabled(value: Boolean)
    fun setSiteWhitelisted(host: String, whitelisted: Boolean)
    fun isSiteWhitelisted(host: String): Boolean
    fun shouldBlock(url: String, pageUrl: String, resourceType: AdResourceType = AdResourceType.Other): Boolean
    fun cleanTrackingParams(url: String, pageHost: String): String
    fun getCosmeticCss(pageUrl: String): String
    fun reloadRules(rawLines: Iterable<String>)
}

@Singleton
class DefaultAdBlockEngine @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : AdBlockEngine {
    @Volatile
    private var bundledRules: List<String> = loadBundledRules()

    @Volatile
    private var engine: FilterEngine = FilterEngine(bundledRules)

    private val whitelistedHosts = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    private val _enabled = MutableStateFlow(true)
    override val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _trackingProtectionEnabled = MutableStateFlow(true)
    override val trackingProtectionEnabled: StateFlow<Boolean> = _trackingProtectionEnabled.asStateFlow()

    private val _ruleCount = MutableStateFlow(engine.ruleCount)
    override val ruleCount: StateFlow<Int> = _ruleCount.asStateFlow()

    private fun loadBundledRules(): List<String> {
        val fromAsset = runCatching {
            context.assets.open("adblock/engine.bin").use { input ->
                FilterEngineBinaryCodec.read(input)
            }
        }.getOrDefault(emptyList())
        return if (fromAsset.isNotEmpty()) {
            BuiltInAdRules.DEFAULT_RULES + fromAsset
        } else {
            BuiltInAdRules.DEFAULT_RULES
        }
    }

    override fun setEnabled(value: Boolean) {
        _enabled.value = value
    }

    override fun setTrackingProtectionEnabled(value: Boolean) {
        _trackingProtectionEnabled.value = value
    }

    private fun normalizeHost(host: String): String =
        host.trim().lowercase().removePrefix("www.")

    private fun extractNormalizedHost(url: String): String {
        val raw = runCatching { java.net.URI(url).host.orEmpty() }.getOrDefault("")
        return if (raw.isNotEmpty()) normalizeHost(raw) else ""
    }

    override fun setSiteWhitelisted(host: String, whitelisted: Boolean) {
        val h = normalizeHost(host)
        if (h.isEmpty()) return
        if (whitelisted) whitelistedHosts.add(h) else whitelistedHosts.remove(h)
    }

    override fun isSiteWhitelisted(host: String): Boolean {
        val h = normalizeHost(host)
        return h.isNotEmpty() && h in whitelistedHosts
    }

    override fun shouldBlock(
        url: String,
        pageUrl: String,
        resourceType: AdResourceType,
    ): Boolean {
        if (!_enabled.value) return false
        val pageHost = extractNormalizedHost(pageUrl)
        if (pageHost.isNotEmpty() && pageHost in whitelistedHosts) return false
        return engine.shouldBlock(url, pageUrl, resourceType)
    }

    override fun cleanTrackingParams(url: String, pageHost: String): String {
        if (!_trackingProtectionEnabled.value) return url
        val normalized = normalizeHost(pageHost)
        if (normalized.isNotEmpty() && normalized in whitelistedHosts) return url
        return TrackingParamCleaner.clean(url)
    }

    override fun getCosmeticCss(pageUrl: String): String {
        if (!_enabled.value) return ""
        val pageHost = extractNormalizedHost(pageUrl)
        if (pageHost.isNotEmpty() && pageHost in whitelistedHosts) return ""
        return engine.buildCosmeticCss(pageUrl)
    }

    override fun reloadRules(rawLines: Iterable<String>) {
        val next = FilterEngine(bundledRules + rawLines)
        engine = next
        _ruleCount.value = next.ruleCount
    }
}

object BuiltInAdRules {
    val DEFAULT_RULES: List<String> = listOf(
        "! Built-in baseline ad/tracking protection rules",
        "||doubleclick.net^",
        "||googlesyndication.com^",
        "||googleadservices.com^",
        "||google-analytics.com^",
        "||googletagmanager.com^",
        "||adservice.google.com^",
        "||pagead2.googlesyndication.com^",
        "||ads.pubmatic.com^",
        "||adnxs.com^",
        "||taboola.com^",
        "||outbrain.com^",
        "||criteo.com^",
        "||scorecardresearch.com^",
        "||quantserve.com^",
        "||hotjar.com^",
        "||pos.baidu.com^",
        "||cpro.baidu.com^",
        "||hm.baidu.com^",
        "||tanx.com^",
        "||umeng.com^",
        "||cnzz.com^",
        "||adsrvr.org^",
        "||amazon-adsystem.com^",
        "||facebook.net/en_US/fbevents.js",
        "||connect.facebook.net/*/fbevents.js",
        "||bat.bing.com^",
        "||analytics.tiktok.com^",
        "||sentry.io^",
        "##.adsbygoogle",
        "##.ad-banner",
        "##.ad-container",
        "##[id^=\"google_ads_\"]",
    )
}
