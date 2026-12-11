package com.hba.crt.updater

import android.content.Context
import android.os.Build
import com.hba.crt.BuildConfig

enum class DistributionChannel(
    val configValue: String,
    val displayLabel: String
) {
    GITHUB(
        configValue = "GITHUB",
        displayLabel = "GitHub Releases"
    ),
    GOOGLE_PLAY(
        configValue = "GOOGLE_PLAY",
        displayLabel = "Google Play"
    ),
    BAZAAR(
        configValue = "BAZAAR",
        displayLabel = "Cafe Bazaar"
    );

    companion object {
        fun fromBuildConfigValue(raw: String?): DistributionChannel {
            return when (raw?.trim()?.uppercase()) {
                GOOGLE_PLAY.configValue -> GOOGLE_PLAY
                BAZAAR.configValue -> BAZAAR
                else -> GITHUB
            }
        }
    }
}

enum class DetectionSource {
    /** BuildConfig distribution channel and Android installer package both agree. */
    BUILD_CONFIG_AND_INSTALLER_VERIFIED,

    /** BuildConfig primary configuration governed (installer package absent or generic sideload). */
    BUILD_CONFIG_PRIMARY,

    /** Secondary installer validation caught an official store installer on a default GITHUB build. */
    INSTALLER_OVERRIDE_PROTECTION,

    /** BuildConfig and installer package belong to two different app stores (cross-channel blocked). */
    BUILD_CONFIG_MISMATCH_BLOCKED
}

data class ChannelResolution(
    val effectiveChannel: DistributionChannel,
    val buildChannel: DistributionChannel,
    val installerPackageName: String?,
    val installerMappedChannel: DistributionChannel?,
    val detectionSource: DetectionSource,
    val isInstallerMismatch: Boolean
)

fun interface InstallerSourceReader {
    fun readInstallerPackageName(context: Context): String?
}

class AndroidInstallerSourceReader : InstallerSourceReader {
    override fun readInstallerPackageName(context: Context): String? {
        return try {
            val pm = context.packageManager
            val packageName = context.packageName
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val info = pm.getInstallSourceInfo(packageName)
                info.installingPackageName
                    ?: info.initiatingPackageName
                    ?: info.originatingPackageName
            } else {
                @Suppress("DEPRECATION")
                pm.getInstallerPackageName(packageName)
            }?.trim()?.takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        }
    }
}

/**
 * Resolves the active app distribution channel using explicit build-time configuration
 * ([BuildConfig.DISTRIBUTION_CHANNEL]) as the primary authority and Android installer package
 * metadata ([PackageManager.getInstallSourceInfo] / [PackageManager.getInstallerPackageName]) as
 * a secondary validation safeguard.
 */
class DistributionChannelDetector(
    private val buildConfigChannelProvider: () -> String = { BuildConfig.DISTRIBUTION_CHANNEL },
    private val installerSourceReader: InstallerSourceReader = AndroidInstallerSourceReader()
) {

    companion object {
        const val GOOGLE_PLAY_INSTALLER_PACKAGE = "com.android.vending"
        const val BAZAAR_INSTALLER_PACKAGE = "com.farsitel.bazaar"

        fun mapInstallerPackage(installerPackageName: String?): DistributionChannel? {
            return when (installerPackageName?.trim()) {
                GOOGLE_PLAY_INSTALLER_PACKAGE -> DistributionChannel.GOOGLE_PLAY
                BAZAAR_INSTALLER_PACKAGE -> DistributionChannel.BAZAAR
                else -> null
            }
        }
    }

    fun detect(context: Context): ChannelResolution {
        val installerPackage = installerSourceReader.readInstallerPackageName(context)
        return resolve(
            buildChannelRaw = buildConfigChannelProvider(),
            installerPackageName = installerPackage
        )
    }

    fun resolve(
        buildChannelRaw: String?,
        installerPackageName: String?
    ): ChannelResolution {
        val buildChannel = DistributionChannel.fromBuildConfigValue(buildChannelRaw)
        val installerPackage = installerPackageName?.trim()?.takeIf { it.isNotEmpty() }
        val installerChannel = mapInstallerPackage(installerPackage)

        return when (buildChannel) {
            DistributionChannel.GOOGLE_PLAY -> when (installerChannel) {
                DistributionChannel.GOOGLE_PLAY -> ChannelResolution(
                    effectiveChannel = DistributionChannel.GOOGLE_PLAY,
                    buildChannel = buildChannel,
                    installerPackageName = installerPackage,
                    installerMappedChannel = installerChannel,
                    detectionSource = DetectionSource.BUILD_CONFIG_AND_INSTALLER_VERIFIED,
                    isInstallerMismatch = false
                )

                DistributionChannel.BAZAAR -> ChannelResolution(
                    effectiveChannel = DistributionChannel.GOOGLE_PLAY,
                    buildChannel = buildChannel,
                    installerPackageName = installerPackage,
                    installerMappedChannel = installerChannel,
                    detectionSource = DetectionSource.BUILD_CONFIG_MISMATCH_BLOCKED,
                    isInstallerMismatch = true
                )

                null, DistributionChannel.GITHUB -> ChannelResolution(
                    effectiveChannel = DistributionChannel.GOOGLE_PLAY,
                    buildChannel = buildChannel,
                    installerPackageName = installerPackage,
                    installerMappedChannel = installerChannel,
                    detectionSource = DetectionSource.BUILD_CONFIG_PRIMARY,
                    isInstallerMismatch = false
                )
            }

            DistributionChannel.BAZAAR -> when (installerChannel) {
                DistributionChannel.BAZAAR -> ChannelResolution(
                    effectiveChannel = DistributionChannel.BAZAAR,
                    buildChannel = buildChannel,
                    installerPackageName = installerPackage,
                    installerMappedChannel = installerChannel,
                    detectionSource = DetectionSource.BUILD_CONFIG_AND_INSTALLER_VERIFIED,
                    isInstallerMismatch = false
                )

                DistributionChannel.GOOGLE_PLAY -> ChannelResolution(
                    effectiveChannel = DistributionChannel.BAZAAR,
                    buildChannel = buildChannel,
                    installerPackageName = installerPackage,
                    installerMappedChannel = installerChannel,
                    detectionSource = DetectionSource.BUILD_CONFIG_MISMATCH_BLOCKED,
                    isInstallerMismatch = true
                )

                null, DistributionChannel.GITHUB -> ChannelResolution(
                    effectiveChannel = DistributionChannel.BAZAAR,
                    buildChannel = buildChannel,
                    installerPackageName = installerPackage,
                    installerMappedChannel = installerChannel,
                    detectionSource = DetectionSource.BUILD_CONFIG_PRIMARY,
                    isInstallerMismatch = false
                )
            }

            DistributionChannel.GITHUB -> when (installerChannel) {
                // Secondary validation safeguard: if an APK was installed by Play or Bazaar,
                // never query GitHub Releases or display GitHub update prompts.
                DistributionChannel.GOOGLE_PLAY -> ChannelResolution(
                    effectiveChannel = DistributionChannel.GOOGLE_PLAY,
                    buildChannel = buildChannel,
                    installerPackageName = installerPackage,
                    installerMappedChannel = installerChannel,
                    detectionSource = DetectionSource.INSTALLER_OVERRIDE_PROTECTION,
                    isInstallerMismatch = true
                )

                DistributionChannel.BAZAAR -> ChannelResolution(
                    effectiveChannel = DistributionChannel.BAZAAR,
                    buildChannel = buildChannel,
                    installerPackageName = installerPackage,
                    installerMappedChannel = installerChannel,
                    detectionSource = DetectionSource.INSTALLER_OVERRIDE_PROTECTION,
                    isInstallerMismatch = true
                )

                null, DistributionChannel.GITHUB -> ChannelResolution(
                    effectiveChannel = DistributionChannel.GITHUB,
                    buildChannel = buildChannel,
                    installerPackageName = installerPackage,
                    installerMappedChannel = installerChannel,
                    detectionSource = DetectionSource.BUILD_CONFIG_PRIMARY,
                    isInstallerMismatch = false
                )
            }
        }
    }
}
