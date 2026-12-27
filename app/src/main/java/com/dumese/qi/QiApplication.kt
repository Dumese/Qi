package com.dumese.qi

import android.app.Application
import android.util.Log
import com.dumese.qi.core.adblock.AdBlockEngine
import com.dumese.qi.core.browser.TabManager
import com.dumese.qi.core.common.crash.CrashLogger
import com.dumese.qi.core.common.dispatcher.IoDispatcher
import com.dumese.qi.core.data.adblock.FilterListFileStore
import com.dumese.qi.core.data.repository.LocationProfileRepository
import com.dumese.qi.core.data.repository.SiteSettingRepository
import com.dumese.qi.core.data.repository.UserSettingsRepository
import com.dumese.qi.core.location.LocationSpoofer
import com.dumese.qi.core.location.SiteLocationRule
import com.dumese.qi.core.model.LocationSitePolicy
import com.dumese.qi.core.proxy.ProxyController
import dagger.Lazy
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class QiApplication : Application() {

    // 主进程专用依赖全部使用 Lazy 注入，避免 :proxy 子进程在 Hilt inject 阶段误触发 WebView 初始化
    @Inject
    lateinit var userSettingsRepository: Lazy<UserSettingsRepository>

    @Inject
    lateinit var locationProfileRepository: Lazy<LocationProfileRepository>

    @Inject
    lateinit var siteSettingRepository: Lazy<SiteSettingRepository>

    @Inject
    lateinit var locationSpoofer: Lazy<LocationSpoofer>

    @Inject
    lateinit var adBlockEngine: Lazy<AdBlockEngine>

    @Inject
    lateinit var filterListFileStore: Lazy<FilterListFileStore>

    @Inject
    lateinit var proxyController: Lazy<ProxyController>

    @Inject
    lateinit var tabManager: Lazy<TabManager>

    @Inject
    @IoDispatcher
    lateinit var ioDispatcher: CoroutineDispatcher

    private val appScope: CoroutineScope by lazy {
        CoroutineScope(SupervisorJob() + ioDispatcher)
    }

    // TabManager 构造会触碰 WebView（MULTI_PROFILE 能力查询），必须在主线程完成，
    // 否则会与 MainActivity 的 Hilt 注入争抢同一把单例锁并造成启动死锁。
    private val mainScope: CoroutineScope by lazy {
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    }

    override fun onCreate() {
        super.onCreate()
        CrashLogger.install(this)
        // Secondary processes (e.g., :proxy) do not initialize WorkManager or UI observers.
        if (getProcessName() != packageName) return
        observeLocationSpooferConfig()
        observeProxyDomainRules()
        observeIncognitoNotification()
        loadCachedFilterRules()
        com.dumese.qi.work.QiWorkScheduler.scheduleAll(this)
    }

    private fun loadCachedFilterRules() {
        appScope.launch {
            // 读取缓存失败时仍投递一次空规则，确保内置 engine.bin 与默认规则合并构建
            val lines = runCatching { filterListFileStore.get().loadAllEnabledLines() }
                .onFailure { error ->
                    Log.w("QiApplication", "Failed to read cached filter rules", error)
                }
                .getOrDefault(emptyList())
            runCatching {
                // 无论是否有订阅缓存都立即投递一次，与内置规则合并为单次 FilterEngine 构建
                adBlockEngine.get().reloadRules(lines)
            }.onFailure { error ->
                Log.w("QiApplication", "Failed to apply filter rules", error)
            }
        }
    }

    private fun observeProxyDomainRules() {
        appScope.launch {
            userSettingsRepository.get().userSettings
                .map { it.proxyDomainRules }
                .distinctUntilChanged()
                .collect { rules ->
                    proxyController.get().setDomainRules(rules)
                }
        }
    }

    private fun observeIncognitoNotification() {
        mainScope.launch {
            tabManager.get().incognitoTabCount.collect { count ->
                IncognitoSessionNotification.sync(this@QiApplication, count)
            }
        }
    }

    private fun observeLocationSpooferConfig() {
        appScope.launch {
            combine(
                userSettingsRepository.get().userSettings,
                locationProfileRepository.get().observeAll(),
                siteSettingRepository.get().observeAll(),
            ) { settings, profiles, sites ->
                val byId = profiles.associateBy { it.id }
                val activeGlobal = if (settings.location.enabled) {
                    settings.location.activeProfileId?.let { byId[it] }
                } else {
                    null
                }
                val rules = buildMap {
                    sites.forEach { site ->
                        when (site.locationPolicy) {
                            LocationSitePolicy.UseGlobal -> Unit
                            LocationSitePolicy.UseReal -> put(site.host, SiteLocationRule.UseReal)
                            LocationSitePolicy.Block -> put(site.host, SiteLocationRule.Block)
                            LocationSitePolicy.UseProfile -> {
                                val prof = site.locationProfileId?.let { byId[it] }
                                if (prof != null) put(site.host, SiteLocationRule.Spoof(prof))
                            }
                        }
                    }
                }
                activeGlobal to rules
            }.collect { (globalProfile, rules) ->
                locationSpoofer.get().setActiveProfile(globalProfile)
                locationSpoofer.get().setSiteRules(rules)
            }
        }
    }
}
