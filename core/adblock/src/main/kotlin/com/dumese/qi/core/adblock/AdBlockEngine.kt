package com.dumese.qi.core.adblock

import android.content.Context
import com.dumese.qi.core.common.dispatcher.DefaultDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

interface AdBlockEngine {
    val enabled: StateFlow<Boolean>
    val trackingProtectionEnabled: StateFlow<Boolean>
    val ruleCount: StateFlow<Int>

    fun setEnabled(value: Boolean)
    fun setTrackingProtectionEnabled(value: Boolean)
    fun setSiteWhitelisted(host: String, whitelisted: Boolean)
    fun setIncognitoSiteWhitelisted(host: String, whitelisted: Boolean)
    fun clearSiteWhitelist()
    fun clearIncognitoSessionState()
    fun isSiteWhitelisted(host: String, isIncognito: Boolean = false): Boolean
    fun allowRequestHost(host: String, isIncognito: Boolean = false)
    fun isRequestHostAllowed(host: String, isIncognito: Boolean = false): Boolean
    fun shouldBlock(
        url: String,
        pageUrl: String,
        resourceType: AdResourceType = AdResourceType.Other,
        isIncognito: Boolean = false,
    ): Boolean
    fun cleanTrackingParams(
        url: String,
        pageHost: String,
        isIncognito: Boolean = false,
    ): String
    fun getCosmeticCss(pageUrl: String, isIncognito: Boolean = false): String
    suspend fun reloadRules(rawLines: Iterable<String>)
}

@Singleton
class DefaultAdBlockEngine @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) : AdBlockEngine {
    @Volatile
    private var engine: FilterEngine = FilterEngine(BuiltInAdRules.DEFAULT_RULES)

    private val whitelistedHosts = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val incognitoWhitelistedHosts = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val allowedRequestHosts = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val incognitoAllowedRequestHosts = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val engineMutex = Mutex()
    private val engineScope = CoroutineScope(SupervisorJob() + defaultDispatcher)
    private val bundledAssetRules = CompletableDeferred<List<String>>()
    private val reloadRequestCounter = AtomicLong(0)
    private var lastAppliedReloadRequest = 0L

    private val _enabled = MutableStateFlow(true)
    override val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _trackingProtectionEnabled = MutableStateFlow(true)
    override val trackingProtectionEnabled: StateFlow<Boolean> = _trackingProtectionEnabled.asStateFlow()

    private val _ruleCount = MutableStateFlow(engine.ruleCount)
    override val ruleCount: StateFlow<Int> = _ruleCount.asStateFlow()

    init {
        engineScope.launch {
            val assetRules = runCatching {
                loadBundledAssetRules()
            }.getOrDefault(emptyList())
            bundledAssetRules.complete(assetRules)
            engineMutex.withLock {
                if (reloadRequestCounter.get() == 0L) {
                    replaceEngineLocked(BuiltInAdRules.DEFAULT_RULES + assetRules)
                }
            }
        }
    }

    private fun loadBundledAssetRules(): List<String> =
        runCatching {
            context.assets.open("adblock/engine.bin").use { input ->
                FilterEngineBinaryCodec.read(input)
            }
        }.getOrDefault(emptyList())

    private fun replaceEngineLocked(rules: List<String>) {
        val next = FilterEngine(rules)
        engine = next
        _ruleCount.value = next.ruleCount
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

    override fun setIncognitoSiteWhitelisted(host: String, whitelisted: Boolean) {
        val h = normalizeHost(host)
        if (h.isEmpty()) return
        if (whitelisted) incognitoWhitelistedHosts.add(h) else incognitoWhitelistedHosts.remove(h)
    }

    override fun clearSiteWhitelist() {
        whitelistedHosts.clear()
    }

    override fun clearIncognitoSessionState() {
        incognitoWhitelistedHosts.clear()
        incognitoAllowedRequestHosts.clear()
    }

    override fun isSiteWhitelisted(host: String, isIncognito: Boolean): Boolean {
        val h = normalizeHost(host)
        if (h.isEmpty()) return false
        return if (isIncognito) h in incognitoWhitelistedHosts else h in whitelistedHosts
    }

    override fun allowRequestHost(host: String, isIncognito: Boolean) {
        val h = normalizeHost(host)
        if (h.isEmpty()) return
        if (isIncognito) {
            incognitoAllowedRequestHosts.add(h)
        } else {
            allowedRequestHosts.add(h)
        }
    }

    override fun isRequestHostAllowed(host: String, isIncognito: Boolean): Boolean {
        val h = normalizeHost(host)
        if (h.isEmpty()) return false
        return if (isIncognito) h in incognitoAllowedRequestHosts else h in allowedRequestHosts
    }

    override fun shouldBlock(
        url: String,
        pageUrl: String,
        resourceType: AdResourceType,
        isIncognito: Boolean,
    ): Boolean {
        if (!_enabled.value) return false
        val pageHost = extractNormalizedHost(pageUrl)
        if (pageHost.isNotEmpty() && isSiteWhitelisted(pageHost, isIncognito)) return false
        val reqHost = extractNormalizedHost(url)
        if (reqHost.isNotEmpty() && isRequestHostAllowed(reqHost, isIncognito)) return false
        return engine.shouldBlock(url, pageUrl, resourceType)
    }

    override fun cleanTrackingParams(
        url: String,
        pageHost: String,
        isIncognito: Boolean,
    ): String {
        if (!_trackingProtectionEnabled.value) return url
        val normalized = normalizeHost(pageHost)
        if (normalized.isNotEmpty() && isSiteWhitelisted(normalized, isIncognito)) return url
        return TrackingParamCleaner.clean(url)
    }

    override fun getCosmeticCss(pageUrl: String, isIncognito: Boolean): String {
        if (!_enabled.value) return ""
        val pageHost = extractNormalizedHost(pageUrl)
        if (pageHost.isNotEmpty() && isSiteWhitelisted(pageHost, isIncognito)) return ""
        return engine.buildCosmeticCss(pageUrl)
    }

    override suspend fun reloadRules(rawLines: Iterable<String>) {
        val requestId = reloadRequestCounter.incrementAndGet()
        withContext(NonCancellable + defaultDispatcher) {
            val customRules = rawLines.toList()
            val assetRules = bundledAssetRules.await()
            engineMutex.withLock {
                if (requestId <= lastAppliedReloadRequest) return@withLock
                lastAppliedReloadRequest = requestId
                replaceEngineLocked(BuiltInAdRules.DEFAULT_RULES + assetRules + customRules)
            }
        }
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
