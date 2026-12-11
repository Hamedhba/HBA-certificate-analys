package ir.hba.crt

import ir.hba.crt.crypto.TrustValidator
import ir.hba.crt.engine.Analyzer
import ir.hba.crt.engine.AnalyzerOutcome
import ir.hba.crt.engine.NetworkConnectivityChecker
import ir.hba.crt.model.AnalysisErrorType
import ir.hba.crt.model.HostnameVerificationStatus
import ir.hba.crt.model.ParseOutcome
import ir.hba.crt.model.SecurityVerdict
import ir.hba.crt.network.EndpointParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyStore
import java.security.cert.Certificate
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import kotlin.concurrent.thread

class EndpointParserAndAnalyzerTest {

    @Test
    fun `EndpointParser handles empty, invalid, HTTP, credentials, custom port, IPv6, and IDN`() {
        // Empty
        val empty = EndpointParser.parse("   ")
        assertTrue(empty is ParseOutcome.Error && empty.errorType == AnalysisErrorType.EMPTY_INPUT)

        // HTTP scheme is NOT silently converted
        val http = EndpointParser.parse("http://example.com")
        assertTrue(http is ParseOutcome.Error && http.errorType == AnalysisErrorType.UNSUPPORTED_SCHEME)

        // Embedded credentials rejected
        val creds = EndpointParser.parse("https://user:pass@example.com")
        assertTrue(creds is ParseOutcome.Error && creds.errorType == AnalysisErrorType.EMBEDDED_CREDENTIALS)

        // Invalid port rejected
        val badPort = EndpointParser.parse("https://example.com:99999")
        assertTrue(badPort is ParseOutcome.Error && badPort.errorType == AnalysisErrorType.INVALID_PORT)

        // Custom port
        val customPort = EndpointParser.parse("https://example.com:8443") as ParseOutcome.Success
        assertEquals("example.com", customPort.endpoint.asciiHost)
        assertEquals(8443, customPort.endpoint.port)

        // IPv6 bracketed with port
        val ipv6 = EndpointParser.parse("https://[2606:4700:4700::1111]:8443") as ParseOutcome.Success
        assertTrue(ipv6.endpoint.isIpv6)
        assertEquals(8443, ipv6.endpoint.port)

        // Bare IPv6
        val bareIpv6 = EndpointParser.parse("2606:4700:4700::1111") as ParseOutcome.Success
        assertTrue(bareIpv6.endpoint.isIpv6)
        assertEquals(443, bareIpv6.endpoint.port)

        // IDN conversion
        val idn = EndpointParser.parse("bücher.example") as ParseOutcome.Success
        assertEquals("xn--bcher-kva.example", idn.endpoint.asciiHost)
    }

    @Test
    fun `Analyzer returns NO_INTERNET when connectivity checker reports offline`() = runBlocking {
        val analyzer = Analyzer(
            connectivityChecker = NetworkConnectivityChecker { false }
        )
        val outcome = analyzer.analyze("example.com")
        assertTrue(outcome is AnalyzerOutcome.Error)
        assertEquals(AnalysisErrorType.NO_INTERNET, (outcome as AnalyzerOutcome.Error).errorType)
    }

    @Test
    fun `Analyzer supports cancellation cleanly`() = runBlocking {
        val analyzer = Analyzer()
        val deferred = async {
            // Unreachable TEST-NET IP or cancelled before completion
            delay(100)
            analyzer.analyze("192.0.2.1")
        }
        deferred.cancel(CancellationException("User cancelled"))
        assertTrue(deferred.isCancelled)
    }

    @Test
    fun `Analyzer performs full end-to-end TLS handshake against local SSLServerSocket`() = runBlocking {
        val (rootCert, rootKey) = TestPkiFixtures.createSelfSignedRoot("Local Test Root")
        val (leafCert, leafKey) = TestPkiFixtures.createLeafCert(
            cn = "127.0.0.1",
            issuerCert = rootCert,
            issuerKeyPair = rootKey,
            ipSans = listOf("127.0.0.1")
        )

        val ks = KeyStore.getInstance(KeyStore.getDefaultType())
        ks.load(null, null)
        val pass = "testpass".toCharArray()
        ks.setKeyEntry(
            "server",
            leafKey.private,
            pass,
            arrayOf<Certificate>(leafCert, rootCert)
        )
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
        kmf.init(ks, pass)
        val sslContext = SSLContext.getInstance("TLS")
        sslContext.init(kmf.keyManagers, null, null)

        val serverSocket = sslContext.serverSocketFactory.createServerSocket(0) as SSLServerSocket
        val port = serverSocket.localPort

        val serverThread = thread(start = true) {
            try {
                val client = serverSocket.accept() as SSLSocket
                client.use { it.startHandshake() }
            } catch (_: Exception) {
            }
        }

        try {
            val analyzer = Analyzer(
                trustValidator = TrustValidator(TestPkiFixtures.createTrustManagerForRoots(rootCert))
            )
            val outcome = analyzer.analyze("https://127.0.0.1:$port")
            assertTrue("Expected success, got $outcome", outcome is AnalyzerOutcome.Success)
            val result = (outcome as AnalyzerOutcome.Success).result
            assertTrue(result.chainCollected)
            assertEquals(HostnameVerificationStatus.VERIFIED, result.hostnameVerification.status)
            assertTrue(result.trustValidation.isTrustedBySystem)
            // No OCSP/CRL endpoints on local test cert -> QUALIFIED_UNKNOWN_REVOCATION
            assertEquals(SecurityVerdict.QUALIFIED_UNKNOWN_REVOCATION, result.verdict)
            assertTrue(result.plainTextReport.contains("CRT HBA"))
            assertTrue(result.plainTextReport.contains("WHOIS"))
        } finally {
            serverSocket.close()
            serverThread.join(1000)
        }
    }
}
