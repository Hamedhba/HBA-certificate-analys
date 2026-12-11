package com.hba.crt

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.test.core.app.ApplicationProvider
import com.hba.crt.engine.NetworkConnectivityChecker
import com.hba.crt.ui.MainViewModel
import com.hba.crt.ui.UpdateFlowState
import com.hba.crt.updater.BazaarStoreUpdateClient
import com.hba.crt.updater.BazaarUpdateCheckStatus
import com.hba.crt.updater.BazaarUpdateProvider
import com.hba.crt.updater.ChannelUpdateCheckResult
import com.hba.crt.updater.DistributionChannel
import com.hba.crt.updater.DistributionChannelDetector
import com.hba.crt.updater.GitHubAsset
import com.hba.crt.updater.GitHubDownloadAndVerifyResult
import com.hba.crt.updater.GitHubReleaseChecker
import com.hba.crt.updater.GitHubReleaseInfo
import com.hba.crt.updater.GitHubUpdateProvider
import com.hba.crt.updater.GooglePlayUpdateProvider
import com.hba.crt.updater.PlayStoreUpdateClient
import com.hba.crt.updater.PlayStoreUpdateStatus
import com.hba.crt.updater.RawHttpResponse
import com.hba.crt.updater.ReleaseApiTransport
import com.hba.crt.updater.SemanticVersion
import com.hba.crt.updater.UpdateManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UpdateChannelIsolationRobolectricTest {

    private val alwaysOnline = NetworkConnectivityChecker { true }

    private fun newGitHubReleaseChecker(
        onRequested: () -> Unit,
        installedVersion: String = "1.0.5",
        latestTag: String = "v1.0.6"
    ): GitHubReleaseChecker {
        return GitHubReleaseChecker(
            transport = ReleaseApiTransport {
                onRequested()
                RawHttpResponse(
                    statusCode = 200,
                    body = """
                        {
                          "tag_name": "$latestTag",
                          "name": "CRT HBA $latestTag",
                          "draft": false,
                          "prerelease": false,
                          "body": "Security fixes and TLS checks",
                          "assets": [
                            {
                              "name": "app-release.apk",
                              "browser_download_url": "https://github.com/Hamedhba/HBA-certificate-analys/releases/download/$latestTag/app-release.apk",
                              "size": 4194304,
                              "content_type": "application/vnd.android.package-archive"
                            }
                          ]
                        }
                    """.trimIndent()
                )
            },
            installedVersionProvider = { installedVersion }
        )
    }

    @Test
    fun `github channel detects github updates only without calling play or bazaar`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        var githubCalls = 0
        var playCalls = 0
        var bazaarCalls = 0

        val manager = UpdateManager(
            channelDetector = DistributionChannelDetector(
                buildConfigChannelProvider = { "GITHUB" },
                installerSourceReader = { null }
            ),
            gitHubProvider = GitHubUpdateProvider(
                releaseChecker = newGitHubReleaseChecker(onRequested = { githubCalls++ })
            ),
            googlePlayProvider = GooglePlayUpdateProvider(
                playClient = object : PlayStoreUpdateClient {
                    override suspend fun queryUpdateStatus(context: Context): PlayStoreUpdateStatus {
                        playCalls++
                        return PlayStoreUpdateStatus.UpdateAvailable(99, supportsInAppFlow = true)
                    }

                    override fun launchInAppUpdate(
                        context: Context,
                        launcher: ActivityResultLauncher<IntentSenderRequest>
                    ): Boolean = false
                }
            ),
            bazaarProvider = BazaarUpdateProvider(
                bazaarClient = BazaarStoreUpdateClient { _, _ ->
                    bazaarCalls++
                    BazaarUpdateCheckStatus.UpdateAvailable(99)
                }
            )
        )

        val vm = MainViewModel(
            application = app,
            connectivityChecker = alwaysOnline,
            ioDispatcher = Dispatchers.Unconfined,
            updateManager = manager,
            autoCheckUpdatesOnStart = true
        )
        delay(50)

        assertEquals(1, githubCalls)
        assertEquals(0, playCalls)
        assertEquals(0, bazaarCalls)
        assertEquals(DistributionChannel.GITHUB, vm.uiState.value.distributionChannel)
        assertTrue(vm.uiState.value.updateFlowState is UpdateFlowState.UpdateAvailable)
        assertTrue(vm.isGitHubDirectInstallPermitted())
    }

    @Test
    fun `google play installation never checks github releases even when newer github release exists`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        var githubCalls = 0
        var playCalls = 0
        var bazaarCalls = 0

        val manager = UpdateManager(
            channelDetector = DistributionChannelDetector(
                buildConfigChannelProvider = { "GOOGLE_PLAY" },
                installerSourceReader = { DistributionChannelDetector.GOOGLE_PLAY_INSTALLER_PACKAGE }
            ),
            gitHubProvider = GitHubUpdateProvider(
                releaseChecker = newGitHubReleaseChecker(
                    onRequested = { githubCalls++ },
                    latestTag = "v9.9.9"
                )
            ),
            googlePlayProvider = GooglePlayUpdateProvider(
                playClient = object : PlayStoreUpdateClient {
                    override suspend fun queryUpdateStatus(context: Context): PlayStoreUpdateStatus {
                        playCalls++
                        return PlayStoreUpdateStatus.UpToDate
                    }

                    override fun launchInAppUpdate(
                        context: Context,
                        launcher: ActivityResultLauncher<IntentSenderRequest>
                    ): Boolean = false
                }
            ),
            bazaarProvider = BazaarUpdateProvider(
                bazaarClient = BazaarStoreUpdateClient { _, _ ->
                    bazaarCalls++
                    BazaarUpdateCheckStatus.UpdateAvailable(99)
                }
            )
        )

        val vm = MainViewModel(
            application = app,
            connectivityChecker = alwaysOnline,
            ioDispatcher = Dispatchers.Unconfined,
            updateManager = manager,
            autoCheckUpdatesOnStart = true
        )
        delay(50)

        assertEquals(0, githubCalls)
        assertEquals(1, playCalls)
        assertEquals(0, bazaarCalls)
        assertEquals(DistributionChannel.GOOGLE_PLAY, vm.uiState.value.distributionChannel)
        assertTrue(vm.uiState.value.updateFlowState is UpdateFlowState.Idle)
        assertFalse(vm.isGitHubDirectInstallPermitted())

        // Manual check triggers Play check only and never GitHub
        vm.checkForUpdates(isManual = true)
        delay(50)
        assertEquals(0, githubCalls)
        assertEquals(2, playCalls)
        assertTrue(vm.uiState.value.updateFlowState is UpdateFlowState.Idle)
        assertTrue(vm.uiState.value.updateCheckStatusMessage?.contains("Google Play") == true)
    }

    @Test
    fun `bazaar installation never checks github releases even when newer github release exists`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        var githubCalls = 0
        var playCalls = 0
        var bazaarCalls = 0

        val manager = UpdateManager(
            channelDetector = DistributionChannelDetector(
                buildConfigChannelProvider = { "BAZAAR" },
                installerSourceReader = { DistributionChannelDetector.BAZAAR_INSTALLER_PACKAGE }
            ),
            gitHubProvider = GitHubUpdateProvider(
                releaseChecker = newGitHubReleaseChecker(
                    onRequested = { githubCalls++ },
                    latestTag = "v9.9.9"
                )
            ),
            googlePlayProvider = GooglePlayUpdateProvider(
                playClient = object : PlayStoreUpdateClient {
                    override suspend fun queryUpdateStatus(context: Context): PlayStoreUpdateStatus {
                        playCalls++
                        return PlayStoreUpdateStatus.UpdateAvailable(99, supportsInAppFlow = true)
                    }

                    override fun launchInAppUpdate(
                        context: Context,
                        launcher: ActivityResultLauncher<IntentSenderRequest>
                    ): Boolean = false
                }
            ),
            bazaarProvider = BazaarUpdateProvider(
                bazaarClient = BazaarStoreUpdateClient { _, _ ->
                    bazaarCalls++
                    BazaarUpdateCheckStatus.UpdateAvailable(availableVersionCode = 8L)
                }
            )
        )

        val vm = MainViewModel(
            application = app,
            connectivityChecker = alwaysOnline,
            ioDispatcher = Dispatchers.Unconfined,
            updateManager = manager,
            autoCheckUpdatesOnStart = true
        )
        delay(50)

        assertEquals(0, githubCalls)
        assertEquals(0, playCalls)
        assertEquals(1, bazaarCalls)
        assertEquals(DistributionChannel.BAZAAR, vm.uiState.value.distributionChannel)
        assertFalse(vm.isGitHubDirectInstallPermitted())

        val flowState = vm.uiState.value.updateFlowState
        assertTrue(flowState is UpdateFlowState.StoreUpdateAvailable)
        val storeUpdate = flowState as UpdateFlowState.StoreUpdateAvailable
        assertEquals(DistributionChannel.BAZAAR, storeUpdate.channel)
        assertEquals(8L, storeUpdate.availableVersionCode)

        // Dismissing once suppresses duplicate auto notification in same session
        vm.dismissUpdateNotificationLater()
        assertTrue(vm.uiState.value.updateFlowState is UpdateFlowState.Idle)
        vm.checkForUpdates(isManual = false)
        delay(50)
        assertTrue(vm.uiState.value.updateFlowState is UpdateFlowState.Idle)
        assertEquals(0, githubCalls)
    }

    @Test
    fun `cross channel github APK download is strictly blocked for play and bazaar installations`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val fakeRelease = GitHubReleaseInfo(
            tagName = "v2.0.0",
            name = "v2.0.0",
            version = SemanticVersion.parseOrNull("2.0.0")!!,
            isDraft = false,
            isPrerelease = false,
            body = null,
            htmlUrl = null,
            apkAsset = GitHubAsset(
                name = "app-release.apk",
                browserDownloadUrl = "https://github.com/Hamedhba/HBA-certificate-analys/releases/download/v2.0.0/app-release.apk",
                sizeBytes = 2_000_000L,
                contentType = "application/vnd.android.package-archive"
            )
        )

        for (channel in listOf("GOOGLE_PLAY", "BAZAAR")) {
            val manager = UpdateManager(
                channelDetector = DistributionChannelDetector(
                    buildConfigChannelProvider = { channel },
                    installerSourceReader = { null }
                )
            )
            val result = manager.downloadAndVerifyGitHubUpdate(
                context = context,
                release = fakeRelease,
                onProgress = { _, _ -> },
                onVerifying = {}
            )
            assertTrue(result is GitHubDownloadAndVerifyResult.Failed)
        }
    }

    @Test
    fun `each channel builds its own official destination intent without cross-store leakage`() {
        val pkg = "com.hba.crt"

        val playAppIntent = GooglePlayUpdateProvider.buildPlayStoreAppIntent(pkg)
        assertEquals(Intent.ACTION_VIEW, playAppIntent.action)
        assertEquals(Uri.parse("market://details?id=$pkg"), playAppIntent.data)
        assertEquals("com.android.vending", playAppIntent.`package`)

        val playWebIntent = GooglePlayUpdateProvider.buildPlayStoreWebIntent(pkg)
        assertEquals(
            Uri.parse("https://play.google.com/store/apps/details?id=$pkg"),
            playWebIntent.data
        )

        val bazaarAppIntent = BazaarUpdateProvider.buildBazaarAppIntent(pkg)
        assertEquals(Intent.ACTION_VIEW, bazaarAppIntent.action)
        assertEquals(Uri.parse("bazaar://details?id=$pkg"), bazaarAppIntent.data)
        assertEquals("com.farsitel.bazaar", bazaarAppIntent.`package`)

        val bazaarWebIntent = BazaarUpdateProvider.buildBazaarWebIntent(pkg)
        assertEquals(Uri.parse("https://cafebazaar.ir/app/$pkg"), bazaarWebIntent.data)
    }

    @Test
    fun `cross store mismatch blocks automatic updates instead of falling back to another store`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        var githubCalls = 0
        var playCalls = 0
        var bazaarCalls = 0

        val manager = UpdateManager(
            channelDetector = DistributionChannelDetector(
                buildConfigChannelProvider = { "GOOGLE_PLAY" },
                installerSourceReader = { DistributionChannelDetector.BAZAAR_INSTALLER_PACKAGE }
            ),
            gitHubProvider = GitHubUpdateProvider(
                releaseChecker = newGitHubReleaseChecker(onRequested = { githubCalls++ })
            ),
            googlePlayProvider = GooglePlayUpdateProvider(
                playClient = object : PlayStoreUpdateClient {
                    override suspend fun queryUpdateStatus(context: Context): PlayStoreUpdateStatus {
                        playCalls++
                        return PlayStoreUpdateStatus.UpdateAvailable(99, supportsInAppFlow = true)
                    }

                    override fun launchInAppUpdate(
                        context: Context,
                        launcher: ActivityResultLauncher<IntentSenderRequest>
                    ): Boolean = false
                }
            ),
            bazaarProvider = BazaarUpdateProvider(
                bazaarClient = BazaarStoreUpdateClient { _, _ ->
                    bazaarCalls++
                    BazaarUpdateCheckStatus.UpdateAvailable(99)
                }
            )
        )

        val check = manager.checkForUpdates(app, isManual = true)
        assertEquals(0, githubCalls)
        assertEquals(0, playCalls)
        assertEquals(0, bazaarCalls)
        assertTrue(check.outcome is ChannelUpdateCheckResult.Error)
    }
}
