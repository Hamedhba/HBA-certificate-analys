package com.hba.crt.engine

import com.hba.crt.crypto.CertificateInspector
import com.hba.crt.crypto.CrlChecker
import com.hba.crt.crypto.HostnameVerifierEngine
import com.hba.crt.crypto.IssuerDiscovery
import com.hba.crt.crypto.OcspChecker
import com.hba.crt.crypto.TrustValidator
import com.hba.crt.model.AnalysisErrorType
import com.hba.crt.model.AnalysisProgress
import com.hba.crt.model.AnalysisResult
import com.hba.crt.model.CrlCheckOutcome
import com.hba.crt.model.CrlResult
import com.hba.crt.model.OcspCheckOutcome
import com.hba.crt.model.OcspResult
import com.hba.crt.model.ParseOutcome
import com.hba.crt.model.ProgressListener
import com.hba.crt.model.RevocationResult
import com.hba.crt.model.RevocationState
import com.hba.crt.network.EndpointParser
import com.hba.crt.network.HttpFetcher
import com.hba.crt.network.SafeHttpClient
import com.hba.crt.network.TlsChainCollector
import com.hba.crt.network.TlsCollectionOutcome
import com.hba.crt.report.ReportGenerator
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.security.cert.X509Certificate
import java.util.Date

fun interface NetworkConnectivityChecker {
    fun isNetworkAvailable(): Boolean
}

sealed interface AnalyzerOutcome {
    data class Success(val result: AnalysisResult) : AnalyzerOutcome
    data class Error(
        val errorType: AnalysisErrorType,
        val messageFa: String,
        val technicalDetail: String? = null
    ) : AnalyzerOutcome
}

/**
 * Main TLS/X.509 certificate analysis engine (reconstructed Analyzer).
 */
class Analyzer(
    private val connectivityChecker: NetworkConnectivityChecker = NetworkConnectivityChecker { true },
    private val tlsCollector: TlsChainCollector = TlsChainCollector(),
    private val trustValidator: TrustValidator = TrustValidator(),
    httpFetcher: HttpFetcher = SafeHttpClient(),
    private val nowProvider: () -> Date = { Date() }
) {

    private val issuerDiscovery = IssuerDiscovery(httpFetcher)
    private val ocspChecker = OcspChecker(httpFetcher, nowProvider)
    private val crlChecker = CrlChecker(httpFetcher, nowProvider)

    companion object {
        private const val TOTAL_STEPS = 6
    }

    suspend fun analyze(
        rawInput: String,
        progressListener: ProgressListener? = null
    ): AnalyzerOutcome {
        return try {
            currentCoroutineContext().ensureActive()
            progressListener?.onProgress(
                AnalysisProgress(1, TOTAL_STEPS, "در حال اعتبارسنجی نشانی ورودی...")
            )

            val endpoint = when (val parsed = EndpointParser.parse(rawInput)) {
                is ParseOutcome.Error -> {
                    return AnalyzerOutcome.Error(parsed.errorType, parsed.messageFa)
                }
                is ParseOutcome.Success -> parsed.endpoint
            }

            currentCoroutineContext().ensureActive()
            if (!connectivityChecker.isNetworkAvailable()) {
                return AnalyzerOutcome.Error(
                    errorType = AnalysisErrorType.NO_INTERNET,
                    messageFa = "اتصال اینترنت برقرار نیست؛ لطفاً شبکه خود را بررسی کنید."
                )
            }

            progressListener?.onProgress(
                AnalysisProgress(2, TOTAL_STEPS, "در حال برقراری اتصال TCP و TLS Handshake...")
            )
            val collected = when (val tlsOutcome = tlsCollector.collect(endpoint)) {
                is TlsCollectionOutcome.Failure -> {
                    return AnalyzerOutcome.Error(
                        errorType = tlsOutcome.errorType,
                        messageFa = tlsOutcome.messageFa,
                        technicalDetail = tlsOutcome.technicalDetail
                    )
                }
                is TlsCollectionOutcome.Success -> tlsOutcome.data
            }

            currentCoroutineContext().ensureActive()
            progressListener?.onProgress(
                AnalysisProgress(3, TOTAL_STEPS, "در حال استخراج جزئیات و پسوندهای X.509...")
            )
            val now = nowProvider()
            val chain = collected.certificateChain
            val certDetails = CertificateInspector.inspectChain(chain, now)
            val leafCert = chain.first()
            val sslCertificateInfo = CertificateInspector.extractSslCertificateInfo(leafCert, now)

            currentCoroutineContext().ensureActive()
            progressListener?.onProgress(
                AnalysisProgress(4, TOTAL_STEPS, "در حال بررسی تطابق نام میزبان و زنجیره اعتماد سیستم...")
            )
            val hostnameResult = HostnameVerifierEngine.verify(endpoint, leafCert)
            val trustResult = trustValidator.validate(chain, endpoint.asciiHost)

            currentCoroutineContext().ensureActive()
            progressListener?.onProgress(
                AnalysisProgress(5, TOTAL_STEPS, "در حال کشف صادرکننده و بررسی ابطال OCSP / CRL...")
            )
            val revocationResult = evaluateRevocation(chain)

            currentCoroutineContext().ensureActive()
            progressListener?.onProgress(
                AnalysisProgress(6, TOTAL_STEPS, "در حال تولید گزارش امنیتی...")
            )

            val built = ReportGenerator.build(
                endpoint = endpoint,
                analyzedAtMillis = now.time,
                resolvedIpAddress = collected.resolvedIpAddress,
                tlsProtocol = collected.tlsProtocol,
                cipherSuite = collected.cipherSuite,
                chainCollected = true,
                certificates = certDetails,
                sslCertificateInfo = sslCertificateInfo,
                hostnameVerification = hostnameResult,
                trustValidation = trustResult,
                revocation = revocationResult
            )

            AnalyzerOutcome.Success(
                AnalysisResult(
                    endpoint = endpoint,
                    analyzedAtMillis = now.time,
                    resolvedIpAddress = collected.resolvedIpAddress,
                    tlsProtocol = collected.tlsProtocol,
                    cipherSuite = collected.cipherSuite,
                    chainCollected = true,
                    certificates = certDetails,
                    sslCertificateInfo = sslCertificateInfo,
                    hostnameVerification = hostnameResult,
                    trustValidation = trustResult,
                    revocation = revocationResult,
                    verdict = built.verdict,
                    summaryHeadlineFa = built.summaryHeadlineFa,
                    summaryBulletsFa = built.summaryBulletsFa,
                    reportSections = built.sections,
                    plainTextReport = built.plainTextReport
                )
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            AnalyzerOutcome.Error(
                errorType = AnalysisErrorType.UNEXPECTED_ERROR,
                messageFa = "خطای غیرمنتظره هنگام تحلیل گواهی رخ داد.",
                technicalDetail = e.message
            )
        }
    }

    internal fun evaluateRevocation(chain: List<X509Certificate>): RevocationResult {
        val leafCert = chain.first()
        val isSingleSelfSignedRoot = chain.size == 1 &&
            leafCert.subjectX500Principal == leafCert.issuerX500Principal &&
            runCatching { leafCert.verify(leafCert.publicKey) }.isSuccess

        if (isSingleSelfSignedRoot) {
            val note = "این گواهی ریشه/خودامضا است؛ برای گواهی‌های ریشه بررسی آنلاین OCSP/CRL انجام نمی‌شود و اعتبار آن به مخزن اعتماد دستگاه وابسته است."
            return RevocationResult(
                overallState = RevocationState.UNKNOWN,
                summaryFa = note,
                ocsp = OcspResult(
                    outcome = OcspCheckOutcome.NO_ENDPOINT,
                    state = RevocationState.UNKNOWN,
                    detailFa = note
                ),
                crl = CrlResult(
                    outcome = CrlCheckOutcome.UNKNOWN,
                    state = RevocationState.UNKNOWN,
                    detailFa = note
                ),
                isRootOrSelfSigned = true
            )
        }

        val discoveredIssuer = issuerDiscovery.findIssuer(
            targetCert = leafCert,
            chain = chain,
            systemTrustManager = trustValidator.getSystemTrustManager()
        )
        val issuerCert = discoveredIssuer?.certificate

        val ocspResult = ocspChecker.check(leafCert, issuerCert)
        val crlResult = crlChecker.check(leafCert, issuerCert)

        val overallState = when {
            ocspResult.state == RevocationState.REVOKED ||
                crlResult.state == RevocationState.REVOKED -> RevocationState.REVOKED
            ocspResult.state == RevocationState.GOOD ||
                crlResult.state == RevocationState.GOOD -> RevocationState.GOOD
            else -> RevocationState.UNKNOWN
        }

        val summaryFa = when (overallState) {
            RevocationState.REVOKED ->
                "گواهی باطل شده است (REVOKED) و دیگر معتبر نیست."
            RevocationState.GOOD -> when {
                ocspResult.state == RevocationState.GOOD && crlResult.state == RevocationState.GOOD ->
                    "عدم ابطال گواهی توسط هر دو بررسی معتبر OCSP و CRL تأیید شد (GOOD)."
                ocspResult.state == RevocationState.GOOD ->
                    "طبق پاسخ امضاشده و معتبر OCSP، گواهی باطل نشده است (GOOD)."
                else ->
                    "طبق بررسی CRL امضاشده و معتبر، شماره سریال گواهی در فهرست ابطال وجود ندارد (GOOD)."
            }
            RevocationState.UNKNOWN ->
                "وضعیت ابطال گواهی نامشخص است (UNKNOWN). نبود پاسخ معتبر OCSP/CRL به معنای امن بودن گواهی نیست."
        }

        return RevocationResult(
            overallState = overallState,
            summaryFa = summaryFa,
            ocsp = ocspResult,
            crl = crlResult,
            isRootOrSelfSigned = false,
            issuerDiscoverySource = discoveredIssuer?.sourceLabelFa
        )
    }
}
