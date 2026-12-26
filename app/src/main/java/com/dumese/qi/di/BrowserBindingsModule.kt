package com.dumese.qi.di

import com.dumese.qi.core.browser.BrowserRuntimeConfigProvider
import com.dumese.qi.core.browser.HistoryRecorder
import com.dumese.qi.core.browser.ProxyBridgeState
import com.dumese.qi.core.browser.TabSessionPersistence
import com.dumese.qi.core.common.dispatcher.IoDispatcher
import com.dumese.qi.core.data.repository.HistoryRepository
import com.dumese.qi.core.data.repository.SiteSettingRepository
import com.dumese.qi.core.data.repository.TabSessionRepository
import com.dumese.qi.core.data.repository.UserSettingsRepository
import com.dumese.qi.core.model.SiteSetting
import com.dumese.qi.core.model.TabSessionRecord
import com.dumese.qi.core.model.UserSettings
import com.dumese.qi.core.proxy.DefaultProxyController
import com.dumese.qi.core.proxy.ProxyController
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object BrowserBindingsModule {

    @Provides
    @Singleton
    fun providesTabSessionPersistence(
        tabSessionRepository: TabSessionRepository,
        userSettingsRepository: UserSettingsRepository,
    ): TabSessionPersistence = object : TabSessionPersistence {
        override suspend fun loadTabs(): List<TabSessionRecord> = tabSessionRepository.loadTabs()

        override suspend fun saveTabs(tabs: List<TabSessionRecord>) =
            tabSessionRepository.saveTabs(tabs)

        override suspend fun shouldRestoreTabsOnLaunch(): Boolean =
            userSettingsRepository.userSettings.first().restoreTabsOnLaunch
    }

    @Provides
    @Singleton
    fun providesHistoryRecorder(
        historyRepository: HistoryRepository,
    ): HistoryRecorder = object : HistoryRecorder {
        override suspend fun recordVisit(url: String, title: String) =
            historyRepository.recordVisit(url, title)
    }

    @Provides
    @Singleton
    fun providesBrowserRuntimeConfigProvider(
        userSettingsRepository: UserSettingsRepository,
        siteSettingRepository: SiteSettingRepository,
        proxyController: ProxyController,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
    ): BrowserRuntimeConfigProvider {
        val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
        val proxyBridge: StateFlow<ProxyBridgeState> = proxyController.status
            .map {
                ProxyBridgeState(
                    runtimeState = it.runtimeState,
                    mode = it.mode,
                    activePort = it.activePort,
                )
            }
            .stateIn(
                scope = scope,
                started = SharingStarted.Eagerly,
                initialValue = ProxyBridgeState(),
            )
        return object : BrowserRuntimeConfigProvider {
            override val userSettings: Flow<UserSettings> = userSettingsRepository.userSettings
            override val siteSettings: Flow<List<SiteSetting>> = siteSettingRepository.observeAll()
            override val proxyState: StateFlow<ProxyBridgeState> = proxyBridge
            override val webRtcAntiLeakJs: String = DefaultProxyController.WEBRTC_ANTI_LEAK_JS
        }
    }
}
