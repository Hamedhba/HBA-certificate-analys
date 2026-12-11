package com.hba.crt.crypto

import android.net.http.X509TrustManagerExtensions
import com.hba.crt.model.TrustValidationResult
import java.security.KeyStore
import java.security.cert.CertPathValidatorException
import java.security.cert.CertificateExpiredException
import java.security.cert.CertificateNotYetValidException
import java.security.cert.PKIXReason
import java.security.cert.X509Certificate
import java.util.Date
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * Validates a collected X.509 certificate chain against the Android system trust store
 * (or an injected X509TrustManager for deterministic testing).
 */
class TrustValidator(
    private val customTrustManager: X509TrustManager? = null,
    private val nowProvider: () -> Date = { Date() }
) {

    fun getSystemTrustManager(): X509TrustManager? {
        if (customTrustManager != null) return customTrustManager
        return try {
            val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            tmf.init(null as KeyStore?)
            tmf.trustManagers.filterIsInstance<X509TrustManager>().firstOrNull()
        } catch (_: Exception) {
            null
        }
    }

    fun validate(chain: List<X509Certificate>, asciiHost: String): TrustValidationResult {
        if (chain.isEmpty()) {
            return TrustValidationResult(
                isTrustedBySystem = false,
                failureReasonFa = "زنجیره گواهی خالی است.",
                chainLength = 0,
                chainOrderValid = false,
                chainOrderNoteFa = "گواهی‌ای برای بررسی ترتیب وجود ندارد."
            )
        }

        val trustManager = getSystemTrustManager()
            ?: return TrustValidationResult(
                isTrustedBySystem = false,
                failureReasonFa = "دسترسی به مخزن اعتماد سیستم (System Trust Store) امکان‌پذیر نشد.",
                chainLength = chain.size,
                chainOrderValid = false,
                chainOrderNoteFa = "بررسی ترتیب زنجیره انجام نشد."
            )

        val (orderValid, orderNote) = verifyChainOrdering(chain)
        val rootInfo = findRootCertificateSummary(chain, trustManager)
        val missingIssuerNote = findMissingIssuerSummary(chain, trustManager)

        val chainArray = chain.toTypedArray()
        val authType = determineAuthType(chain.first())

        return try {
            if (customTrustManager == null) {
                val extensions = X509TrustManagerExtensions(trustManager)
                val trustedChain = extensions.checkServerTrusted(chainArray, authType, asciiHost)
                val resolvedRoot = trustedChain.lastOrNull()?.let { formatRootSummary(it) } ?: rootInfo
                TrustValidationResult(
                    isTrustedBySystem = true,
                    chainLength = chain.size,
                    chainOrderValid = orderValid,
                    chainOrderNoteFa = orderNote,
                    rootCertificateSummary = resolvedRoot,
                    missingIssuerSummaryFa = null
                )
            } else {
                trustManager.checkServerTrusted(chainArray, authType)
                TrustValidationResult(
                    isTrustedBySystem = true,
                    chainLength = chain.size,
                    chainOrderValid = orderValid,
                    chainOrderNoteFa = orderNote,
                    rootCertificateSummary = rootInfo,
                    missingIssuerSummaryFa = null
                )
            }
        } catch (e: Exception) {
            val (reasonFa, detail) = classifyTrustFailure(e, chain)
            TrustValidationResult(
                isTrustedBySystem = false,
                failureReasonFa = reasonFa,
                failureDetail = detail,
                chainLength = chain.size,
                chainOrderValid = orderValid,
                chainOrderNoteFa = orderNote,
                rootCertificateSummary = rootInfo,
                missingIssuerSummaryFa = missingIssuerNote
            )
        }
    }

    private fun determineAuthType(leaf: X509Certificate): String {
        return when (leaf.publicKey.algorithm.uppercase()) {
            "RSA" -> "RSA"
            "EC", "ECDSA" -> "ECDHE_ECDSA"
            "DSA" -> "DHE_DSS"
            else -> "UNKNOWN"
        }
    }

    private fun verifyChainOrdering(chain: List<X509Certificate>): Pair<Boolean, String> {
        if (chain.size == 1) {
            val single = chain[0]
            return if (single.subjectX500Principal == single.issuerX500Principal) {
                true to "تک‌گواهی خودامضا (Self-Signed)"
            } else {
                true to "تک‌گواهی سرور (صادرکننده در زنجیره ارسال شده نیست؛ از مخزن سیستم یا AIA بررسی می‌شود)"
            }
        }

        for (i in 0 until chain.size - 1) {
            val child = chain[i]
            val parent = chain[i + 1]
            if (child.issuerX500Principal != parent.subjectX500Principal) {
                return false to "عدم تطابق ترتیب زنجیره در جایگاه ${i + 1}: صادرکننده با موضوع گواهی بعدی برابر نیست."
            }
            try {
                child.verify(parent.publicKey)
            } catch (_: Exception) {
                return false to "امضای گواهی شماره ${i + 1} توسط گواهی بعدی در زنجیره تأیید نشد."
            }
        }

        return true to "ترتیب زنجیره معتبر است (سرور ← میانی${if (chain.last().subjectX500Principal == chain.last().issuerX500Principal) " ← ریشه" else ""})."
    }

    private fun findRootCertificateSummary(
        chain: List<X509Certificate>,
        trustManager: X509TrustManager
    ): String? {
        val last = chain.last()
        if (last.subjectX500Principal == last.issuerX500Principal && isSelfSignedVerified(last)) {
            return "${last.subjectX500Principal.name} (ارسال‌شده توسط سرور)"
        }
        val anchor = trustManager.acceptedIssuers.firstOrNull { issuer ->
            issuer.subjectX500Principal == last.issuerX500Principal &&
                runCatching { last.verify(issuer.publicKey) }.isSuccess
        }
        return anchor?.let { "${it.subjectX500Principal.name} (در مخزن اعتماد سیستم)" }
    }

    private fun findMissingIssuerSummary(
        chain: List<X509Certificate>,
        trustManager: X509TrustManager
    ): String? {
        val last = chain.last()
        if (last.subjectX500Principal == last.issuerX500Principal) {
            return "گواهی انتهای زنجیره خودامضا است اما در مخزن اعتماد دستگاه قرار ندارد."
        }
        val inSystem = trustManager.acceptedIssuers.any { issuer ->
            issuer.subjectX500Principal == last.issuerX500Principal &&
                runCatching { last.verify(issuer.publicKey) }.isSuccess
        }
        if (inSystem) return null
        return "صادرکننده گواهی انتهای زنجیره (${last.issuerX500Principal.name}) نه در زنجیره ارسالی و نه در مخزن اعتماد دستگاه یافت نشد."
    }

    private fun formatRootSummary(cert: X509Certificate): String {
        return cert.subjectX500Principal.name
    }

    private fun isSelfSignedVerified(cert: X509Certificate): Boolean {
        return try {
            cert.subjectX500Principal == cert.issuerX500Principal &&
                runCatching { cert.verify(cert.publicKey) }.isSuccess
        } catch (_: Exception) {
            false
        }
    }

    private fun classifyTrustFailure(
        error: Exception,
        chain: List<X509Certificate>
    ): Pair<String, String?> {
        val now = nowProvider()
        val rootCause = generateSequence<Throwable>(error) { it.cause }.lastOrNull()
        val allMessages = generateSequence<Throwable>(error) { it.cause }
            .mapNotNull { it.message }
            .joinToString(" | ")

        // Check date issues first across chain
        chain.forEachIndexed { idx, cert ->
            if (now.after(cert.notAfter)) {
                val label = if (idx == 0) "گواهی سرور" else "گواهی شماره ${idx + 1} زنجیره"
                return "$label منقضی شده است." to allMessages
            }
            if (now.before(cert.notBefore)) {
                val label = if (idx == 0) "گواهی سرور" else "گواهی شماره ${idx + 1} زنجیره"
                return "$label هنوز وارد دوره اعتبار نشده است." to allMessages
            }
        }

        if (rootCause is CertificateExpiredException) {
            return "یکی از گواهی‌های زنجیره منقضی شده است." to allMessages
        }
        if (rootCause is CertificateNotYetValidException) {
            return "یکی از گواهی‌های زنجیره هنوز معتبر نشده است." to allMessages
        }

        if (rootCause is CertPathValidatorException) {
            return when (rootCause.reason) {
                PKIXReason.NO_TRUST_ANCHOR -> {
                    if (chain.size == 1 && chain[0].subjectX500Principal == chain[0].issuerX500Principal) {
                        "گواهی خودامضا (Self-Signed) است و در مخزن اعتماد سیستم قرار ندارد." to allMessages
                    } else {
                        "لنگر اعتماد (Trust Anchor / Root CA) برای زنجیره در مخزن سیستم یافت نشد یا زنجیره ناقص است." to allMessages
                    }
                }
                CertPathValidatorException.BasicReason.INVALID_SIGNATURE ->
                    "امضای دیجیتال یکی از گواهی‌ها در زنجیره نامعتبر است." to allMessages
                CertPathValidatorException.BasicReason.EXPIRED ->
                    "یکی از گواهی‌های زنجیره منقضی شده است." to allMessages
                CertPathValidatorException.BasicReason.NOT_YET_VALID ->
                    "یکی از گواهی‌های زنجیره هنوز معتبر نشده است." to allMessages
                PKIXReason.NOT_CA_CERT ->
                    "گواهی صادرکننده مجوز CA (Basic Constraints) ندارد." to allMessages
                PKIXReason.PATH_TOO_LONG ->
                    "طول زنجیره از محدودیت PathLength گواهی صادرکننده فراتر رفته است." to allMessages
                PKIXReason.INVALID_KEY_USAGE ->
                    "محدودیت Key Usage در یکی از گواهی‌های زنجیره نقض شده است." to allMessages
                else ->
                    "اعتبارسنجی مسیر گواهی توسط سیستم رد شد." to allMessages
            }
        }

        val lower = allMessages.lowercase()
        val reason = when {
            lower.contains("trust anchor") || lower.contains("unable to find valid certification path") -> {
                if (chain.size == 1 && chain[0].subjectX500Principal == chain[0].issuerX500Principal) {
                    "گواهی خودامضا است و توسط دستگاه مورد اعتماد نیست."
                } else {
                    "صادرکننده ریشه در مخزن اعتماد سیستم یافت نشد یا زنجیره میانی ناقص است."
                }
            }
            lower.contains("ext") && lower.contains("critical") ->
                "گواهی دارای پسوند Critical پشتیبانی‌نشده است."
            lower.contains("signature") ->
                "امضای رمزنگاری گواهی معتبر نیست."
            else ->
                "زنجیره گواهی توسط مخزن اعتماد اندروید تأیید نشد."
        }
        return reason to allMessages.ifBlank { error.javaClass.simpleName }
    }
}
