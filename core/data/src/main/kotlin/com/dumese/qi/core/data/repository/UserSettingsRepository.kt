package com.dumese.qi.core.data.repository

import androidx.datastore.core.DataStore
import com.dumese.qi.core.model.UserSettings
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

interface UserSettingsRepository {
    val userSettings: Flow<UserSettings>
    suspend fun update(transform: (UserSettings) -> UserSettings)
}

@Singleton
class DefaultUserSettingsRepository @Inject constructor(
    private val dataStore: DataStore<UserSettings>,
) : UserSettingsRepository {
    override val userSettings: Flow<UserSettings> = dataStore.data

    override suspend fun update(transform: (UserSettings) -> UserSettings) {
        dataStore.updateData(transform)
    }
}
