package com.hba.crt

import com.hba.crt.crypto.HostnameVerifierEngine
import com.hba.crt.model.HostnameVerificationStatus
import com.hba.crt.model.ParseOutcome
import com.hba.crt.network.EndpointParser
import org.junit.Assert.assertEquals
import org.junit.Test

class HostnameVerifierEngineTest {

    private val rootPair by lazy { TestPkiFixtures.createSelfSignedRoot() }

    private fun parseEndpoint(input: String) =
        (EndpointParser.parse(input) as ParseOutcome.Success).endpoint

    @Test
    fun `exact DNS SAN match verifies`() {
        val (leaf, _) = TestPkiFixtures.createLeafCert(
            cn = "example.com",
            issuerCert = rootPair.first,
            issuerKeyPair = rootPair.second,
            dnsSans = listOf("example.com", "www.example.com")
        )
        val result = HostnameVerifierEngine.verify(parseEndpoint("https://WWW.Example.com"), leaf)
        assertEquals(HostnameVerificationStatus.VERIFIED, result.status)
        assertEquals("www.example.com", result.matchedPattern)
    }

    @Test
    fun `valid single-label wildcard DNS SAN verifies`() {
        val (leaf, _) = TestPkiFixtures.createLeafCert(
            cn = "ignored.example.com",
            issuerCert = rootPair.first,
            issuerKeyPair = rootPair.second,
            dnsSans = listOf("*.example.com")
        )
        val result = HostnameVerifierEngine.verify(parseEndpoint("api.example.com"), leaf)
        assertEquals(HostnameVerificationStatus.VERIFIED, result.status)
    }

    @Test
    fun `multi-level wildcard match is rejected`() {
        val (leaf, _) = TestPkiFixtures.createLeafCert(
            cn = "example.com",
            issuerCert = rootPair.first,
            issuerKeyPair = rootPair.second,
            dnsSans = listOf("*.example.com")
        )
        val result = HostnameVerifierEngine.verify(parseEndpoint("a.b.example.com"), leaf)
        assertEquals(HostnameVerificationStatus.REJECTED, result.status)
    }

    @Test
    fun `apex domain does not match wildcard SAN`() {
        val (leaf, _) = TestPkiFixtures.createLeafCert(
            cn = "example.com",
            issuerCert = rootPair.first,
            issuerKeyPair = rootPair.second,
            dnsSans = listOf("*.example.com")
        )
        val result = HostnameVerifierEngine.verify(parseEndpoint("example.com"), leaf)
        assertEquals(HostnameVerificationStatus.REJECTED, result.status)
    }

    @Test
    fun `DNS mismatch is rejected`() {
        val (leaf, _) = TestPkiFixtures.createLeafCert(
            cn = "other.com",
            issuerCert = rootPair.first,
            issuerKeyPair = rootPair.second,
            dnsSans = listOf("other.com")
        )
        val result = HostnameVerifierEngine.verify(parseEndpoint("example.com"), leaf)
        assertEquals(HostnameVerificationStatus.REJECTED, result.status)
    }

    @Test
    fun `IPv4 SAN verifies and does not match DNS SAN`() {
        val (leafWithIp, _) = TestPkiFixtures.createLeafCert(
            cn = "192.0.2.10",
            issuerCert = rootPair.first,
            issuerKeyPair = rootPair.second,
            ipSans = listOf("192.0.2.10")
        )
        val ok = HostnameVerifierEngine.verify(parseEndpoint("192.0.2.10"), leafWithIp)
        assertEquals(HostnameVerificationStatus.VERIFIED, ok.status)

        val (leafWithDnsOnly, _) = TestPkiFixtures.createLeafCert(
            cn = "192.0.2.10",
            issuerCert = rootPair.first,
            issuerKeyPair = rootPair.second,
            dnsSans = listOf("192.0.2.10")
        )
        val rejected = HostnameVerifierEngine.verify(parseEndpoint("192.0.2.10"), leafWithDnsOnly)
        assertEquals(HostnameVerificationStatus.REJECTED, rejected.status)
    }

    @Test
    fun `IPv6 SAN verifies across compressed and expanded forms`() {
        val (leaf, _) = TestPkiFixtures.createLeafCert(
            cn = "ipv6-host",
            issuerCert = rootPair.first,
            issuerKeyPair = rootPair.second,
            ipSans = listOf("2001:0db8:0000:0000:0000:0000:0000:0001")
        )
        val result = HostnameVerifierEngine.verify(parseEndpoint("https://[2001:db8::1]:8443"), leaf)
        assertEquals(HostnameVerificationStatus.VERIFIED, result.status)
    }

    @Test
    fun `SAN present with mismatching CN verifies via SAN and ignores CN`() {
        val (leaf, _) = TestPkiFixtures.createLeafCert(
            cn = "wrong-cn.example.net",
            issuerCert = rootPair.first,
            issuerKeyPair = rootPair.second,
            dnsSans = listOf("right.example.com")
        )
        val result = HostnameVerifierEngine.verify(parseEndpoint("right.example.com"), leaf)
        assertEquals(HostnameVerificationStatus.VERIFIED, result.status)
    }

    @Test
    fun `SAN present and mismatching rejects even if CN matches`() {
        val (leaf, _) = TestPkiFixtures.createLeafCert(
            cn = "example.com",
            issuerCert = rootPair.first,
            issuerKeyPair = rootPair.second,
            dnsSans = listOf("other.example.com")
        )
        val result = HostnameVerifierEngine.verify(parseEndpoint("example.com"), leaf)
        assertEquals(HostnameVerificationStatus.REJECTED, result.status)
    }

    @Test
    fun `SAN absent permits CN fallback for DNS hostname`() {
        val (leaf, _) = TestPkiFixtures.createLeafCert(
            cn = "fallback.example.com",
            issuerCert = rootPair.first,
            issuerKeyPair = rootPair.second,
            dnsSans = emptyList(),
            ipSans = emptyList()
        )
        val result = HostnameVerifierEngine.verify(parseEndpoint("fallback.example.com"), leaf)
        assertEquals(HostnameVerificationStatus.VERIFIED, result.status)
        assertEquals("CN (Fallback)", result.matchedBy)
    }
}
