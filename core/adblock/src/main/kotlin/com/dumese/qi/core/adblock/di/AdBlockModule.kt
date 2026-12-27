package com.dumese.qi.core.adblock.di

import com.dumese.qi.core.adblock.AdBlockEngine
import com.dumese.qi.core.adblock.DefaultAdBlockEngine
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class AdBlockModule {
    @Binds
    @Singleton
    abstract fun bindsAdBlockEngine(impl: DefaultAdBlockEngine): AdBlockEngine
}
