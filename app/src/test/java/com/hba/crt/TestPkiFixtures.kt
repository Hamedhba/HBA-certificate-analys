package com.hba.crt

import org.bouncycastle.asn1.ASN1EncodableVector
import org.bouncycastle.asn1.DERIA5String
import org.bouncycastle.asn1.DEROctetString
import org.bouncycastle.asn1.DERSequence
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.asn1.x509.AccessDescription
import org.bouncycastle.asn1.x509.AuthorityInformationAccess
import org.bouncycastle.asn1.x509.BasicConstraints
import org.bouncycastle.asn1.x509.CRLDistPoint
import org.bouncycastle.asn1.x509.CRLReason
import org.bouncycastle.asn1.x509.DistributionPoint
import org.bouncycastle.asn1.x509.DistributionPointName
import org.bouncycastle.asn1.x509.ExtendedKeyUsage
import org.bouncycastle.asn1.x509.Extension
import org.bouncycastle.asn1.x509.GeneralName
import org.bouncycastle.asn1.x509.GeneralNames
import org.bouncycastle.asn1.x509.KeyPurposeId
import org.bouncycastle.asn1.x509.KeyUsage
import org.bouncycastle.cert.X509v2CRLBuilder
import org.bouncycastle.cert.X509v3CertificateBuilder
import org.bouncycastle.cert.jcajce.JcaX509CRLConverter
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509CertificateHolder
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.cert.ocsp.BasicOCSPRespBuilder
import org.bouncycastle.cert.ocsp.CertificateID
import org.bouncycastle.cert.ocsp.CertificateStatus
import org.bouncycastle.cert.ocsp.OCSPRespBuilder
import org.bouncycastle.cert.ocsp.RespID
import org.bouncycastle.cert.ocsp.RevokedStatus
import org.bouncycastle.cert.ocsp.UnknownStatus
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import org.bouncycastle.operator.jcajce.JcaDigestCalculatorProviderBuilder
import java.math.BigInteger
import java.net.InetAddress
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.cert.X509CRL
import java.security.cert.X509Certificate
import java.util.Date
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

object TestPkiFixtures {

    private val bcProvider = BouncyCastleProvider()
    private val serialCounter = AtomicLong(1000L)

    fun generateRsaKeyPair(bits: Int = 2048): KeyPair {
        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(bits)
        return kpg.generateKeyPair()
    }

    fun nextSerial(): BigInteger = BigInteger.valueOf(serialCounter.incrementAndGet())

    fun createSelfSignedRoot(
        cn: String = "Test Root CA",
        keyPair: KeyPair = generateRsaKeyPair(),
        notBefore: Date = Date(System.currentTimeMillis() - 86_400_000L),
        notAfter: Date = Date(System.currentTimeMillis() + 365L * 86_400_000L),
        includeCrlSign: Boolean = true
    ): Pair<X509Certificate, KeyPair> {
        val name = X500Name("CN=$cn, O=CRT HBA Test")
        val builder = JcaX509v3CertificateBuilder(
            name,
            nextSerial(),
            notBefore,
            notAfter,
            name,
            keyPair.public
        )
        builder.addExtension(Extension.basicConstraints, true, BasicConstraints(true))
        val kuFlags = if (includeCrlSign) {
            KeyUsage.keyCertSign or KeyUsage.cRLSign
        } else {
            KeyUsage.keyCertSign
        }
        builder.addExtension(Extension.keyUsage, true, KeyUsage(kuFlags))
        val signer = JcaContentSignerBuilder("SHA256withRSA").setProvider(bcProvider).build(keyPair.private)
        val cert = JcaX509CertificateConverter().setProvider(bcProvider).getCertificate(builder.build(signer))
        return cert to keyPair
    }

    fun createIntermediateCa(
        cn: String = "Test Intermediate CA",
        issuerCert: X509Certificate,
        issuerKeyPair: KeyPair,
        keyPair: KeyPair = generateRsaKeyPair(),
        notBefore: Date = Date(System.currentTimeMillis() - 86_400_000L),
        notAfter: Date = Date(System.currentTimeMillis() + 180L * 86_400_000L),
        includeCrlSign: Boolean = true
    ): Pair<X509Certificate, KeyPair> {
        val subject = X500Name("CN=$cn, O=CRT HBA Test")
        val issuer = JcaX509CertificateHolder(issuerCert).subject
        val builder = JcaX509v3CertificateBuilder(
            issuer,
            nextSerial(),
            notBefore,
            notAfter,
            subject,
            keyPair.public
        )
        builder.addExtension(Extension.basicConstraints, true, BasicConstraints(0))
        val kuFlags = if (includeCrlSign) {
            KeyUsage.keyCertSign or KeyUsage.cRLSign
        } else {
            KeyUsage.keyCertSign
        }
        builder.addExtension(Extension.keyUsage, true, KeyUsage(kuFlags))
        val signer = JcaContentSignerBuilder("SHA256withRSA").setProvider(bcProvider).build(issuerKeyPair.private)
        val cert = JcaX509CertificateConverter().setProvider(bcProvider).getCertificate(builder.build(signer))
        return cert to keyPair
    }

    fun createLeafCert(
        cn: String = "example.com",
        issuerCert: X509Certificate,
        issuerKeyPair: KeyPair,
        keyPair: KeyPair = generateRsaKeyPair(),
        dnsSans: List<String> = emptyList(),
        ipSans: List<String> = emptyList(),
        notBefore: Date = Date(System.currentTimeMillis() - 86_400_000L),
        notAfter: Date = Date(System.currentTimeMillis() + 90L * 86_400_000L),
        ocspUrls: List<String> = emptyList(),
        caIssuersUrls: List<String> = emptyList(),
        crlUrls: List<String> = emptyList(),
        selfSigned: Boolean = false
    ): Pair<X509Certificate, KeyPair> {
        val subject = X500Name("CN=$cn, O=CRT HBA Test")
        val issuer = if (selfSigned) subject else JcaX509CertificateHolder(issuerCert).subject
        val signingKey = if (selfSigned) keyPair.private else issuerKeyPair.private

        val builder: X509v3CertificateBuilder = JcaX509v3CertificateBuilder(
            issuer,
            nextSerial(),
            notBefore,
            notAfter,
            subject,
            keyPair.public
        )
        builder.addExtension(Extension.basicConstraints, true, BasicConstraints(false))
        builder.addExtension(
            Extension.keyUsage,
            true,
            KeyUsage(KeyUsage.digitalSignature or KeyUsage.keyEncipherment)
        )
        builder.addExtension(
            Extension.extendedKeyUsage,
            false,
            ExtendedKeyUsage(KeyPurposeId.id_kp_serverAuth)
        )

        if (dnsSans.isNotEmpty() || ipSans.isNotEmpty()) {
            val gnList = mutableListOf<GeneralName>()
            dnsSans.forEach { gnList.add(GeneralName(GeneralName.dNSName, it)) }
            ipSans.forEach { ip ->
                val bytes = InetAddress.getByName(ip).address
                gnList.add(GeneralName(GeneralName.iPAddress, DEROctetString(bytes)))
            }
            builder.addExtension(
                Extension.subjectAlternativeName,
                false,
                GeneralNames(gnList.toTypedArray())
            )
        }

        if (ocspUrls.isNotEmpty() || caIssuersUrls.isNotEmpty()) {
            val vec = ASN1EncodableVector()
            ocspUrls.forEach { url ->
                vec.add(
                    AccessDescription(
                        AccessDescription.id_ad_ocsp,
                        GeneralName(GeneralName.uniformResourceIdentifier, DERIA5String(url))
                    )
                )
            }
            caIssuersUrls.forEach { url ->
                vec.add(
                    AccessDescription(
                        AccessDescription.id_ad_caIssuers,
                        GeneralName(GeneralName.uniformResourceIdentifier, DERIA5String(url))
                    )
                )
            }
            builder.addExtension(
                Extension.authorityInfoAccess,
                false,
                AuthorityInformationAccess.getInstance(DERSequence(vec))
            )
        }

        if (crlUrls.isNotEmpty()) {
            val dps = crlUrls.map { url ->
                val gn = GeneralNames(GeneralName(GeneralName.uniformResourceIdentifier, DERIA5String(url)))
                DistributionPoint(DistributionPointName(gn), null, null)
            }.toTypedArray()
            builder.addExtension(Extension.cRLDistributionPoints, false, CRLDistPoint(dps))
        }

        val signer = JcaContentSignerBuilder("SHA256withRSA").setProvider(bcProvider).build(signingKey)
        val cert = JcaX509CertificateConverter().setProvider(bcProvider).getCertificate(builder.build(signer))
        return cert to keyPair
    }

    fun createOcspResponderCert(
        issuerCert: X509Certificate,
        issuerKeyPair: KeyPair,
        responderKeyPair: KeyPair = generateRsaKeyPair(),
        includeOcspSigningEku: Boolean = true
    ): Pair<X509Certificate, KeyPair> {
        val subject = X500Name("CN=Test OCSP Responder, O=CRT HBA Test")
        val issuer = JcaX509CertificateHolder(issuerCert).subject
        val builder = JcaX509v3CertificateBuilder(
            issuer,
            nextSerial(),
            Date(System.currentTimeMillis() - 86_400_000L),
            Date(System.currentTimeMillis() + 30L * 86_400_000L),
            subject,
            responderKeyPair.public
        )
        builder.addExtension(Extension.basicConstraints, true, BasicConstraints(false))
        if (includeOcspSigningEku) {
            builder.addExtension(
                Extension.extendedKeyUsage,
                false,
                ExtendedKeyUsage(KeyPurposeId.id_kp_OCSPSigning)
            )
        }
        val signer = JcaContentSignerBuilder("SHA256withRSA").setProvider(bcProvider).build(issuerKeyPair.private)
        val cert = JcaX509CertificateConverter().setProvider(bcProvider).getCertificate(builder.build(signer))
        return cert to responderKeyPair
    }

    fun buildSignedOcspResponse(
        targetCert: X509Certificate,
        issuerCert: X509Certificate,
        signerCert: X509Certificate,
        signerKeyPair: KeyPair,
        certStatus: CertificateStatus?,
        thisUpdate: Date = Date(System.currentTimeMillis() - 60_000L),
        nextUpdate: Date? = Date(System.currentTimeMillis() + 3_600_000L),
        includeSignerCertInResponse: Boolean = true
    ): ByteArray {
        val digestCalc = JcaDigestCalculatorProviderBuilder().build().get(CertificateID.HASH_SHA1)
        val issuerHolder = JcaX509CertificateHolder(issuerCert)
        val certId = CertificateID(digestCalc, issuerHolder, targetCert.serialNumber)

        val signerHolder = JcaX509CertificateHolder(signerCert)
        val respId = RespID(signerHolder.subjectPublicKeyInfo, digestCalc)
        val basicBuilder = BasicOCSPRespBuilder(respId)
        basicBuilder.addResponse(certId, certStatus, thisUpdate, nextUpdate, null)

        val signer = JcaContentSignerBuilder("SHA256withRSA").setProvider(bcProvider).build(signerKeyPair.private)
        val certs = if (includeSignerCertInResponse) arrayOf(signerHolder) else emptyArray()
        val basicResp = basicBuilder.build(signer, certs, Date())
        return OCSPRespBuilder().build(OCSPRespBuilder.SUCCESSFUL, basicResp).encoded
    }

    fun buildSignedCrl(
        issuerCert: X509Certificate,
        issuerKeyPair: KeyPair,
        thisUpdate: Date = Date(System.currentTimeMillis() - 60_000L),
        nextUpdate: Date = Date(System.currentTimeMillis() + 3_600_000L),
        revokedSerial: BigInteger? = null,
        revocationReason: Int = CRLReason.keyCompromise
    ): Pair<X509CRL, ByteArray> {
        val issuerName = JcaX509CertificateHolder(issuerCert).subject
        val builder = X509v2CRLBuilder(issuerName, thisUpdate)
        builder.setNextUpdate(nextUpdate)
        if (revokedSerial != null) {
            builder.addCRLEntry(revokedSerial, Date(System.currentTimeMillis() - 30_000L), revocationReason)
        }
        val signer = JcaContentSignerBuilder("SHA256withRSA").setProvider(bcProvider).build(issuerKeyPair.private)
        val holder = builder.build(signer)
        val crl = JcaX509CRLConverter().setProvider(bcProvider).getCRL(holder)
        return crl to holder.encoded
    }

    fun createTrustManagerForRoots(vararg roots: X509Certificate): X509TrustManager {
        val ks = KeyStore.getInstance(KeyStore.getDefaultType())
        ks.load(null, null)
        roots.forEachIndexed { idx, cert ->
            ks.setCertificateEntry("root_$idx", cert)
        }
        val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        tmf.init(ks)
        return tmf.trustManagers.filterIsInstance<X509TrustManager>().first()
    }

    fun revokedStatus(
        revocationTime: Date = Date(System.currentTimeMillis() - 120_000L),
        reason: Int = CRLReason.superseded
    ): CertificateStatus = RevokedStatus(revocationTime, reason)

    fun unknownStatus(): CertificateStatus = UnknownStatus()
}
