package com.dumese.qi.core.common.url

import java.net.InetAddress

object ProxyBypass {
    fun shouldBypassProxy(host: String): Boolean {
        val normalized = normalizeHost(host)
        if (normalized.isEmpty()) return false
        if (normalized == "localhost" ||
            normalized.endsWith(".localhost") ||
            normalized == "localhost.localdomain" ||
            normalized == "local" ||
            normalized.endsWith(".local") ||
            normalized == "tianditu.gov.cn" ||
            normalized.endsWith(".tianditu.gov.cn")
        ) {
            return true
        }

        val address = parseIpLiteral(normalized) ?: return false
        if (address.isLoopbackAddress ||
            address.isSiteLocalAddress ||
            address.isLinkLocalAddress ||
            address.isAnyLocalAddress ||
            address.isMulticastAddress
        ) {
            return true
        }
        val bytes = address.address
        if (bytes.size == 16 && (bytes[0].toInt() and 0xFE) == 0xFC) {
            return true
        }
        if (bytes.size == 16 && isIpv4Mapped(bytes)) {
            return shouldBypassIpv4(bytes.copyOfRange(12, 16))
        }
        return bytes.size == 4 && shouldBypassIpv4(bytes)
    }

    fun webViewBypassRules(): List<String> = buildList {
        add("localhost")
        add("localhost.")
        add("*.localhost")
        add("*.local")
        add("127.*")
        add("0.*")
        add("10.*")
        for (second in 16..31) add("172.$second.*")
        add("192.168.*")
        add("169.254.*")
        add("[::1]")
        add("*.tianditu.gov.cn")
        add("tianditu.gov.cn")
    }

    private fun normalizeHost(raw: String): String {
        val lower = raw.trim().lowercase()
        if (lower.isEmpty()) return ""
        val withoutTrailingDot = lower.removeSuffix(".")
        return if (withoutTrailingDot.startsWith("[") && withoutTrailingDot.endsWith("]")) {
            withoutTrailingDot.substring(1, withoutTrailingDot.length - 1)
        } else {
            withoutTrailingDot
        }
    }

    private fun parseIpLiteral(host: String): InetAddress? {
        val looksLikeIpv4 = host.matches(Regex("^\\d{1,3}(?:\\.\\d{1,3}){3}$"))
        val looksLikeIpv6 = host.contains(':') && !host.contains('%')
        if (!looksLikeIpv4 && !looksLikeIpv6) return null
        return runCatching { InetAddress.getByName(host) }.getOrNull()
    }

    private fun isIpv4Mapped(bytes: ByteArray): Boolean {
        for (i in 0 until 10) if (bytes[i].toInt() != 0) return false
        return bytes[10].toInt() == 0xFF && bytes[11].toInt() == 0xFF
    }

    private fun shouldBypassIpv4(bytes: ByteArray): Boolean {
        val first = bytes[0].toInt() and 0xFF
        val second = bytes[1].toInt() and 0xFF
        return first == 127 ||
            first == 10 ||
            (first == 172 && second in 16..31) ||
            (first == 192 && second == 168) ||
            (first == 169 && second == 254) ||
            first == 0
    }
}
