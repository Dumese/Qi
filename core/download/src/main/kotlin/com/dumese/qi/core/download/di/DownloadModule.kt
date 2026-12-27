package com.dumese.qi.core.download.di

import com.dumese.qi.core.download.DefaultDownloadManager
import com.dumese.qi.core.download.DownloadManager
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class DownloadModule {
    @Binds
    @Singleton
    abstract fun bindsDownloadManager(impl: DefaultDownloadManager): DownloadManager
}
