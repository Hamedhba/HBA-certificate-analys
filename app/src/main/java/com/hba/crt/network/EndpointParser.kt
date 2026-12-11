package com.hba.crt.network

import com.hba.crt.model.AnalysisErrorType
import com.hba.crt.model.ParseOutcome
import com.hba.crt.model.ParsedEndpoint
import java.net.IDN
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI
import java.util.Locale

/**
 * Strict input parser for hostnames, IPv4/IPv6 literals, and HTTPS URLs.
 */
object EndpointParser {

    const val DEFAULT_HTTPS_PORT = 443

    fun parse(rawInput: String): ParseOutcome {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return ParseOutcome.Error(
                AnalysisErrorType.EMPTY_INPUT,
                "لطفاً نام دامنه یا نشانی HTTPS را وارد کنید."
            )
        }

        if (trimmed.any { it.isWhitespace() || it.isISOControl() }) {
            return ParseOutcome.Error(
                AnalysisErrorType.INVALID_URL,
                "نشانی واردشده شامل فاصله یا کاراکتر نامعتبر است."
            )
        }

        val schemeSeparatorIdx = trimmed.indexOf("://")
        val candidateUrl: String = if (schemeSeparatorIdx >= 0) {
            val scheme = trimmed.substring(0, schemeSeparatorIdx).lowercase(Locale.ROOT)
            if (scheme == "http") {
                return ParseOutcome.Error(
                    AnalysisErrorType.UNSUPPORTED_SCHEME,
                    "پروتکل HTTP پشتیبانی نمی‌شود و به صورت خودکار به HTTPS تبدیل نمی‌گردد؛ لطفاً نشانی https:// یا نام دامنه را وارد کنید."
                )
            }
            if (scheme != "https") {
                return ParseOutcome.Error(
                    AnalysisErrorType.UNSUPPORTED_SCHEME,
                    "پروتکل «$scheme» پشتیبانی نمی‌شود؛ فقط HTTPS مجاز است."
                )
            }
            trimmed
        } else {
            // Check for non-hierarchical schemes like "javascript:alert(1)" or "ftp:..."
            val firstColon = trimmed.indexOf(':')
            val hasBareIpv6Colons = trimmed.count { it == ':' } > 1
            if (firstColon > 0 && !hasBareIpv6Colons && !trimmed.startsWith("[")) {
                val beforeColon = trimmed.substring(0, firstColon)
                val afterColon = trimmed.substring(firstColon + 1)
                // If afterColon is NOT starting with digits (port), check if it's a scheme like "ftp:foo"
                val portPart = afterColon.substringBefore('/')
                if (portPart.isEmpty() || portPart.any { !it.isDigit() }) {
                    if (beforeColon.all { it.isLetter() }) {
                        return ParseOutcome.Error(
                            AnalysisErrorType.UNSUPPORTED_SCHEME,
                            "طرح نشانی (Scheme) نامعتبر است؛ فقط HTTPS پشتیبانی می‌شود."
                        )
                    }
                }
            }

            if (hasBareIpv6Colons && !trimmed.startsWith("[")) {
                val bareIpv6Candidate = trimmed.substringBefore('/')
                if (isValidIpv6Literal(bareIpv6Candidate)) {
                    "https://[$bareIpv6Candidate]"
                } else {
                    return ParseOutcome.Error(
                        AnalysisErrorType.MALFORMED_HOST,
                        "نشانی IPv6 نامعتبر است. برای پورت دلخواه از قالب [IPv6]:port استفاده کنید."
                    )
                }
            } else {
                "https://$trimmed"
            }
        }

        val uri = try {
            URI(candidateUrl)
        } catch (_: Exception) {
            // Try IDN conversion on authority if raw Unicode host caused URI syntax issue
            tryConvertUnicodeUri(candidateUrl)
                ?: return ParseOutcome.Error(
                    AnalysisErrorType.INVALID_URL,
                    "قالب نشانی واردشده معتبر نیست."
                )
        }

        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (scheme != "https") {
            return ParseOutcome.Error(
                AnalysisErrorType.UNSUPPORTED_SCHEME,
                "فقط پروتکل HTTPS پشتیبانی می‌شود."
            )
        }

        val rawAuthority = uri.rawAuthority
        if (rawAuthority.isNullOrBlank()) {
            return ParseOutcome.Error(
                AnalysisErrorType.INVALID_URL,
                "نام میزبان در نشانی یافت نشد."
            )
        }

        if (uri.rawUserInfo != null || rawAuthority.contains('@')) {
            return ParseOutcome.Error(
                AnalysisErrorType.EMBEDDED_CREDENTIALS,
                "استفاده از نام کاربری یا رمز عبور در نشانی مجاز نیست."
            )
        }

        val (rawHost, port) = parseAuthority(rawAuthority)
            ?: return ParseOutcome.Error(
                AnalysisErrorType.INVALID_PORT,
                "شماره پورت نامعتبر است؛ پورت باید عددی بین ۱ تا ۶۵۵۳۵ باشد."
            )

        if (port !in 1..65535) {
            return ParseOutcome.Error(
                AnalysisErrorType.INVALID_PORT,
                "شماره پورت خارج از محدوده مجاز (۱ تا ۶۵۵۳۵) است."
            )
        }

        val unbracketedHost = rawHost.removeSurrounding("[", "]").trim()
        if (unbracketedHost.isEmpty()) {
            return ParseOutcome.Error(
                AnalysisErrorType.MALFORMED_HOST,
                "نام میزبان یا نشانی IP نمی‌تواند خالی باشد."
            )
        }

        // Check if IPv6 literal
        if (rawHost.startsWith("[") || unbracketedHost.contains(':')) {
            if (!isValidIpv6Literal(unbracketedHost)) {
                return ParseOutcome.Error(
                    AnalysisErrorType.MALFORMED_HOST,
                    "نشانی IPv6 نامعتبر است."
                )
            }
            val canonicalIp = normalizeIpLiteral(unbracketedHost) ?: unbracketedHost
            return ParseOutcome.Success(
                ParsedEndpoint(
                    originalInput = trimmed,
                    normalizedHost = canonicalIp,
                    asciiHost = canonicalIp,
                    port = port,
                    isIpAddress = true,
                    isIpv6 = true
                )
            )
        }

        // Check if IPv4 literal
        if (isValidIpv4Literal(unbracketedHost)) {
            return ParseOutcome.Success(
                ParsedEndpoint(
                    originalInput = trimmed,
                    normalizedHost = unbracketedHost,
                    asciiHost = unbracketedHost,
                    port = port,
                    isIpAddress = true,
                    isIpv6 = false
                )
            )
        }

        // Reject malformed numeric-looking IPv4 (e.g. 999.999.999.999 or 1.2.3)
        if (unbracketedHost.all { it.isDigit() || it == '.' }) {
            return ParseOutcome.Error(
                AnalysisErrorType.MALFORMED_HOST,
                "نشانی IPv4 نامعتبر است."
            )
        }

        // Convert internationalized domain name (IDN) to ASCII punycode
        val asciiHost = try {
            IDN.toASCII(unbracketedHost, IDN.USE_STD3_ASCII_RULES)
                .trimEnd('.')
                .lowercase(Locale.ROOT)
        } catch (_: IllegalArgumentException) {
            return ParseOutcome.Error(
                AnalysisErrorType.MALFORMED_HOST,
                "نام دامنه استاندارد نیست و تبدیل IDN با خطا مواجه شد."
            )
        }

        if (!isValidDnsHostname(asciiHost)) {
            return ParseOutcome.Error(
                AnalysisErrorType.MALFORMED_HOST,
                "ساختار نام دامنه نامعتبر است."
            )
        }

        val normalizedDisplayHost = unbracketedHost.trimEnd('.').lowercase(Locale.ROOT)
        return ParseOutcome.Success(
            ParsedEndpoint(
                originalInput = trimmed,
                normalizedHost = normalizedDisplayHost,
                asciiHost = asciiHost,
                port = port,
                isIpAddress = false,
                isIpv6 = false
            )
        )
    }

    private fun tryConvertUnicodeUri(url: String): URI? {
        return try {
            val withoutScheme = url.substringAfter("://")
            val authorityEnd = withoutScheme.indexOfAny(charArrayOf('/', '?', '#')).let {
                if (it == -1) withoutScheme.length else it
            }
            val authority = withoutScheme.substring(0, authorityEnd)
            val rest = withoutScheme.substring(authorityEnd)
            if (authority.contains('@')) return null
            val lastColon = authority.lastIndexOf(':')
            val asciiAuthority = if (lastColon > 0 && !authority.startsWith("[")) {
                val h = authority.substring(0, lastColon)
                val p = authority.substring(lastColon + 1)
                IDN.toASCII(h, IDN.USE_STD3_ASCII_RULES) + ":" + p
            } else {
                IDN.toASCII(authority, IDN.USE_STD3_ASCII_RULES)
            }
            URI("https://$asciiAuthority$rest")
        } catch (_: Exception) {
            null
        }
    }

    private fun parseAuthority(authority: String): Pair<String, Int>? {
        if (authority.startsWith("[")) {
            val closeBracket = authority.indexOf(']')
            if (closeBracket <= 1) return null
            val hostPart = authority.substring(0, closeBracket + 1)
            val remainder = authority.substring(closeBracket + 1)
            if (remainder.isEmpty()) {
                return hostPart to DEFAULT_HTTPS_PORT
            }
            if (!remainder.startsWith(":")) return null
            val portStr = remainder.substring(1)
            if (portStr.isEmpty() || portStr.any { !it.isDigit() }) return null
            val port = portStr.toIntOrNull() ?: return null
            return hostPart to port
        }

        val colonCount = authority.count { it == ':' }
        if (colonCount == 0) {
            return authority to DEFAULT_HTTPS_PORT
        }
        if (colonCount == 1) {
            val idx = authority.indexOf(':')
            val hostPart = authority.substring(0, idx)
            val portStr = authority.substring(idx + 1)
            if (portStr.isEmpty() || portStr.any { !it.isDigit() }) return null
            val port = portStr.toIntOrNull() ?: return null
            return hostPart to port
        }
        return null
    }

    fun isValidIpv4Literal(host: String): Boolean {
        val parts = host.split('.')
        if (parts.size != 4) return false
        for (part in parts) {
            if (part.isEmpty() || part.length > 3 || part.any { !it.isDigit() }) return false
            if (part.length > 1 && part.startsWith('0')) return false
            val num = part.toIntOrNull() ?: return false
            if (num !in 0..255) return false
        }
        return try {
            InetAddress.getByName(host) is Inet4Address
        } catch (_: Exception) {
            false
        }
    }

    fun isValidIpv6Literal(host: String): Boolean {
        val clean = host.removeSurrounding("[", "]")
        if (!clean.contains(':')) return false
        // Reject DNS names or zone IDs with invalid chars
        if (clean.any { !(it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.') }) {
            return false
        }
        return try {
            val addr = InetAddress.getByName(clean)
            addr is Inet6Address
        } catch (_: Exception) {
            false
        }
    }

    fun normalizeIpLiteral(host: String): String? {
        return try {
            InetAddress.getByName(host.removeSurrounding("[", "]")).hostAddress
        } catch (_: Exception) {
            null
        }
    }

    fun isValidDnsHostname(asciiHost: String): Boolean {
        if (asciiHost.isEmpty() || asciiHost.length > 253) return false
        if (asciiHost.startsWith('.') || asciiHost.endsWith('.')) return false
        val labels = asciiHost.split('.')
        if (labels.any { it.isEmpty() || it.length > 63 }) return false
        // Reject pure single-label hosts with trailing/invalid chars? Actually allow localhost or multi-label,
        // while verifying every label matches RFC 1123 (alphanumeric + internal hyphens).
        for (label in labels) {
            if (label.startsWith('-') || label.endsWith('-')) return false
            if (!label.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '-' }) {
                return false
            }
        }
        // TLD should not be purely numeric
        val lastLabel = labels.last()
        if (lastLabel.all { it.isDigit() }) return false
        return true
    }
}
