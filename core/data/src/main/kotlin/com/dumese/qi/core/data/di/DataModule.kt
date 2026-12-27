package com.dumese.qi.core.data.di

import com.dumese.qi.core.data.repository.BookmarkRepository
import com.dumese.qi.core.data.repository.DefaultBookmarkRepository
import com.dumese.qi.core.data.repository.DefaultFilterListRepository
import com.dumese.qi.core.data.repository.DefaultHistoryRepository
import com.dumese.qi.core.data.repository.DefaultLocationProfileRepository
import com.dumese.qi.core.data.repository.DefaultProxyRepository
import com.dumese.qi.core.data.repository.DefaultSearchEngineRepository
import com.dumese.qi.core.data.repository.DefaultSiteSettingRepository
import com.dumese.qi.core.data.repository.DefaultTabSessionRepository
import com.dumese.qi.core.data.repository.DefaultUserSettingsRepository
import com.dumese.qi.core.data.repository.FilterListRepository
import com.dumese.qi.core.data.repository.HistoryRepository
import com.dumese.qi.core.data.repository.LocationProfileRepository
import com.dumese.qi.core.data.repository.ProxyRepository
import com.dumese.qi.core.data.repository.SearchEngineRepository
import com.dumese.qi.core.data.repository.SiteSettingRepository
import com.dumese.qi.core.data.repository.TabSessionRepository
import com.dumese.qi.core.data.repository.UserSettingsRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class DataModule {
    @Binds
    abstract fun bindsUserSettingsRepository(impl: DefaultUserSettingsRepository): UserSettingsRepository

    @Binds
    abstract fun bindsBookmarkRepository(impl: DefaultBookmarkRepository): BookmarkRepository

    @Binds
    abstract fun bindsHistoryRepository(impl: DefaultHistoryRepository): HistoryRepository

    @Binds
    abstract fun bindsTabSessionRepository(impl: DefaultTabSessionRepository): TabSessionRepository

    @Binds
    abstract fun bindsSiteSettingRepository(impl: DefaultSiteSettingRepository): SiteSettingRepository

    @Binds
    abstract fun bindsFilterListRepository(impl: DefaultFilterListRepository): FilterListRepository

    @Binds
    abstract fun bindsProxyRepository(impl: DefaultProxyRepository): ProxyRepository

    @Binds
    abstract fun bindsLocationProfileRepository(impl: DefaultLocationProfileRepository): LocationProfileRepository

    @Binds
    abstract fun bindsSearchEngineRepository(impl: DefaultSearchEngineRepository): SearchEngineRepository
}
