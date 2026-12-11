package com.hba.crt.updater

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import java.io.File
import java.net.URI
import java.util.Locale

/**
 * Isolated update provider exclusively for the [DistributionChannel.GITHUB] distribution channel.
 * Queries only the official GitHub Releases API and downloads/verifies signed APK release assets.
 */
class GitHubUpdateProvider(
    private val releaseChecker: GitHubReleaseChecker = GitHubReleaseChecker(),
    private val apkDownloader: ApkDownloader = ApkDownloader(),
    private val apkVerifier: ApkVerifier = ApkVerifier()
) : UpdateProvider {

    override val channel: DistributionChannel = DistributionChannel.GITHUB

    override suspend fun checkForUpdates(
        context: Context,
        isManual: Boolean
    ): ChannelUpdateCheckResult {
        return when (val outcome = releaseChecker.checkLatestRelease()) {
            is ReleaseCheckOutcome.UpdateAvailable -> ChannelUpdateCheckResult.GitHubUpdateAvailable(
                installedVersion = outcome.installedVersion,
                release = outcome.release
            )

            is ReleaseCheckOutcome.UpToDate -> ChannelUpdateCheckResult.UpToDate(
                channel = DistributionChannel.GITHUB,
                installedVersion = outcome.installedVersion,
                latestVersion = outcome.latestVersion,
                message = "You are using the latest version."
            )

            is ReleaseCheckOutcome.Error -> ChannelUpdateCheckResult.Error(
                channel = DistributionChannel.GITHUB,
                message = outcome.message,
                technicalDetail = outcome.technicalDetail,
                isRateLimited = outcome.isRateLimited
            )
        }
    }

    suspend fun downloadAndVerify(
        context: Context,
        release: GitHubReleaseInfo,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
        onVerifying: () -> Unit
    ): GitHubDownloadAndVerifyResult {
        if (!isOfficialGitHubAssetUrl(release.apkAsset.browserDownloadUrl)) {
            return GitHubDownloadAndVerifyResult.Failed(
                message = "نشانی فایل APK با مخزن رسمی GitHub مطابقت ندارد.",
                technicalDetail = "Rejected non-GitHub asset URL: ${release.apkAsset.browserDownloadUrl}"
            )
        }

        return when (
            val downloadOutcome = apkDownloader.downloadApk(
                context = context,
                release = release,
                onProgress = onProgress
            )
        ) {
            is ApkDownloadOutcome.Success -> {
                onVerifying()
                when (val verification = apkVerifier.verify(context, downloadOutcome.apkFile)) {
                    is ApkVerificationOutcome.Verified -> GitHubDownloadAndVerifyResult.Verified(
                        apkFile = downloadOutcome.apkFile,
                        sha256Hex = downloadOutcome.sha256Hex
                    )

                    is ApkVerificationOutcome.Rejected -> {
                        downloadOutcome.apkFile.delete()
                        GitHubDownloadAndVerifyResult.Failed(
                            message = verification.reason,
                            technicalDetail = verification.technicalDetail
                        )
                    }
                }
            }

            is ApkDownloadOutcome.Error -> GitHubDownloadAndVerifyResult.Failed(
                message = downloadOutcome.message,
                technicalDetail = downloadOutcome.technicalDetail
            )
        }
    }

    override fun openUpdateDestination(context: Context): Boolean {
        val intent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("${GitHubReleaseChecker.REPOSITORY_URL}/releases/latest")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        private val ALLOWED_GITHUB_HOSTS = setOf(
            "github.com",
            "objects.githubusercontent.com",
            "release-assets.githubusercontent.com",
            "github-releases.githubusercontent.com"
        )

        fun isOfficialGitHubAssetUrl(rawUrl: String): Boolean {
            return try {
                val uri = URI(rawUrl.trim())
                if (!uri.scheme.equals("https", ignoreCase = true)) return false
                val host = uri.host?.lowercase(Locale.ROOT) ?: return false
                host in ALLOWED_GITHUB_HOSTS || host.endsWith(".githubusercontent.com")
            } catch (_: Exception) {
                false
            }
        }
    }
}

sealed interface GitHubDownloadAndVerifyResult {
    data class Verified(
        val apkFile: File,
        val sha256Hex: String
    ) : GitHubDownloadAndVerifyResult

    data class Failed(
        val message: String,
        val technicalDetail: String? = null
    ) : GitHubDownloadAndVerifyResult
}
