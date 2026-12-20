package com.hba.crt.updater

import android.content.Context
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest

/**
 * Centralized update orchestrator enforcing strict ecosystem isolation across
 * [DistributionChannel.GITHUB], [DistributionChannel.GOOGLE_PLAY], and [DistributionChannel.BAZAAR].
 *
 * Only the single [UpdateProvider] matching the resolved distribution channel may execute.
 * Cross-channel update checks, cross-channel APK downloads, and store redirection mismatches
 * are blocked unconditionally.
 */
class UpdateManager(
    private val channelDetector: DistributionChannelDetector = DistributionChannelDetector(),
    private val gitHubProvider: GitHubUpdateProvider = GitHubUpdateProvider(),
    private val googlePlayProvider: GooglePlayUpdateProvider = GooglePlayUpdateProvider(),
    private val bazaarProvider: BazaarUpdateProvider = BazaarUpdateProvider()
) {

    fun resolveChannel(context: Context): ChannelResolution = channelDetector.detect(context)

    fun providerFor(channel: DistributionChannel): UpdateProvider {
        return when (channel) {
            DistributionChannel.GITHUB -> gitHubProvider
            DistributionChannel.GOOGLE_PLAY -> googlePlayProvider
            DistributionChannel.BAZAAR -> bazaarProvider
        }
    }

    suspend fun checkForUpdates(
        context: Context,
        isManual: Boolean
    ): UpdateManagerCheckResult {
        val resolution = resolveChannel(context)

        if (resolution.detectionSource == DetectionSource.BUILD_CONFIG_MISMATCH_BLOCKED) {
            return UpdateManagerCheckResult(
                resolution = resolution,
                outcome = ChannelUpdateCheckResult.Error(
                    channel = resolution.effectiveChannel,
                    message = "منبع نصب با نسخه این کانال (${resolution.effectiveChannel.displayLabel}) مطابقت ندارد و بررسی خودکار مسدود شد.",
                    technicalDetail = "Build=${resolution.buildChannel}, Installer=${resolution.installerPackageName}"
                )
            )
        }

        val provider = providerFor(resolution.effectiveChannel)
        val outcome = provider.checkForUpdates(context, isManual)
        return UpdateManagerCheckResult(
            resolution = resolution,
            outcome = outcome
        )
    }

    suspend fun downloadAndVerifyGitHubUpdate(
        context: Context,
        release: GitHubReleaseInfo,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
        onVerifying: () -> Unit
    ): GitHubDownloadAndVerifyResult {
        if (com.hba.crt.BuildConfig.DISTRIBUTION_CHANNEL != DistributionChannel.GITHUB.configValue) {
            return GitHubDownloadAndVerifyResult.Failed(
                message = "دانلود APK فقط برای نسخه GitHub مجاز است.",
                technicalDetail = "Compile-time APK download disabled for ${com.hba.crt.BuildConfig.DISTRIBUTION_CHANNEL}"
            )
        }
        val resolution = resolveChannel(context)
        if (resolution.effectiveChannel != DistributionChannel.GITHUB) {
            return GitHubDownloadAndVerifyResult.Failed(
                message = "دانلود APK فقط برای نسخه GitHub مجاز است.",
                technicalDetail = "Cross-channel APK download blocked for channel ${resolution.effectiveChannel}"
            )
        }
        return gitHubProvider.downloadAndVerify(
            context = context,
            release = release,
            onProgress = onProgress,
            onVerifying = onVerifying
        )
    }

    fun launchStoreInAppUpdateIfSupported(
        context: Context,
        launcher: ActivityResultLauncher<IntentSenderRequest>
    ): Boolean {
        val resolution = resolveChannel(context)
        if (resolution.effectiveChannel != DistributionChannel.GOOGLE_PLAY) {
            return false
        }
        return googlePlayProvider.tryLaunchInAppUpdate(context, launcher)
    }

    fun openUpdateDestination(context: Context): Boolean {
        val resolution = resolveChannel(context)
        return providerFor(resolution.effectiveChannel).openUpdateDestination(context)
    }
}
