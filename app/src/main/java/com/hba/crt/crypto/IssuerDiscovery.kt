package com.hba.crt.crypto

import com.hba.crt.network.HttpFetchOutcome
import com.hba.crt.network.HttpFetcher
import com.hba.crt.network.SafeHttpClient
import java.io.ByteArrayInputStream
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Locale
import javax.net.ssl.X509TrustManager

data class DiscoveredIssuer(
    val certificate: X509Certificate,
    val sourceLabelFa: String
)

/**
 * Discovers and cryptographically verifies the issuer certificate for a target X.509 certificate
 * from:
 * 1. The received TLS certificate chain
 * 2. Android system trust store accepted issuers
 * 3. AIA (caIssuers) HTTP/HTTPS endpoints
 *
 * Security note: A certificate fetched from AIA is ONLY accepted if it matches the issuer DN
 * AND cryptographically verifies the target certificate's signature, and is never implicitly
 * added to the system trust store.
 */
class IssuerDiscovery(
    private val httpFetcher: HttpFetcher
) {

    fun findIssuer(
        targetCert: X509Certificate,
        chain: List<X509Certificate>,
        systemTrustManager: X509TrustManager?
    ): DiscoveredIssuer? {
        // 1. Search within the received TLS chain
        for (candidate in chain) {
            if (candidate == targetCert) continue
            if (isVerifiedIssuerOf(targetCert, candidate)) {
                return DiscoveredIssuer(candidate, "زنجیره ارسالی سرور")
            }
        }

        // 2. Search system trust store accepted issuers
        if (systemTrustManager != null) {
            val accepted = runCatching { systemTrustManager.acceptedIssuers }.getOrNull().orEmpty()
            for (candidate in accepted) {
                if (isVerifiedIssuerOf(targetCert, candidate)) {
                    return DiscoveredIssuer(candidate, "مخزن اعتماد سیستم")
                }
            }
        }

        // 3. Download from AIA caIssuers URLs (HTTP/HTTPS only)
        val (_, caIssuersUrls) = CertificateInspector.extractAiaUrls(targetCert)
        for (url in caIssuersUrls) {
            val scheme = url.substringBefore(':').lowercase(Locale.ROOT)
            if (scheme != "http" && scheme != "https") continue

            val fetch = httpFetcher.get(
                url = url,
                maxBytes = SafeHttpClient.MAX_AIA_BYTES,
                accept = "application/pkix-cert, application/x-x509-ca-cert, application/pkcs7-mime, */*"
            )
            if (fetch is HttpFetchOutcome.Success) {
                val parsedCerts = parseCertificates(fetch.response.body)
                for (candidate in parsedCerts) {
                    if (isVerifiedIssuerOf(targetCert, candidate)) {
                        return DiscoveredIssuer(candidate, "نشانی AIA (caIssuers)")
                    }
                }
            }
        }

        return null
    }

    fun isVerifiedIssuerOf(targetCert: X509Certificate, candidateIssuer: X509Certificate): Boolean {
        if (candidateIssuer.subjectX500Principal != targetCert.issuerX500Principal) {
            return false
        }
        return try {
            targetCert.verify(candidateIssuer.publicKey)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun parseCertificates(bytes: ByteArray): List<X509Certificate> {
        if (bytes.isEmpty()) return emptyList()
        return try {
            val cf = CertificateFactory.getInstance("X.509")
            ByteArrayInputStream(bytes).use { stream ->
                cf.generateCertificates(stream).filterIsInstance<X509Certificate>()
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
