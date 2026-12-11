package com.hba.crt

import com.sun.net.httpserver.HttpServer
import com.hba.crt.crypto.CrlChecker
import com.hba.crt.crypto.OcspChecker
import com.hba.crt.model.CrlCheckOutcome
import com.hba.crt.model.OcspCheckOutcome
import com.hba.crt.model.RevocationState
import com.hba.crt.network.HttpFetchOutcome
import com.hba.crt.network.HttpFetcher
import com.hba.crt.network.HttpResponseData
import com.hba.crt.network.SafeHttpClient
import org.bouncycastle.cert.ocsp.CertificateStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.util.Date

class RevocationVerificationTest {

    private class StubHttpFetcher(
        private val getHandler: (String) -> HttpFetchOutcome = { HttpFetchOutcome.Failure("Not found") },
        private val postHandler: (String, ByteArray) -> HttpFetchOutcome = { _, _ -> HttpFetchOutcome.Failure("Not found") }
    ) : HttpFetcher {
        override fun get(url: String, maxBytes: Int, accept: String?): HttpFetchOutcome = getHandler(url)
        override fun post(
            url: String,
            body: ByteArray,
            contentType: String,
            accept: String,
            maxBytes: Int
        ): HttpFetchOutcome = postHandler(url, body)
    }

    @Test
    fun `OCSP valid GOOD, REVOKED, and UNKNOWN statuses are classified accurately`() {
        val (rootCert, rootKey) = TestPkiFixtures.createSelfSignedRoot()
        val (responderCert, responderKey) = TestPkiFixtures.createOcspResponderCert(rootCert, rootKey)
        val (leafCert, _) = TestPkiFixtures.createLeafCert(
            cn = "ocsp.example.com",
            issuerCert = rootCert,
            issuerKeyPair = rootKey,
            dnsSans = listOf("ocsp.example.com"),
            ocspUrls = listOf("http://ocsp.test.local/status")
        )

        // GOOD
        val goodBytes = TestPkiFixtures.buildSignedOcspResponse(
            targetCert = leafCert,
            issuerCert = rootCert,
            signerCert = responderCert,
            signerKeyPair = responderKey,
            certStatus = CertificateStatus.GOOD
        )
        val goodRes = OcspChecker(
            StubHttpFetcher(postHandler = { url, _ ->
                HttpFetchOutcome.Success(HttpResponseData(200, goodBytes, url, "application/ocsp-response"))
            })
        ).check(leafCert, rootCert)
        assertEquals(OcspCheckOutcome.GOOD, goodRes.outcome)
        assertEquals(RevocationState.GOOD, goodRes.state)

        // REVOKED
        val revokedBytes = TestPkiFixtures.buildSignedOcspResponse(
            targetCert = leafCert,
            issuerCert = rootCert,
            signerCert = responderCert,
            signerKeyPair = responderKey,
            certStatus = TestPkiFixtures.revokedStatus()
        )
        val revokedRes = OcspChecker(
            StubHttpFetcher(postHandler = { url, _ ->
                HttpFetchOutcome.Success(HttpResponseData(200, revokedBytes, url, "application/ocsp-response"))
            })
        ).check(leafCert, rootCert)
        assertEquals(OcspCheckOutcome.REVOKED, revokedRes.outcome)
        assertEquals(RevocationState.REVOKED, revokedRes.state)
        assertNotNull(revokedRes.revocationReason)

        // UNKNOWN
        val unknownBytes = TestPkiFixtures.buildSignedOcspResponse(
            targetCert = leafCert,
            issuerCert = rootCert,
            signerCert = responderCert,
            signerKeyPair = responderKey,
            certStatus = TestPkiFixtures.unknownStatus()
        )
        val unknownRes = OcspChecker(
            StubHttpFetcher(postHandler = { url, _ ->
                HttpFetchOutcome.Success(HttpResponseData(200, unknownBytes, url, "application/ocsp-response"))
            })
        ).check(leafCert, rootCert)
        assertEquals(OcspCheckOutcome.UNKNOWN, unknownRes.outcome)
        assertEquals(RevocationState.UNKNOWN, unknownRes.state)
    }

    @Test
    fun `OCSP invalid signature and expired response are rejected and never treated as GOOD`() {
        val (rootCert, rootKey) = TestPkiFixtures.createSelfSignedRoot()
        val (otherRoot, otherKey) = TestPkiFixtures.createSelfSignedRoot("Rogue CA")
        val (rogueResponder, rogueKey) = TestPkiFixtures.createOcspResponderCert(otherRoot, otherKey)
        val (validResponder, validResponderKey) = TestPkiFixtures.createOcspResponderCert(rootCert, rootKey)

        val (leafCert, _) = TestPkiFixtures.createLeafCert(
            cn = "bad-ocsp.example.com",
            issuerCert = rootCert,
            issuerKeyPair = rootKey,
            dnsSans = listOf("bad-ocsp.example.com"),
            ocspUrls = listOf("http://ocsp.test.local/status")
        )

        // Signed by rogue responder not issued by rootCert
        val rogueBytes = TestPkiFixtures.buildSignedOcspResponse(
            targetCert = leafCert,
            issuerCert = rootCert,
            signerCert = rogueResponder,
            signerKeyPair = rogueKey,
            certStatus = CertificateStatus.GOOD
        )
        val sigFail = OcspChecker(
            StubHttpFetcher(postHandler = { url, _ ->
                HttpFetchOutcome.Success(HttpResponseData(200, rogueBytes, url, "application/ocsp-response"))
            })
        ).check(leafCert, rootCert)
        assertEquals(OcspCheckOutcome.RESPONSE_INVALID, sigFail.outcome)
        assertEquals(RevocationState.UNKNOWN, sigFail.state)

        // Expired OCSP response
        val expiredBytes = TestPkiFixtures.buildSignedOcspResponse(
            targetCert = leafCert,
            issuerCert = rootCert,
            signerCert = validResponder,
            signerKeyPair = validResponderKey,
            certStatus = CertificateStatus.GOOD,
            thisUpdate = Date(System.currentTimeMillis() - 10L * 3_600_000L),
            nextUpdate = Date(System.currentTimeMillis() - 2L * 3_600_000L)
        )
        val expiredFail = OcspChecker(
            StubHttpFetcher(postHandler = { url, _ ->
                HttpFetchOutcome.Success(HttpResponseData(200, expiredBytes, url, "application/ocsp-response"))
            })
        ).check(leafCert, rootCert)
        assertEquals(OcspCheckOutcome.RESPONSE_INVALID, expiredFail.outcome)
        assertEquals(RevocationState.UNKNOWN, expiredFail.state)
    }

    @Test
    fun `OCSP missing responder and missing issuer are reported cleanly`() {
        val (rootCert, rootKey) = TestPkiFixtures.createSelfSignedRoot()
        val (leafNoOcsp, _) = TestPkiFixtures.createLeafCert(
            cn = "no-ocsp.example.com",
            issuerCert = rootCert,
            issuerKeyPair = rootKey,
            dnsSans = listOf("no-ocsp.example.com")
        )
        val noEndpoint = OcspChecker(StubHttpFetcher()).check(leafNoOcsp, rootCert)
        assertEquals(OcspCheckOutcome.NO_ENDPOINT, noEndpoint.outcome)
        assertEquals(RevocationState.UNKNOWN, noEndpoint.state)

        val (leafWithOcsp, _) = TestPkiFixtures.createLeafCert(
            cn = "with-ocsp.example.com",
            issuerCert = rootCert,
            issuerKeyPair = rootKey,
            dnsSans = listOf("with-ocsp.example.com"),
            ocspUrls = listOf("http://ocsp.test.local/status")
        )
        val noIssuer = OcspChecker(StubHttpFetcher()).check(leafWithOcsp, null)
        assertEquals(OcspCheckOutcome.RESPONDER_UNAVAILABLE, noIssuer.outcome)
        assertEquals(RevocationState.UNKNOWN, noIssuer.state)
    }

    @Test
    fun `CRL valid GOOD, REVOKED, invalid signature, expired, and missing issuer cases`() {
        val (rootCert, rootKey) = TestPkiFixtures.createSelfSignedRoot()
        val (otherRoot, otherKey) = TestPkiFixtures.createSelfSignedRoot("Other Root")
        val (leafCert, _) = TestPkiFixtures.createLeafCert(
            cn = "crl.example.com",
            issuerCert = rootCert,
            issuerKeyPair = rootKey,
            dnsSans = listOf("crl.example.com"),
            crlUrls = listOf("http://crl.test.local/ca.crl")
        )

        // Valid CRL without leaf serial -> GOOD
        val (_, goodCrlBytes) = TestPkiFixtures.buildSignedCrl(rootCert, rootKey, revokedSerial = null)
        val goodCrl = CrlChecker(
            StubHttpFetcher(getHandler = { url ->
                HttpFetchOutcome.Success(HttpResponseData(200, goodCrlBytes, url, "application/pkix-crl"))
            })
        ).check(leafCert, rootCert)
        assertEquals(CrlCheckOutcome.GOOD, goodCrl.outcome)
        assertEquals(RevocationState.GOOD, goodCrl.state)

        // CRL containing leaf serial -> REVOKED
        val (_, revokedCrlBytes) = TestPkiFixtures.buildSignedCrl(rootCert, rootKey, revokedSerial = leafCert.serialNumber)
        val revokedCrl = CrlChecker(
            StubHttpFetcher(getHandler = { url ->
                HttpFetchOutcome.Success(HttpResponseData(200, revokedCrlBytes, url, "application/pkix-crl"))
            })
        ).check(leafCert, rootCert)
        assertEquals(CrlCheckOutcome.REVOKED, revokedCrl.outcome)
        assertEquals(RevocationState.REVOKED, revokedCrl.state)

        // Invalid signature (signed with otherKey, mismatched/forged) -> SIGNATURE_INVALID
        val (_, badSigBytes) = TestPkiFixtures.buildSignedCrl(rootCert, otherKey, revokedSerial = null)
        val badSigCrl = CrlChecker(
            StubHttpFetcher(getHandler = { url ->
                HttpFetchOutcome.Success(HttpResponseData(200, badSigBytes, url, "application/pkix-crl"))
            })
        ).check(leafCert, rootCert)
        assertEquals(CrlCheckOutcome.SIGNATURE_INVALID, badSigCrl.outcome)
        assertEquals(RevocationState.UNKNOWN, badSigCrl.state)

        // Expired CRL -> EXPIRED
        val (_, expiredCrlBytes) = TestPkiFixtures.buildSignedCrl(
            rootCert,
            rootKey,
            thisUpdate = Date(System.currentTimeMillis() - 10L * 86_400_000L),
            nextUpdate = Date(System.currentTimeMillis() - 1L * 86_400_000L),
            revokedSerial = null
        )
        val expiredCrl = CrlChecker(
            StubHttpFetcher(getHandler = { url ->
                HttpFetchOutcome.Success(HttpResponseData(200, expiredCrlBytes, url, "application/pkix-crl"))
            })
        ).check(leafCert, rootCert)
        assertEquals(CrlCheckOutcome.EXPIRED, expiredCrl.outcome)
        assertEquals(RevocationState.UNKNOWN, expiredCrl.state)

        // Missing issuer -> ISSUER_UNAVAILABLE
        val missingIssuer = CrlChecker(StubHttpFetcher()).check(leafCert, null)
        assertEquals(CrlCheckOutcome.ISSUER_UNAVAILABLE, missingIssuer.outcome)
        assertEquals(RevocationState.UNKNOWN, missingIssuer.state)
    }

    @Test
    fun `SafeHttpClient performs real local HTTP OCSP POST, CRL GET, and blocks unsafe schemes or loops`() {
        val (rootCert, rootKey) = TestPkiFixtures.createSelfSignedRoot()
        val (responderCert, responderKey) = TestPkiFixtures.createOcspResponderCert(rootCert, rootKey)

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val port = server.address.port
        val (leafCert, _) = TestPkiFixtures.createLeafCert(
            cn = "local-http.example.com",
            issuerCert = rootCert,
            issuerKeyPair = rootKey,
            dnsSans = listOf("local-http.example.com"),
            ocspUrls = listOf("http://127.0.0.1:$port/ocsp"),
            crlUrls = listOf("http://127.0.0.1:$port/crl")
        )

        val ocspBytes = TestPkiFixtures.buildSignedOcspResponse(
            targetCert = leafCert,
            issuerCert = rootCert,
            signerCert = responderCert,
            signerKeyPair = responderKey,
            certStatus = CertificateStatus.GOOD
        )
        val (_, crlBytes) = TestPkiFixtures.buildSignedCrl(rootCert, rootKey, revokedSerial = null)

        server.createContext("/ocsp") { exchange ->
            exchange.responseHeaders.add("Content-Type", "application/ocsp-response")
            exchange.sendResponseHeaders(200, ocspBytes.size.toLong())
            exchange.responseBody.use { it.write(ocspBytes) }
        }
        server.createContext("/crl") { exchange ->
            exchange.responseHeaders.add("Content-Type", "application/pkix-crl")
            exchange.sendResponseHeaders(200, crlBytes.size.toLong())
            exchange.responseBody.use { it.write(crlBytes) }
        }
        server.createContext("/loop") { exchange ->
            exchange.responseHeaders.add("Location", "http://127.0.0.1:$port/loop")
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }
        server.start()

        try {
            val client = SafeHttpClient()
            val ocspRes = OcspChecker(client).check(leafCert, rootCert)
            assertEquals(OcspCheckOutcome.GOOD, ocspRes.outcome)

            val crlRes = CrlChecker(client).check(leafCert, rootCert)
            assertEquals(CrlCheckOutcome.GOOD, crlRes.outcome)

            val loopRes = client.get("http://127.0.0.1:$port/loop", 1024)
            assertTrue(loopRes is HttpFetchOutcome.Failure)

            val fileSchemeRes = client.get("file:///etc/passwd", 1024)
            assertTrue(fileSchemeRes is HttpFetchOutcome.Failure)
        } finally {
            server.stop(0)
        }
    }
}
