package com.hba.crt.updater

import android.content.Context
import com.hba.crt.BuildConfig
import java.io.File

/**
 * Compile-time disabled stub for store-managed channels (Google Play and Cafe Bazaar).
 * Contains zero APK download logic, keeping store binaries free of sideloading code.
 */
@Suppress("UNUSED_PARAMETER")
class ApkDownloader(
    private val connectTimeoutMs: Int = 12_000,
    private val readTimeoutMs: Int = 25_000,
    private val maxRedirects: Int = 5,
    private val userAgent: String = "CRT-HBA/${BuildConfig.VERSION_NAME}",
    private val availableBytesProvider: (File) -> Long = { 0L }
) {
    suspend fun downloadApk(
        context: Context,
        release: GitHubReleaseInfo,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): ApkDownloadOutcome {
        return ApkDownloadOutcome.Error(
            message = "به‌روزرسانی در این نسخه فقط از طریق فروشگاه رسمی انجام می‌شود.",
            technicalDetail = "Direct APK download disabled at compile time for ${BuildConfig.DISTRIBUTION_CHANNEL}."
        )
    }
}
