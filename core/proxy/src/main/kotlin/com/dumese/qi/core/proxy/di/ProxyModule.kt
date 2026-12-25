package com.dumese.qi.core.proxy.di

import com.dumese.qi.core.proxy.DefaultProxyController
import com.dumese.qi.core.proxy.ProxyController
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class ProxyModule {
    @Binds
    @Singleton
    abstract fun bindsProxyController(impl: DefaultProxyController): ProxyController
}
