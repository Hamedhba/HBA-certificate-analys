package com.hba.crt.network

import com.hba.crt.model.AnalysisErrorType
import com.hba.crt.model.ParsedEndpoint
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.cert.X509Certificate
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

data class TlsCollectionSuccess(
    val resolvedIpAddress: String?,
    val tlsProtocol: String,
    val cipherSuite: String,
    val certificateChain: List<X509Certificate>
)

sealed interface TlsCollectionOutcome {
    data class Success(val data: TlsCollectionSuccess) : TlsCollectionOutcome
    data class Failure(
        val errorType: AnalysisErrorType,
        val messageFa: String,
        val technicalDetail: String? = null
    ) : TlsCollectionOutcome
}

/**
 * Establishes a direct TCP+TLS connection solely for diagnostic certificate chain collection.
 *
 * Security note:
 * The ephemeral diagnostic TrustManager used inside this method NEVER grants trust and is
 * NEVER registered globally. Trust validation is performed separately against the Android
 * system trust store via TrustValidator.
 */
class TlsChainCollector(
    private val connectTimeoutMs: Int = 10_000,
    private val handshakeTimeoutMs: Int = 10_000
) {

    fun collect(endpoint: ParsedEndpoint): TlsCollectionOutcome {
        val addresses = try {
            InetAddress.getAllByName(endpoint.asciiHost)
        } catch (e: UnknownHostException) {
            return TlsCollectionOutcome.Failure(
                errorType = AnalysisErrorType.DNS_FAILURE,
                messageFa = "خطا در ترجمه نام دامنه (DNS): نشانی IP برای «${endpoint.normalizedHost}» یافت نشد.",
                technicalDetail = e.message
            )
        } catch (e: Exception) {
            return TlsCollectionOutcome.Failure(
                errorType = AnalysisErrorType.DNS_FAILURE,
                messageFa = "خطا در بررسی DNS برای «${endpoint.normalizedHost}».",
                technicalDetail = e.message
            )
        }

        if (addresses.isEmpty()) {
            return TlsCollectionOutcome.Failure(
                errorType = AnalysisErrorType.DNS_FAILURE,
                messageFa = "پاسخ DNS برای «${endpoint.normalizedHost}» خالی بود."
            )
        }

        var lastFailure: TlsCollectionOutcome.Failure? = null

        for (addr in addresses) {
            val outcome = collectFromAddress(endpoint, addr)
            if (outcome is TlsCollectionOutcome.Success) {
                return outcome
            }
            if (outcome is TlsCollectionOutcome.Failure) {
                lastFailure = outcome
                // If TLS handshake itself failed after TCP connected, no need to retry unless multi-IP timeout
                if (outcome.errorType == AnalysisErrorType.TLS_HANDSHAKE_FAILED ||
                    outcome.errorType == AnalysisErrorType.MISSING_CHAIN
                ) {
                    return outcome
                }
            }
        }

        return lastFailure ?: TlsCollectionOutcome.Failure(
            errorType = AnalysisErrorType.UNEXPECTED_ERROR,
            messageFa = "برقراری اتصال با سرور انجام نشد."
        )
    }

    private fun collectFromAddress(
        endpoint: ParsedEndpoint,
        address: InetAddress
    ): TlsCollectionOutcome {
        var rawSocket: Socket? = null
        var sslSocket: SSLSocket? = null
        val capturedChain = mutableListOf<X509Certificate>()

        return try {
            rawSocket = Socket()
            rawSocket.connect(InetSocketAddress(address, endpoint.port), connectTimeoutMs)
            rawSocket.soTimeout = handshakeTimeoutMs

            // Local, isolated SSLContext solely for capturing the peer's presented certificate chain.
            val collectorTrustManager = object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                    // Not used for client auth
                }

                override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                    if (chain != null) {
                        capturedChain.clear()
                        capturedChain.addAll(chain)
                    }
                }

                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            }

            val sslContext = SSLContext.getInstance("TLS")
            sslContext.init(null, arrayOf<TrustManager>(collectorTrustManager), null)
            val factory = sslContext.socketFactory

            sslSocket = factory.createSocket(
                rawSocket,
                endpoint.asciiHost,
                endpoint.port,
                true
            ) as SSLSocket

            sslSocket.soTimeout = handshakeTimeoutMs

            // Send SNI only for DNS hostnames per RFC 6066 (never for IP literals)
            if (!endpoint.isIpAddress) {
                val params = sslSocket.sslParameters
                params.serverNames = listOf(SNIHostName(endpoint.asciiHost))
                sslSocket.sslParameters = params
            }

            sslSocket.startHandshake()

            val session = sslSocket.session
            val protocol = session?.protocol?.takeIf { it.isNotBlank() && it != "NONE" } ?: "نامشخص"
            val cipher = session?.cipherSuite?.takeIf { it.isNotBlank() && it != "SSL_NULL_WITH_NULL_NULL" } ?: "نامشخص"

            val chainToUse: List<X509Certificate> = if (capturedChain.isNotEmpty()) {
                capturedChain.toList()
            } else {
                session?.peerCertificates?.filterIsInstance<X509Certificate>().orEmpty()
            }

            if (chainToUse.isEmpty()) {
                return TlsCollectionOutcome.Failure(
                    errorType = AnalysisErrorType.MISSING_CHAIN,
                    messageFa = "سرور هیچ زنجیره گواهی X.509 ارسال نکرد."
                )
            }

            TlsCollectionOutcome.Success(
                TlsCollectionSuccess(
                    resolvedIpAddress = address.hostAddress,
                    tlsProtocol = protocol,
                    cipherSuite = cipher,
                    certificateChain = chainToUse
                )
            )
        } catch (e: SocketTimeoutException) {
            TlsCollectionOutcome.Failure(
                errorType = AnalysisErrorType.TIMEOUT,
                messageFa = "زمان انتظار اتصال یا TLS Handshake به پایان رسید (بیش از ۱۰ ثانیه).",
                technicalDetail = e.message
            )
        } catch (e: SSLHandshakeException) {
            TlsCollectionOutcome.Failure(
                errorType = AnalysisErrorType.TLS_HANDSHAKE_FAILED,
                messageFa = "خطا در انجام TLS Handshake با سرور؛ ممکن است پورت TLS نباشد یا پروتکل سازگار نباشد.",
                technicalDetail = e.message
            )
        } catch (e: IOException) {
            TlsCollectionOutcome.Failure(
                errorType = AnalysisErrorType.TLS_HANDSHAKE_FAILED,
                messageFa = "خطای شبکه هنگام اتصال به ${endpoint.displayAuthority}: ${e.localizedMessage ?: "اتصال برقرار نشد"}",
                technicalDetail = e.message
            )
        } catch (e: Exception) {
            TlsCollectionOutcome.Failure(
                errorType = AnalysisErrorType.UNEXPECTED_ERROR,
                messageFa = "خطای غیرمنتظره هنگام جمع‌آوری گواهی رخ داد.",
                technicalDetail = e.message
            )
        } finally {
            try {
                sslSocket?.close()
            } catch (_: Exception) {
            }
            try {
                rawSocket?.close()
            } catch (_: Exception) {
            }
        }
    }
}
