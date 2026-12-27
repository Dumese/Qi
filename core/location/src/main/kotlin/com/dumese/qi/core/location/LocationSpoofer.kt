package com.dumese.qi.core.location

import com.dumese.qi.core.model.LocationProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

data class LatLng(
    val latitude: Double,
    val longitude: Double,
)

sealed interface SiteLocationRule {
    data object UseReal : SiteLocationRule
    data object Block : SiteLocationRule
    data class Spoof(val profile: LocationProfile) : SiteLocationRule
}

object CoordinateParser {
    private val GEO_URI_REGEX = Regex("^geo:\\s*(-?\\d+(?:\\.\\d+)?)\\s*,\\s*(-?\\d+(?:\\.\\d+)?)", RegexOption.IGNORE_CASE)
    private val DECIMAL_REGEX = Regex("^(-?\\d+(?:\\.\\d+)?)\\s*[,;\\s]+\\s*(-?\\d+(?:\\.\\d+)?)$")
    private val DMS_REGEX = Regex(
        "(\\d+(?:\\.\\d+)?)\\s*[°d]\\s*(\\d+(?:\\.\\d+)?)?\\s*['′m]?\\s*(\\d+(?:\\.\\d+)?)?\\s*[\"″s]?\\s*([NSns])\\s*[,;\\s]+\\s*(\\d+(?:\\.\\d+)?)\\s*[°d]\\s*(\\d+(?:\\.\\d+)?)?\\s*['′m]?\\s*(\\d+(?:\\.\\d+)?)?\\s*[\"″s]?\\s*([EWew])",
    )

    fun parse(raw: String): LatLng? {
        val text = raw.trim()
        if (text.isEmpty()) return null

        GEO_URI_REGEX.find(text)?.let { m ->
            val lat = m.groupValues[1].toDoubleOrNull() ?: return null
            val lng = m.groupValues[2].toDoubleOrNull() ?: return null
            return validLatLng(lat, lng)
        }

        DECIMAL_REGEX.matchEntire(text)?.let { m ->
            val lat = m.groupValues[1].toDoubleOrNull() ?: return null
            val lng = m.groupValues[2].toDoubleOrNull() ?: return null
            return validLatLng(lat, lng)
        }

        DMS_REGEX.matchEntire(text)?.let { m ->
            val latDeg = m.groupValues[1].toDoubleOrNull() ?: return null
            val latMin = m.groupValues[2].toDoubleOrNull() ?: 0.0
            val latSec = m.groupValues[3].toDoubleOrNull() ?: 0.0
            val latDir = m.groupValues[4].uppercase()
            val lngDeg = m.groupValues[5].toDoubleOrNull() ?: return null
            val lngMin = m.groupValues[6].toDoubleOrNull() ?: 0.0
            val lngSec = m.groupValues[7].toDoubleOrNull() ?: 0.0
            val lngDir = m.groupValues[8].uppercase()
            if (latMin < 0.0 || latMin >= 60.0 || latSec < 0.0 || latSec >= 60.0 ||
                lngMin < 0.0 || lngMin >= 60.0 || lngSec < 0.0 || lngSec >= 60.0
            ) {
                return null
            }
            val lat = (latDeg + latMin / 60.0 + latSec / 3600.0) * if (latDir == "S") -1.0 else 1.0
            val lng = (lngDeg + lngMin / 60.0 + lngSec / 3600.0) * if (lngDir == "W") -1.0 else 1.0
            return validLatLng(lat, lng)
        }

        return null
    }

    private fun validLatLng(lat: Double, lng: Double): LatLng? {
        return if (lat.isFinite() && lng.isFinite() && lat in -90.0..90.0 && lng in -180.0..180.0) {
            LatLng(lat, lng)
        } else {
            null
        }
    }
}

object LocationScriptGenerator {
    fun generate(profile: LocationProfile): String =
        generateWithSiteRules(globalProfile = profile, siteRules = emptyMap())

    fun generateWithSiteRules(
        globalProfile: LocationProfile?,
        siteRules: Map<String, SiteLocationRule>,
    ): String {
        if (globalProfile == null && siteRules.isEmpty()) return ""

        val globalJson = globalProfile?.let(::profileToJsObject) ?: "null"
        val rulesEntries = siteRules.entries.joinToString(",") { (host, rule) ->
            val safeHost = escapeJs(host.lowercase())
            val ruleJs = when (rule) {
                SiteLocationRule.UseReal -> "{mode:'real'}"
                SiteLocationRule.Block -> "{mode:'block'}"
                is SiteLocationRule.Spoof -> "{mode:'spoof',profile:${profileToJsObject(rule.profile)}}"
            }
            "'$safeHost':$ruleJs"
        }

        return """
            (function() {
                if (window.__qiLocationInstalled) return;
                window.__qiLocationInstalled = true;
                var globalProfile = $globalJson;
                var siteRules = {$rulesEntries};
                var host = (location && location.hostname ? location.hostname : '').toLowerCase();

                function lookupRule(h) {
                    var cur = h;
                    while (cur) {
                        if (Object.prototype.hasOwnProperty.call(siteRules, cur)) return siteRules[cur];
                        var dot = cur.indexOf('.');
                        if (dot < 0) break;
                        cur = cur.slice(dot + 1);
                    }
                    return null;
                }

                var rule = lookupRule(host);
                if (rule && rule.mode === 'real') return;

                function maskNative(fn, name) {
                    try {
                        Object.defineProperty(fn, 'toString', {
                            value: function() { return 'function ' + name + '() { [native code] }'; },
                            configurable: true
                        });
                    } catch (e) {}
                    return fn;
                }

                if (rule && rule.mode === 'block') {
                    if (navigator.geolocation) {
                        var denyErr = { code: 1, message: 'User denied Geolocation', PERMISSION_DENIED: 1, POSITION_UNAVAILABLE: 2, TIMEOUT: 3 };
                        navigator.geolocation.getCurrentPosition = maskNative(function(_, err) {
                            if (typeof err === 'function') setTimeout(function() { err(denyErr); }, 10);
                        }, 'getCurrentPosition');
                        navigator.geolocation.watchPosition = maskNative(function(_, err) {
                            if (typeof err === 'function') setTimeout(function() { err(denyErr); }, 10);
                            return 0;
                        }, 'watchPosition');
                        navigator.geolocation.clearWatch = maskNative(function() {}, 'clearWatch');
                    }
                    return;
                }

                var profile = (rule && rule.mode === 'spoof') ? rule.profile : globalProfile;
                if (!profile) return;

                function makePos() {
                    var jitter = (Math.random() - 0.5) * 0.00002;
                    return {
                        coords: {
                            latitude: profile.lat + jitter,
                            longitude: profile.lng + jitter,
                            accuracy: profile.acc,
                            altitude: profile.alt,
                            altitudeAccuracy: 5,
                            heading: null,
                            speed: null
                        },
                        timestamp: Date.now()
                    };
                }

                if (navigator.geolocation) {
                    var watchers = {};
                    var nextId = 1;
                    navigator.geolocation.getCurrentPosition = maskNative(function(success) {
                        if (typeof success === 'function') setTimeout(function() { success(makePos()); }, 10);
                    }, 'getCurrentPosition');
                    navigator.geolocation.watchPosition = maskNative(function(success) {
                        var id = nextId++;
                        if (typeof success === 'function') {
                            setTimeout(function() { success(makePos()); }, 10);
                            watchers[id] = setInterval(function() { success(makePos()); }, 5000);
                        }
                        return id;
                    }, 'watchPosition');
                    navigator.geolocation.clearWatch = maskNative(function(id) {
                        if (watchers[id]) { clearInterval(watchers[id]); delete watchers[id]; }
                    }, 'clearWatch');
                }

                if (profile.tz) {
                    try {
                        var targetTz = profile.tz;
                        var OrigDTF = Intl.DateTimeFormat;
                        var WrappedDTF = function(locales, options) {
                            var opts = Object.assign({ timeZone: targetTz }, options || {});
                            return new OrigDTF(locales, opts);
                        };
                        WrappedDTF.prototype = OrigDTF.prototype;
                        WrappedDTF.supportedLocalesOf = OrigDTF.supportedLocalesOf;
                        Intl.DateTimeFormat = maskNative(WrappedDTF, 'DateTimeFormat');

                        function computeOffsetMinutes(dateObj) {
                            var parts = new OrigDTF('en-US', { timeZone: targetTz, timeZoneName: 'shortOffset' }).formatToParts(dateObj);
                            for (var i = 0; i < parts.length; i++) {
                                if (parts[i].type === 'timeZoneName') {
                                    var m = /^GMT([+-])(\d{1,2})(?::(\d{2}))?$/.exec(parts[i].value);
                                    if (!m) return 0;
                                    var sign = m[1] === '+' ? -1 : 1;
                                    return sign * (parseInt(m[2], 10) * 60 + parseInt(m[3] || '0', 10));
                                }
                            }
                            return 0;
                        }

                        var origToTimeString = Date.prototype.toTimeString;
                        Date.prototype.getTimezoneOffset = maskNative(function() {
                            try { return computeOffsetMinutes(this); } catch (e) { return 0; }
                        }, 'getTimezoneOffset');
                        Date.prototype.toTimeString = maskNative(function() {
                            try {
                                return new OrigDTF('en-GB', {
                                    timeZone: targetTz,
                                    hour: '2-digit', minute: '2-digit', second: '2-digit',
                                    timeZoneName: 'long', hour12: false
                                }).format(this);
                            } catch (e) {
                                return origToTimeString.call(this);
                            }
                        }, 'toTimeString');
                        var origToString = Date.prototype.toString;
                        Date.prototype.toString = maskNative(function() {
                            try {
                                return new OrigDTF('en-US', {
                                    timeZone: targetTz,
                                    weekday: 'short', year: 'numeric', month: 'short', day: '2-digit',
                                    hour: '2-digit', minute: '2-digit', second: '2-digit',
                                    timeZoneName: 'shortOffset', hour12: false
                                }).format(this);
                            } catch (e) {
                                return origToString.call(this);
                            }
                        }, 'toString');
                        var origToLocaleString = Date.prototype.toLocaleString;
                        Date.prototype.toLocaleString = maskNative(function(locales, options) {
                            try {
                                return new OrigDTF(profile.loc || locales || undefined, Object.assign(
                                    { timeZone: targetTz }, options || {}
                                )).format(this);
                            } catch (e) {
                                return origToLocaleString.apply(this, arguments);
                            }
                        }, 'toLocaleString');
                        var origToLocaleDateString = Date.prototype.toLocaleDateString;
                        Date.prototype.toLocaleDateString = maskNative(function(locales, options) {
                            try {
                                return new OrigDTF(profile.loc || locales || undefined, Object.assign(
                                    { timeZone: targetTz }, options || {}
                                )).format(this);
                            } catch (e) {
                                return origToLocaleDateString.apply(this, arguments);
                            }
                        }, 'toLocaleDateString');
                        var origToLocaleTimeString = Date.prototype.toLocaleTimeString;
                        Date.prototype.toLocaleTimeString = maskNative(function(locales, options) {
                            try {
                                return new OrigDTF(profile.loc || locales || undefined, Object.assign(
                                    { timeZone: targetTz }, options || {}
                                )).format(this);
                            } catch (e) {
                                return origToLocaleTimeString.apply(this, arguments);
                            }
                        }, 'toLocaleTimeString');
                    } catch (e) {}
                }

                if (profile.loc) {
                    try {
                        var baseLang = profile.loc.split('-')[0];
                        var langs = baseLang && baseLang !== profile.loc ? [profile.loc, baseLang] : [profile.loc];
                        Object.defineProperty(navigator, 'language', { get: function() { return profile.loc; }, configurable: true });
                        Object.defineProperty(navigator, 'languages', { get: function() { return langs; }, configurable: true });
                    } catch (e) {}
                }
            })();
        """.trimIndent()
    }

    private fun profileToJsObject(profile: LocationProfile): String {
        val tz = escapeJs(profile.timeZone)
        val loc = escapeJs(profile.locale)
        return "{lat:${profile.latitude},lng:${profile.longitude},acc:${profile.accuracy},alt:${profile.altitude},tz:'$tz',loc:'$loc'}"
    }

    private fun escapeJs(raw: String): String =
        raw.replace("\\", "\\\\").replace("'", "\\'").replace("\n", "").replace("\r", "")
}

interface LocationSpoofer {
    val activeProfile: StateFlow<LocationProfile?>
    val siteRules: StateFlow<Map<String, SiteLocationRule>>
    val configVersion: StateFlow<Int>

    fun setActiveProfile(profile: LocationProfile?)
    fun setSiteRules(rules: Map<String, SiteLocationRule>)
    fun isSpoofingEnabled(): Boolean
    fun isSpoofingActiveForHost(host: String): Boolean
    fun ruleForHost(host: String): SiteLocationRule?
    fun acceptLanguageForHost(host: String): String?
    fun currentScript(): String?
}

@Singleton
class DefaultLocationSpoofer @Inject constructor() : LocationSpoofer {
    private val _activeProfile = MutableStateFlow<LocationProfile?>(null)
    override val activeProfile: StateFlow<LocationProfile?> = _activeProfile.asStateFlow()

    private val _siteRules = MutableStateFlow<Map<String, SiteLocationRule>>(emptyMap())
    override val siteRules: StateFlow<Map<String, SiteLocationRule>> = _siteRules.asStateFlow()

    private val _configVersion = MutableStateFlow(0)
    override val configVersion: StateFlow<Int> = _configVersion.asStateFlow()

    override fun setActiveProfile(profile: LocationProfile?) {
        if (_activeProfile.value != profile) {
            _activeProfile.value = profile
            _configVersion.update { it + 1 }
        }
    }

    override fun setSiteRules(rules: Map<String, SiteLocationRule>) {
        val normalized = rules.mapKeys { it.key.lowercase() }
        if (_siteRules.value != normalized) {
            _siteRules.value = normalized
            _configVersion.update { it + 1 }
        }
    }

    override fun isSpoofingEnabled(): Boolean =
        _activeProfile.value != null || _siteRules.value.values.any { it is SiteLocationRule.Spoof }

    override fun isSpoofingActiveForHost(host: String): Boolean = when (ruleForHost(host)) {
        SiteLocationRule.UseReal, SiteLocationRule.Block -> false
        is SiteLocationRule.Spoof -> true
        null -> _activeProfile.value != null
    }

    override fun ruleForHost(host: String): SiteLocationRule? {
        val rules = _siteRules.value
        if (rules.isEmpty() || host.isBlank()) return null
        var cur = host.lowercase()
        while (cur.isNotEmpty()) {
            rules[cur]?.let { return it }
            val dot = cur.indexOf('.')
            if (dot < 0) break
            cur = cur.substring(dot + 1)
        }
        return null
    }

    override fun acceptLanguageForHost(host: String): String? {
        val profile = when (val rule = ruleForHost(host)) {
            SiteLocationRule.UseReal, SiteLocationRule.Block -> null
            is SiteLocationRule.Spoof -> rule.profile
            null -> _activeProfile.value
        } ?: return null
        val locale = profile.locale.trim()
        if (locale.isEmpty()) return null
        val base = locale.substringBefore('-')
        return if (base.isNotEmpty() && base != locale) "$locale,$base;q=0.9" else locale
    }

    override fun currentScript(): String? =
        LocationScriptGenerator.generateWithSiteRules(_activeProfile.value, _siteRules.value)
            .takeIf { it.isNotBlank() }
}
