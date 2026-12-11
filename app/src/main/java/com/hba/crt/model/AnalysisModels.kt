package com.hba.crt.model

enum class AnalysisErrorType {
    EMPTY_INPUT,
    INVALID_URL,
    UNSUPPORTED_SCHEME,
    EMBEDDED_CREDENTIALS,
    INVALID_PORT,
    MALFORMED_HOST,
    NO_INTERNET,
    DNS_FAILURE,
    TIMEOUT,
    TLS_HANDSHAKE_FAILED,
    MISSING_CHAIN,
    UNEXPECTED_ERROR
}

data class ParsedEndpoint(
    val originalInput: String,
    val normalizedHost: String,
    val asciiHost: String,
    val port: Int,
    val isIpAddress: Boolean,
    val isIpv6: Boolean
) {
    val displayAuthority: String
        get() = if (isIpv6) "[$normalizedHost]:$port" else "$normalizedHost:$port"
}

sealed interface ParseOutcome {
    data class Success(val endpoint: ParsedEndpoint) : ParseOutcome
    data class Error(
        val errorType: AnalysisErrorType,
        val messageFa: String
    ) : ParseOutcome
}

enum class CertificateRole {
    SERVER,
    INTERMEDIATE,
    ROOT,
    SELF_SIGNED,
    UNKNOWN
}

enum class SanType {
    DNS,
    IP,
    URI,
    EMAIL,
    OTHER
}

data class SanEntry(
    val type: SanType,
    val value: String
)

data class ExtensionInfo(
    val oid: String,
    val name: String,
    val isCritical: Boolean,
    val derBase64: String
)

data class CertificateDetails(
    val index: Int,
    val role: CertificateRole,
    val subject: String,
    val issuer: String,
    val notBeforeMillis: Long,
    val notAfterMillis: Long,
    val notBeforeFormatted: String,
    val notAfterFormatted: String,
    val daysRemaining: Long,
    val isCurrentlyValid: Boolean,
    val isExpired: Boolean,
    val isNotYetValid: Boolean,
    val serialNumberHex: String,
    val version: Int,
    val signatureAlgorithm: String,
    val signatureAlgorithmOid: String,
    val publicKeyAlgorithm: String,
    val keySizeBits: Int?,
    val sha256Fingerprint: String,
    val sha1Fingerprint: String,
    val subjectAlternativeNames: List<SanEntry>,
    val basicConstraints: String,
    val keyUsage: List<String>,
    val extendedKeyUsage: List<String>,
    val ocspUrls: List<String>,
    val caIssuersUrls: List<String>,
    val crlDistributionPoints: List<String>,
    val criticalExtensionOids: List<String>,
    val nonCriticalExtensionOids: List<String>,
    val extensions: List<ExtensionInfo>,
    val pem: String
)

enum class HostnameVerificationStatus {
    VERIFIED,
    REJECTED,
    UNAVAILABLE
}

data class HostnameVerificationResult(
    val status: HostnameVerificationStatus,
    val matchedBy: String? = null,
    val matchedPattern: String? = null,
    val explanationFa: String,
    val candidateDnsSans: List<String> = emptyList(),
    val candidateIpSans: List<String> = emptyList(),
    val commonName: String? = null
)

data class TrustValidationResult(
    val isTrustedBySystem: Boolean,
    val failureReasonFa: String? = null,
    val failureDetail: String? = null,
    val chainLength: Int,
    val chainOrderValid: Boolean,
    val chainOrderNoteFa: String,
    val rootCertificateSummary: String? = null,
    val missingIssuerSummaryFa: String? = null
)

enum class RevocationState {
    GOOD,
    REVOKED,
    UNKNOWN
}

enum class OcspCheckOutcome {
    GOOD,
    REVOKED,
    UNKNOWN,
    RESPONDER_UNAVAILABLE,
    RESPONSE_INVALID,
    NO_ENDPOINT
}

data class OcspResult(
    val outcome: OcspCheckOutcome,
    val state: RevocationState,
    val responderUrl: String? = null,
    val thisUpdateMillis: Long? = null,
    val nextUpdateMillis: Long? = null,
    val producedAtMillis: Long? = null,
    val revocationTimeMillis: Long? = null,
    val revocationReason: String? = null,
    val detailFa: String
)

enum class CrlCheckOutcome {
    GOOD,
    REVOKED,
    UNAVAILABLE,
    EXPIRED,
    SIGNATURE_INVALID,
    ISSUER_UNAVAILABLE,
    SCOPE_INVALID,
    UNKNOWN
}

data class CrlResult(
    val outcome: CrlCheckOutcome,
    val state: RevocationState,
    val distributionPointUrl: String? = null,
    val thisUpdateMillis: Long? = null,
    val nextUpdateMillis: Long? = null,
    val revocationDateMillis: Long? = null,
    val revocationReason: String? = null,
    val detailFa: String
)

data class RevocationResult(
    val overallState: RevocationState,
    val summaryFa: String,
    val ocsp: OcspResult,
    val crl: CrlResult,
    val isRootOrSelfSigned: Boolean = false,
    val issuerDiscoverySource: String? = null
)

enum class SecurityVerdict {
    VERIFIED,
    QUALIFIED_UNKNOWN_REVOCATION,
    FAILED,
    REVOKED
}

/**
 * Mirrors Analyzer$Mark tone metadata for structured highlighting.
 */
enum class MarkTone {
    VERIFIED,
    FAILED,
    REVOKED,
    UNKNOWN,
    INFO
}

data class ReportLine(
    val labelFa: String?,
    val value: String,
    val tone: MarkTone = MarkTone.INFO,
    val isLtrValue: Boolean = false,
    val isMonospace: Boolean = false
)

data class ReportSection(
    val id: String,
    val titleFa: String,
    val tone: MarkTone,
    val lines: List<ReportLine>
)

data class AnalysisProgress(
    val stepIndex: Int,
    val totalSteps: Int,
    val messageFa: String
)

fun interface ProgressListener {
    fun onProgress(progress: AnalysisProgress)
}

enum class ExpirationUrgency {
    NORMAL,
    APPROACHING_EXPIRATION,
    EXPIRED,
    NOT_YET_VALID
}

data class SslCertificateInfo(
    val issuerCaName: String,
    val issuerOrganization: String?,
    val issuerCommonName: String?,
    val purchaseProvider: String?,
    val purchaseProviderNoteFa: String,
    val policyCpsUrls: List<String>,
    val validFromMillis: Long,
    val validUntilMillis: Long,
    val validFromFormatted: String,
    val validUntilFormatted: String,
    val daysRemaining: Long,
    val expirationUrgency: ExpirationUrgency,
    val expirationStatusFa: String
)

data class AnalysisResult(
    val endpoint: ParsedEndpoint,
    val analyzedAtMillis: Long,
    val resolvedIpAddress: String?,
    val tlsProtocol: String,
    val cipherSuite: String,
    val chainCollected: Boolean,
    val certificates: List<CertificateDetails>,
    val sslCertificateInfo: SslCertificateInfo?,
    val hostnameVerification: HostnameVerificationResult,
    val trustValidation: TrustValidationResult,
    val revocation: RevocationResult,
    val verdict: SecurityVerdict,
    val summaryHeadlineFa: String,
    val summaryBulletsFa: List<String>,
    val reportSections: List<ReportSection>,
    val plainTextReport: String
)
