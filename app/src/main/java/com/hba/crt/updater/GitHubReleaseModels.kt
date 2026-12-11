package com.hba.crt.updater

import java.io.File

data class GitHubAsset(
    val name: String,
    val browserDownloadUrl: String,
    val sizeBytes: Long,
    val contentType: String?
)

data class GitHubReleaseInfo(
    val tagName: String,
    val name: String,
    val version: SemanticVersion,
    val isDraft: Boolean,
    val isPrerelease: Boolean,
    val body: String?,
    val htmlUrl: String?,
    val apkAsset: GitHubAsset
)

sealed interface ReleaseCheckOutcome {
    data class UpdateAvailable(
        val installedVersion: String,
        val release: GitHubReleaseInfo
    ) : ReleaseCheckOutcome

    data class UpToDate(
        val installedVersion: String,
        val latestVersion: String
    ) : ReleaseCheckOutcome

    data class Error(
        val message: String,
        val technicalDetail: String? = null,
        val isRateLimited: Boolean = false
    ) : ReleaseCheckOutcome
}

sealed interface ApkDownloadOutcome {
    data class Success(
        val apkFile: File,
        val sha256Hex: String,
        val release: GitHubReleaseInfo
    ) : ApkDownloadOutcome

    data class Error(
        val message: String,
        val technicalDetail: String? = null
    ) : ApkDownloadOutcome
}

sealed interface ApkVerificationOutcome {
    data class Verified(
        val packageName: String,
        val versionName: String?,
        val versionCode: Long,
        val signerSha256: String
    ) : ApkVerificationOutcome

    data class Rejected(
        val reason: String,
        val technicalDetail: String? = null
    ) : ApkVerificationOutcome
}
