package com.hba.crt.crypto

import com.hba.crt.model.HostnameVerificationResult
import com.hba.crt.model.HostnameVerificationStatus
import com.hba.crt.model.ParsedEndpoint
import org.bouncycastle.asn1.x500.style.BCStyle
import org.bouncycastle.asn1.x500.style.IETFUtils
import org.bouncycastle.cert.jcajce.JcaX509CertificateHolder
import java.net.IDN
import java.net.InetAddress
import java.security.cert.X509Certificate
import java.util.Locale

/**
 * Standards-compliant RFC 6125 / RFC 2818 hostname verification engine.
 */
object HostnameVerifierEngine {

    private const val SAN_EMAIL = 1
    private const val SAN_DNS = 2
    private const val SAN_URI = 6
    private const val SAN_IP = 7

    fun verify(endpoint: ParsedEndpoint, leafCert: X509Certificate): HostnameVerificationResult {
        return try {
            val dnsSans = mutableListOf<String>()
            val ipSans = mutableListOf<String>()
            var hasAnySanEntry = false

            val sans = leafCert.subjectAlternativeNames
            if (sans != null) {
                for (entry in sans) {
                    if (entry.size < 2) continue
                    hasAnySanEntry = true
                    val type = (entry[0] as? Number)?.toInt() ?: continue
                    val value = entry[1]?.toString()?.trim().orEmpty()
                    if (value.isEmpty()) continue
                    when (type) {
                        SAN_DNS -> dnsSans.add(value)
                        SAN_IP -> ipSans.add(value)
                        SAN_URI, SAN_EMAIL -> Unit
                    }
                }
            }

            val cn = extractCommonName(leafCert)

            if (endpoint.isIpAddress) {
                verifyIpAddress(endpoint.asciiHost, ipSans, dnsSans, cn)
            } else {
                verifyDnsHostname(endpoint.asciiHost, dnsSans, ipSans, hasAnySanEntry, cn)
            }
        } catch (e: Exception) {
            HostnameVerificationResult(
                status = HostnameVerificationStatus.UNAVAILABLE,
                explanationFa = "امکان بررسی تطابق نام میزبان وجود نداشت: ${e.message ?: "خطای نامشخص"}"
            )
        }
    }

    private fun verifyIpAddress(
        targetIp: String,
        ipSans: List<String>,
        dnsSans: List<String>,
        cn: String?
    ): HostnameVerificationResult {
        val targetBytes = parseIpBytes(targetIp)
            ?: return HostnameVerificationResult(
                status = HostnameVerificationStatus.UNAVAILABLE,
                explanationFa = "تجزیه نشانی IP هدف برای تطابق گواهی ممکن نبود.",
                candidateDnsSans = dnsSans,
                candidateIpSans = ipSans,
                commonName = cn
            )

        for (sanIp in ipSans) {
            val sanBytes = parseIpBytes(sanIp) ?: continue
            if (targetBytes.contentEquals(sanBytes)) {
                return HostnameVerificationResult(
                    status = HostnameVerificationStatus.VERIFIED,
                    matchedBy = "SAN (IP Address)",
                    matchedPattern = sanIp,
                    explanationFa = "نشانی IP با ورودی IP در Subject Alternative Name (SAN) گواهی مطابقت دارد.",
                    candidateDnsSans = dnsSans,
                    candidateIpSans = ipSans,
                    commonName = cn
                )
            }
        }

        val reason = if (ipSans.isEmpty()) {
            "گواهی فاقد ورودی IP Address در بخش SAN است (نام‌های DNS و CN برای تطابق نشانی IP پذیرفته نمی‌شوند)."
        } else {
            "نشانی IP هدف ($targetIp) با هیچ‌یک از ورودی‌های IP در SAN گواهی (${ipSans.joinToString(", ")}) مطابقت ندارد."
        }

        return HostnameVerificationResult(
            status = HostnameVerificationStatus.REJECTED,
            explanationFa = reason,
            candidateDnsSans = dnsSans,
            candidateIpSans = ipSans,
            commonName = cn
        )
    }

    private fun verifyDnsHostname(
        targetAsciiHost: String,
        dnsSans: List<String>,
        ipSans: List<String>,
        hasAnySanEntry: Boolean,
        cn: String?
    ): HostnameVerificationResult {
        val normalizedTarget = normalizeDns(targetAsciiHost)
            ?: return HostnameVerificationResult(
                status = HostnameVerificationStatus.UNAVAILABLE,
                explanationFa = "نام دامنه هدف قابل نرمال‌سازی برای بررسی تطابق نبود.",
                candidateDnsSans = dnsSans,
                candidateIpSans = ipSans,
                commonName = cn
            )

        // When SAN entries are present, RFC 6125 requires matching against SANs and prohibits CN fallback.
        if (dnsSans.isNotEmpty() || hasAnySanEntry) {
            for (pattern in dnsSans) {
                if (matchesDnsPattern(normalizedTarget, pattern)) {
                    return HostnameVerificationResult(
                        status = HostnameVerificationStatus.VERIFIED,
                        matchedBy = "SAN (DNS)",
                        matchedPattern = pattern,
                        explanationFa = "نام دامنه با الگوی «$pattern» در Subject Alternative Name (SAN) مطابقت دارد.",
                        candidateDnsSans = dnsSans,
                        candidateIpSans = ipSans,
                        commonName = cn
                    )
                }
            }

            val detail = if (dnsSans.isEmpty()) {
                "گواهی دارای پسوند SAN است اما هیچ ورودی DNS در آن ثبت نشده است (مطابق استاندارد، در حضور SAN از CN استفاده نمی‌شود)."
            } else {
                "نام دامنه «$normalizedTarget» با هیچ‌یک از ورودی‌های DNS در SAN (${dnsSans.joinToString(", ")}) مطابقت ندارد."
            }

            return HostnameVerificationResult(
                status = HostnameVerificationStatus.REJECTED,
                explanationFa = detail,
                candidateDnsSans = dnsSans,
                candidateIpSans = ipSans,
                commonName = cn
            )
        }

        // SAN is completely absent: CN fallback is permitted if CN is a valid DNS identity (not an IP).
        if (!cn.isNullOrBlank() && parseIpBytes(cn) == null && matchesDnsPattern(normalizedTarget, cn)) {
            return HostnameVerificationResult(
                status = HostnameVerificationStatus.VERIFIED,
                matchedBy = "CN (Fallback)",
                matchedPattern = cn,
                explanationFa = "پسوند SAN در گواهی وجود ندارد و نام دامنه با Common Name (CN: $cn) مطابقت دارد.",
                candidateDnsSans = dnsSans,
                candidateIpSans = ipSans,
                commonName = cn
            )
        }

        val reason = if (cn.isNullOrBlank()) {
            "گواهی فاقد SAN و فاقد Common Name (CN) قابل تطبیق است."
        } else {
            "گواهی فاقد SAN است و Common Name ($cn) با نام دامنه «$normalizedTarget» مطابقت ندارد."
        }

        return HostnameVerificationResult(
            status = HostnameVerificationStatus.REJECTED,
            explanationFa = reason,
            candidateDnsSans = dnsSans,
            candidateIpSans = ipSans,
            commonName = cn
        )
    }

    /**
     * RFC 6125 DNS matching:
     * - Case-insensitive and IDN-normalized
     * - Wildcard '*' is only permitted as the entire leftmost label (e.g. *.example.com)
     * - Wildcard must not be on a single-label TLD (e.g. *.com is rejected)
     * - Wildcard matches strictly one label (no multi-level subdomain matching)
     */
    fun matchesDnsPattern(targetAsciiHost: String, rawPattern: String): Boolean {
        val target = normalizeDns(targetAsciiHost) ?: return false
        val patternTrimmed = rawPattern.trim().trimEnd('.').lowercase(Locale.ROOT)
        if (patternTrimmed.isEmpty()) return false

        // Reject patterns containing spaces or control chars
        if (patternTrimmed.any { it.isWhitespace() || it.isISOControl() }) return false

        if (!patternTrimmed.contains('*')) {
            val normalizedPattern = normalizeDns(patternTrimmed) ?: return false
            return target == normalizedPattern
        }

        // Wildcard handling
        val patternLabels = patternTrimmed.split('.')
        val targetLabels = target.split('.')

        // Must have at least 3 labels (*.example.com) and exact same label count
        if (patternLabels.size < 3 || patternLabels.size != targetLabels.size) {
            return false
        }

        // '*' must be the entire first label and must NOT appear anywhere else
        if (patternLabels[0] != "*") return false
        for (i in 1 until patternLabels.size) {
            if (patternLabels[i].contains('*')) return false
        }

        // Normalize the non-wildcard suffix via IDN
        val patternSuffix = patternLabels.drop(1).joinToString(".")
        val normalizedSuffix = normalizeDns(patternSuffix) ?: return false
        val targetSuffix = targetLabels.drop(1).joinToString(".")

        // Target leftmost label must be non-empty valid label
        val targetFirstLabel = targetLabels[0]
        if (targetFirstLabel.isEmpty()) return false

        return targetSuffix == normalizedSuffix
    }

    private fun normalizeDns(host: String): String? {
        val cleaned = host.trim().trimEnd('.')
        if (cleaned.isEmpty()) return null
        return try {
            IDN.toASCII(cleaned, IDN.USE_STD3_ASCII_RULES)
                .trimEnd('.')
                .lowercase(Locale.ROOT)
                .takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        }
    }

    private fun parseIpBytes(candidate: String): ByteArray? {
        val clean = candidate.trim().removeSurrounding("[", "]")
        if (clean.isEmpty()) return null
        // Avoid DNS lookups inside InetAddress.getByName by verifying IP literal syntax first
        val looksLikeIpv4 = clean.all { it.isDigit() || it == '.' } && clean.contains('.')
        val looksLikeIpv6 = clean.contains(':') && clean.all {
            it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.'
        }
        if (!looksLikeIpv4 && !looksLikeIpv6) return null
        return try {
            InetAddress.getByName(clean).address
        } catch (_: Exception) {
            null
        }
    }

    fun extractCommonName(cert: X509Certificate): String? {
        return try {
            val holder = JcaX509CertificateHolder(cert)
            val rdns = holder.subject.getRDNs(BCStyle.CN)
            rdns.firstOrNull()?.first?.value?.let { IETFUtils.valueToString(it) }
        } catch (_: Exception) {
            null
        }
    }
}
