package com.hba.crt.updater

import android.content.Context
import android.os.StatFs
import com.hba.crt.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest

/**
 * Downloads verified HTTPS APK assets from GitHub Releases into cacheDir/updates/
 * with progress updates, redirect HTTPS enforcement, storage checks, and truncation checks.
 *
 * Included ONLY in GitHub-channel builds (`src/github`).
 */
class ApkDownloader(
    private val connectTimeoutMs: Int = 12_000,
    private val readTimeoutMs: Int = 25_000,
    private val maxRedirects: Int = 5,
    private val userAgent: String = "CRT-HBA/${BuildConfig.VERSION_NAME}",
    private val availableBytesProvider: (File) -> Long = { dir ->
        try {
            StatFs(dir.absolutePath).availableBytes
        } catch (_: Exception) {
            Long.MAX_VALUE
        }
    }
) {

    companion object {
        private const val SAFETY_MARGIN_BYTES = 10L * 1024L * 1024L
        private const val MIN_UNKNOWN_SIZE_BYTES = 15L * 1024L * 1024L
        private const val MAX_APK_BYTES = 250L * 1024L * 1024L
        private const val UPDATES_DIR_NAME = "updates"
        private const val PART_FILENAME = "crt-hba-update.apk.part"
        private const val FINAL_FILENAME = "crt-hba-update.apk"
    }

    suspend fun downloadApk(
        context: Context,
        release: GitHubReleaseInfo,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): ApkDownloadOutcome {
        val updatesDir = File(context.cacheDir, UPDATES_DIR_NAME)
        if (!updatesDir.exists() && !updatesDir.mkdirs()) {
            return ApkDownloadOutcome.Error("امکان آماده‌سازی پوشه موقت دانلود وجود ندارد.")
        }

        // Remove stale update artifacts before checking available space
        updatesDir.listFiles()?.forEach { file ->
            if (file.isFile && (file.name.endsWith(".apk") || file.name.endsWith(".part"))) {
                file.delete()
            }
        }

        val expectedSize = release.apkAsset.sizeBytes
        val requiredSpace = if (expectedSize > 0) {
            expectedSize + SAFETY_MARGIN_BYTES
        } else {
            MIN_UNKNOWN_SIZE_BYTES
        }
        val availableBytes = availableBytesProvider(updatesDir)
        if (availableBytes < requiredSpace) {
            return ApkDownloadOutcome.Error(
                message = "فضای ذخیره‌سازی کافی روی دستگاه وجود ندارد.",
                technicalDetail = "Available=$availableBytes bytes, required=$requiredSpace bytes"
            )
        }

        val partFile = File(updatesDir, PART_FILENAME)
        val finalFile = File(updatesDir, FINAL_FILENAME)

        return try {
            downloadViaHttps(
                initialUrl = release.apkAsset.browserDownloadUrl,
                expectedAssetSize = expectedSize,
                updatesDir = updatesDir,
                partFile = partFile,
                finalFile = finalFile,
                release = release,
                onProgress = onProgress
            )
        } catch (e: CancellationException) {
            partFile.delete()
            throw e
        } catch (e: InsufficientStorageException) {
            partFile.delete()
            ApkDownloadOutcome.Error(
                message = "فضای ذخیره‌سازی دستگاه هنگام دانلود پر شد.",
                technicalDetail = e.message
            )
        } catch (e: IOException) {
            partFile.delete()
            ApkDownloadOutcome.Error(
                message = "خطا در دانلود فایل به‌روزرسانی: ${e.localizedMessage ?: "اتصال قطع شد"}",
                technicalDetail = e.message
            )
        } catch (e: Exception) {
            partFile.delete()
            ApkDownloadOutcome.Error(
                message = "خطای غیرمنتظره هنگام دانلود فایل APK رخ داد.",
                technicalDetail = e.message
            )
        }
    }

    private suspend fun downloadViaHttps(
        initialUrl: String,
        expectedAssetSize: Long,
        updatesDir: File,
        partFile: File,
        finalFile: File,
        release: GitHubReleaseInfo,
        onProgress: (Long, Long) -> Unit
    ): ApkDownloadOutcome {
        var currentUrl = initialUrl.trim()
        val visited = HashSet<String>()

        for (hop in 0..maxRedirects) {
            currentCoroutineContext().ensureActive()
            val uri = URI(currentUrl)
            if (!uri.scheme.equals("https", ignoreCase = true)) {
                return ApkDownloadOutcome.Error("دانلود ناامن مسدود شد؛ فقط HTTPS مجاز است.")
            }
            if (!visited.add(currentUrl)) {
                return ApkDownloadOutcome.Error("حلقه ریدایرکت در لینک دانلود شناسایی شد.")
            }

            val conn = (URL(currentUrl).openConnection() as HttpURLConnection)
            try {
                conn.instanceFollowRedirects = false
                conn.useCaches = false
                conn.connectTimeout = connectTimeoutMs
                conn.readTimeout = readTimeoutMs
                conn.requestMethod = "GET"
                conn.setRequestProperty("User-Agent", userAgent)
                conn.setRequestProperty("Accept", "application/vnd.android.package-archive, application/octet-stream")

                val code = conn.responseCode
                if (code in listOf(301, 302, 303, 307, 308)) {
                    val location = conn.getHeaderField("Location")?.trim()
                        ?: return ApkDownloadOutcome.Error("پاسخ ریدایرکت دانلود ناقص است.")
                    if (hop >= maxRedirects) {
                        return ApkDownloadOutcome.Error("تعداد ریدایرکت‌های لینک دانلود بیش از حد مجاز است.")
                    }
                    val resolved = URL(URL(currentUrl), location).toExternalForm()
                    if (!URI(resolved).scheme.equals("https", ignoreCase = true)) {
                        return ApkDownloadOutcome.Error("ریدایرکت به نشانی غیرامن HTTP مسدود شد.")
                    }
                    currentUrl = resolved
                    continue
                }

                if (code !in 200..299) {
                    return ApkDownloadOutcome.Error(
                        message = "دریافت فایل APK از سرور با خطا مواجه شد (کد $code).",
                        technicalDetail = "HTTP $code"
                    )
                }

                val headerLength = conn.contentLengthLong
                val totalExpected = when {
                    headerLength > 0 -> headerLength
                    expectedAssetSize > 0 -> expectedAssetSize
                    else -> -1L
                }
                if (totalExpected > MAX_APK_BYTES) {
                    return ApkDownloadOutcome.Error("حجم فایل APK بیش از سقف مجاز است.")
                }
                if (totalExpected > 0 && availableBytesProvider(updatesDir) < totalExpected + 2L * 1024L * 1024L) {
                    throw InsufficientStorageException("Not enough space for $totalExpected bytes")
                }

                val digest = MessageDigest.getInstance("SHA-256")
                var downloaded = 0L
                var lastReportedAt = 0L
                val buffer = ByteArray(16 * 1024)

                conn.inputStream.use { input ->
                    FileOutputStream(partFile).use { output ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read == -1) break
                            downloaded += read
                            if (downloaded > MAX_APK_BYTES) {
                                throw IOException("APK exceeds maximum permitted size.")
                            }
                            try {
                                output.write(buffer, 0, read)
                            } catch (e: IOException) {
                                if (e.message?.contains("ENOSPC", ignoreCase = true) == true ||
                                    e.message?.contains("No space", ignoreCase = true) == true
                                ) {
                                    throw InsufficientStorageException(e.message ?: "No space left on device")
                                }
                                throw e
                            }
                            digest.update(buffer, 0, read)

                            val now = System.currentTimeMillis()
                            if (now - lastReportedAt >= 80L || (totalExpected > 0 && downloaded >= totalExpected)) {
                                lastReportedAt = now
                                onProgress(downloaded, totalExpected)
                            }
                        }
                        output.flush()
                    }
                }

                if (downloaded <= 0L) {
                    partFile.delete()
                    return ApkDownloadOutcome.Error("فایل دانلودشده خالی است.")
                }

                if (totalExpected > 0L && downloaded != totalExpected) {
                    partFile.delete()
                    return ApkDownloadOutcome.Error(
                        message = "دانلود فایل ناقص ماند و متوقف شد. لطفاً دوباره تلاش کنید.",
                        technicalDetail = "Expected $totalExpected bytes, downloaded $downloaded bytes"
                    )
                }

                onProgress(downloaded, if (totalExpected > 0) totalExpected else downloaded)

                if (finalFile.exists()) finalFile.delete()
                if (!partFile.renameTo(finalFile)) {
                    partFile.copyTo(finalFile, overwrite = true)
                    partFile.delete()
                }

                val sha256Hex = digest.digest().joinToString("") { "%02x".format(it) }
                return ApkDownloadOutcome.Success(
                    apkFile = finalFile,
                    sha256Hex = sha256Hex,
                    release = release
                )
            } finally {
                conn.disconnect()
            }
        }
        return ApkDownloadOutcome.Error("تعداد ریدایرکت‌های دانلود بیش از حد مجاز است.")
    }

    private class InsufficientStorageException(message: String) : IOException(message)
}
