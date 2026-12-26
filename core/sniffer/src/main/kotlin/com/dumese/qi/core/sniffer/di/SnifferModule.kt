package com.dumese.qi.core.sniffer.di

import com.dumese.qi.core.sniffer.DefaultResourceSniffer
import com.dumese.qi.core.sniffer.ResourceSniffer
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class SnifferModule {
    @Binds
    @Singleton
    abstract fun bindsResourceSniffer(impl: DefaultResourceSniffer): ResourceSniffer
}
