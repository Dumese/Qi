package com.dumese.qi.core.location

import com.dumese.qi.core.model.LocationProfile
import java.time.ZoneId
import java.util.Locale

object LocationProfileValidator {
    fun parseAccuracy(raw: String): Float? {
        val value = raw.trim().toFloatOrNull() ?: return null
        return value.takeIf { it.isFinite() && it > 0f }
    }

    fun parseAltitude(raw: String): Double? {
        val value = raw.trim().toDoubleOrNull() ?: return null
        return value.takeIf { it.isFinite() }
    }

    fun normalizeTimeZone(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        return runCatching { ZoneId.of(trimmed).id }.getOrNull()
    }

    fun normalizeLocale(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        return runCatching {
            val locale = Locale.Builder().setLanguageTag(trimmed).build()
            locale.toLanguageTag().takeIf { locale.language.isNotEmpty() && it.isNotEmpty() }
        }.getOrNull()
    }

    fun isValid(profile: LocationProfile): Boolean =
        profile.latitude.isFinite() &&
            profile.latitude in -90.0..90.0 &&
            profile.longitude.isFinite() &&
            profile.longitude in -180.0..180.0 &&
            profile.accuracy.isFinite() &&
            profile.accuracy > 0f &&
            profile.altitude.isFinite() &&
            normalizeTimeZone(profile.timeZone) != null &&
            normalizeLocale(profile.locale) != null
}
