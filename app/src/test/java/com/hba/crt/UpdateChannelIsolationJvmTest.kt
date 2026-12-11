package com.hba.crt

import com.hba.crt.updater.DetectionSource
import com.hba.crt.updater.DistributionChannel
import com.hba.crt.updater.DistributionChannelDetector
import com.hba.crt.updater.GitHubUpdateProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateChannelIsolationJvmTest {

    private val detector = DistributionChannelDetector()

    @Test
    fun `build config parser maps all channels and defaults safely to GITHUB`() {
        assertEquals(DistributionChannel.GITHUB, DistributionChannel.fromBuildConfigValue("GITHUB"))
        assertEquals(DistributionChannel.GOOGLE_PLAY, DistributionChannel.fromBuildConfigValue("GOOGLE_PLAY"))
        assertEquals(DistributionChannel.BAZAAR, DistributionChannel.fromBuildConfigValue("BAZAAR"))
        assertEquals(DistributionChannel.GOOGLE_PLAY, DistributionChannel.fromBuildConfigValue(" google_play "))
        assertEquals(DistributionChannel.GITHUB, DistributionChannel.fromBuildConfigValue(null))
        assertEquals(DistributionChannel.GITHUB, DistributionChannel.fromBuildConfigValue(""))
    }

    @Test
    fun `detector uses buildConfig primary and installer source secondary validation correctly`() {
        // 1. Official GitHub build + sideloaded/unknown installer -> GITHUB
        val ghPrimary = detector.resolve(
            buildChannelRaw = "GITHUB",
            installerPackageName = "com.google.android.packageinstaller"
        )
        assertEquals(DistributionChannel.GITHUB, ghPrimary.effectiveChannel)
        assertEquals(DetectionSource.BUILD_CONFIG_PRIMARY, ghPrimary.detectionSource)
        assertFalse(ghPrimary.isInstallerMismatch)

        // 2. Official Google Play build + com.android.vending -> GOOGLE_PLAY verified
        val playVerified = detector.resolve(
            buildChannelRaw = "GOOGLE_PLAY",
            installerPackageName = "com.android.vending"
        )
        assertEquals(DistributionChannel.GOOGLE_PLAY, playVerified.effectiveChannel)
        assertEquals(DetectionSource.BUILD_CONFIG_AND_INSTALLER_VERIFIED, playVerified.detectionSource)
        assertFalse(playVerified.isInstallerMismatch)

        // 3. Official Google Play build + unavailable/null installer -> still GOOGLE_PLAY (never GitHub)
        val playUnavailableInstaller = detector.resolve(
            buildChannelRaw = "GOOGLE_PLAY",
            installerPackageName = null
        )
        assertEquals(DistributionChannel.GOOGLE_PLAY, playUnavailableInstaller.effectiveChannel)
        assertEquals(DetectionSource.BUILD_CONFIG_PRIMARY, playUnavailableInstaller.detectionSource)
        assertFalse(playUnavailableInstaller.isInstallerMismatch)

        // 4. Official Bazaar build + com.farsitel.bazaar -> BAZAAR verified
        val bazaarVerified = detector.resolve(
            buildChannelRaw = "BAZAAR",
            installerPackageName = "com.farsitel.bazaar"
        )
        assertEquals(DistributionChannel.BAZAAR, bazaarVerified.effectiveChannel)
        assertEquals(DetectionSource.BUILD_CONFIG_AND_INSTALLER_VERIFIED, bazaarVerified.detectionSource)
        assertFalse(bazaarVerified.isInstallerMismatch)

        // 5. Official Bazaar build + unavailable/null installer -> still BAZAAR (never GitHub)
        val bazaarUnavailableInstaller = detector.resolve(
            buildChannelRaw = "BAZAAR",
            installerPackageName = null
        )
        assertEquals(DistributionChannel.BAZAAR, bazaarUnavailableInstaller.effectiveChannel)
        assertEquals(DetectionSource.BUILD_CONFIG_PRIMARY, bazaarUnavailableInstaller.detectionSource)
        assertFalse(bazaarUnavailableInstaller.isInstallerMismatch)

        // 6. Default GITHUB build installed via Play Store -> secondary safeguard enforces GOOGLE_PLAY
        val playOverride = detector.resolve(
            buildChannelRaw = "GITHUB",
            installerPackageName = "com.android.vending"
        )
        assertEquals(DistributionChannel.GOOGLE_PLAY, playOverride.effectiveChannel)
        assertEquals(DetectionSource.INSTALLER_OVERRIDE_PROTECTION, playOverride.detectionSource)
        assertTrue(playOverride.isInstallerMismatch)

        // 7. Default GITHUB build installed via Bazaar -> secondary safeguard enforces BAZAAR
        val bazaarOverride = detector.resolve(
            buildChannelRaw = "GITHUB",
            installerPackageName = "com.farsitel.bazaar"
        )
        assertEquals(DistributionChannel.BAZAAR, bazaarOverride.effectiveChannel)
        assertEquals(DetectionSource.INSTALLER_OVERRIDE_PROTECTION, bazaarOverride.detectionSource)
        assertTrue(bazaarOverride.isInstallerMismatch)

        // 8. Cross-store mismatch (GOOGLE_PLAY build installed by com.farsitel.bazaar) -> blocked
        val crossStoreMismatch = detector.resolve(
            buildChannelRaw = "GOOGLE_PLAY",
            installerPackageName = "com.farsitel.bazaar"
        )
        assertEquals(DistributionChannel.GOOGLE_PLAY, crossStoreMismatch.effectiveChannel)
        assertEquals(DetectionSource.BUILD_CONFIG_MISMATCH_BLOCKED, crossStoreMismatch.detectionSource)
        assertTrue(crossStoreMismatch.isInstallerMismatch)
    }

    @Test
    fun `github asset host validation allows only official HTTPS github release hosts`() {
        assertTrue(
            GitHubUpdateProvider.isOfficialGitHubAssetUrl(
                "https://github.com/Hamedhba/HBA-certificate-analys/releases/download/v1.0.6/app-release.apk"
            )
        )
        assertTrue(
            GitHubUpdateProvider.isOfficialGitHubAssetUrl(
                "https://objects.githubusercontent.com/github-production-release-asset-123/app.apk"
            )
        )
        assertFalse(
            GitHubUpdateProvider.isOfficialGitHubAssetUrl(
                "http://github.com/Hamedhba/HBA-certificate-analys/releases/download/v1.0.6/app.apk"
            )
        )
        assertFalse(
            GitHubUpdateProvider.isOfficialGitHubAssetUrl(
                "https://play.google.com/store/apps/details?id=com.hba.crt"
            )
        )
        assertFalse(
            GitHubUpdateProvider.isOfficialGitHubAssetUrl(
                "https://cafebazaar.ir/app/com.hba.crt"
            )
        )
    }
}
