package com.hba.crt

import android.app.Application
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.hba.crt.BuildConfig
import com.hba.crt.crypto.CertificateInspector
import com.hba.crt.data.DomainHistoryEntry
import com.hba.crt.data.SharedPrefsDomainHistoryStore
import com.hba.crt.engine.Analyzer
import com.hba.crt.engine.NetworkConnectivityChecker
import com.hba.crt.model.AnalysisResult
import com.hba.crt.model.CrlCheckOutcome
import com.hba.crt.model.CrlResult
import com.hba.crt.model.HostnameVerificationResult
import com.hba.crt.model.HostnameVerificationStatus
import com.hba.crt.model.OcspCheckOutcome
import com.hba.crt.model.OcspResult
import com.hba.crt.model.ParsedEndpoint
import com.hba.crt.model.RevocationResult
import com.hba.crt.model.RevocationState
import com.hba.crt.model.TrustValidationResult
import com.hba.crt.report.ReportGenerator
import com.hba.crt.ui.CrtHbaRoute
import com.hba.crt.ui.CrtHbaScreen
import com.hba.crt.ui.MainUiState
import com.hba.crt.ui.MainViewModel
import com.hba.crt.ui.UpdateFlowState
import com.hba.crt.ui.theme.CrtHbaTheme
import com.hba.crt.updater.GitHubAsset
import com.hba.crt.updater.GitHubReleaseChecker
import com.hba.crt.updater.GitHubReleaseInfo
import com.hba.crt.updater.RawHttpResponse
import com.hba.crt.updater.SemanticVersion
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertTrue
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Date
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CrtHbaScreenUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `analysis result renders SSL Certificate Information card with prominent expiration`() {
        val (rootCert, rootKey) = TestPkiFixtures.createSelfSignedRoot("Root Test CA")
        val (leafCert, _) = TestPkiFixtures.createLeafCert(
            cn = "ssl.example.com",
            issuerCert = rootCert,
            issuerKeyPair = rootKey,
            dnsSans = listOf("ssl.example.com"),
            notBefore = Date(System.currentTimeMillis() - 10L * 86_400_000L),
            notAfter = Date(System.currentTimeMillis() + 12L * 86_400_000L)
        )
        val now = Date()
        val inspected = CertificateInspector.inspectChain(listOf(leafCert, rootCert), now)
        val sslInfo = CertificateInspector.extractSslCertificateInfo(leafCert, now, Locale.US)
        val endpoint = ParsedEndpoint(
            originalInput = "ssl.example.com",
            normalizedHost = "ssl.example.com",
            asciiHost = "ssl.example.com",
            port = 443,
            isIpAddress = false,
            isIpv6 = false
        )
        val hostnameRes = HostnameVerificationResult(
            status = HostnameVerificationStatus.VERIFIED,
            matchedBy = "SAN DNS",
            matchedPattern = "ssl.example.com",
            explanationFa = "تأیید شد"
        )
        val trustRes = TrustValidationResult(
            isTrustedBySystem = true,
            chainLength = 2,
            chainOrderValid = true,
            chainOrderNoteFa = "معتبر"
        )
        val revRes = RevocationResult(
            overallState = RevocationState.UNKNOWN,
            summaryFa = "نامشخص",
            ocsp = OcspResult(OcspCheckOutcome.NO_ENDPOINT, RevocationState.UNKNOWN, detailFa = "ندارد"),
            crl = CrlResult(CrlCheckOutcome.UNKNOWN, RevocationState.UNKNOWN, detailFa = "ندارد")
        )
        val built = ReportGenerator.build(
            endpoint = endpoint,
            analyzedAtMillis = now.time,
            resolvedIpAddress = "93.184.216.34",
            tlsProtocol = "TLSv1.3",
            cipherSuite = "TLS_AES_256_GCM_SHA384",
            chainCollected = true,
            certificates = inspected,
            sslCertificateInfo = sslInfo,
            hostnameVerification = hostnameRes,
            trustValidation = trustRes,
            revocation = revRes
        )
        val analysisResult = AnalysisResult(
            endpoint = endpoint,
            analyzedAtMillis = now.time,
            resolvedIpAddress = "93.184.216.34",
            tlsProtocol = "TLSv1.3",
            cipherSuite = "TLS_AES_256_GCM_SHA384",
            chainCollected = true,
            certificates = inspected,
            sslCertificateInfo = sslInfo,
            hostnameVerification = hostnameRes,
            trustValidation = trustRes,
            revocation = revRes,
            verdict = built.verdict,
            summaryHeadlineFa = built.summaryHeadlineFa,
            summaryBulletsFa = built.summaryBulletsFa,
            reportSections = built.sections,
            plainTextReport = built.plainTextReport
        )

        composeTestRule.setContent {
            CrtHbaTheme {
                CrtHbaScreen(
                    state = MainUiState(
                        inputText = "ssl.example.com",
                        result = analysisResult,
                        domainHistory = listOf(DomainHistoryEntry("ssl.example.com", now.time))
                    ),
                    snackbarHostState = SnackbarHostState(),
                    onInputChanged = {},
                    onClearInput = {},
                    onAnalyzeClick = {},
                    onCancelClick = {},
                    onSelectHistoryDomain = { _, _ -> },
                    onRequestClearHistory = {},
                    onDismissClearHistory = {},
                    onConfirmClearHistory = {},
                    onOpenAbout = {},
                    onDismissAbout = {},
                    onEmailDeveloper = {},
                    onShareReport = {},
                    onSaveTxt = {},
                    onCopyReport = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("ssl_certificate_info_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("ssl_expiration_highlight").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("SSL Certificate Information").performScrollTo().assertIsDisplayed()
        composeTestRule.onAllNodesWithText(sslInfo.issuerCaName).onFirst().performScrollTo().assertIsDisplayed()
        composeTestRule.onAllNodesWithText(sslInfo.validUntilFormatted).onFirst().performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("about_section").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `history UI populates input and clears with confirmation dialog`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val store = SharedPrefsDomainHistoryStore(app)
        store.clearHistory()
        store.recordDomain("saved.example.org", 123456L)

        val viewModel = MainViewModel(app)
        composeTestRule.setContent {
            CrtHbaTheme {
                CrtHbaRoute(viewModel = viewModel)
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("history_dropdown_toggle").performScrollTo().assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("history_list").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("history_item_0").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("endpoint_input").performScrollTo().assertTextContains("saved.example.org")

        composeTestRule.onNodeWithTag("clear_history_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("clear_history_confirm_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("confirm_clear_history_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("history_dropdown_toggle").assertDoesNotExist()
        assertTrue(store.loadHistory().isEmpty())
    }

    @Test
    fun `manual check for updates shows latest version message inside About dialog`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val upToDateChecker = GitHubReleaseChecker(
            transport = {
                RawHttpResponse(
                    statusCode = 200,
                    body = """{"tag_name":"v${BuildConfig.VERSION_NAME}","draft":false,"prerelease":false,"assets":[]}"""
                )
            }
        )
        val viewModel = MainViewModel(
            application = app,
            connectivityChecker = NetworkConnectivityChecker { true },
            analyzer = Analyzer(),
            ioDispatcher = Dispatchers.Unconfined,
            historyRepository = SharedPrefsDomainHistoryStore(app),
            releaseChecker = upToDateChecker,
            autoCheckUpdatesOnStart = false
        )

        composeTestRule.setContent {
            CrtHbaTheme {
                CrtHbaRoute(viewModel = viewModel)
            }
        }

        composeTestRule.onNodeWithTag("about_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("check_updates_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("update_check_status_text").assertIsDisplayed()
        composeTestRule.onNodeWithText("You are using the latest version.").assertIsDisplayed()
    }

    @Test
    fun `update available dialog shows Update Now and Later and suppresses repeat in session`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val newerReleaseChecker = GitHubReleaseChecker(
            transport = {
                RawHttpResponse(
                    statusCode = 200,
                    body = """
                        {
                          "tag_name": "v9.9.9",
                          "name": "v9.9.9",
                          "draft": false,
                          "prerelease": false,
                          "assets": [
                            {
                              "name": "crt-hba-v9.9.9.apk",
                              "browser_download_url": "https://github.com/Hamedhba/HBA-certificate-analys/releases/download/v9.9.9/crt-hba-v9.9.9.apk",
                              "size": 2048000
                            }
                          ]
                        }
                    """.trimIndent()
                )
            },
            installedVersionProvider = { "1.0.2" }
        )
        val viewModel = MainViewModel(
            application = app,
            connectivityChecker = NetworkConnectivityChecker { true },
            analyzer = Analyzer(),
            ioDispatcher = Dispatchers.Unconfined,
            historyRepository = SharedPrefsDomainHistoryStore(app),
            releaseChecker = newerReleaseChecker,
            autoCheckUpdatesOnStart = true
        )

        composeTestRule.setContent {
            CrtHbaTheme {
                CrtHbaRoute(viewModel = viewModel)
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("update_available_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithText("Update Now").assertIsDisplayed()
        composeTestRule.onNodeWithText("Later").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("update_available_dialog").assertDoesNotExist()

        // Non-manual check in same session must not nag again for same tag
        viewModel.checkForUpdates(isManual = false)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("update_available_dialog").assertDoesNotExist()
    }

    @Test
    fun `ready to save state offers manual APK save and GitHub release page without install permission dialogs`() {
        val release = GitHubReleaseInfo(
            tagName = "v2.0.0",
            name = "v2.0.0",
            version = SemanticVersion.parseOrNull("2.0.0")!!,
            isDraft = false,
            isPrerelease = false,
            body = null,
            htmlUrl = null,
            apkAsset = GitHubAsset(
                name = "crt-hba.apk",
                browserDownloadUrl = "https://github.com/Hamedhba/HBA-certificate-analys/releases/download/v2.0.0/crt-hba.apk",
                sizeBytes = 1024L,
                contentType = null
            )
        )
        composeTestRule.setContent {
            CrtHbaTheme {
                CrtHbaScreen(
                    state = MainUiState(
                        updateFlowState = UpdateFlowState.ReadyToSave(
                            release = release,
                            apkFile = File("/tmp/dummy.apk"),
                            sha256Hex = "abcdef1234567890abcdef1234567890"
                        )
                    ),
                    snackbarHostState = SnackbarHostState(),
                    onInputChanged = {},
                    onClearInput = {},
                    onAnalyzeClick = {},
                    onCancelClick = {},
                    onSelectHistoryDomain = { _, _ -> },
                    onRequestClearHistory = {},
                    onDismissClearHistory = {},
                    onConfirmClearHistory = {},
                    onOpenAbout = {},
                    onDismissAbout = {},
                    onEmailDeveloper = {},
                    onShareReport = {},
                    onSaveTxt = {},
                    onCopyReport = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("save_apk_ready_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("save_apk_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("open_github_release_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("cancel_save_apk_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("unknown_sources_dialog").assertDoesNotExist()
        composeTestRule.onNodeWithTag("install_confirm_dialog").assertDoesNotExist()
    }
}
