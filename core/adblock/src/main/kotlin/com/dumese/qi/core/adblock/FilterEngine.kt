package com.dumese.qi.core.adblock

import java.net.URI

object TrackingParamCleaner {
    private val TRACKING_EXACT = setOf(
        "fbclid", "gclid", "gclsrc", "dclid", "msclkid", "mc_eid", "mc_cid",
        "yclid", "twclid", "ttclid", "igshid", "_hsenc", "_hsmi", "spm",
    )

    fun clean(url: String): String {
        if (!url.startsWith("http://", ignoreCase = true) &&
            !url.startsWith("https://", ignoreCase = true)
        ) {
            return url
        }
        val queryStart = url.indexOf('?')
        if (queryStart < 0) return url
        val fragmentStart = url.indexOf('#', startIndex = queryStart)
        val base = url.substring(0, queryStart)
        val rawQuery = if (fragmentStart >= 0) {
            url.substring(queryStart + 1, fragmentStart)
        } else {
            url.substring(queryStart + 1)
        }
        val fragment = if (fragmentStart >= 0) url.substring(fragmentStart) else ""
        if (rawQuery.isEmpty()) return url

        val kept = rawQuery.split('&').filter { pair ->
            if (pair.isEmpty()) return@filter false
            val key = pair.substringBefore('=').lowercase()
            !key.startsWith("utm_") && key !in TRACKING_EXACT
        }
        return if (kept.isEmpty()) {
            base + fragment
        } else {
            "$base?${kept.joinToString("&")}$fragment"
        }
    }
}

enum class AdResourceType {
    Script,
    Image,
    Stylesheet,
    XmlHttpRequest,
    Subdocument,
    Media,
    Font,
    Other,
}

data class ParsedNetworkRule(
    val raw: String,
    val isException: Boolean,
    val domainAnchor: String? = null,
    val pattern: String,
    val regex: Regex? = null,
    val isAnchoredStart: Boolean = false,
    val isAnchoredEnd: Boolean = false,
    val thirdParty: Boolean? = null,
    val includeDomains: Set<String> = emptySet(),
    val excludeDomains: Set<String> = emptySet(),
    val resourceTypes: Set<AdResourceType> = emptySet(),
    val excludeResourceTypes: Set<AdResourceType> = emptySet(),
) {
    fun matches(
        url: String,
        urlLower: String,
        host: String,
        pageHost: String,
        isThirdParty: Boolean,
        resourceType: AdResourceType,
    ): Boolean {
        if (thirdParty != null && thirdParty != isThirdParty) return false
        if (resourceTypes.isNotEmpty() && resourceType !in resourceTypes) return false
        if (resourceType in excludeResourceTypes) return false
        if (pageHost.isNotEmpty()) {
            if (includeDomains.isNotEmpty() && includeDomains.none { matchesDomain(pageHost, it) }) return false
            if (excludeDomains.any { matchesDomain(pageHost, it) }) return false
        } else if (includeDomains.isNotEmpty()) {
            return false
        }

        if (regex != null) {
            return regex.containsMatchIn(url)
        }
        if (domainAnchor != null) {
            if (!matchesDomain(host, domainAnchor)) return false
            if (pattern.isEmpty() || pattern == "^") return true
        }
        return matchWildcard(urlLower, pattern, isAnchoredStart, isAnchoredEnd)
    }

    private fun matchWildcard(
        text: String,
        pat: String,
        anchorStart: Boolean,
        anchorEnd: Boolean,
    ): Boolean {
        if (pat.isEmpty()) return true
        if (!pat.contains('*') && !pat.contains('^')) {
            return when {
                anchorStart && anchorEnd -> text == pat
                anchorStart -> text.startsWith(pat)
                anchorEnd -> text.endsWith(pat)
                else -> text.contains(pat)
            }
        }
        val regexStr = buildString {
            if (anchorStart) append('^')
            for (ch in pat) {
                when (ch) {
                    '*' -> append(".*")
                    '^' -> append("(?:[^a-zA-Z0-9_.%-]|$)")
                    '.', '?', '+', '(', ')', '[', ']', '{', '}', '\\', '|', '$' -> append('\\').append(ch)
                    else -> append(ch)
                }
            }
            if (anchorEnd) append('$')
        }
        return runCatching { Regex(regexStr).containsMatchIn(text) }.getOrDefault(false)
    }

    private fun matchesDomain(host: String, domain: String): Boolean {
        return host == domain || host.endsWith(".$domain")
    }
}

class FilterEngine(rules: Iterable<String>) {
    private data class CosmeticRule(
        val selector: String,
        val excludeDomains: Set<String>,
    )

    private val domainBlockMap = HashMap<String, MutableList<ParsedNetworkRule>>()
    private val domainAllowMap = HashMap<String, MutableList<ParsedNetworkRule>>()
    private val tokenBlockMap = HashMap<String, MutableList<ParsedNetworkRule>>()
    private val tokenAllowMap = HashMap<String, MutableList<ParsedNetworkRule>>()
    private val regexBlockList = ArrayList<ParsedNetworkRule>()
    private val regexAllowList = ArrayList<ParsedNetworkRule>()
    private val genericHideRules = ArrayList<CosmeticRule>()
    private val genericUnhideRules = ArrayList<CosmeticRule>()
    private val domainHideRules = HashMap<String, MutableList<CosmeticRule>>()
    private val domainUnhideRules = HashMap<String, MutableList<CosmeticRule>>()

    val ruleCount: Int

    init {
        var count = 0
        for (rawLine in rules) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith('!') || line.startsWith('[')) continue
            if (line.contains("#?#") || line.contains("##+js") || line.contains("\$redirect") || line.contains("\$csp")) {
                continue
            }
            if (parseCosmeticRule(line)) {
                count++
                continue
            }
            val parsed = parseNetworkRule(line) ?: continue
            indexNetworkRule(parsed)
            count++
        }
        ruleCount = count
    }

    fun shouldBlock(
        url: String,
        pageUrl: String,
        resourceType: AdResourceType = AdResourceType.Other,
    ): Boolean {
        val urlLower = url.lowercase()
        val host = extractHost(urlLower)
        val pageHost = extractHost(pageUrl.lowercase())
        if (host.isEmpty()) return false
        val isThirdParty = pageHost.isNotEmpty() && !sameSite(host, pageHost)

        // Exception rules take priority
        if (matchesIndexed(domainAllowMap, tokenAllowMap, regexAllowList, url, urlLower, host, pageHost, isThirdParty, resourceType)) {
            return false
        }
        return matchesIndexed(domainBlockMap, tokenBlockMap, regexBlockList, url, urlLower, host, pageHost, isThirdParty, resourceType)
    }

    fun buildCosmeticCss(pageUrl: String): String {
        val pageHost = extractHost(pageUrl.lowercase())
        val unhidden = mutableSetOf<String>()
        genericUnhideRules.forEach { rule ->
            if (rule.excludeDomains.none { pageHost.isNotEmpty() && matchesDomainRule(pageHost, it) }) {
                unhidden.add(rule.selector)
            }
        }
        if (pageHost.isNotEmpty()) {
            forEachHostSuffix(pageHost) { suffix ->
                domainUnhideRules[suffix]?.forEach { rule ->
                    if (rule.excludeDomains.none { matchesDomainRule(pageHost, it) }) {
                        unhidden.add(rule.selector)
                    }
                }
            }
        }
        val selectors = LinkedHashSet<String>()
        if (pageHost.isNotEmpty()) {
            forEachHostSuffix(pageHost) { suffix ->
                domainHideRules[suffix]?.forEach { rule ->
                    if (rule.selector !in unhidden &&
                        rule.excludeDomains.none { matchesDomainRule(pageHost, it) }
                    ) {
                        selectors.add(rule.selector)
                    }
                }
            }
        }
        for (rule in genericHideRules) {
            if (rule.excludeDomains.none { pageHost.isNotEmpty() && matchesDomainRule(pageHost, it) } &&
                rule.selector !in unhidden
            ) {
                selectors.add(rule.selector)
            }
            if (selectors.size >= 400) break
        }
        if (selectors.isEmpty()) return ""
        return "${selectors.joinToString(",")}{display:none!important;}"
    }

    private fun matchesDomainRule(host: String, domain: String): Boolean =
        host == domain || host.endsWith(".$domain")

    private fun matchesIndexed(
        domainMap: Map<String, List<ParsedNetworkRule>>,
        tokenMap: Map<String, List<ParsedNetworkRule>>,
        regexList: List<ParsedNetworkRule>,
        url: String,
        urlLower: String,
        host: String,
        pageHost: String,
        isThirdParty: Boolean,
        resourceType: AdResourceType,
    ): Boolean {
        var matched = false
        forEachHostSuffix(host) { suffix ->
            if (matched) return@forEachHostSuffix
            domainMap[suffix]?.forEach { rule ->
                if (!matched && rule.matches(url, urlLower, host, pageHost, isThirdParty, resourceType)) {
                    matched = true
                }
            }
        }
        if (matched) return true

        for (token in tokenize(urlLower)) {
            tokenMap[token]?.forEach { rule ->
                if (rule.matches(url, urlLower, host, pageHost, isThirdParty, resourceType)) {
                    return true
                }
            }
        }
        for (rule in regexList) {
            if (rule.matches(url, urlLower, host, pageHost, isThirdParty, resourceType)) {
                return true
            }
        }
        return false
    }

    private fun parseCosmeticRule(line: String): Boolean {
        val unhideIdx = line.indexOf("#@#")
        if (unhideIdx >= 0) {
            val domainPart = line.substring(0, unhideIdx).trim()
            val selector = line.substring(unhideIdx + 3).trim()
            if (selector.isEmpty()) return true
            indexCosmeticRule(
                domainPart = domainPart,
                selector = selector,
                isException = true,
            )
            return true
        }
        val hideIdx = line.indexOf("##")
        if (hideIdx >= 0) {
            val domainPart = line.substring(0, hideIdx).trim()
            val selector = line.substring(hideIdx + 2).trim()
            if (selector.isEmpty()) return true
            indexCosmeticRule(
                domainPart = domainPart,
                selector = selector,
                isException = false,
            )
            return true
        }
        return false
    }

    private fun indexCosmeticRule(
        domainPart: String,
        selector: String,
        isException: Boolean,
    ) {
        val includeDomains = LinkedHashSet<String>()
        val excludeDomains = LinkedHashSet<String>()
        if (domainPart.isNotEmpty()) {
            domainPart.split(',').forEach { rawDomain ->
                val token = rawDomain.trim().lowercase()
                if (token.isEmpty()) return@forEach
                if (token.startsWith('~')) {
                    token.substring(1).takeIf { it.isNotEmpty() }?.let(excludeDomains::add)
                } else {
                    includeDomains.add(token)
                }
            }
        }
        if (domainPart.isNotEmpty() && includeDomains.isEmpty() && excludeDomains.isEmpty()) return

        val rule = CosmeticRule(selector = selector, excludeDomains = excludeDomains)
        val genericRules = if (isException) genericUnhideRules else genericHideRules
        val domainRules = if (isException) domainUnhideRules else domainHideRules
        if (includeDomains.isEmpty()) {
            genericRules.add(rule)
        } else {
            includeDomains.forEach { domain ->
                domainRules.getOrPut(domain) { mutableListOf() }.add(rule)
            }
        }
    }

    private fun parseNetworkRule(line: String): ParsedNetworkRule? {
        var working = line
        val isException = working.startsWith("@@")
        if (isException) working = working.substring(2)

        var thirdParty: Boolean? = null
        val includeDomains = mutableSetOf<String>()
        val excludeDomains = mutableSetOf<String>()
        val resourceTypes = mutableSetOf<AdResourceType>()
        val excludeResourceTypes = mutableSetOf<AdResourceType>()

        val optIdx = working.lastIndexOf('$')
        if (optIdx > 0 && !working.endsWith('/')) {
            val optStr = working.substring(optIdx + 1)
            working = working.substring(0, optIdx)
            val options = optStr.split(',')
            for (rawOpt in options) {
                val opt = rawOpt.trim().lowercase()
                if (opt.isEmpty()) continue
                when {
                    opt == "third-party" || opt == "3p" -> thirdParty = true
                    opt == "~third-party" || opt == "~3p" || opt == "first-party" || opt == "1p" -> thirdParty = false
                    opt.startsWith("domain=") -> {
                        opt.removePrefix("domain=").split('|').forEach { d ->
                            val clean = d.trim()
                            if (clean.startsWith('~')) excludeDomains.add(clean.substring(1))
                            else if (clean.isNotEmpty()) includeDomains.add(clean)
                        }
                    }
                    opt == "script" -> resourceTypes.add(AdResourceType.Script)
                    opt == "~script" -> excludeResourceTypes.add(AdResourceType.Script)
                    opt == "image" -> resourceTypes.add(AdResourceType.Image)
                    opt == "~image" -> excludeResourceTypes.add(AdResourceType.Image)
                    opt == "stylesheet" -> resourceTypes.add(AdResourceType.Stylesheet)
                    opt == "~stylesheet" -> excludeResourceTypes.add(AdResourceType.Stylesheet)
                    opt == "xmlhttprequest" || opt == "xhr" -> resourceTypes.add(AdResourceType.XmlHttpRequest)
                    opt == "~xmlhttprequest" || opt == "~xhr" -> excludeResourceTypes.add(AdResourceType.XmlHttpRequest)
                    opt == "subdocument" -> resourceTypes.add(AdResourceType.Subdocument)
                    opt == "~subdocument" -> excludeResourceTypes.add(AdResourceType.Subdocument)
                    opt == "media" -> resourceTypes.add(AdResourceType.Media)
                    opt == "~media" -> excludeResourceTypes.add(AdResourceType.Media)
                    opt == "font" -> resourceTypes.add(AdResourceType.Font)
                    opt == "~font" -> excludeResourceTypes.add(AdResourceType.Font)
                    opt == "other" -> resourceTypes.add(AdResourceType.Other)
                    opt == "~other" -> excludeResourceTypes.add(AdResourceType.Other)
                    opt == "important" || opt == "match-case" -> Unit
                    // Reject rules relying on unsupported modifiers (e.g. $ping, $popup, $badfilter,
                    // $elemhide, $generichide, $document, $removeparam, $csp, $redirect) so they
                    // cannot degrade into overly broad request blockers.
                    else -> return null
                }
            }
        }

        if (working.isEmpty()) return null

        // Regex rule
        if (working.startsWith('/') && working.endsWith('/') && working.length > 2) {
            val regex = runCatching { Regex(working.substring(1, working.length - 1), RegexOption.IGNORE_CASE) }
                .getOrNull() ?: return null
            return ParsedNetworkRule(
                raw = line,
                isException = isException,
                pattern = "",
                regex = regex,
                thirdParty = thirdParty,
                includeDomains = includeDomains,
                excludeDomains = excludeDomains,
                resourceTypes = resourceTypes,
                excludeResourceTypes = excludeResourceTypes,
            )
        }

        var domainAnchor: String? = null
        var anchorStart = false
        var anchorEnd = false

        if (working.startsWith("||")) {
            val rest = working.substring(2)
            val endHost = rest.indexOfFirst { it == '^' || it == '/' || it == '*' || it == '?' }
            domainAnchor = if (endHost < 0) rest.lowercase() else rest.substring(0, endHost).lowercase()
            working = if (endHost < 0) "" else rest.substring(endHost).lowercase()
        } else {
            if (working.startsWith('|')) {
                anchorStart = true
                working = working.substring(1)
            }
            if (working.endsWith('|')) {
                anchorEnd = true
                working = working.substring(0, working.length - 1)
            }
            working = working.lowercase()
            // Avoid catch-all wildcard-only rules with no domain anchor or usable token.
            if (tokenize(working).isEmpty()) return null
        }

        return ParsedNetworkRule(
            raw = line,
            isException = isException,
            domainAnchor = domainAnchor?.takeIf { it.isNotEmpty() },
            pattern = working,
            isAnchoredStart = anchorStart,
            isAnchoredEnd = anchorEnd,
            thirdParty = thirdParty,
            includeDomains = includeDomains,
            excludeDomains = excludeDomains,
            resourceTypes = resourceTypes,
            excludeResourceTypes = excludeResourceTypes,
        )
    }

    private fun indexNetworkRule(rule: ParsedNetworkRule) {
        val domainMap = if (rule.isException) domainAllowMap else domainBlockMap
        val tokenMap = if (rule.isException) tokenAllowMap else tokenBlockMap
        val regexList = if (rule.isException) regexAllowList else regexBlockList

        if (rule.regex != null) {
            if (regexList.size < 200) regexList.add(rule)
            return
        }
        if (rule.domainAnchor != null) {
            domainMap.getOrPut(rule.domainAnchor) { mutableListOf() }.add(rule)
            return
        }
        val bestToken = tokenize(rule.pattern).maxByOrNull { it.length }
        if (bestToken != null) {
            tokenMap.getOrPut(bestToken) { mutableListOf() }.add(rule)
        } else if (regexList.size < 200) {
            regexList.add(rule)
        }
    }

    private fun tokenize(text: String): List<String> = TOKEN_REGEX.findAll(text)
        .map { it.value }
        .filter { it.length >= 3 }
        .toList()

    private fun forEachHostSuffix(host: String, action: (String) -> Unit) {
        var current = host
        while (true) {
            action(current)
            val dot = current.indexOf('.')
            if (dot < 0) break
            current = current.substring(dot + 1)
        }
    }

    private fun extractHost(url: String): String = try {
        URI(url).host?.lowercase().orEmpty()
    } catch (_: Exception) {
        ""
    }

    private fun sameSite(hostA: String, hostB: String): Boolean {
        if (hostA == hostB) return true
        return hostA.endsWith(".$hostB") || hostB.endsWith(".$hostA")
    }

    companion object {
        private val TOKEN_REGEX = Regex("[a-z0-9]{3,}")
    }
}
