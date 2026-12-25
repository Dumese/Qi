package com.dumese.qi.core.common.url

import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

sealed interface ResolvedInput {
    data class Url(val url: String) : ResolvedInput
    data class Search(val query: String) : ResolvedInput
}

object UrlResolver {
    private val ALLOWED_EXPLICIT_SCHEMES = setOf(
        "http",
        "https",
        "about",
        "data",
    )

    private val BLOCKED_MAIN_FRAME_SCHEMES = setOf(
        "file",
        "javascript",
        "content",
    )

    private val SCHEME_REGEX = Regex("^([a-zA-Z][a-zA-Z0-9+.-]*):(.*)$", RegexOption.DOT_MATCHES_ALL)
    private val IPV4_REGEX = Regex("^((25[0-5]|2[0-4]\\d|[01]?\\d\\d?)\\.){3}(25[0-5]|2[0-4]\\d|[01]?\\d\\d?)$")
    private val IPV6_BRACKETED_REGEX = Regex("^\\[[0-9a-fA-F:]+\\]$")
    private val HOST_PORT_PATH_REGEX = Regex("^([^/?#]+)(?:([/?#].*))?$")

    // Practical built-in subset of common IANA / ccTLD public suffixes for M1 offline resolution.
    private val COMMON_TLDS = setOf(
        "com", "org", "net", "edu", "gov", "mil", "int", "io", "dev", "app", "ai", "me", "co",
        "info", "biz", "name", "pro", "tv", "cc", "xyz", "top", "site", "online", "tech", "store",
        "club", "vip", "shop", "blog", "cloud", "page", "link", "live", "news", "wiki", "pub",
        "fun", "win", "icu", "im", "fm", "ly", "gg", "so", "to", "sh", "la", "ws", "in", "it",
        "de", "fr", "uk", "jp", "kr", "cn", "hk", "tw", "mo", "sg", "au", "ca", "us", "eu", "ru",
        "br", "mx", "es", "nl", "se", "no", "fi", "dk", "pl", "ch", "at", "be", "cz", "tr", "id",
        "th", "vn", "ph", "my", "nz", "za", "il", "ar", "cl", "ua", "gr", "pt", "ie", "hu", "ro",
        "local", "test", "example",
    )

    fun resolve(rawInput: String): ResolvedInput {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return ResolvedInput.Search("")
        }

        // Reject inputs containing whitespace unless they are data:/about: URIs
        val schemeMatch = SCHEME_REGEX.matchEntire(trimmed)
        if (schemeMatch != null) {
            val scheme = schemeMatch.groupValues[1].lowercase()
            val rest = schemeMatch.groupValues[2]

            if (scheme in ALLOWED_EXPLICIT_SCHEMES) {
                return if (scheme == "http" || scheme == "https") {
                    if (rest.startsWith("//") && rest.length > 2 && !trimmed.any { it.isWhitespace() }) {
                        ResolvedInput.Url(trimmed)
                    } else {
                        ResolvedInput.Search(trimmed)
                    }
                } else {
                    ResolvedInput.Url(trimmed)
                }
            }

            if (scheme in BLOCKED_MAIN_FRAME_SCHEMES) {
                return ResolvedInput.Search(trimmed)
            }

            // Might be "localhost:3000", "example.com:8080/path", or IPv4 with port ("192.168.1.1:8080")
            if (!trimmed.any { it.isWhitespace() } && looksLikeHostAndPort(trimmed)) {
                return ResolvedInput.Url("https://$trimmed")
            }

            return ResolvedInput.Search(trimmed)
        }

        if (trimmed.any { it.isWhitespace() }) {
            return ResolvedInput.Search(trimmed)
        }

        return if (looksLikeHostOrDomain(trimmed)) {
            ResolvedInput.Url("https://$trimmed")
        } else {
            ResolvedInput.Search(trimmed)
        }
    }

    fun buildSearchUrl(template: String, query: String): String {
        val encoded = URLEncoder.encode(query.trim(), StandardCharsets.UTF_8.name())
        return if (template.contains("%s")) {
            template.replace("%s", encoded)
        } else {
            template + encoded
        }
    }

    fun isHttpOrHttpsUrl(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return false
        val lower = trimmed.lowercase()
        return (lower.startsWith("http://") || lower.startsWith("https://")) &&
            try {
                val uri = URI(trimmed)
                !uri.host.isNullOrBlank()
            } catch (_: Exception) {
                false
            }
    }

    fun isBlockedMainFrameScheme(url: String): Boolean {
        val match = SCHEME_REGEX.matchEntire(url.trim()) ?: return false
        return match.groupValues[1].lowercase() in BLOCKED_MAIN_FRAME_SCHEMES
    }

    fun extractHost(url: String): String {
        if (url.isBlank()) return ""
        return try {
            val uri = URI(url)
            uri.host?.removePrefix("www.") ?: url
        } catch (_: Exception) {
            url
        }
    }

    private fun looksLikeHostAndPort(candidate: String): Boolean {
        val authority = HOST_PORT_PATH_REGEX.matchEntire(candidate)?.groupValues?.get(1) ?: return false
        val portSeparator = authority.lastIndexOf(':')
        if (portSeparator <= 0) return false
        val host = authority.substring(0, portSeparator)
        val portStr = authority.substring(portSeparator + 1)
        val port = portStr.toIntOrNull() ?: return false
        if (port !in 1..65535) return false
        return isValidHost(host)
    }

    private fun looksLikeHostOrDomain(candidate: String): Boolean {
        val authority = HOST_PORT_PATH_REGEX.matchEntire(candidate)?.groupValues?.get(1) ?: return false
        val host = stripPort(authority) ?: return false
        return isValidHost(host)
    }

    private fun stripPort(authority: String): String? {
        if (authority.startsWith("[")) {
            val closeBracket = authority.indexOf(']')
            if (closeBracket < 0) return null
            val host = authority.substring(0, closeBracket + 1)
            val tail = authority.substring(closeBracket + 1)
            if (tail.isEmpty()) return host
            if (!tail.startsWith(":")) return null
            val port = tail.substring(1).toIntOrNull() ?: return null
            return if (port in 1..65535) host else null
        }
        val colon = authority.lastIndexOf(':')
        return if (colon > 0) {
            val port = authority.substring(colon + 1).toIntOrNull() ?: return null
            if (port !in 1..65535) null else authority.substring(0, colon)
        } else {
            authority
        }
    }

    private fun isValidHost(rawHost: String): Boolean {
        val host = rawHost.lowercase()
        if (host == "localhost") return true
        if (IPV4_REGEX.matches(host)) return true
        if (IPV6_BRACKETED_REGEX.matches(host)) return true

        if (!host.contains('.')) return false
        if (host.startsWith('.') || host.endsWith('.')) return false
        val labels = host.split('.')
        if (labels.any { label ->
                label.isEmpty() ||
                    label.startsWith('-') ||
                    label.endsWith('-') ||
                    !label.all { ch -> ch.isLetterOrDigit() || ch == '-' }
            }
        ) {
            return false
        }
        val tld = labels.last()
        return tld in COMMON_TLDS || tld.startsWith("xn--")
    }
}
