package com.hba.crt.crypto

import com.hba.crt.model.OcspCheckOutcome
import com.hba.crt.model.OcspResult
import com.hba.crt.model.RevocationState
import com.hba.crt.network.HttpFetchOutcome
import com.hba.crt.network.HttpFetcher
import com.hba.crt.network.SafeHttpClient
import org.bouncycastle.asn1.ASN1ObjectIdentifier
import org.bouncycastle.asn1.ocsp.OCSPObjectIdentifiers
import org.bouncycastle.asn1.x509.KeyPurposeId
import org.bouncycastle.cert.X509CertificateHolder
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509CertificateHolder
import org.bouncycastle.cert.ocsp.BasicOCSPResp
import org.bouncycastle.cert.ocsp.CertificateID
import org.bouncycastle.cert.ocsp.CertificateStatus
import org.bouncycastle.cert.ocsp.OCSPReqBuilder
import org.bouncycastle.cert.ocsp.OCSPResp
import org.bouncycastle.cert.ocsp.RespID
import org.bouncycastle.cert.ocsp.RevokedStatus
import org.bouncycastle.cert.ocsp.SingleResp
import org.bouncycastle.cert.ocsp.UnknownStatus
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.bouncycastle.operator.ContentVerifierProvider
import org.bouncycastle.operator.jcajce.JcaContentVerifierProviderBuilder
import org.bouncycastle.operator.jcajce.JcaDigestCalculatorProviderBuilder
import java.security.PublicKey
import java.security.cert.X509Certificate
import java.util.Date
import java.util.Locale

/**
 * Full RFC 6960 OCSP client & cryptographic verifier using BouncyCastle.
 */
class OcspChecker(
    private val httpFetcher: HttpFetcher,
    private val nowProvider: () -> Date = { Date() },
    private val clockSkewMs: Long = 300_000L // 5 minutes
) {

    private val bcProvider = BouncyCastleProvider()

    fun check(
        targetCert: X509Certificate,
        issuerCert: X509Certificate?
    ): OcspResult {
        val (allOcspUrls, _) = CertificateInspector.extractAiaUrls(targetCert)
        val httpUrls = allOcspUrls.filter { url ->
            val s = url.substringBefore(':').lowercase(Locale.ROOT)
            s == "http" || s == "https"
        }

        if (httpUrls.isEmpty()) {
            return OcspResult(
                outcome = OcspCheckOutcome.NO_ENDPOINT,
                state = RevocationState.UNKNOWN,
                detailFa = "در گواهی هیچ نشانی OCSP (در بخش AIA) ثبت نشده است."
            )
        }

        if (issuerCert == null) {
            return OcspResult(
                outcome = OcspCheckOutcome.RESPONDER_UNAVAILABLE,
                state = RevocationState.UNKNOWN,
                responderUrl = httpUrls.first(),
                detailFa = "گواهی صادرکننده (Issuer) برای ساخت شناسه درخواست OCSP در دسترس نیست."
            )
        }

        val digestProvider = try {
            JcaDigestCalculatorProviderBuilder().build()
        } catch (e: Exception) {
            return OcspResult(
                outcome = OcspCheckOutcome.RESPONSE_INVALID,
                state = RevocationState.UNKNOWN,
                responderUrl = httpUrls.first(),
                detailFa = "خطا در آماده‌سازی محاسبه‌گر هش برای OCSP: ${e.message ?: "خطای داخلی"}"
            )
        }

        val issuerHolder = JcaX509CertificateHolder(issuerCert)
        val certId = try {
            CertificateID(
                digestProvider.get(CertificateID.HASH_SHA1),
                issuerHolder,
                targetCert.serialNumber
            )
        } catch (e: Exception) {
            return OcspResult(
                outcome = OcspCheckOutcome.RESPONSE_INVALID,
                state = RevocationState.UNKNOWN,
                responderUrl = httpUrls.first(),
                detailFa = "ساخت CertificateID برای درخواست OCSP ناموفق بود: ${e.message ?: "خطا"}"
            )
        }

        val reqBytes = try {
            OCSPReqBuilder().apply {
                addRequest(certId)
            }.build().encoded
        } catch (e: Exception) {
            return OcspResult(
                outcome = OcspCheckOutcome.RESPONSE_INVALID,
                state = RevocationState.UNKNOWN,
                responderUrl = httpUrls.first(),
                detailFa = "رمزگذاری درخواست OCSP ناموفق بود."
            )
        }

        var lastResult: OcspResult? = null
        for (url in httpUrls) {
            val fetch = httpFetcher.post(
                url = url,
                body = reqBytes,
                contentType = "application/ocsp-request",
                accept = "application/ocsp-response",
                maxBytes = SafeHttpClient.MAX_OCSP_BYTES
            )

            when (fetch) {
                is HttpFetchOutcome.Failure -> {
                    lastResult = OcspResult(
                        outcome = OcspCheckOutcome.RESPONDER_UNAVAILABLE,
                        state = RevocationState.UNKNOWN,
                        responderUrl = url,
                        detailFa = "پاسخ‌گوی OCSP در دسترس نیست (${fetch.messageFa})."
                    )
                }
                is HttpFetchOutcome.Success -> {
                    val verified = verifyResponseBytes(
                        responseBytes = fetch.response.body,
                        responderUrl = url,
                        expectedCertId = certId,
                        issuerCert = issuerCert,
                        issuerHolder = issuerHolder
                    )
                    // Return immediately on definitive GOOD or REVOKED, or keep trying fallback URLs if invalid/unavailable
                    if (verified.outcome == OcspCheckOutcome.GOOD ||
                        verified.outcome == OcspCheckOutcome.REVOKED ||
                        verified.outcome == OcspCheckOutcome.UNKNOWN
                    ) {
                        return verified
                    }
                    lastResult = verified
                }
            }
        }

        return lastResult ?: OcspResult(
            outcome = OcspCheckOutcome.RESPONDER_UNAVAILABLE,
            state = RevocationState.UNKNOWN,
            detailFa = "پاسخ‌گوی OCSP در دسترس نبود."
        )
    }

    fun verifyResponseBytes(
        responseBytes: ByteArray,
        responderUrl: String,
        expectedCertId: CertificateID,
        issuerCert: X509Certificate,
        issuerHolder: X509CertificateHolder
    ): OcspResult {
        if (responseBytes.isEmpty()) {
            return OcspResult(
                outcome = OcspCheckOutcome.RESPONSE_INVALID,
                state = RevocationState.UNKNOWN,
                responderUrl = responderUrl,
                detailFa = "پاسخ OCSP دریافتی خالی بود."
            )
        }

        val ocspResp = try {
            OCSPResp(responseBytes)
        } catch (e: Exception) {
            return OcspResult(
                outcome = OcspCheckOutcome.RESPONSE_INVALID,
                state = RevocationState.UNKNOWN,
                responderUrl = responderUrl,
                detailFa = "ساختار پاسخ OCSP نامعتبر و غیرقابل رمزگشایی است."
            )
        }

        if (ocspResp.status != OCSPResp.SUCCESSFUL) {
            val statusText = when (ocspResp.status) {
                OCSPResp.MALFORMED_REQUEST -> "درخواست نامعتبر (MALFORMED_REQUEST)"
                OCSPResp.INTERNAL_ERROR -> "خطای داخلی سرور OCSP (INTERNAL_ERROR)"
                OCSPResp.TRY_LATER -> "سرور موقتاً آماده نیست (TRY_LATER)"
                OCSPResp.SIG_REQUIRED -> "درخواست نیازمند امضا است (SIG_REQUIRED)"
                OCSPResp.UNAUTHORIZED -> "درخواست غیرمجاز (UNAUTHORIZED)"
                else -> "کد وضعیت ${ocspResp.status}"
            }
            val outcome = if (ocspResp.status == OCSPResp.TRY_LATER || ocspResp.status == OCSPResp.INTERNAL_ERROR) {
                OcspCheckOutcome.RESPONDER_UNAVAILABLE
            } else {
                OcspCheckOutcome.RESPONSE_INVALID
            }
            return OcspResult(
                outcome = outcome,
                state = RevocationState.UNKNOWN,
                responderUrl = responderUrl,
                detailFa = "سرور OCSP وضعیت ناموفق برگرداند: $statusText."
            )
        }

        val basicResp = try {
            ocspResp.responseObject as? BasicOCSPResp
        } catch (_: Exception) {
            null
        } ?: return OcspResult(
            outcome = OcspCheckOutcome.RESPONSE_INVALID,
            state = RevocationState.UNKNOWN,
            responderUrl = responderUrl,
            detailFa = "نوع پاسخ OCSP از نوع BasicOCSPResp نیست."
        )

        // Reject unsupported critical extensions on BasicOCSPResp
        val unsupportedCriticalRespOids = findUnsupportedCriticalOids(basicResp.criticalExtensionOIDs)
        if (unsupportedCriticalRespOids.isNotEmpty()) {
            return OcspResult(
                outcome = OcspCheckOutcome.RESPONSE_INVALID,
                state = RevocationState.UNKNOWN,
                responderUrl = responderUrl,
                producedAtMillis = basicResp.producedAt?.time,
                detailFa = "پاسخ OCSP دارای پسوند Critical پشتیبانی‌نشده است: ${unsupportedCriticalRespOids.joinToString(", ")}"
            )
        }

        val now = nowProvider()

        // Verify signature & responder authorization
        val sigValidationError = validateResponderSignatureAndIdentity(basicResp, issuerCert, issuerHolder, now)
        if (sigValidationError != null) {
            return OcspResult(
                outcome = OcspCheckOutcome.RESPONSE_INVALID,
                state = RevocationState.UNKNOWN,
                responderUrl = responderUrl,
                producedAtMillis = basicResp.producedAt?.time,
                detailFa = sigValidationError
            )
        }

        // Match CertificateID in SingleResp list
        val matchingSingle: SingleResp = basicResp.responses.firstOrNull { single ->
            certIdsMatch(expectedCertId, single.certID)
        } ?: return OcspResult(
            outcome = OcspCheckOutcome.RESPONSE_INVALID,
            state = RevocationState.UNKNOWN,
            responderUrl = responderUrl,
            producedAtMillis = basicResp.producedAt?.time,
            detailFa = "پاسخ OCSP شامل وضعیت گواهی درخواستی (عدم تطابق CertificateID) نیست."
        )

        // Reject unsupported critical extensions on SingleResp
        val unsupportedCriticalSingleOids = findUnsupportedCriticalOids(matchingSingle.criticalExtensionOIDs)
        if (unsupportedCriticalSingleOids.isNotEmpty()) {
            return OcspResult(
                outcome = OcspCheckOutcome.RESPONSE_INVALID,
                state = RevocationState.UNKNOWN,
                responderUrl = responderUrl,
                producedAtMillis = basicResp.producedAt?.time,
                detailFa = "بخش SingleResponse دارای پسوند Critical پشتیبانی‌نشده است: ${unsupportedCriticalSingleOids.joinToString(", ")}"
            )
        }

        // Validate freshness / timestamps
        val thisUpdate = matchingSingle.thisUpdate
        val nextUpdate = matchingSingle.nextUpdate
        if (thisUpdate == null) {
            return OcspResult(
                outcome = OcspCheckOutcome.RESPONSE_INVALID,
                state = RevocationState.UNKNOWN,
                responderUrl = responderUrl,
                producedAtMillis = basicResp.producedAt?.time,
                detailFa = "پاسخ OCSP فاقد زمان thisUpdate است."
            )
        }
        if (thisUpdate.time > now.time + clockSkewMs) {
            return OcspResult(
                outcome = OcspCheckOutcome.RESPONSE_INVALID,
                state = RevocationState.UNKNOWN,
                responderUrl = responderUrl,
                thisUpdateMillis = thisUpdate.time,
                nextUpdateMillis = nextUpdate?.time,
                producedAtMillis = basicResp.producedAt?.time,
                detailFa = "زمان thisUpdate در پاسخ OCSP مربوط به آینده است و معتبر نیست."
            )
        }
        if (nextUpdate != null && nextUpdate.time < now.time - clockSkewMs) {
            return OcspResult(
                outcome = OcspCheckOutcome.RESPONSE_INVALID,
                state = RevocationState.UNKNOWN,
                responderUrl = responderUrl,
                thisUpdateMillis = thisUpdate.time,
                nextUpdateMillis = nextUpdate.time,
                producedAtMillis = basicResp.producedAt?.time,
                detailFa = "پاسخ OCSP منقضی شده است (زمان nextUpdate سپری شده)."
            )
        }
        if (nextUpdate == null && thisUpdate.time < now.time - 7L * 86_400_000L) {
            return OcspResult(
                outcome = OcspCheckOutcome.RESPONSE_INVALID,
                state = RevocationState.UNKNOWN,
                responderUrl = responderUrl,
                thisUpdateMillis = thisUpdate.time,
                producedAtMillis = basicResp.producedAt?.time,
                detailFa = "پاسخ OCSP بدون nextUpdate و بسیار قدیمی (منقضی) است."
            )
        }

        return when (val status = matchingSingle.certStatus) {
            CertificateStatus.GOOD -> OcspResult(
                outcome = OcspCheckOutcome.GOOD,
                state = RevocationState.GOOD,
                responderUrl = responderUrl,
                thisUpdateMillis = thisUpdate.time,
                nextUpdateMillis = nextUpdate?.time,
                producedAtMillis = basicResp.producedAt?.time,
                detailFa = "طبق پاسخ امضاشده و معتبر OCSP، این گواهی باطل نشده است (GOOD)."
            )
            is RevokedStatus -> {
                val reasonText = if (status.hasRevocationReason()) {
                    CrlChecker.crlReasonToString(status.revocationReason)
                } else {
                    null
                }
                OcspResult(
                    outcome = OcspCheckOutcome.REVOKED,
                    state = RevocationState.REVOKED,
                    responderUrl = responderUrl,
                    thisUpdateMillis = thisUpdate.time,
                    nextUpdateMillis = nextUpdate?.time,
                    producedAtMillis = basicResp.producedAt?.time,
                    revocationTimeMillis = status.revocationTime?.time,
                    revocationReason = reasonText,
                    detailFa = "گواهی طبق پاسخ معتبر OCSP باطل (REVOKED) اعلام شده است."
                )
            }
            is UnknownStatus -> OcspResult(
                outcome = OcspCheckOutcome.UNKNOWN,
                state = RevocationState.UNKNOWN,
                responderUrl = responderUrl,
                thisUpdateMillis = thisUpdate.time,
                nextUpdateMillis = nextUpdate?.time,
                producedAtMillis = basicResp.producedAt?.time,
                detailFa = "پاسخ‌گوی OCSP وضعیت گواهی را نامشخص (UNKNOWN) گزارش کرده است."
            )
            else -> OcspResult(
                outcome = OcspCheckOutcome.UNKNOWN,
                state = RevocationState.UNKNOWN,
                responderUrl = responderUrl,
                thisUpdateMillis = thisUpdate.time,
                nextUpdateMillis = nextUpdate?.time,
                producedAtMillis = basicResp.producedAt?.time,
                detailFa = "وضعیت بازگشتی OCSP قابل تشخیص نیست."
            )
        }
    }

    private fun validateResponderSignatureAndIdentity(
        basicResp: BasicOCSPResp,
        issuerCert: X509Certificate,
        issuerHolder: X509CertificateHolder,
        now: Date
    ): String? {
        val embeddedHolders = basicResp.certs
        val digestProvider = runCatching { JcaDigestCalculatorProviderBuilder().build() }.getOrNull()
            ?: return "خطا در آماده‌سازی DigestCalculator برای بررسی هویت پاسخ‌گوی OCSP."

        if (embeddedHolders.isNullOrEmpty()) {
            // Direct issuer signature: verify responder ID matches issuer and verify signature with issuer public key
            val matchesIssuer = matchesRespId(basicResp.responderId, issuerHolder, digestProvider)
            if (!matchesIssuer) {
                return "شناسه پاسخ‌گوی OCSP با صادرکننده گواهی مطابقت ندارد."
            }
            val valid = verifySignature(basicResp, issuerCert.publicKey)
            return if (valid) null else "امضای پاسخ OCSP توسط کلید صادرکننده تأیید نشد."
        }

        // Find the embedded certificate matching RespID
        val signerHolder = embeddedHolders.firstOrNull { holder ->
            matchesRespId(basicResp.responderId, holder, digestProvider)
        } ?: return "گواهی امضاکننده مطابق با ResponderID در پاسخ OCSP یافت نشد."

        val signerCert = try {
            JcaX509CertificateConverter().setProvider(bcProvider).getCertificate(signerHolder)
        } catch (_: Exception) {
            return "تبدیل گواهی امضاکننده پاسخ OCSP با خطا مواجه شد."
        }

        // Case 1: Embedded cert IS the issuer certificate
        if (signerCert.encoded.contentEquals(issuerCert.encoded) ||
            (signerCert.subjectX500Principal == issuerCert.subjectX500Principal &&
                signerCert.publicKey == issuerCert.publicKey)
        ) {
            val valid = verifySignature(basicResp, issuerCert.publicKey)
            return if (valid) null else "امضای پاسخ OCSP نامعتبر است."
        }

        // Case 2: Delegated OCSP responder certificate (RFC 6960 Section 4.2.2.2)
        if (signerCert.issuerX500Principal != issuerCert.subjectX500Principal) {
            return "گواهی پاسخ‌گوی OCSP توسط صادرکننده اصلی این گواهی امضا نشده است."
        }
        val signedByIssuer = runCatching { signerCert.verify(issuerCert.publicKey) }.isSuccess
        if (!signedByIssuer) {
            return "امضای گواهی پاسخ‌گوی تفویض‌شده OCSP توسط صادرکننده تأیید نشد."
        }
        if (now.after(signerCert.notAfter) || now.before(signerCert.notBefore)) {
            return "گواهی پاسخ‌گوی OCSP در بازه زمانی معتبر قرار ندارد."
        }
        val eku = runCatching { signerCert.extendedKeyUsage }.getOrNull().orEmpty()
        if (!eku.contains(KeyPurposeId.id_kp_OCSPSigning.id)) {
            return "گواهی پاسخ‌گوی OCSP فاقد مجوز id-kp-OCSPSigning در Extended Key Usage است."
        }

        val valid = verifySignature(basicResp, signerCert.publicKey)
        return if (valid) null else "امضای پاسخ OCSP با کلید گواهی پاسخ‌گو تأیید نشد."
    }

    private fun matchesRespId(
        respId: RespID,
        certHolder: X509CertificateHolder,
        digestProvider: org.bouncycastle.operator.DigestCalculatorProvider
    ): Boolean {
        val asn1RespId = respId.toASN1Primitive()
        if (asn1RespId.name != null) {
            return asn1RespId.name == certHolder.subject
        }
        if (asn1RespId.keyHash != null) {
            val expectedByKey = runCatching {
                RespID(certHolder.subjectPublicKeyInfo, digestProvider.get(RespID.HASH_SHA1))
            }.getOrNull() ?: return false
            val expectedHash = expectedByKey.toASN1Primitive().keyHash ?: return false
            return asn1RespId.keyHash.contentEquals(expectedHash)
        }
        return false
    }

    private fun verifySignature(basicResp: BasicOCSPResp, publicKey: PublicKey): Boolean {
        val defaultVerifier: ContentVerifierProvider? = runCatching {
            JcaContentVerifierProviderBuilder().build(publicKey)
        }.getOrNull()
        if (defaultVerifier != null) {
            val ok = runCatching { basicResp.isSignatureValid(defaultVerifier) }.getOrNull()
            if (ok == true) return true
        }
        val bcVerifier = runCatching {
            JcaContentVerifierProviderBuilder().setProvider(bcProvider).build(publicKey)
        }.getOrNull() ?: return false
        return runCatching { basicResp.isSignatureValid(bcVerifier) }.getOrDefault(false)
    }

    private fun certIdsMatch(a: CertificateID, b: CertificateID): Boolean {
        return a.hashAlgOID == b.hashAlgOID &&
            a.serialNumber == b.serialNumber &&
            a.issuerNameHash.contentEquals(b.issuerNameHash) &&
            a.issuerKeyHash.contentEquals(b.issuerKeyHash)
    }

    private fun findUnsupportedCriticalOids(oids: Set<*>?): List<String> {
        if (oids.isNullOrEmpty()) return emptyList()
        return oids.mapNotNull { item ->
            when (item) {
                is ASN1ObjectIdentifier -> item.id
                is String -> item
                else -> item?.toString()
            }
        }.filter { oid ->
            // Nonce should never be critical; no OCSP critical extensions are whitelisted as no-ops.
            oid != OCSPObjectIdentifiers.id_pkix_ocsp_nocheck.id
        }
    }
}
