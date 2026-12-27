package com.dumese.qi.core.browser.di

import com.dumese.qi.core.browser.MultiTabManager
import com.dumese.qi.core.browser.TabManager
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class BrowserModule {
    @Binds
    @Singleton
    abstract fun bindsTabManager(impl: MultiTabManager): TabManager
}
