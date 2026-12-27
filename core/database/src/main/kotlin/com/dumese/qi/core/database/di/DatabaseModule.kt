package com.dumese.qi.core.database.di

import android.content.Context
import androidx.room.Room
import com.dumese.qi.core.database.MIGRATION_1_2
import com.dumese.qi.core.database.MIGRATION_2_3
import com.dumese.qi.core.database.MIGRATION_3_4
import com.dumese.qi.core.database.MIGRATION_4_5
import com.dumese.qi.core.database.MIGRATION_5_6
import com.dumese.qi.core.database.QiDatabase
import com.dumese.qi.core.database.dao.BookmarkDao
import com.dumese.qi.core.database.dao.DownloadDao
import com.dumese.qi.core.database.dao.FilterListDao
import com.dumese.qi.core.database.dao.HistoryDao
import com.dumese.qi.core.database.dao.LocationProfileDao
import com.dumese.qi.core.database.dao.ProxyDao
import com.dumese.qi.core.database.dao.SearchEngineDao
import com.dumese.qi.core.database.dao.SiteSettingDao
import com.dumese.qi.core.database.dao.TabDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun providesQiDatabase(
        @ApplicationContext context: Context,
    ): QiDatabase = Room.databaseBuilder(
        context,
        QiDatabase::class.java,
        "qi.db",
    )
        .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
        .build()

    @Provides
    fun providesTabDao(db: QiDatabase): TabDao = db.tabDao()

    @Provides
    fun providesBookmarkDao(db: QiDatabase): BookmarkDao = db.bookmarkDao()

    @Provides
    fun providesHistoryDao(db: QiDatabase): HistoryDao = db.historyDao()

    @Provides
    fun providesDownloadDao(db: QiDatabase): DownloadDao = db.downloadDao()

    @Provides
    fun providesSiteSettingDao(db: QiDatabase): SiteSettingDao = db.siteSettingDao()

    @Provides
    fun providesFilterListDao(db: QiDatabase): FilterListDao = db.filterListDao()

    @Provides
    fun providesProxyDao(db: QiDatabase): ProxyDao = db.proxyDao()

    @Provides
    fun providesLocationProfileDao(db: QiDatabase): LocationProfileDao = db.locationProfileDao()

    @Provides
    fun providesSearchEngineDao(db: QiDatabase): SearchEngineDao = db.searchEngineDao()
}
