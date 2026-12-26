package com.dumese.qi.core.location.di

import com.dumese.qi.core.location.DefaultLocationSpoofer
import com.dumese.qi.core.location.LocationSpoofer
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class LocationModule {
    @Binds
    @Singleton
    abstract fun bindsLocationSpoofer(impl: DefaultLocationSpoofer): LocationSpoofer
}
