package ir.hba.crt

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
import ir.hba.crt.crypto.CertificateInspector
import ir.hba.crt.data.DomainHistoryEntry
import ir.hba.crt.data.SharedPrefsDomainHistoryStore
import ir.hba.crt.model.AnalysisResult
import ir.hba.crt.model.CrlCheckOutcome
import ir.hba.crt.model.CrlResult
import ir.hba.crt.model.HostnameVerificationResult
import ir.hba.crt.model.HostnameVerificationStatus
import ir.hba.crt.model.OcspCheckOutcome
import ir.hba.crt.model.OcspResult
import ir.hba.crt.model.ParsedEndpoint
import ir.hba.crt.model.RevocationResult
import ir.hba.crt.model.RevocationState
import ir.hba.crt.model.TrustValidationResult
import ir.hba.crt.report.ReportGenerator
import ir.hba.crt.ui.CrtHbaRoute
import ir.hba.crt.ui.CrtHbaScreen
import ir.hba.crt.ui.MainUiState
import ir.hba.crt.ui.MainViewModel
import ir.hba.crt.ui.theme.CrtHbaTheme
import org.junit.Assert.assertTrue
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
}
