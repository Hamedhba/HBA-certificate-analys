package com.hba.crt

import com.hba.crt.crypto.CertificateInspector
import com.hba.crt.crypto.TrustValidator
import com.hba.crt.engine.Analyzer
import com.hba.crt.model.CertificateRole
import com.hba.crt.model.RevocationState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class TrustAndValidityTest {

    @Test
    fun `valid trusted chain passes TrustValidator and CertificateInspector`() {
        val (rootCert, rootKey) = TestPkiFixtures.createSelfSignedRoot()
        val (interCert, interKey) = TestPkiFixtures.createIntermediateCa("Inter CA", rootCert, rootKey)
        val (leafCert, _) = TestPkiFixtures.createLeafCert(
            cn = "valid.example.com",
            issuerCert = interCert,
            issuerKeyPair = interKey,
            dnsSans = listOf("valid.example.com")
        )

        val chain = listOf(leafCert, interCert, rootCert)
        val inspected = CertificateInspector.inspectChain(chain)
        assertEquals(3, inspected.size)
        assertEquals(CertificateRole.SERVER, inspected[0].role)
        assertEquals(CertificateRole.INTERMEDIATE, inspected[1].role)
        assertEquals(CertificateRole.ROOT, inspected[2].role)
        assertTrue(inspected.all { it.isCurrentlyValid })
        assertEquals(2048, inspected[0].keySizeBits)
        assertTrue(inspected[0].pem.contains("BEGIN CERTIFICATE"))

        val trustValidator = TrustValidator(TestPkiFixtures.createTrustManagerForRoots(rootCert))
        val trust = trustValidator.validate(chain, "valid.example.com")
        assertTrue(trust.isTrustedBySystem)
        assertTrue(trust.chainOrderValid)
        assertEquals(3, trust.chainLength)
    }

    @Test
    fun `expired leaf certificate is flagged and fails trust`() {
        val (rootCert, rootKey) = TestPkiFixtures.createSelfSignedRoot()
        val (leafCert, _) = TestPkiFixtures.createLeafCert(
            cn = "expired.example.com",
            issuerCert = rootCert,
            issuerKeyPair = rootKey,
            dnsSans = listOf("expired.example.com"),
            notBefore = Date(System.currentTimeMillis() - 20L * 86_400_000L),
            notAfter = Date(System.currentTimeMillis() - 2L * 86_400_000L)
        )

        val inspected = CertificateInspector.inspectChain(listOf(leafCert))
        assertTrue(inspected[0].isExpired)
        assertFalse(inspected[0].isCurrentlyValid)
        assertTrue(inspected[0].daysRemaining < 0)

        val trustValidator = TrustValidator(TestPkiFixtures.createTrustManagerForRoots(rootCert))
        val trust = trustValidator.validate(listOf(leafCert, rootCert), "expired.example.com")
        assertFalse(trust.isTrustedBySystem)
        assertNotNull(trust.failureReasonFa)
    }

    @Test
    fun `not-yet-valid certificate is detected`() {
        val (rootCert, rootKey) = TestPkiFixtures.createSelfSignedRoot()
        val (leafCert, _) = TestPkiFixtures.createLeafCert(
            cn = "future.example.com",
            issuerCert = rootCert,
            issuerKeyPair = rootKey,
            dnsSans = listOf("future.example.com"),
            notBefore = Date(System.currentTimeMillis() + 5L * 86_400_000L),
            notAfter = Date(System.currentTimeMillis() + 30L * 86_400_000L)
        )

        val inspected = CertificateInspector.inspectChain(listOf(leafCert))
        assertTrue(inspected[0].isNotYetValid)
        assertFalse(inspected[0].isCurrentlyValid)

        val trustValidator = TrustValidator(TestPkiFixtures.createTrustManagerForRoots(rootCert))
        val trust = trustValidator.validate(listOf(leafCert, rootCert), "future.example.com")
        assertFalse(trust.isTrustedBySystem)
    }

    @Test
    fun `expired intermediate certificate fails validity and trust`() {
        val (rootCert, rootKey) = TestPkiFixtures.createSelfSignedRoot()
        val (interCert, interKey) = TestPkiFixtures.createIntermediateCa(
            cn = "Expired Inter CA",
            issuerCert = rootCert,
            issuerKeyPair = rootKey,
            notBefore = Date(System.currentTimeMillis() - 20L * 86_400_000L),
            notAfter = Date(System.currentTimeMillis() - 1L * 86_400_000L)
        )
        val (leafCert, _) = TestPkiFixtures.createLeafCert(
            cn = "child.example.com",
            issuerCert = interCert,
            issuerKeyPair = interKey,
            dnsSans = listOf("child.example.com")
        )

        val inspected = CertificateInspector.inspectChain(listOf(leafCert, interCert))
        assertTrue(inspected[0].isCurrentlyValid)
        assertTrue(inspected[1].isExpired)

        val trustValidator = TrustValidator(TestPkiFixtures.createTrustManagerForRoots(rootCert))
        val trust = trustValidator.validate(listOf(leafCert, interCert), "child.example.com")
        assertFalse(trust.isTrustedBySystem)
    }

    @Test
    fun `untrusted issuer, self-signed certificate, and incomplete chain are rejected`() {
        val (trustedRoot, _) = TestPkiFixtures.createSelfSignedRoot("Trusted Root")
        val (untrustedRoot, untrustedKey) = TestPkiFixtures.createSelfSignedRoot("Untrusted Root")
        val (interCert, interKey) = TestPkiFixtures.createIntermediateCa("Missing Inter", trustedRoot, TestPkiFixtures.createSelfSignedRoot().second)
        val (untrustedLeaf, _) = TestPkiFixtures.createLeafCert(
            cn = "untrusted.example.com",
            issuerCert = untrustedRoot,
            issuerKeyPair = untrustedKey,
            dnsSans = listOf("untrusted.example.com")
        )
        val (selfSignedLeaf, _) = TestPkiFixtures.createLeafCert(
            cn = "self.example.com",
            issuerCert = untrustedRoot,
            issuerKeyPair = untrustedKey,
            dnsSans = listOf("self.example.com"),
            selfSigned = true
        )

        val trustValidator = TrustValidator(TestPkiFixtures.createTrustManagerForRoots(trustedRoot))

        // Untrusted issuer
        val untrustedResult = trustValidator.validate(listOf(untrustedLeaf, untrustedRoot), "untrusted.example.com")
        assertFalse(untrustedResult.isTrustedBySystem)

        // Self-signed leaf
        val selfSignedResult = trustValidator.validate(listOf(selfSignedLeaf), "self.example.com")
        assertFalse(selfSignedResult.isTrustedBySystem)

        // Incomplete chain (only leaf without intermediate)
        val (orphanLeaf, _) = TestPkiFixtures.createLeafCert(
            cn = "orphan.example.com",
            issuerCert = interCert,
            issuerKeyPair = interKey,
            dnsSans = listOf("orphan.example.com")
        )
        val incompleteResult = trustValidator.validate(listOf(orphanLeaf), "orphan.example.com")
        assertFalse(incompleteResult.isTrustedBySystem)
        assertNotNull(incompleteResult.missingIssuerSummaryFa)
    }

    @Test
    fun `root certificate is not falsely marked revoked`() {
        val (rootCert, _) = TestPkiFixtures.createSelfSignedRoot("Standalone Root")
        val analyzer = Analyzer(
            trustValidator = TrustValidator(TestPkiFixtures.createTrustManagerForRoots(rootCert))
        )
        val rev = analyzer.evaluateRevocation(listOf(rootCert))
        assertTrue(rev.isRootOrSelfSigned)
        assertEquals(RevocationState.UNKNOWN, rev.overallState)
        assertTrue(rev.summaryFa.contains("مخزن اعتماد"))
    }

    @Test
    fun `extractSslCertificateInfo distinguishes CA from purchase provider and flags urgency`() {
        val (rootCert, rootKey) = TestPkiFixtures.createSelfSignedRoot("Global Example Root CA")
        val (interCert, interKey) = TestPkiFixtures.createIntermediateCa("Example Issuing CA", rootCert, rootKey)

        val now = Date(1_750_000_000_000L)
        val dayMs = 86_400_000L

        // 1. Normal (> 30 days remaining)
        val (normalCert, _) = TestPkiFixtures.createLeafCert(
            cn = "normal.example.com",
            issuerCert = interCert,
            issuerKeyPair = interKey,
            dnsSans = listOf("normal.example.com"),
            notBefore = Date(now.time - 10L * dayMs),
            notAfter = Date(now.time + 90L * dayMs)
        )
        val normalInfo = CertificateInspector.extractSslCertificateInfo(normalCert, now, java.util.Locale.US)
        assertTrue(normalInfo.issuerCaName.contains("Example Issuing CA"))
        assertEquals(null, normalInfo.purchaseProvider)
        assertTrue(normalInfo.purchaseProviderNoteFa.contains("Purchase provider could not be identified"))
        assertEquals(com.hba.crt.model.ExpirationUrgency.NORMAL, normalInfo.expirationUrgency)
        assertEquals(90L, normalInfo.daysRemaining)

        // 2. Approaching expiration (<= 30 days remaining)
        val (soonCert, _) = TestPkiFixtures.createLeafCert(
            cn = "soon.example.com",
            issuerCert = interCert,
            issuerKeyPair = interKey,
            dnsSans = listOf("soon.example.com"),
            notBefore = Date(now.time - 60L * dayMs),
            notAfter = Date(now.time + 15L * dayMs)
        )
        val soonInfo = CertificateInspector.extractSslCertificateInfo(soonCert, now, java.util.Locale.US)
        assertEquals(com.hba.crt.model.ExpirationUrgency.APPROACHING_EXPIRATION, soonInfo.expirationUrgency)
        assertEquals(15L, soonInfo.daysRemaining)

        // 3. Expired
        val (expiredCert, _) = TestPkiFixtures.createLeafCert(
            cn = "expired.example.com",
            issuerCert = interCert,
            issuerKeyPair = interKey,
            dnsSans = listOf("expired.example.com"),
            notBefore = Date(now.time - 60L * dayMs),
            notAfter = Date(now.time - 3L * dayMs)
        )
        val expiredInfo = CertificateInspector.extractSslCertificateInfo(expiredCert, now, java.util.Locale.US)
        assertEquals(com.hba.crt.model.ExpirationUrgency.EXPIRED, expiredInfo.expirationUrgency)
        assertTrue(expiredInfo.daysRemaining < 0)

        // 4. Not yet valid
        val (futureCert, _) = TestPkiFixtures.createLeafCert(
            cn = "future.example.com",
            issuerCert = interCert,
            issuerKeyPair = interKey,
            dnsSans = listOf("future.example.com"),
            notBefore = Date(now.time + 5L * dayMs),
            notAfter = Date(now.time + 90L * dayMs)
        )
        val futureInfo = CertificateInspector.extractSslCertificateInfo(futureCert, now, java.util.Locale.US)
        assertEquals(com.hba.crt.model.ExpirationUrgency.NOT_YET_VALID, futureInfo.expirationUrgency)
    }

    @Test
    fun `ReportGenerator includes SSL Certificate Information section in UI and plainTextReport`() {
        val (rootCert, rootKey) = TestPkiFixtures.createSelfSignedRoot()
        val (leafCert, _) = TestPkiFixtures.createLeafCert(
            cn = "shop.example.com",
            issuerCert = rootCert,
            issuerKeyPair = rootKey,
            dnsSans = listOf("shop.example.com")
        )
        val now = Date()
        val inspected = CertificateInspector.inspectChain(listOf(leafCert, rootCert), now)
        val sslInfo = CertificateInspector.extractSslCertificateInfo(leafCert, now)
        val endpoint = com.hba.crt.model.ParsedEndpoint(
            originalInput = "shop.example.com",
            normalizedHost = "shop.example.com",
            asciiHost = "shop.example.com",
            port = 443,
            isIpAddress = false,
            isIpv6 = false
        )
        val built = com.hba.crt.report.ReportGenerator.build(
            endpoint = endpoint,
            analyzedAtMillis = now.time,
            resolvedIpAddress = "93.184.216.34",
            tlsProtocol = "TLSv1.3",
            cipherSuite = "TLS_AES_256_GCM_SHA384",
            chainCollected = true,
            certificates = inspected,
            sslCertificateInfo = sslInfo,
            hostnameVerification = com.hba.crt.model.HostnameVerificationResult(
                status = com.hba.crt.model.HostnameVerificationStatus.VERIFIED,
                matchedBy = "SAN DNS",
                matchedPattern = "shop.example.com",
                explanationFa = "تأیید شد"
            ),
            trustValidation = com.hba.crt.model.TrustValidationResult(
                isTrustedBySystem = true,
                chainLength = 2,
                chainOrderValid = true,
                chainOrderNoteFa = "معتبر"
            ),
            revocation = com.hba.crt.model.RevocationResult(
                overallState = RevocationState.UNKNOWN,
                summaryFa = "نامشخص",
                ocsp = com.hba.crt.model.OcspResult(
                    outcome = com.hba.crt.model.OcspCheckOutcome.NO_ENDPOINT,
                    state = RevocationState.UNKNOWN,
                    detailFa = "ندارد"
                ),
                crl = com.hba.crt.model.CrlResult(
                    outcome = com.hba.crt.model.CrlCheckOutcome.UNKNOWN,
                    state = RevocationState.UNKNOWN,
                    detailFa = "ندارد"
                )
            )
        )

        val sslSection = built.sections.find { it.id == "ssl_certificate_info" }
        assertNotNull(sslSection)
        assertTrue(sslSection!!.titleFa.contains("SSL Certificate Information"))
        assertTrue(built.plainTextReport.contains("SSL Certificate Information"))
        assertTrue(built.plainTextReport.contains("Purchase provider could not be identified"))
    }
}
