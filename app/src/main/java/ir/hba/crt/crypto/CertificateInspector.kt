package ir.hba.crt.crypto

import ir.hba.crt.model.CertificateDetails
import org.bouncycastle.util.encoders.Base64 as BcBase64
import ir.hba.crt.model.CertificateRole
import ir.hba.crt.model.ExtensionInfo
import ir.hba.crt.model.SanEntry
import ir.hba.crt.model.SanType
import org.bouncycastle.asn1.ASN1ObjectIdentifier
import org.bouncycastle.asn1.x509.AccessDescription
import org.bouncycastle.asn1.x509.AuthorityInformationAccess
import org.bouncycastle.asn1.x509.CRLDistPoint
import org.bouncycastle.asn1.x509.Extension
import org.bouncycastle.asn1.x509.GeneralName
import org.bouncycastle.cert.jcajce.JcaX509CertificateHolder
import org.bouncycastle.openssl.jcajce.JcaPEMWriter
import java.io.StringWriter
import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.security.interfaces.DSAPublicKey
import java.security.interfaces.ECPublicKey
import java.security.interfaces.RSAPublicKey
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.floor

/**
 * Extracts comprehensive X.509 metadata, fingerprints, extensions, and PEM encoding.
 */
object CertificateInspector {

    private const val MS_PER_DAY = 86_400_000.0

    fun inspectChain(
        chain: List<X509Certificate>,
        now: Date = Date()
    ): List<CertificateDetails> {
        return chain.mapIndexed { index, cert ->
            val role = determineRole(index, chain.size, cert)
            inspectSingle(index, role, cert, now)
        }
    }

    fun determineRole(index: Int, totalLength: Int, cert: X509Certificate): CertificateRole {
        val isSelfSigned = cert.subjectX500Principal == cert.issuerX500Principal &&
            runCatching { cert.verify(cert.publicKey) }.isSuccess
        if (index == 0) {
            return if (totalLength == 1 && isSelfSigned) {
                CertificateRole.SELF_SIGNED
            } else {
                CertificateRole.SERVER
            }
        }
        if (index == totalLength - 1 && isSelfSigned) {
            return CertificateRole.ROOT
        }
        if (cert.basicConstraints >= 0) {
            return CertificateRole.INTERMEDIATE
        }
        return CertificateRole.UNKNOWN
    }

    fun inspectSingle(
        index: Int,
        role: CertificateRole,
        cert: X509Certificate,
        now: Date = Date()
    ): CertificateDetails {
        val notBefore = cert.notBefore
        val notAfter = cert.notAfter
        val isExpired = now.after(notAfter)
        val isNotYetValid = now.before(notBefore)
        val isValid = !isExpired && !isNotYetValid
        val daysRemaining = floor((notAfter.time - now.time) / MS_PER_DAY).toLong()

        val encoded = cert.encoded
        val sha256 = fingerprint(encoded, "SHA-256")
        val sha1 = fingerprint(encoded, "SHA-1")

        val serialHex = cert.serialNumber.toByteArray()
            .joinToString("") { "%02X".format(it) }
            .trimStart('0')
            .ifEmpty { "0" }
            .let { if (it.length % 2 == 1) "0$it" else it }

        val keySize = extractKeySize(cert)
        val sans = extractSans(cert)
        val basicConstraintsText = formatBasicConstraints(cert)
        val keyUsages = extractKeyUsage(cert)
        val eku = extractExtendedKeyUsage(cert)
        val (ocspUrls, caIssuersUrls) = extractAiaUrls(cert)
        val crlUrls = extractCrlDistributionPoints(cert)
        val criticalOids = cert.criticalExtensionOIDs?.sorted().orEmpty()
        val nonCriticalOids = cert.nonCriticalExtensionOIDs?.sorted().orEmpty()
        val extensions = extractExtensionsInfo(cert, criticalOids, nonCriticalOids)
        val pem = toPem(cert)

        return CertificateDetails(
            index = index,
            role = role,
            subject = cert.subjectX500Principal.name,
            issuer = cert.issuerX500Principal.name,
            notBeforeMillis = notBefore.time,
            notAfterMillis = notAfter.time,
            notBeforeFormatted = formatUtc(notBefore),
            notAfterFormatted = formatUtc(notAfter),
            daysRemaining = daysRemaining,
            isCurrentlyValid = isValid,
            isExpired = isExpired,
            isNotYetValid = isNotYetValid,
            serialNumberHex = serialHex,
            version = cert.version,
            signatureAlgorithm = cert.sigAlgName ?: "Unknown",
            signatureAlgorithmOid = cert.sigAlgOID ?: "Unknown",
            publicKeyAlgorithm = cert.publicKey?.algorithm ?: "Unknown",
            keySizeBits = keySize,
            sha256Fingerprint = sha256,
            sha1Fingerprint = sha1,
            subjectAlternativeNames = sans,
            basicConstraints = basicConstraintsText,
            keyUsage = keyUsages,
            extendedKeyUsage = eku,
            ocspUrls = ocspUrls,
            caIssuersUrls = caIssuersUrls,
            crlDistributionPoints = crlUrls,
            criticalExtensionOids = criticalOids,
            nonCriticalExtensionOids = nonCriticalOids,
            extensions = extensions,
            pem = pem
        )
    }

    fun formatUtc(date: Date): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss 'UTC'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(date)
    }

    fun fingerprint(bytes: ByteArray, algorithm: String): String {
        val digest = MessageDigest.getInstance(algorithm).digest(bytes)
        return digest.joinToString(":") { "%02X".format(it) }
    }

    private fun extractKeySize(cert: X509Certificate): Int? {
        return when (val key = cert.publicKey) {
            is RSAPublicKey -> key.modulus.bitLength()
            is ECPublicKey -> key.params?.order?.bitLength()
                ?: key.params?.curve?.field?.fieldSize
            is DSAPublicKey -> key.params?.p?.bitLength()
            else -> {
                val algo = key?.algorithm?.uppercase(Locale.ROOT).orEmpty()
                when {
                    algo.contains("ED25519") || algo == "EDDSA" -> {
                        val enc = key.encoded
                        if (enc != null && enc.size <= 48) 256 else null
                    }
                    else -> null
                }
            }
        }
    }

    private fun extractSans(cert: X509Certificate): List<SanEntry> {
        val result = mutableListOf<SanEntry>()
        val sans = runCatching { cert.subjectAlternativeNames }.getOrNull() ?: return emptyList()
        for (item in sans) {
            if (item.size < 2) continue
            val tag = (item[0] as? Number)?.toInt() ?: continue
            val rawVal = item[1]
            val valueStr = when (rawVal) {
                is String -> rawVal
                is ByteArray -> rawVal.joinToString("") { "%02X".format(it) }
                else -> rawVal?.toString()
            } ?: continue
            val type = when (tag) {
                1 -> SanType.EMAIL
                2 -> SanType.DNS
                6 -> SanType.URI
                7 -> SanType.IP
                else -> SanType.OTHER
            }
            result.add(SanEntry(type, valueStr))
        }
        return result
    }

    private fun formatBasicConstraints(cert: X509Certificate): String {
        val bc = cert.basicConstraints
        return when {
            bc < 0 -> "CA: FALSE (End-Entity)"
            bc == Int.MAX_VALUE -> "CA: TRUE (PathLen: نامحدود)"
            else -> "CA: TRUE (PathLen: $bc)"
        }
    }

    private fun extractKeyUsage(cert: X509Certificate): List<String> {
        val ku = cert.keyUsage ?: return emptyList()
        val names = listOf(
            "digitalSignature",
            "nonRepudiation",
            "keyEncipherment",
            "dataEncipherment",
            "keyAgreement",
            "keyCertSign",
            "cRLSign",
            "encipherOnly",
            "decipherOnly"
        )
        val result = mutableListOf<String>()
        for (i in names.indices) {
            if (i < ku.size && ku[i]) {
                result.add(names[i])
            }
        }
        return result
    }

    private fun extractExtendedKeyUsage(cert: X509Certificate): List<String> {
        val oids = runCatching { cert.extendedKeyUsage }.getOrNull() ?: return emptyList()
        return oids.map { oid ->
            val label = when (oid) {
                "1.3.6.1.5.5.7.3.1" -> "serverAuth"
                "1.3.6.1.5.5.7.3.2" -> "clientAuth"
                "1.3.6.1.5.5.7.3.3" -> "codeSigning"
                "1.3.6.1.5.5.7.3.4" -> "emailProtection"
                "1.3.6.1.5.5.7.3.8" -> "timeStamping"
                "1.3.6.1.5.5.7.3.9" -> "OCSPSigning"
                else -> "OID"
            }
            "$label ($oid)"
        }
    }

    fun extractAiaUrls(cert: X509Certificate): Pair<List<String>, List<String>> {
        val ocsp = mutableListOf<String>()
        val caIssuers = mutableListOf<String>()
        try {
            val holder = JcaX509CertificateHolder(cert)
            val ext = holder.getExtension(Extension.authorityInfoAccess) ?: return emptyList<String>() to emptyList()
            val aia = AuthorityInformationAccess.getInstance(ext.parsedValue)
            for (desc in aia.accessDescriptions) {
                val loc = desc.accessLocation
                if (loc.tagNo == GeneralName.uniformResourceIdentifier) {
                    val uri = loc.name.toString().trim()
                    if (uri.isNotEmpty()) {
                        when (desc.accessMethod) {
                            AccessDescription.id_ad_ocsp -> ocsp.add(uri)
                            AccessDescription.id_ad_caIssuers -> caIssuers.add(uri)
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }
        return ocsp.distinct() to caIssuers.distinct()
    }

    fun extractCrlDistributionPoints(cert: X509Certificate): List<String> {
        val urls = mutableListOf<String>()
        try {
            val holder = JcaX509CertificateHolder(cert)
            val ext = holder.getExtension(Extension.cRLDistributionPoints) ?: return emptyList()
            val crlDp = CRLDistPoint.getInstance(ext.parsedValue)
            for (dp in crlDp.distributionPoints) {
                val dpName = dp.distributionPoint ?: continue
                if (dpName.type == 0) {
                    val names = org.bouncycastle.asn1.x509.GeneralNames.getInstance(dpName.name)
                    for (gn in names.names) {
                        if (gn.tagNo == GeneralName.uniformResourceIdentifier) {
                            val uri = gn.name.toString().trim()
                            if (uri.isNotEmpty()) {
                                urls.add(uri)
                            }
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }
        return urls.distinct()
    }

    private fun extractExtensionsInfo(
        cert: X509Certificate,
        criticalOids: List<String>,
        nonCriticalOids: List<String>
    ): List<ExtensionInfo> {
        val all = criticalOids.map { it to true } + nonCriticalOids.map { it to false }
        return all.map { (oid, isCritical) ->
            val raw = runCatching { cert.getExtensionValue(oid) }.getOrNull()
            val base64 = if (raw != null) {
                BcBase64.toBase64String(raw)
            } else {
                ""
            }
            ExtensionInfo(
                oid = oid,
                name = friendlyExtensionName(oid),
                isCritical = isCritical,
                derBase64 = base64
            )
        }
    }

    fun friendlyExtensionName(oid: String): String {
        return when (oid) {
            Extension.subjectKeyIdentifier.id -> "Subject Key Identifier"
            Extension.keyUsage.id -> "Key Usage"
            Extension.subjectAlternativeName.id -> "Subject Alternative Name"
            Extension.basicConstraints.id -> "Basic Constraints"
            Extension.cRLDistributionPoints.id -> "CRL Distribution Points"
            Extension.certificatePolicies.id -> "Certificate Policies"
            Extension.authorityKeyIdentifier.id -> "Authority Key Identifier"
            Extension.extendedKeyUsage.id -> "Extended Key Usage"
            Extension.authorityInfoAccess.id -> "Authority Information Access"
            "1.3.6.1.4.1.11129.2.4.2" -> "SCT List (Certificate Transparency)"
            "1.3.6.1.5.5.7.1.24" -> "TLS Feature (OCSP Must-Staple)"
            Extension.nameConstraints.id -> "Name Constraints"
            else -> ASN1ObjectIdentifier(oid).id
        }
    }

    fun toPem(cert: X509Certificate): String {
        return try {
            val writer = StringWriter()
            JcaPEMWriter(writer).use { pemWriter ->
                pemWriter.writeObject(cert)
            }
            writer.toString().trim()
        } catch (_: Exception) {
            val b64 = BcBase64.toBase64String(cert.encoded)
                .chunked(64)
                .joinToString("\n")
            "-----BEGIN CERTIFICATE-----\n$b64\n-----END CERTIFICATE-----"
        }
    }
}
