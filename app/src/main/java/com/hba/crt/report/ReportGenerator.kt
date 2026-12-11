package com.hba.crt.report

import com.hba.crt.crypto.CertificateInspector
import com.hba.crt.model.CertificateDetails
import com.hba.crt.model.CertificateRole
import com.hba.crt.model.CrlCheckOutcome
import com.hba.crt.model.HostnameVerificationResult
import com.hba.crt.model.HostnameVerificationStatus
import com.hba.crt.model.MarkTone
import com.hba.crt.model.OcspCheckOutcome
import com.hba.crt.model.ParsedEndpoint
import com.hba.crt.model.ReportLine
import com.hba.crt.model.ReportSection
import com.hba.crt.model.RevocationResult
import com.hba.crt.model.RevocationState
import com.hba.crt.model.SecurityVerdict
import com.hba.crt.model.SslCertificateInfo
import com.hba.crt.model.ExpirationUrgency
import com.hba.crt.model.TrustValidationResult
import java.util.Date

data class BuiltReport(
    val verdict: SecurityVerdict,
    val summaryHeadlineFa: String,
    val summaryBulletsFa: List<String>,
    val sections: List<ReportSection>,
    val plainTextReport: String
)

/**
 * Generates structured (tone-marked) and plain-text Persian TLS/X.509 security reports.
 */
object ReportGenerator {

    fun build(
        endpoint: ParsedEndpoint,
        analyzedAtMillis: Long,
        resolvedIpAddress: String?,
        tlsProtocol: String,
        cipherSuite: String,
        chainCollected: Boolean,
        certificates: List<CertificateDetails>,
        sslCertificateInfo: SslCertificateInfo? = null,
        hostnameVerification: HostnameVerificationResult,
        trustValidation: TrustValidationResult,
        revocation: RevocationResult
    ): BuiltReport {
        val allDatesValid = certificates.isNotEmpty() && certificates.all { it.isCurrentlyValid }
        val leafValid = certificates.firstOrNull()?.isCurrentlyValid == true

        val verdict = when {
            revocation.overallState == RevocationState.REVOKED -> SecurityVerdict.REVOKED
            hostnameVerification.status != HostnameVerificationStatus.VERIFIED -> SecurityVerdict.FAILED
            !trustValidation.isTrustedBySystem -> SecurityVerdict.FAILED
            !allDatesValid -> SecurityVerdict.FAILED
            revocation.overallState == RevocationState.UNKNOWN -> SecurityVerdict.QUALIFIED_UNKNOWN_REVOCATION
            else -> SecurityVerdict.VERIFIED
        }

        val summaryHeadlineFa = when (verdict) {
            SecurityVerdict.REVOKED ->
                "هشدار بحرانی: گواهی باطل شده است (REVOKED) و نباید به آن اعتماد کرد."
            SecurityVerdict.FAILED -> {
                val issues = mutableListOf<String>()
                if (hostnameVerification.status != HostnameVerificationStatus.VERIFIED) issues.add("عدم تطابق دامنه")
                if (!trustValidation.isTrustedBySystem) issues.add("عدم اعتماد سیستم")
                if (!allDatesValid) issues.add("نامعتبر بودن بازه زمانی گواهی")
                "اعتبارسنجی گواهی ناموفق بود (${issues.joinToString("، ")})."
            }
            SecurityVerdict.QUALIFIED_UNKNOWN_REVOCATION ->
                "دامنه و اعتماد تأیید شد؛ وضعیت ابطال نامشخص است."
            SecurityVerdict.VERIFIED ->
                "گواهی معتبر است؛ دامنه، زنجیره اعتماد و وضعیت عدم ابطال تأیید شد."
        }

        val summaryBulletsFa = buildList {
            add(
                when (hostnameVerification.status) {
                    HostnameVerificationStatus.VERIFIED -> "نام میزبان: تأییدشده (${hostnameVerification.matchedBy ?: "SAN"})"
                    HostnameVerificationStatus.REJECTED -> "نام میزبان: ردشده (عدم تطابق)"
                    HostnameVerificationStatus.UNAVAILABLE -> "نام میزبان: بررسی ناممکن"
                }
            )
            add(
                if (trustValidation.isTrustedBySystem) {
                    "اعتماد سیستم: زنجیره توسط مخزن اعتماد دستگاه تأیید شد"
                } else {
                    "اعتماد سیستم: مورد اعتماد نیست (${trustValidation.failureReasonFa ?: "خطای اعتماد"})"
                }
            )
            add(
                if (allDatesValid) {
                    "اعتبار زمانی: تمام گواهی‌های زنجیره در بازه معتبر قرار دارند"
                } else if (!leafValid) {
                    "اعتبار زمانی: گواهی سرور منقضی شده یا هنوز معتبر نشده است"
                } else {
                    "اعتبار زمانی: یکی از گواهی‌های زنجیره خارج از بازه اعتبار است"
                }
            )
            add(
                when (revocation.overallState) {
                    RevocationState.GOOD -> "وضعیت ابطال: طبق پاسخ معتبر صادرکننده باطل نشده است (GOOD)"
                    RevocationState.REVOKED -> "وضعیت ابطال: گواهی باطل شده است (REVOKED)"
                    RevocationState.UNKNOWN -> "وضعیت ابطال: نامشخص (UNKNOWN) — این وضعیت به معنای امن بودن نیست"
                }
            )
        }

        val sections = mutableListOf<ReportSection>()

        // 1. Overview Section
        val overviewTone = when (verdict) {
            SecurityVerdict.VERIFIED -> MarkTone.VERIFIED
            SecurityVerdict.QUALIFIED_UNKNOWN_REVOCATION -> MarkTone.UNKNOWN
            SecurityVerdict.FAILED -> MarkTone.FAILED
            SecurityVerdict.REVOKED -> MarkTone.REVOKED
        }
        sections += ReportSection(
            id = "overview",
            titleFa = "نتیجه کلی و مشخصات اتصال",
            tone = overviewTone,
            lines = buildList {
                add(ReportLine("نتیجه نهایی", summaryHeadlineFa, overviewTone))
                add(ReportLine("ورودی کاربر", endpoint.originalInput, MarkTone.INFO, isLtrValue = true, isMonospace = true))
                add(ReportLine("میزبان و پورت مقصد", endpoint.displayAuthority, MarkTone.INFO, isLtrValue = true, isMonospace = true))
                if (endpoint.asciiHost != endpoint.normalizedHost) {
                    add(ReportLine("نام دامنه ASCII (IDN)", endpoint.asciiHost, MarkTone.INFO, isLtrValue = true, isMonospace = true))
                }
                add(ReportLine("نشانی IP متصل‌شده", resolvedIpAddress ?: "نامشخص", MarkTone.INFO, isLtrValue = true, isMonospace = true))
                add(ReportLine("زمان تحلیل (UTC)", CertificateInspector.formatUtc(Date(analyzedAtMillis)), MarkTone.INFO, isLtrValue = true, isMonospace = true))
                add(ReportLine("پروتکل TLS مذاکره‌شده", tlsProtocol, MarkTone.INFO, isLtrValue = true, isMonospace = true))
                add(ReportLine("مجموعه رمز (Cipher Suite)", cipherSuite, MarkTone.INFO, isLtrValue = true, isMonospace = true))
                add(
                    ReportLine(
                        "جمع‌آوری زنجیره گواهی",
                        if (chainCollected) "زنجیره با موفقیت دریافت شد (${certificates.size} گواهی)" else "ناموفق",
                        if (chainCollected) MarkTone.VERIFIED else MarkTone.FAILED
                    )
                )
            }
        )

        // 1b. SSL Certificate Information Section (CA, Purchase Provider, Dates, Expiration)
        if (sslCertificateInfo != null) {
            val sslInfoTone = when (sslCertificateInfo.expirationUrgency) {
                ExpirationUrgency.NORMAL -> MarkTone.VERIFIED
                ExpirationUrgency.APPROACHING_EXPIRATION -> MarkTone.UNKNOWN
                ExpirationUrgency.EXPIRED,
                ExpirationUrgency.NOT_YET_VALID -> MarkTone.FAILED
            }
            sections += ReportSection(
                id = "ssl_certificate_info",
                titleFa = "SSL Certificate Information — اطلاعات گواهی SSL",
                tone = sslInfoTone,
                lines = buildList {
                    add(
                        ReportLine(
                            "صادرکننده گواهی (Certificate Authority)",
                            sslCertificateInfo.issuerCaName,
                            MarkTone.INFO,
                            isLtrValue = true
                        )
                    )
                    add(
                        ReportLine(
                            "فروشنده / ارائه‌دهنده خرید (Purchase Provider)",
                            sslCertificateInfo.purchaseProvider ?: sslCertificateInfo.purchaseProviderNoteFa,
                            MarkTone.UNKNOWN
                        )
                    )
                    if (sslCertificateInfo.policyCpsUrls.isNotEmpty()) {
                        add(
                            ReportLine(
                                "نشانی سیاست گواهی (CA Policy CPS)",
                                sslCertificateInfo.policyCpsUrls.joinToString("\n"),
                                MarkTone.INFO,
                                isLtrValue = true,
                                isMonospace = true
                            )
                        )
                    }
                    add(
                        ReportLine(
                            "شروع اعتبار (Valid From)",
                            sslCertificateInfo.validFromFormatted,
                            MarkTone.INFO,
                            isLtrValue = true
                        )
                    )
                    add(
                        ReportLine(
                            "تاریخ انقضا (Expiration Date / Valid Until)",
                            sslCertificateInfo.validUntilFormatted,
                            sslInfoTone,
                            isLtrValue = true
                        )
                    )
                    add(
                        ReportLine(
                            "اعتبار باقی‌مانده",
                            sslCertificateInfo.expirationStatusFa,
                            sslInfoTone
                        )
                    )
                }
            )
        }

        // 2. Hostname Verification Section
        val hostTone = when (hostnameVerification.status) {
            HostnameVerificationStatus.VERIFIED -> MarkTone.VERIFIED
            HostnameVerificationStatus.REJECTED -> MarkTone.FAILED
            HostnameVerificationStatus.UNAVAILABLE -> MarkTone.UNKNOWN
        }
        sections += ReportSection(
            id = "hostname",
            titleFa = "بررسی تطابق نام میزبان (Hostname Verification)",
            tone = hostTone,
            lines = buildList {
                val statusLabel = when (hostnameVerification.status) {
                    HostnameVerificationStatus.VERIFIED -> "تأییدشده (VERIFIED)"
                    HostnameVerificationStatus.REJECTED -> "ردشده (REJECTED)"
                    HostnameVerificationStatus.UNAVAILABLE -> "نامشخص / خطا (UNAVAILABLE)"
                }
                add(ReportLine("وضعیت تطابق", statusLabel, hostTone))
                hostnameVerification.matchedBy?.let {
                    add(ReportLine("روش تطابق", it, MarkTone.INFO, isLtrValue = true))
                }
                hostnameVerification.matchedPattern?.let {
                    add(ReportLine("الگوی منطبق", it, MarkTone.VERIFIED, isLtrValue = true, isMonospace = true))
                }
                add(ReportLine("توضیحات", hostnameVerification.explanationFa, hostTone))
                if (hostnameVerification.candidateDnsSans.isNotEmpty()) {
                    add(
                        ReportLine(
                            "ورودی‌های DNS در SAN",
                            hostnameVerification.candidateDnsSans.joinToString(", "),
                            MarkTone.INFO,
                            isLtrValue = true,
                            isMonospace = true
                        )
                    )
                }
                if (hostnameVerification.candidateIpSans.isNotEmpty()) {
                    add(
                        ReportLine(
                            "ورودی‌های IP در SAN",
                            hostnameVerification.candidateIpSans.joinToString(", "),
                            MarkTone.INFO,
                            isLtrValue = true,
                            isMonospace = true
                        )
                    )
                }
                hostnameVerification.commonName?.let {
                    add(ReportLine("Common Name (CN)", it, MarkTone.INFO, isLtrValue = true, isMonospace = true))
                }
            }
        )

        // 3. System Trust & Chain Section
        val trustTone = if (trustValidation.isTrustedBySystem) MarkTone.VERIFIED else MarkTone.FAILED
        sections += ReportSection(
            id = "trust",
            titleFa = "اعتبارسنجی زنجیره و اعتماد سیستم (System Trust)",
            tone = trustTone,
            lines = buildList {
                add(
                    ReportLine(
                        "اعتماد دستگاه اندروید",
                        if (trustValidation.isTrustedBySystem) "مورد اعتماد سیستم (TRUSTED)" else "غیرقابل اعتماد (UNTRUSTED)",
                        trustTone
                    )
                )
                trustValidation.failureReasonFa?.let {
                    add(ReportLine("دلیل عدم اعتماد", it, MarkTone.FAILED))
                }
                trustValidation.failureDetail?.takeIf { it.isNotBlank() }?.let {
                    add(ReportLine("جزئیات فنی", it, MarkTone.INFO, isLtrValue = true, isMonospace = true))
                }
                add(ReportLine("طول زنجیره دریافتی", "${trustValidation.chainLength} گواهی", MarkTone.INFO))
                add(
                    ReportLine(
                        "ترتیب زنجیره",
                        trustValidation.chainOrderNoteFa,
                        if (trustValidation.chainOrderValid) MarkTone.VERIFIED else MarkTone.FAILED
                    )
                )
                trustValidation.rootCertificateSummary?.let {
                    add(ReportLine("اطلاعات گواهی ریشه", it, MarkTone.INFO, isLtrValue = true))
                }
                trustValidation.missingIssuerSummaryFa?.let {
                    add(ReportLine("وضعیت صادرکننده", it, MarkTone.UNKNOWN))
                }
            }
        )

        // 4. Validity Dates Summary Section
        val dateTone = if (allDatesValid) MarkTone.VERIFIED else MarkTone.FAILED
        sections += ReportSection(
            id = "validity",
            titleFa = "اعتبار زمانی گواهی‌ها",
            tone = dateTone,
            lines = certificates.map { cert ->
                val stateStr = when {
                    cert.isExpired -> "منقضی‌شده (${-cert.daysRemaining} روز پیش)"
                    cert.isNotYetValid -> "هنوز معتبر نشده"
                    else -> "معتبر (${cert.daysRemaining} روز باقی‌مانده)"
                }
                val lineTone = if (cert.isCurrentlyValid) MarkTone.VERIFIED else MarkTone.FAILED
                ReportLine(
                    labelFa = "گواهی ${cert.index + 1} (${roleLabelFa(cert.role)})",
                    value = "$stateStr | از ${cert.notBeforeFormatted} تا ${cert.notAfterFormatted}",
                    tone = lineTone
                )
            }
        )

        // 5. Revocation (OCSP & CRL) Section
        val revTone = when (revocation.overallState) {
            RevocationState.GOOD -> MarkTone.VERIFIED
            RevocationState.REVOKED -> MarkTone.REVOKED
            RevocationState.UNKNOWN -> MarkTone.UNKNOWN
        }
        sections += ReportSection(
            id = "revocation",
            titleFa = "بررسی وضعیت ابطال (OCSP و CRL)",
            tone = revTone,
            lines = buildList {
                add(ReportLine("خلاصه وضعیت ابطال", revocation.summaryFa, revTone))
                revocation.issuerDiscoverySource?.let {
                    add(ReportLine("منبع کشف گواهی صادرکننده", it, MarkTone.INFO))
                }
                // OCSP sub-details
                val ocspTone = when (revocation.ocsp.outcome) {
                    OcspCheckOutcome.GOOD -> MarkTone.VERIFIED
                    OcspCheckOutcome.REVOKED -> MarkTone.REVOKED
                    OcspCheckOutcome.UNKNOWN,
                    OcspCheckOutcome.RESPONDER_UNAVAILABLE,
                    OcspCheckOutcome.RESPONSE_INVALID,
                    OcspCheckOutcome.NO_ENDPOINT -> MarkTone.UNKNOWN
                }
                add(ReportLine("نتیجه OCSP", "${ocspOutcomeLabelFa(revocation.ocsp.outcome)} — ${revocation.ocsp.detailFa}", ocspTone))
                revocation.ocsp.responderUrl?.let {
                    add(ReportLine("نشانی پاسخ‌گوی OCSP", it, MarkTone.INFO, isLtrValue = true, isMonospace = true))
                }
                revocation.ocsp.producedAtMillis?.let {
                    add(ReportLine("زمان تولید پاسخ OCSP", CertificateInspector.formatUtc(Date(it)), MarkTone.INFO, isLtrValue = true, isMonospace = true))
                }
                revocation.ocsp.thisUpdateMillis?.let {
                    add(ReportLine("OCSP thisUpdate", CertificateInspector.formatUtc(Date(it)), MarkTone.INFO, isLtrValue = true, isMonospace = true))
                }
                revocation.ocsp.nextUpdateMillis?.let {
                    add(ReportLine("OCSP nextUpdate", CertificateInspector.formatUtc(Date(it)), MarkTone.INFO, isLtrValue = true, isMonospace = true))
                }
                revocation.ocsp.revocationTimeMillis?.let {
                    add(ReportLine("تاریخ ابطال در OCSP", CertificateInspector.formatUtc(Date(it)), MarkTone.REVOKED, isLtrValue = true, isMonospace = true))
                }
                revocation.ocsp.revocationReason?.let {
                    add(ReportLine("دلیل ابطال در OCSP", it, MarkTone.REVOKED))
                }

                // CRL sub-details
                val crlTone = when (revocation.crl.outcome) {
                    CrlCheckOutcome.GOOD -> MarkTone.VERIFIED
                    CrlCheckOutcome.REVOKED -> MarkTone.REVOKED
                    else -> MarkTone.UNKNOWN
                }
                add(ReportLine("نتیجه CRL", "${crlOutcomeLabelFa(revocation.crl.outcome)} — ${revocation.crl.detailFa}", crlTone))
                revocation.crl.distributionPointUrl?.let {
                    add(ReportLine("نشانی توزیع CRL", it, MarkTone.INFO, isLtrValue = true, isMonospace = true))
                }
                revocation.crl.thisUpdateMillis?.let {
                    add(ReportLine("CRL thisUpdate", CertificateInspector.formatUtc(Date(it)), MarkTone.INFO, isLtrValue = true, isMonospace = true))
                }
                revocation.crl.nextUpdateMillis?.let {
                    add(ReportLine("CRL nextUpdate", CertificateInspector.formatUtc(Date(it)), MarkTone.INFO, isLtrValue = true, isMonospace = true))
                }
                revocation.crl.revocationDateMillis?.let {
                    add(ReportLine("تاریخ ابطال در CRL", CertificateInspector.formatUtc(Date(it)), MarkTone.REVOKED, isLtrValue = true, isMonospace = true))
                }
                revocation.crl.revocationReason?.let {
                    add(ReportLine("دلیل ابطال در CRL", it, MarkTone.REVOKED))
                }
            }
        )

        // 6. Per-Certificate Detailed Sections
        for (cert in certificates) {
            val certTone = if (cert.isCurrentlyValid) MarkTone.INFO else MarkTone.FAILED
            sections += ReportSection(
                id = "cert_${cert.index}",
                titleFa = "جزئیات گواهی ${cert.index + 1}: ${roleLabelFa(cert.role)}",
                tone = certTone,
                lines = buildList {
                    add(ReportLine("نقش گواهی", roleLabelFa(cert.role), MarkTone.INFO))
                    add(ReportLine("موضوع (Subject)", cert.subject, MarkTone.INFO, isLtrValue = true, isMonospace = true))
                    add(ReportLine("صادرکننده (Issuer)", cert.issuer, MarkTone.INFO, isLtrValue = true, isMonospace = true))
                    add(ReportLine("معتبر از (Not Before)", cert.notBeforeFormatted, MarkTone.INFO, isLtrValue = true, isMonospace = true))
                    add(ReportLine("معتبر تا (Not After)", cert.notAfterFormatted, if (cert.isCurrentlyValid) MarkTone.INFO else MarkTone.FAILED, isLtrValue = true, isMonospace = true))
                    add(
                        ReportLine(
                            "روزهای باقی‌مانده",
                            if (cert.daysRemaining >= 0) "${cert.daysRemaining} روز" else "منقضی (${-cert.daysRemaining} روز گذشته)",
                            if (cert.isCurrentlyValid) MarkTone.VERIFIED else MarkTone.FAILED
                        )
                    )
                    add(ReportLine("شماره سریال (Hex)", cert.serialNumberHex, MarkTone.INFO, isLtrValue = true, isMonospace = true))
                    add(ReportLine("نسخه X.509", "v${cert.version}", MarkTone.INFO, isLtrValue = true))
                    add(ReportLine("الگوریتم امضا", "${cert.signatureAlgorithm} (OID: ${cert.signatureAlgorithmOid})", MarkTone.INFO, isLtrValue = true, isMonospace = true))
                    val keyDesc = if (cert.keySizeBits != null) {
                        "${cert.publicKeyAlgorithm} (${cert.keySizeBits} bits)"
                    } else {
                        cert.publicKeyAlgorithm
                    }
                    add(ReportLine("الگوریتم و اندازه کلید عمومی", keyDesc, MarkTone.INFO, isLtrValue = true, isMonospace = true))
                    add(ReportLine("اثر انگشت SHA-256", cert.sha256Fingerprint, MarkTone.INFO, isLtrValue = true, isMonospace = true))
                    add(ReportLine("اثر انگشت SHA-1", cert.sha1Fingerprint, MarkTone.INFO, isLtrValue = true, isMonospace = true))
                    add(
                        ReportLine(
                            "Subject Alternative Names",
                            if (cert.subjectAlternativeNames.isEmpty()) "ثبت نشده"
                            else cert.subjectAlternativeNames.joinToString("\n") { "${it.type.name}: ${it.value}" },
                            MarkTone.INFO,
                            isLtrValue = cert.subjectAlternativeNames.isNotEmpty(),
                            isMonospace = cert.subjectAlternativeNames.isNotEmpty()
                        )
                    )
                    add(ReportLine("Basic Constraints", cert.basicConstraints, MarkTone.INFO, isLtrValue = true))
                    add(
                        ReportLine(
                            "Key Usage",
                            if (cert.keyUsage.isEmpty()) "ثبت نشده" else cert.keyUsage.joinToString(", "),
                            MarkTone.INFO,
                            isLtrValue = cert.keyUsage.isNotEmpty()
                        )
                    )
                    add(
                        ReportLine(
                            "Extended Key Usage",
                            if (cert.extendedKeyUsage.isEmpty()) "ثبت نشده" else cert.extendedKeyUsage.joinToString(", "),
                            MarkTone.INFO,
                            isLtrValue = cert.extendedKeyUsage.isNotEmpty()
                        )
                    )
                    add(
                        ReportLine(
                            "نشانی‌های OCSP",
                            if (cert.ocspUrls.isEmpty()) "ندارد" else cert.ocspUrls.joinToString("\n"),
                            MarkTone.INFO,
                            isLtrValue = cert.ocspUrls.isNotEmpty(),
                            isMonospace = cert.ocspUrls.isNotEmpty()
                        )
                    )
                    add(
                        ReportLine(
                            "نشانی‌های CA Issuers",
                            if (cert.caIssuersUrls.isEmpty()) "ندارد" else cert.caIssuersUrls.joinToString("\n"),
                            MarkTone.INFO,
                            isLtrValue = cert.caIssuersUrls.isNotEmpty(),
                            isMonospace = cert.caIssuersUrls.isNotEmpty()
                        )
                    )
                    add(
                        ReportLine(
                            "نقاط توزیع CRL",
                            if (cert.crlDistributionPoints.isEmpty()) "ندارد" else cert.crlDistributionPoints.joinToString("\n"),
                            MarkTone.INFO,
                            isLtrValue = cert.crlDistributionPoints.isNotEmpty(),
                            isMonospace = cert.crlDistributionPoints.isNotEmpty()
                        )
                    )
                    add(
                        ReportLine(
                            "پسوندهای Critical",
                            if (cert.criticalExtensionOids.isEmpty()) "ندارد" else cert.criticalExtensionOids.joinToString(", "),
                            MarkTone.INFO,
                            isLtrValue = cert.criticalExtensionOids.isNotEmpty(),
                            isMonospace = cert.criticalExtensionOids.isNotEmpty()
                        )
                    )
                    add(
                        ReportLine(
                            "پسوندهای Non-Critical",
                            if (cert.nonCriticalExtensionOids.isEmpty()) "ندارد" else cert.nonCriticalExtensionOids.joinToString(", "),
                            MarkTone.INFO,
                            isLtrValue = cert.nonCriticalExtensionOids.isNotEmpty(),
                            isMonospace = cert.nonCriticalExtensionOids.isNotEmpty()
                        )
                    )
                    if (cert.extensions.isNotEmpty()) {
                        val extSummary = cert.extensions.joinToString("\n") { ext ->
                            val critLabel = if (ext.isCritical) "CRITICAL" else "non-critical"
                            "${ext.oid} (${ext.name}) [$critLabel]\nDER(Base64): ${ext.derBase64}"
                        }
                        add(ReportLine("مقادیر پسوندها (DER/Base64)", extSummary, MarkTone.INFO, isLtrValue = true, isMonospace = true))
                    }
                    add(ReportLine("گواهی در قالب PEM", cert.pem, MarkTone.INFO, isLtrValue = true, isMonospace = true))
                }
            )
        }

        // 7. Mandatory Security & Legal Notes Section
        sections += ReportSection(
            id = "notes",
            titleFa = "توضیحات فنی و محدودیت‌های تحلیل",
            tone = MarkTone.UNKNOWN,
            lines = listOf(
                ReportLine(
                    labelFa = "هویت گواهی و WHOIS",
                    value = "نام‌های ثبت‌شده در SAN و CN صرفاً هویت رمزنگاری گواهی هستند و به هیچ وجه اطلاعات ثبت دامنه (WHOIS) یا مالکیت حقوقی دامنه محسوب نمی‌شوند.",
                    tone = MarkTone.INFO
                ),
                ReportLine(
                    labelFa = "محدودیت زمان ابطال",
                    value = "وضعیت ابطال (OCSP/CRL) بر اساس اطلاعات منتشرشده توسط صادرکننده گواهی در لحظه انجام تحلیل است و تغییر وضعیت بعدی را تضمین نمی‌کند.",
                    tone = MarkTone.INFO
                ),
                ReportLine(
                    labelFa = "هشدار وضعیت نامشخص",
                    value = "وضعیت UNKNOWN در بررسی ابطال به معنای امن یا معتبر بودن گواهی نیست؛ ممکن است پاسخ‌گوی OCSP/CRL در دسترس نبوده یا پاسخ آن فاقد اعتبار لازم باشد.",
                    tone = MarkTone.UNKNOWN
                ),
                ReportLine(
                    labelFa = "اعتماد دستگاه",
                    value = "اعتماد زنجیره گواهی به فهرست مراجع ریشه مورد اعتماد (Trust Store) در سیستم‌عامل دستگاه بستگی دارد.",
                    tone = MarkTone.INFO
                )
            )
        )

        val plainText = buildPlainTextReport(sections)

        return BuiltReport(
            verdict = verdict,
            summaryHeadlineFa = summaryHeadlineFa,
            summaryBulletsFa = summaryBulletsFa,
            sections = sections,
            plainTextReport = plainText
        )
    }

    private fun buildPlainTextReport(sections: List<ReportSection>): String {
        val sb = StringBuilder()
        sb.appendLine("==================================================")
        sb.appendLine("CRT HBA — گزارش تخصصی تحلیل گواهی HTTPS (TLS/X.509)")
        sb.appendLine("تولیدشده به صورت محلی روی دستگاه | H. Bazargani / CRT HBA")
        sb.appendLine("==================================================")
        sb.appendLine()

        for (section in sections) {
            sb.appendLine("--------------------------------------------------")
            sb.appendLine("■ ${section.titleFa}")
            sb.appendLine("--------------------------------------------------")
            for (line in section.lines) {
                if (line.labelFa != null) {
                    if (line.value.contains('\n')) {
                        sb.appendLine("${line.labelFa}:")
                        sb.appendLine(line.value)
                    } else {
                        sb.appendLine("${line.labelFa}: ${line.value}")
                    }
                } else {
                    sb.appendLine(line.value)
                }
            }
            sb.appendLine()
        }
        return sb.toString().trimEnd()
    }

    fun roleLabelFa(role: CertificateRole): String {
        return when (role) {
            CertificateRole.SERVER -> "گواهی سرور (Leaf / End-Entity)"
            CertificateRole.INTERMEDIATE -> "گواهی میانی (Intermediate CA)"
            CertificateRole.ROOT -> "گواهی ریشه (Root CA)"
            CertificateRole.SELF_SIGNED -> "گواهی خودامضا (Self-Signed)"
            CertificateRole.UNKNOWN -> "نامشخص"
        }
    }

    private fun ocspOutcomeLabelFa(outcome: OcspCheckOutcome): String {
        return when (outcome) {
            OcspCheckOutcome.GOOD -> "باطل نشده (GOOD)"
            OcspCheckOutcome.REVOKED -> "باطل‌شده (REVOKED)"
            OcspCheckOutcome.UNKNOWN -> "وضعیت نامشخص (UNKNOWN)"
            OcspCheckOutcome.RESPONDER_UNAVAILABLE -> "پاسخ‌گو در دسترس نیست"
            OcspCheckOutcome.RESPONSE_INVALID -> "پاسخ OCSP نامعتبر"
            OcspCheckOutcome.NO_ENDPOINT -> "نشانی OCSP منتشر نشده"
        }
    }

    private fun crlOutcomeLabelFa(outcome: CrlCheckOutcome): String {
        return when (outcome) {
            CrlCheckOutcome.GOOD -> "CRL معتبر؛ شماره سریال باطل نشده"
            CrlCheckOutcome.REVOKED -> "گواهی باطل شده (REVOKED)"
            CrlCheckOutcome.UNAVAILABLE -> "فایل CRL در دسترس نیست"
            CrlCheckOutcome.EXPIRED -> "فایل CRL منقضی شده"
            CrlCheckOutcome.SIGNATURE_INVALID -> "امضای CRL نامعتبر"
            CrlCheckOutcome.ISSUER_UNAVAILABLE -> "گواهی صادرکننده در دسترس نیست"
            CrlCheckOutcome.SCOPE_INVALID -> "محدوده یا ساختار CRL نامعتبر"
            CrlCheckOutcome.UNKNOWN -> "وضعیت CRL نامشخص / نشانی ثبت نشده"
        }
    }
}
