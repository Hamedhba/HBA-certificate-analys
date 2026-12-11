package com.hba.crt.network

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.Locale

data class HttpResponseData(
    val statusCode: Int,
    val body: ByteArray,
    val finalUrl: String,
    val contentType: String?
)

sealed interface HttpFetchOutcome {
    data class Success(val response: HttpResponseData) : HttpFetchOutcome
    data class Failure(
        val messageFa: String,
        val technicalDetail: String? = null
    ) : HttpFetchOutcome
}

interface HttpFetcher {
    fun get(url: String, maxBytes: Int, accept: String? = null): HttpFetchOutcome
    fun post(url: String, body: ByteArray, contentType: String, accept: String, maxBytes: Int): HttpFetchOutcome
}

/**
 * Safe HTTP/HTTPS retrieval helper for OCSP, CRL, and AIA issuer downloads.
 *
 * Defaults aligned with CRT HBA specification:
 * - Connect/read timeouts: 5,000 ms
 * - Overall request deadline: 20,000 ms
 * - Maximum redirects: 4 (HTTP/HTTPS only, loop-checked)
 * - Bounded response body reads (OCSP ~2 MB, CRL ~50 MB, AIA ~1 MB)
 * - User-Agent: CRT-HBA/1.0
 */
class SafeHttpClient(
    private val connectTimeoutMs: Int = 5_000,
    private val readTimeoutMs: Int = 5_000,
    private val overallDeadlineMs: Long = 20_000L,
    private val maxRedirects: Int = 4,
    private val userAgent: String = "CRT-HBA/1.0"
) : HttpFetcher {

    companion object {
        const val MAX_OCSP_BYTES = 2 * 1024 * 1024
        const val MAX_CRL_BYTES = 50 * 1024 * 1024
        const val MAX_AIA_BYTES = 1 * 1024 * 1024
    }

    override fun get(url: String, maxBytes: Int, accept: String?): HttpFetchOutcome {
        return execute(
            initialUrl = url,
            initialMethod = "GET",
            body = null,
            contentType = null,
            accept = accept,
            maxBytes = maxBytes
        )
    }

    override fun post(
        url: String,
        body: ByteArray,
        contentType: String,
        accept: String,
        maxBytes: Int
    ): HttpFetchOutcome {
        return execute(
            initialUrl = url,
            initialMethod = "POST",
            body = body,
            contentType = contentType,
            accept = accept,
            maxBytes = maxBytes
        )
    }

    private fun execute(
        initialUrl: String,
        initialMethod: String,
        body: ByteArray?,
        contentType: String?,
        accept: String?,
        maxBytes: Int
    ): HttpFetchOutcome {
        val deadlineAt = System.currentTimeMillis() + overallDeadlineMs
        var currentUrl = initialUrl.trim()
        var method = initialMethod
        var requestBody = body
        val visitedUrls = LinkedHashSet<String>()

        for (hop in 0..maxRedirects) {
            val parsedUri = try {
                URI(currentUrl)
            } catch (e: Exception) {
                return HttpFetchOutcome.Failure("نشانی HTTP نامعتبر است.", e.message)
            }

            val scheme = parsedUri.scheme?.lowercase(Locale.ROOT)
            if (scheme != "http" && scheme != "https") {
                return HttpFetchOutcome.Failure(
                    "طرح غیرمجاز «${scheme ?: "نامشخص"}» مسدود شد؛ فقط HTTP/HTTPS مجاز است."
                )
            }

            if (!parsedUri.rawUserInfo.isNullOrEmpty()) {
                return HttpFetchOutcome.Failure("اطلاعات کاربری در نشانی ریدایرکت مجاز نیست.")
            }

            if (!visitedUrls.add(currentUrl)) {
                return HttpFetchOutcome.Failure("حلقه ریدایرکت (Redirect Loop) شناسایی و متوقف شد.")
            }

            val remainingMs = deadlineAt - System.currentTimeMillis()
            if (remainingMs <= 0) {
                return HttpFetchOutcome.Failure("مهلت کلی درخواست HTTP به پایان رسید (بیش از ۲۰ ثانیه).")
            }

            val connConnectTimeout = minOf(connectTimeoutMs.toLong(), remainingMs).toInt().coerceAtLeast(1)
            val connReadTimeout = minOf(readTimeoutMs.toLong(), remainingMs).toInt().coerceAtLeast(1)

            var conn: HttpURLConnection? = null
            try {
                val urlObj = URL(currentUrl)
                conn = (urlObj.openConnection() as? HttpURLConnection)
                    ?: return HttpFetchOutcome.Failure("امکان ایجاد اتصال HTTP وجود نداشت.")

                conn.instanceFollowRedirects = false
                conn.useCaches = false
                conn.connectTimeout = connConnectTimeout
                conn.readTimeout = connReadTimeout
                conn.requestMethod = method
                conn.setRequestProperty("User-Agent", userAgent)
                if (!accept.isNullOrBlank()) {
                    conn.setRequestProperty("Accept", accept)
                }

                if (method == "POST" && requestBody != null) {
                    if (requestBody.size > MAX_OCSP_BYTES) {
                        return HttpFetchOutcome.Failure("حجم بدنه درخواست بیش از حد مجاز است.")
                    }
                    conn.doOutput = true
                    if (!contentType.isNullOrBlank()) {
                        conn.setRequestProperty("Content-Type", contentType)
                    }
                    conn.setFixedLengthStreamingMode(requestBody.size)
                    conn.outputStream.use { out ->
                        out.write(requestBody)
                        out.flush()
                    }
                }

                val statusCode = conn.responseCode

                if (statusCode in listOf(301, 302, 303, 307, 308)) {
                    val location = conn.getHeaderField("Location")?.trim()
                    if (location.isNullOrEmpty()) {
                        return HttpFetchOutcome.Failure("پاسخ ریدایرکت HTTP بدون هدر Location دریافت شد.")
                    }
                    if (hop >= maxRedirects) {
                        return HttpFetchOutcome.Failure("تعداد ریدایرکت‌ها از حد مجاز ($maxRedirects) بیشتر شد.")
                    }
                    val resolved = try {
                        URL(urlObj, location).toExternalForm()
                    } catch (e: Exception) {
                        return HttpFetchOutcome.Failure("نشانی مقصد ریدایرکت نامعتبر است.", e.message)
                    }
                    // Preserve POST body only on 307/308 per RFC 9110
                    if (statusCode != 307 && statusCode != 308) {
                        method = "GET"
                        requestBody = null
                    }
                    currentUrl = resolved
                    continue
                }

                if (statusCode !in 200..299) {
                    return HttpFetchOutcome.Failure(
                        messageFa = "سرور پاسخ HTTP ناموفق برگرداند (کد $statusCode).",
                        technicalDetail = "HTTP $statusCode from $currentUrl"
                    )
                }

                val declaredLength = conn.contentLengthLong
                if (declaredLength > maxBytes) {
                    return HttpFetchOutcome.Failure("حجم پاسخ دریافتی ($declaredLength بایت) از سقف مجاز بیشتر است.")
                }

                val bytes = conn.inputStream.use { input ->
                    readBounded(input, maxBytes, deadlineAt)
                }

                return HttpFetchOutcome.Success(
                    HttpResponseData(
                        statusCode = statusCode,
                        body = bytes,
                        finalUrl = currentUrl,
                        contentType = conn.contentType
                    )
                )
            } catch (e: ResponseTooLargeException) {
                return HttpFetchOutcome.Failure("حجم پاسخ دریافتی از سقف مجاز ($maxBytes بایت) فراتر رفت.", e.message)
            } catch (e: DeadlineExceededException) {
                return HttpFetchOutcome.Failure("مهلت کلی دریافت داده به پایان رسید.", e.message)
            } catch (e: IOException) {
                return HttpFetchOutcome.Failure(
                    messageFa = "خطا در ارتباط HTTP با سرور: ${e.localizedMessage ?: "اتصال برقرار نشد"}",
                    technicalDetail = e.message
                )
            } catch (e: Exception) {
                return HttpFetchOutcome.Failure(
                    messageFa = "خطای غیرمنتظره هنگام بازیابی HTTP.",
                    technicalDetail = e.message
                )
            } finally {
                conn?.disconnect()
            }
        }

        return HttpFetchOutcome.Failure("تعداد ریدایرکت‌ها از حد مجاز ($maxRedirects) بیشتر شد.")
    }

    private fun readBounded(
        input: java.io.InputStream,
        maxBytes: Int,
        deadlineAt: Long
    ): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            if (System.currentTimeMillis() > deadlineAt) {
                throw DeadlineExceededException("Overall HTTP deadline exceeded")
            }
            val read = input.read(buffer)
            if (read == -1) break
            total += read
            if (total > maxBytes) {
                throw ResponseTooLargeException("Exceeded $maxBytes bytes")
            }
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private class ResponseTooLargeException(message: String) : IOException(message)
    private class DeadlineExceededException(message: String) : IOException(message)
}
