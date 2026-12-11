package com.hba.crt.updater

import android.content.Context

sealed interface ChannelUpdateCheckResult {
    val channel: DistributionChannel

    data class GitHubUpdateAvailable(
        val installedVersion: String,
        val release: GitHubReleaseInfo
    ) : ChannelUpdateCheckResult {
        override val channel: DistributionChannel = DistributionChannel.GITHUB
    }

    data class StoreUpdateAvailable(
        override val channel: DistributionChannel,
        val installedVersion: String,
        val installedVersionCode: Long,
        val availableVersionCode: Long? = null,
        val storeTitle: String,
        val message: String,
        val supportsInAppFlow: Boolean = false
    ) : ChannelUpdateCheckResult

    data class UpToDate(
        override val channel: DistributionChannel,
        val installedVersion: String,
        val latestVersion: String? = null,
        val message: String
    ) : ChannelUpdateCheckResult

    data class StoreManagedInfo(
        override val channel: DistributionChannel,
        val message: String,
        val actionLabel: String
    ) : ChannelUpdateCheckResult

    data class Error(
        override val channel: DistributionChannel,
        val message: String,
        val technicalDetail: String? = null,
        val isRateLimited: Boolean = false
    ) : ChannelUpdateCheckResult
}

data class UpdateManagerCheckResult(
    val resolution: ChannelResolution,
    val outcome: ChannelUpdateCheckResult
)

interface UpdateProvider {
    val channel: DistributionChannel
    suspend fun checkForUpdates(context: Context, isManual: Boolean): ChannelUpdateCheckResult
    fun openUpdateDestination(context: Context): Boolean
}
