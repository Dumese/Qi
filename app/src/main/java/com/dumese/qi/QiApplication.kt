package com.dumese.qi

import android.app.Application
import android.util.Log
import com.dumese.qi.core.adblock.AdBlockEngine
import com.dumese.qi.core.common.crash.CrashLogger
import com.dumese.qi.core.common.dispatcher.IoDispatcher
import com.dumese.qi.core.data.adblock.FilterListFileStore
import com.dumese.qi.core.data.repository.LocationProfileRepository
import com.dumese.qi.core.data.repository.SiteSettingRepository
import com.dumese.qi.core.data.repository.UserSettingsRepository
import com.dumese.qi.core.location.LocationSpoofer
import com.dumese.qi.core.location.SiteLocationRule
import com.dumese.qi.core.model.LocationSitePolicy
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class QiApplication : Application() {

    @Inject
    lateinit var userSettingsRepository: UserSettingsRepository

    @Inject
    lateinit var locationProfileRepository: LocationProfileRepository

    @Inject
    lateinit var siteSettingRepository: SiteSettingRepository

    @Inject
    lateinit var locationSpoofer: LocationSpoofer

    @Inject
    lateinit var adBlockEngine: AdBlockEngine

    @Inject
    lateinit var filterListFileStore: FilterListFileStore

    @Inject
    @IoDispatcher
    lateinit var ioDispatcher: CoroutineDispatcher

    override fun onCreate() {
        super.onCreate()
        CrashLogger.install(this)
        // Secondary processes (e.g., :proxy) do not initialize WorkManager or UI observers.
        if (getProcessName() != packageName) return
        observeLocationSpooferConfig()
        loadCachedFilterRules()
        com.dumese.qi.work.QiWorkScheduler.scheduleAll(this)
    }

    private fun loadCachedFilterRules() {
        val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
        scope.launch {
            runCatching {
                val lines = filterListFileStore.loadAllEnabledLines()
                if (lines.isNotEmpty()) {
                    adBlockEngine.reloadRules(lines)
                }
            }.onFailure { error ->
                Log.w("QiApplication", "Failed to load cached filter rules", error)
            }
        }
    }

    private fun observeLocationSpooferConfig() {
        val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
        scope.launch {
            combine(
                userSettingsRepository.userSettings,
                locationProfileRepository.observeAll(),
                siteSettingRepository.observeAll(),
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
                locationSpoofer.setActiveProfile(globalProfile)
                locationSpoofer.setSiteRules(rules)
            }
        }
    }
}
