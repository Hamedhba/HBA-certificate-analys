package com.hba.crt

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.hba.crt.updater.ApkDownloadOutcome
import com.hba.crt.updater.ApkDownloader
import com.hba.crt.updater.ApkInstaller
import com.hba.crt.updater.ApkMetadataReader
import com.hba.crt.updater.ApkVerificationOutcome
import com.hba.crt.updater.ApkVerifier
import com.hba.crt.updater.GitHubAsset
import com.hba.crt.updater.GitHubReleaseChecker
import com.hba.crt.updater.GitHubReleaseInfo
import com.hba.crt.updater.ParsedApkMetadata
import com.hba.crt.updater.RawHttpResponse
import com.hba.crt.updater.ReleaseApiTransport
import com.hba.crt.updater.ReleaseCheckOutcome
import com.hba.crt.updater.SemanticVersion
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GitHubReleaseUpdaterTest {

    @Test
    fun `semantic version comparison orders numeric segments properly rather than alphabetically`() {
        val v120 = SemanticVersion.parseOrNull("v1.2.0")!!
        val v1100 = SemanticVersion.parseOrNull("v1.10.0")!!
        assertTrue(v1100.isNewerThan(v120))
        assertFalse(v120.isNewerThan(v1100))

        val v102 = SemanticVersion.parseOrNull("1.0.2")!!
        val v102Tag = SemanticVersion.parseOrNull("v1.0.2")!!
        assertEquals(0, v102.compareTo(v102Tag))

        val rc = SemanticVersion.parseOrNull("v2.0.0-rc.1")!!
        val stable = SemanticVersion.parseOrNull("v2.0.0")!!
        assertTrue(rc.isPrerelease)
        assertTrue(stable.isNewerThan(rc))

        assertNull(SemanticVersion.parseOrNull("not-a-version"))
        assertNull(SemanticVersion.parseOrNull(""))
    }

    @Test
    fun `release checker queries exact official repository and selects APK over source archives`() {
        var requestedUrl: String? = null
        val checker = GitHubReleaseChecker(
            transport = ReleaseApiTransport { url ->
                requestedUrl = url
                RawHttpResponse(
                    statusCode = 200,
                    body = """
                        {
                          "tag_name": "v1.10.0",
                          "name": "CRT HBA v1.10.0",
                          "draft": false,
                          "prerelease": false,
                          "zipball_url": "https://api.github.com/repos/Hamedhba/HBA-certificate-analys/zipball/v1.10.0",
                          "tarball_url": "https://api.github.com/repos/Hamedhba/HBA-certificate-analys/tarball/v1.10.0",
                          "body": "Release notes",
                          "assets": [
                            {
                              "name": "source-code.zip",
                              "browser_download_url": "https://github.com/Hamedhba/HBA-certificate-analys/releases/download/v1.10.0/source-code.zip",
                              "size": 1000
                            },
                            {
                              "name": "insecure.apk",
                              "browser_download_url": "http://example.com/insecure.apk",
                              "size": 2000
                            },
                            {
                              "name": "crt-hba-v1.10.0-release.apk",
                              "browser_download_url": "https://github.com/Hamedhba/HBA-certificate-analys/releases/download/v1.10.0/crt-hba-v1.10.0-release.apk",
                              "size": 5242880,
                              "content_type": "application/vnd.android.package-archive"
                            }
                          ]
                        }
                    """.trimIndent()
                )
            },
            installedVersionProvider = { "1.2.0" }
        )

        val outcome = checker.checkLatestRelease()
        assertEquals(
            "https://api.github.com/repos/Hamedhba/HBA-certificate-analys/releases/latest",
            requestedUrl
        )
        assertTrue(outcome is ReleaseCheckOutcome.UpdateAvailable)
        val available = outcome as ReleaseCheckOutcome.UpdateAvailable
        assertEquals("1.2.0", available.installedVersion)
        assertEquals("1.10.0", available.release.version.displayString)
        assertEquals("crt-hba-v1.10.0-release.apk", available.release.apkAsset.name)
        assertTrue(available.release.apkAsset.browserDownloadUrl.startsWith("https://"))
    }

    @Test
    fun `release checker ignores draft and prerelease releases and detects up-to-date`() {
        val draftChecker = GitHubReleaseChecker(
            transport = {
                RawHttpResponse(
                    statusCode = 200,
                    body = """{"tag_name":"v9.0.0","draft":true,"prerelease":false,"assets":[]}"""
                )
            },
            installedVersionProvider = { "1.0.2" }
        )
        assertTrue(draftChecker.checkLatestRelease() is ReleaseCheckOutcome.UpToDate)

        val prereleaseChecker = GitHubReleaseChecker(
            transport = {
                RawHttpResponse(
                    statusCode = 200,
                    body = """{"tag_name":"v2.0.0-beta.1","draft":false,"prerelease":true,"assets":[]}"""
                )
            },
            installedVersionProvider = { "1.0.2" }
        )
        assertTrue(prereleaseChecker.checkLatestRelease() is ReleaseCheckOutcome.UpToDate)

        val upToDateChecker = GitHubReleaseChecker(
            transport = {
                RawHttpResponse(
                    statusCode = 200,
                    body = """{"tag_name":"v1.0.2","draft":false,"prerelease":false,"assets":[]}"""
                )
            },
            installedVersionProvider = { "1.0.2" }
        )
        val upToDate = upToDateChecker.checkLatestRelease()
        assertTrue(upToDate is ReleaseCheckOutcome.UpToDate)
    }

    @Test
    fun `release checker handles rate limit and network errors gracefully`() {
        val rateLimited = GitHubReleaseChecker(
            transport = {
                RawHttpResponse(statusCode = 403, body = "API rate limit exceeded", rateLimitRemaining = "0")
            },
            installedVersionProvider = { "1.0.2" }
        ).checkLatestRelease()
        assertTrue(rateLimited is ReleaseCheckOutcome.Error)
        assertTrue((rateLimited as ReleaseCheckOutcome.Error).isRateLimited)

        val networkErr = GitHubReleaseChecker(
            transport = { throw IOException("Network unreachable") },
            installedVersionProvider = { "1.0.2" }
        ).checkLatestRelease()
        assertTrue(networkErr is ReleaseCheckOutcome.Error)
    }

    @Test
    fun `downloader rejects non-HTTPS asset URLs and insufficient storage`() {
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val release = GitHubReleaseInfo(
                tagName = "v1.1.0",
                name = "v1.1.0",
                version = SemanticVersion.parseOrNull("1.1.0")!!,
                isDraft = false,
                isPrerelease = false,
                body = null,
                htmlUrl = null,
                apkAsset = GitHubAsset(
                    name = "app.apk",
                    browserDownloadUrl = "https://github.com/Hamedhba/HBA-certificate-analys/releases/download/v1.1.0/app.apk",
                    sizeBytes = 5_000_000L,
                    contentType = "application/vnd.android.package-archive"
                )
            )

            // Insufficient storage check
            val lowSpaceDownloader = ApkDownloader(availableBytesProvider = { 1024L })
            val lowSpaceOutcome = lowSpaceDownloader.downloadApk(context, release) { _, _ -> }
            assertTrue(lowSpaceOutcome is ApkDownloadOutcome.Error)

            // Non-HTTPS URL check
            val httpRelease = release.copy(
                apkAsset = release.apkAsset.copy(
                    browserDownloadUrl = "http://github.com/Hamedhba/HBA-certificate-analys/releases/download/v1.1.0/app.apk"
                )
            )
            val httpDownloader = ApkDownloader(availableBytesProvider = { 500_000_000L })
            val httpOutcome = httpDownloader.downloadApk(context, httpRelease) { _, _ -> }
            assertTrue(httpOutcome is ApkDownloadOutcome.Error)
        }
    }

    @Test
    fun `apk verifier validates package name integrity and signing certificate consistency`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val validZip = File(context.cacheDir, "valid-test.apk")
        ZipOutputStream(FileOutputStream(validZip)).use { zos ->
            zos.putNextEntry(ZipEntry("AndroidManifest.xml"))
            zos.write("manifest".toByteArray())
            zos.closeEntry()
        }

        val matchingSigner = "AA:BB:CC:DD"
        val verifier = ApkVerifier(
            metadataReader = object : ApkMetadataReader {
                override fun readArchiveMetadata(context: Context, apkFile: File): ParsedApkMetadata {
                    return ParsedApkMetadata(context.packageName, "1.1.0", 4L, setOf(matchingSigner))
                }

                override fun readInstalledMetadata(context: Context): ParsedApkMetadata {
                    return ParsedApkMetadata(context.packageName, "1.0.2", 3L, setOf(matchingSigner))
                }
            }
        )
        val ok = verifier.verify(context, validZip)
        assertTrue(ok is ApkVerificationOutcome.Verified)

        // Mismatched signing certificate must be rejected
        val wrongSigVerifier = ApkVerifier(
            metadataReader = object : ApkMetadataReader {
                override fun readArchiveMetadata(context: Context, apkFile: File): ParsedApkMetadata {
                    return ParsedApkMetadata(context.packageName, "1.1.0", 4L, setOf("11:22:33:44"))
                }

                override fun readInstalledMetadata(context: Context): ParsedApkMetadata {
                    return ParsedApkMetadata(context.packageName, "1.0.2", 3L, setOf(matchingSigner))
                }
            }
        )
        assertTrue(wrongSigVerifier.verify(context, validZip) is ApkVerificationOutcome.Rejected)

        // Mismatched package name must be rejected
        val wrongPkgVerifier = ApkVerifier(
            metadataReader = object : ApkMetadataReader {
                override fun readArchiveMetadata(context: Context, apkFile: File): ParsedApkMetadata {
                    return ParsedApkMetadata("com.malicious.other", "1.1.0", 4L, setOf(matchingSigner))
                }

                override fun readInstalledMetadata(context: Context): ParsedApkMetadata {
                    return ParsedApkMetadata(context.packageName, "1.0.2", 3L, setOf(matchingSigner))
                }
            }
        )
        assertTrue(wrongPkgVerifier.verify(context, validZip) is ApkVerificationOutcome.Rejected)

        // Corrupted non-ZIP file must be rejected
        val corruptFile = File(context.cacheDir, "corrupt.apk").apply { writeText("not a zip") }
        assertTrue(verifier.verify(context, corruptFile) is ApkVerificationOutcome.Rejected)

        validZip.delete()
        corruptFile.delete()
    }

    @Test
    fun `apk installer builds FileProvider install intent and unknown sources settings intent`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        val fakeApk = File(updatesDir, "crt-hba-update.apk").apply { writeText("PK\u0003\u0004") }

        val installIntent = ApkInstaller.buildInstallIntent(context, fakeApk)
        assertEquals(Intent.ACTION_VIEW, installIntent.action)
        assertEquals("application/vnd.android.package-archive", installIntent.type)
        assertNotNull(installIntent.data)
        assertEquals("${context.packageName}.fileprovider", installIntent.data?.authority)
        assertTrue((installIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)

        val settingsIntent = ApkInstaller.buildManageUnknownSourcesIntent(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            assertEquals(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, settingsIntent.action)
            assertEquals("package:${context.packageName}", settingsIntent.dataString)
        }
        fakeApk.delete()
    }
}
