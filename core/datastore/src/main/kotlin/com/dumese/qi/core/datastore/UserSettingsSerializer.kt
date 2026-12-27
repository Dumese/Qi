package com.dumese.qi.core.datastore

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.Serializer
import com.dumese.qi.core.model.UserSettings
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.InputStream
import java.io.OutputStream

object UserSettingsSerializer : Serializer<UserSettings> {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override val defaultValue: UserSettings = UserSettings()

    override suspend fun readFrom(input: InputStream): UserSettings {
        try {
            return json.decodeFromString(
                deserializer = UserSettings.serializer(),
                string = input.readBytes().decodeToString(),
            )
        } catch (e: SerializationException) {
            throw CorruptionException("Unable to read UserSettings", e)
        }
    }

    override suspend fun writeTo(t: UserSettings, output: OutputStream) {
        output.write(
            json.encodeToString(
                serializer = UserSettings.serializer(),
                value = t,
            ).encodeToByteArray(),
        )
    }
}
