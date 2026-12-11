package com.hba.crt.crypto

import com.hba.crt.model.CrlCheckOutcome
import com.hba.crt.model.CrlResult
import com.hba.crt.model.RevocationState
import com.hba.crt.network.HttpFetchOutcome
import com.hba.crt.network.HttpFetcher
import com.hba.crt.network.SafeHttpClient
import org.bouncycastle.asn1.x509.CRLDistPoint
import org.bouncycastle.asn1.x509.CRLReason
import org.bouncycastle.asn1.x509.Extension
import org.bouncycastle.asn1.x509.GeneralName
import org.bouncycastle.asn1.x509.GeneralNames
import org.bouncycastle.asn1.x509.IssuingDistributionPoint
import org.bouncycastle.cert.X509CRLHolder
import org.bouncycastle.cert.jcajce.JcaX509CertificateHolder
import org.bouncycastle.jce.provider.BouncyCastleProvider
import java.io.ByteArrayInputStream
import java.security.cert.CertificateFactory
import java.security.cert.X509CRL
import java.security.cert.X509Certificate
import java.util.Date
import java.util.Locale

/**
 * Full RFC 5280 CRL retriever and cryptographic validator.
 */
class CrlChecker(
    private val httpFetcher: HttpFetcher,
    private val nowProvider: () -> Date = { Date() },
    private val clockSkewMs: Long = 300_000L // 5 minutes
) {

    private val bcProvider = BouncyCastleProvider()

    private data class DistributionPointCandidate(
        val url: String,
        val hasReasonRestriction: Boolean,
        val hasCrlIssuer: Boolean
    )

    companion object {
        private val SUPPORTED_CRL_CRITICAL_OIDS = setOf(
            Extension.cRLNumber.id,
            Extension.issuingDistributionPoint.id
        )

        private val SUPPORTED_ENTRY_CRITICAL_OIDS = setOf(
            Extension.reasonCode.id,
            Extension.invalidityDate.id,
            Extension.certificateIssuer.id
        )

        fun crlReasonToString(code: Int): String {
            return when (code) {
                CRLReason.unspecified -> "نامشخص (unspecified)"
                CRLReason.keyCompromise -> "افشای کلید (keyCompromise)"
                CRLReason.cACompromise -> "افشای مرجع صادرکننده (cACompromise)"
                CRLReason.affiliationChanged -> "تغییر وابستگی (affiliationChanged)"
                CRLReason.superseded -> "جایگزین‌شده (superseded)"
                CRLReason.cessationOfOperation -> "توقف فعالیت (cessationOfOperation)"
                CRLReason.certificateHold -> "تعلیق موقت (certificateHold)"
                CRLReason.removeFromCRL -> "حذف از CRL (removeFromCRL)"
                CRLReason.privilegeWithdrawn -> "سلب امتیاز (privilegeWithdrawn)"
                CRLReason.aACompromise -> "افشای AA (aACompromise)"
                else -> "کد دلیل $code"
            }
        }
    }

    fun check(
        targetCert: X509Certificate,
        issuerCert: X509Certificate?
    ): CrlResult {
        val candidates = extractCandidates(targetCert)
        if (candidates.isEmpty()) {
            return CrlResult(
                outcome = CrlCheckOutcome.UNKNOWN,
                state = RevocationState.UNKNOWN,
                detailFa = "هیچ نشانی HTTP/HTTPS برای فهرست ابطال (CRL Distribution Point) در گواهی ثبت نشده است."
            )
        }

        if (issuerCert == null) {
            return CrlResult(
                outcome = CrlCheckOutcome.ISSUER_UNAVAILABLE,
                state = RevocationState.UNKNOWN,
                distributionPointUrl = candidates.first().url,
                detailFa = "گواهی صادرکننده برای بررسی امضا و اعتبار CRL در دسترس نیست."
            )
        }

        var lastResult: CrlResult? = null
        for (candidate in candidates) {
            if (candidate.hasReasonRestriction || candidate.hasCrlIssuer) {
                lastResult = CrlResult(
                    outcome = CrlCheckOutcome.SCOPE_INVALID,
                    state = RevocationState.UNKNOWN,
                    distributionPointUrl = candidate.url,
                    detailFa = "نقطه توزیع CRL دارای محدودیت دامنه (reasons یا cRLIssuer غیرمستقیم) است و پوشش کامل ندارد."
                )
                continue
            }

            val fetch = httpFetcher.get(
                url = candidate.url,
                maxBytes = SafeHttpClient.MAX_CRL_BYTES,
                accept = "application/pkix-crl, application/x-pkcs7-crl, */*"
            )

            when (fetch) {
                is HttpFetchOutcome.Failure -> {
                    lastResult = CrlResult(
                        outcome = CrlCheckOutcome.UNAVAILABLE,
                        state = RevocationState.UNKNOWN,
                        distributionPointUrl = candidate.url,
                        detailFa = "دریافت CRL از نشانی امکان‌پذیر نبود (${fetch.messageFa})."
                    )
                }
                is HttpFetchOutcome.Success -> {
                    val result = verifyCrlBytes(
                        crlBytes = fetch.response.body,
                        url = candidate.url,
                        targetCert = targetCert,
                        issuerCert = issuerCert
                    )
                    if (result.outcome == CrlCheckOutcome.GOOD ||
                        result.outcome == CrlCheckOutcome.REVOKED
                    ) {
                        return result
                    }
                    lastResult = result
                }
            }
        }

        return lastResult ?: CrlResult(
            outcome = CrlCheckOutcome.UNAVAILABLE,
            state = RevocationState.UNKNOWN,
            detailFa = "بررسی CRL به نتیجه قطعی نرسید."
        )
    }

    fun verifyCrlBytes(
        crlBytes: ByteArray,
        url: String,
        targetCert: X509Certificate,
        issuerCert: X509Certificate
    ): CrlResult {
        if (crlBytes.isEmpty()) {
            return CrlResult(
                outcome = CrlCheckOutcome.UNAVAILABLE,
                state = RevocationState.UNKNOWN,
                distributionPointUrl = url,
                detailFa = "فایل CRL دریافتی خالی است."
            )
        }

        val crl: X509CRL = try {
            val cf = CertificateFactory.getInstance("X.509")
            ByteArrayInputStream(crlBytes).use { cf.generateCRL(it) as X509CRL }
        } catch (_: Exception) {
            return CrlResult(
                outcome = CrlCheckOutcome.UNAVAILABLE,
                state = RevocationState.UNKNOWN,
                distributionPointUrl = url,
                detailFa = "ساختار فایل CRL دریافتی نامعتبر است."
            )
        }

        // Verify CRL issuer identity matches certificate issuer
        if (crl.issuerX500Principal != issuerCert.subjectX500Principal) {
            return CrlResult(
                outcome = CrlCheckOutcome.SCOPE_INVALID,
                state = RevocationState.UNKNOWN,
                distributionPointUrl = url,
                thisUpdateMillis = crl.thisUpdate?.time,
                nextUpdateMillis = crl.nextUpdate?.time,
                detailFa = "صادرکننده CRL با صادرکننده گواهی مطابقت ندارد."
            )
        }

        // Validate issuer KeyUsage cRLSign (bit 6) when KeyUsage extension is present
        val issuerKeyUsage = issuerCert.keyUsage
        if (issuerKeyUsage != null && (issuerKeyUsage.size <= 6 || !issuerKeyUsage[6])) {
            return CrlResult(
                outcome = CrlCheckOutcome.SIGNATURE_INVALID,
                state = RevocationState.UNKNOWN,
                distributionPointUrl = url,
                thisUpdateMillis = crl.thisUpdate?.time,
                nextUpdateMillis = crl.nextUpdate?.time,
                detailFa = "گواهی صادرکننده فاقد مجوز cRLSign در Key Usage است."
            )
        }

        // Verify CRL cryptographic signature
        val signatureOk = runCatching { crl.verify(issuerCert.publicKey) }.isSuccess ||
            runCatching { crl.verify(issuerCert.publicKey, bcProvider) }.isSuccess
        if (!signatureOk) {
            return CrlResult(
                outcome = CrlCheckOutcome.SIGNATURE_INVALID,
                state = RevocationState.UNKNOWN,
                distributionPointUrl = url,
                thisUpdateMillis = crl.thisUpdate?.time,
                nextUpdateMillis = crl.nextUpdate?.time,
                detailFa = "امضای دیجیتال CRL توسط کلید عمومی صادرکننده تأیید نشد."
            )
        }

        // Reject unsupported critical extensions on the CRL
        val criticalOids = crl.criticalExtensionOIDs.orEmpty()
        val unsupportedCritical = criticalOids.filter { it !in SUPPORTED_CRL_CRITICAL_OIDS }
        if (unsupportedCritical.isNotEmpty()) {
            return CrlResult(
                outcome = CrlCheckOutcome.SCOPE_INVALID,
                state = RevocationState.UNKNOWN,
                distributionPointUrl = url,
                thisUpdateMillis = crl.thisUpdate?.time,
                nextUpdateMillis = crl.nextUpdate?.time,
                detailFa = "CRL دارای پسوند Critical پشتیبانی‌نشده است: ${unsupportedCritical.joinToString(", ")}"
            )
        }

        // Reject Delta CRLs
        if (crl.getExtensionValue(Extension.deltaCRLIndicator.id) != null) {
            return CrlResult(
                outcome = CrlCheckOutcome.SCOPE_INVALID,
                state = RevocationState.UNKNOWN,
                distributionPointUrl = url,
                thisUpdateMillis = crl.thisUpdate?.time,
                nextUpdateMillis = crl.nextUpdate?.time,
                detailFa = "این فایل یک Delta CRL است و بدون Base CRL قابل استناد نیست."
            )
        }

        // Validate Issuing Distribution Point constraints if present
        val scopeError = validateIssuingDistributionPoint(crlBytes, targetCert)
        if (scopeError != null) {
            return CrlResult(
                outcome = CrlCheckOutcome.SCOPE_INVALID,
                state = RevocationState.UNKNOWN,
                distributionPointUrl = url,
                thisUpdateMillis = crl.thisUpdate?.time,
                nextUpdateMillis = crl.nextUpdate?.time,
                detailFa = scopeError
            )
        }

        // Validate CRL validity dates
        val now = nowProvider()
        val thisUpdate = crl.thisUpdate
        val nextUpdate = crl.nextUpdate
        if (thisUpdate == null || thisUpdate.time > now.time + clockSkewMs) {
            return CrlResult(
                outcome = CrlCheckOutcome.SCOPE_INVALID,
                state = RevocationState.UNKNOWN,
                distributionPointUrl = url,
                thisUpdateMillis = thisUpdate?.time,
                nextUpdateMillis = nextUpdate?.time,
                detailFa = "زمان thisUpdate در CRL نامعتبر است."
            )
        }
        if (nextUpdate != null && nextUpdate.time < now.time - clockSkewMs) {
            return CrlResult(
                outcome = CrlCheckOutcome.EXPIRED,
                state = RevocationState.UNKNOWN,
                distributionPointUrl = url,
                thisUpdateMillis = thisUpdate.time,
                nextUpdateMillis = nextUpdate.time,
                detailFa = "فهرست ابطال (CRL) منقضی شده است و قابل استناد نیست."
            )
        }

        // Check serial number in CRL
        val entry = crl.getRevokedCertificate(targetCert.serialNumber)
        if (entry != null) {
            val unsupportedEntryCritical = entry.criticalExtensionOIDs.orEmpty()
                .filter { it !in SUPPORTED_ENTRY_CRITICAL_OIDS }
            if (unsupportedEntryCritical.isNotEmpty()) {
                return CrlResult(
                    outcome = CrlCheckOutcome.SCOPE_INVALID,
                    state = RevocationState.UNKNOWN,
                    distributionPointUrl = url,
                    thisUpdateMillis = thisUpdate.time,
                    nextUpdateMillis = nextUpdate?.time,
                    detailFa = "رکورد ابطال دارای پسوند Critical پشتیبانی‌نشده است."
                )
            }
            val reasonText = entry.revocationReason?.let { crlReasonToString(it.ordinal) }
            return CrlResult(
                outcome = CrlCheckOutcome.REVOKED,
                state = RevocationState.REVOKED,
                distributionPointUrl = url,
                thisUpdateMillis = thisUpdate.time,
                nextUpdateMillis = nextUpdate?.time,
                revocationDateMillis = entry.revocationDate?.time,
                revocationReason = reasonText,
                detailFa = "شماره سریال گواهی در فهرست CRL معتبر به عنوان باطل‌شده (REVOKED) ثبت شده است."
            )
        }

        return CrlResult(
            outcome = CrlCheckOutcome.GOOD,
            state = RevocationState.GOOD,
            distributionPointUrl = url,
            thisUpdateMillis = thisUpdate.time,
            nextUpdateMillis = nextUpdate?.time,
            detailFa = "CRL معتبر و امضاشده بررسی شد؛ شماره سریال گواهی در فهرست ابطال وجود ندارد."
        )
    }

    private fun validateIssuingDistributionPoint(
        crlBytes: ByteArray,
        targetCert: X509Certificate
    ): String? {
        return try {
            val holder = X509CRLHolder(crlBytes)
            val ext = holder.getExtension(Extension.issuingDistributionPoint) ?: return null
            val idp = IssuingDistributionPoint.getInstance(ext.parsedValue)
            val isCa = targetCert.basicConstraints >= 0
            if (idp.onlyContainsUserCerts() && isCa) {
                return "محدوده CRL فقط برای گواهی‌های کاربر نهایی است و شامل گواهی CA نمی‌شود."
            }
            if (idp.onlyContainsCACerts() && !isCa) {
                return "محدوده CRL فقط برای گواهی‌های CA است و شامل گواهی سرور نمی‌شود."
            }
            if (idp.onlyContainsAttributeCerts()) {
                return "محدوده CRL فقط مربوط به Attribute Certificates است."
            }
            if (idp.isIndirectCRL) {
                return "CRL از نوع Indirect CRL است که در این بررسی پشتیبانی نمی‌شود."
            }
            if (idp.onlySomeReasons != null) {
                return "CRL فقط شامل بخشی از دلایل ابطال (onlySomeReasons) است."
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun extractCandidates(cert: X509Certificate): List<DistributionPointCandidate> {
        val list = mutableListOf<DistributionPointCandidate>()
        try {
            val holder = JcaX509CertificateHolder(cert)
            val ext = holder.getExtension(Extension.cRLDistributionPoints) ?: return emptyList()
            val crlDp = CRLDistPoint.getInstance(ext.parsedValue)
            for (dp in crlDp.distributionPoints) {
                val dpName = dp.distributionPoint ?: continue
                if (dpName.type != 0) continue
                val hasReasons = dp.reasons != null
                val hasCrlIssuer = dp.crlIssuer != null
                val names = GeneralNames.getInstance(dpName.name)
                for (gn in names.names) {
                    if (gn.tagNo == GeneralName.uniformResourceIdentifier) {
                        val uri = gn.name.toString().trim()
                        val scheme = uri.substringBefore(':').lowercase(Locale.ROOT)
                        if (scheme == "http" || scheme == "https") {
                            list.add(
                                DistributionPointCandidate(
                                    url = uri,
                                    hasReasonRestriction = hasReasons,
                                    hasCrlIssuer = hasCrlIssuer
                                )
                            )
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }
        return list.distinctBy { it.url }
    }
}
