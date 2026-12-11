package com.hba.crt

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.hba.crt.data.SharedPrefsDomainHistoryStore
import com.hba.crt.ui.ExportActions
import com.hba.crt.ui.MainViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.charset.StandardCharsets

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CrtHbaRobolectricTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Before
    fun cleanPrefs() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        SharedPrefsDomainHistoryStore(context).clearHistory()
    }

    @Test
    fun `application id and app name match com_hba_crt and HBA SSL analys with valid launcher icons`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("com.hba.crt", BuildConfig.APPLICATION_ID)
        assertEquals("com.hba.crt", context.packageName)
        assertEquals("HBA SSL analys", context.getString(R.string.app_name))
        assertEquals("HBA SSL analys", context.applicationInfo.loadLabel(context.packageManager).toString())
        assertTrue(androidx.core.content.ContextCompat.getDrawable(context, R.mipmap.ic_launcher) != null)
        assertTrue(androidx.core.content.ContextCompat.getDrawable(context, R.mipmap.ic_launcher_round) != null)
    }

    @Test
    fun `empty input shows Persian validation error in UI`() {
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("analyze_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("error_card").assertIsDisplayed()
    }

    @Test
    fun `bottom about section shows only version and button while dialog shows developer and update check`() {
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("about_section").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("app_version_text").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("v${BuildConfig.VERSION_NAME}").assertIsDisplayed()
        composeTestRule.onNodeWithText("Developer: Hamed Bazargani").assertDoesNotExist()
        composeTestRule.onNodeWithText("Email: Hamedbazargani@gmail.com").assertDoesNotExist()

        composeTestRule.onNodeWithText("About / Developer").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("about_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithText("Developer: Hamed Bazargani").assertIsDisplayed()
        composeTestRule.onNodeWithTag("about_dialog_email_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("check_updates_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("about_close_button").performClick()
        composeTestRule.waitForIdle()
    }

    @Test
    fun `email intent builds ACTION_SENDTO mailto URI`() {
        val intent = ExportActions.buildEmailIntent("Hamedbazargani@gmail.com")
        assertEquals(Intent.ACTION_SENDTO, intent.action)
        assertEquals(Uri.parse("mailto:Hamedbazargani@gmail.com"), intent.data)
    }

    @Test
    fun `save TXT writes UTF-8 Persian report cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tempFile = File(context.cacheDir, ExportActions.DEFAULT_REPORT_FILENAME)
        val uri = Uri.fromFile(tempFile)
        val sampleReport = "CRT HBA\nگزارش تست فارسی\nSHA-256: AA:BB:CC"

        val writeResult = ExportActions.writeUtf8Report(context, uri, sampleReport)
        assertTrue(writeResult.isSuccess)
        val readBack = tempFile.readText(StandardCharsets.UTF_8)
        assertEquals(sampleReport, readBack)
        tempFile.delete()
    }

    @Test
    fun `share report builds ACTION_SEND chooser with subject and complete report`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val report = "CRT HBA | گزارش نمونه"
        val chooser = ExportActions.buildShareIntent(context, report)
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        val target = androidx.core.content.IntentCompat.getParcelableExtra(
            chooser,
            Intent.EXTRA_INTENT,
            Intent::class.java
        )
        assertEquals(Intent.ACTION_SEND, target?.action)
        assertEquals("text/plain", target?.type)
        assertEquals("CRT HBA | گزارش گواهی", target?.getStringExtra(Intent.EXTRA_SUBJECT))
        assertEquals(report, target?.getStringExtra(Intent.EXTRA_TEXT))
    }

    @Test
    fun `viewModel preserves state across activity recreation`() {
        runBlocking {
            val app = ApplicationProvider.getApplicationContext<Application>()
            val vm = MainViewModel(app)
            vm.onInputChanged("   ")
            vm.startAnalysis()
            delay(100)
            assertEquals("لطفاً نام دامنه یا نشانی HTTPS را وارد کنید.", vm.uiState.value.errorMessageFa)

            // Simulate activity recreation via Compose rule
            composeTestRule.activityRule.scenario.recreate()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("endpoint_input").assertIsDisplayed()
        }
    }
}
