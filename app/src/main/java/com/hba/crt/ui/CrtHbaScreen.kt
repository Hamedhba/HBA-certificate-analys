package com.hba.crt.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hba.crt.BuildConfig
import com.hba.crt.R
import com.hba.crt.data.DomainHistoryEntry
import com.hba.crt.model.AnalysisProgress
import com.hba.crt.ui.theme.GoldBright
import com.hba.crt.ui.theme.GoldMutedContainer
import com.hba.crt.ui.theme.GoldPrimary
import com.hba.crt.ui.theme.JetBrainsMonoFontFamily
import com.hba.crt.ui.theme.NavyBackground
import com.hba.crt.ui.theme.NavyBorder
import com.hba.crt.ui.theme.NavySurface
import com.hba.crt.ui.theme.NavySurfaceElevated
import com.hba.crt.ui.theme.OnGold
import com.hba.crt.ui.theme.TextPrimary
import com.hba.crt.ui.theme.TextSecondary
import com.hba.crt.ui.theme.ToneFailedFg
import com.hba.crt.updater.ApkInstaller
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun CrtHbaRoute(viewModel: MainViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    val saveDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        val report = state.result?.plainTextReport
        if (uri == null) {
            coroutineScope.launch {
                snackbarHostState.showSnackbar(context.getString(R.string.msg_save_cancelled))
            }
            return@rememberLauncherForActivityResult
        }
        if (report.isNullOrEmpty()) return@rememberLauncherForActivityResult

        val saveResult = ExportActions.writeUtf8Report(context, uri, report)
        coroutineScope.launch {
            if (saveResult.isSuccess) {
                snackbarHostState.showSnackbar(context.getString(R.string.msg_report_saved))
            } else {
                snackbarHostState.showSnackbar(context.getString(R.string.msg_save_error))
            }
        }
    }

    val unknownSourcesSettingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.setUnknownSourcesDialogVisible(false)
        val ready = state.updateFlowState as? UpdateFlowState.ReadyToInstall
        if (BuildConfig.CAN_INSTALL_APKS &&
            ready != null &&
            viewModel.isGitHubDirectInstallPermitted() &&
            ApkInstaller.canRequestPackageInstalls(context)
        ) {
            val launched = ApkInstaller.launchOfficialPackageInstaller(context, ready.apkFile)
            if (!launched) {
                coroutineScope.launch {
                    snackbarHostState.showSnackbar(context.getString(R.string.update_installer_error))
                }
            } else {
                viewModel.dismissUpdateFlow()
            }
        }
    }

    val playInAppUpdateLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            viewModel.dismissUpdateFlow()
        }
    }

    val openDeveloperEmail: () -> Unit = {
        val email = context.getString(R.string.about_email_address)
        val launched = ExportActions.launchEmail(context, email)
        if (!launched) {
            coroutineScope.launch {
                snackbarHostState.showSnackbar(context.getString(R.string.msg_email_error))
            }
        }
    }

    val handleConfirmInstall: () -> Unit = {
        val ready = state.updateFlowState as? UpdateFlowState.ReadyToInstall
        if (BuildConfig.CAN_INSTALL_APKS && ready != null && viewModel.isGitHubDirectInstallPermitted()) {
            if (ApkInstaller.canRequestPackageInstalls(context)) {
                val launched = ApkInstaller.launchOfficialPackageInstaller(context, ready.apkFile)
                if (!launched) {
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(context.getString(R.string.update_installer_error))
                    }
                } else {
                    viewModel.dismissUpdateFlow()
                }
            } else {
                viewModel.setUnknownSourcesDialogVisible(true)
            }
        }
    }

    val handleOpenStoreDestination: () -> Unit = {
        val opened = viewModel.openStoreUpdateDestination(context)
        if (!opened) {
            coroutineScope.launch {
                snackbarHostState.showSnackbar(context.getString(R.string.update_store_open_error))
            }
        } else {
            viewModel.dismissUpdateFlow()
        }
    }

    val handleStoreUpdateNow: () -> Unit = {
        val storeState = state.updateFlowState as? UpdateFlowState.StoreUpdateAvailable
        if (storeState != null) {
            val launchedInApp = storeState.supportsInAppFlow &&
                viewModel.launchPlayInAppUpdateIfSupported(context, playInAppUpdateLauncher)
            if (!launchedInApp) {
                handleOpenStoreDestination()
            } else {
                viewModel.dismissUpdateFlow()
            }
        }
    }

    CrtHbaScreen(
        state = state,
        snackbarHostState = snackbarHostState,
        onInputChanged = viewModel::onInputChanged,
        onClearInput = viewModel::clearInput,
        onAnalyzeClick = viewModel::startAnalysis,
        onCancelClick = viewModel::cancelAnalysis,
        onSelectHistoryDomain = viewModel::selectHistoryDomain,
        onRequestClearHistory = viewModel::requestClearHistory,
        onDismissClearHistory = viewModel::dismissClearHistory,
        onConfirmClearHistory = viewModel::confirmClearHistory,
        onOpenAbout = { viewModel.setAboutVisible(true) },
        onDismissAbout = { viewModel.setAboutVisible(false) },
        onEmailDeveloper = openDeveloperEmail,
        onCheckForUpdates = { viewModel.checkForUpdates(isManual = true) },
        onStoreStatusActionClick = handleOpenStoreDestination,
        onUpdateNow = viewModel::startUpdateDownload,
        onStoreUpdateNow = handleStoreUpdateNow,
        onUpdateLater = viewModel::dismissUpdateNotificationLater,
        onCancelDownload = viewModel::cancelUpdateDownload,
        onConfirmInstall = handleConfirmInstall,
        onOpenUnknownSourcesSettings = {
            if (BuildConfig.CAN_INSTALL_APKS && viewModel.isGitHubDirectInstallPermitted()) {
                unknownSourcesSettingsLauncher.launch(
                    ApkInstaller.buildManageUnknownSourcesIntent(context)
                )
            }
        },
        onDismissUnknownSourcesDialog = { viewModel.setUnknownSourcesDialogVisible(false) },
        onDismissUpdateError = viewModel::dismissUpdateFlow,
        onShareReport = {
            val report = state.result?.plainTextReport ?: return@CrtHbaScreen
            val ok = ExportActions.launchShareReport(context, report)
            if (!ok) {
                coroutineScope.launch {
                    snackbarHostState.showSnackbar(context.getString(R.string.msg_share_error))
                }
            }
        },
        onSaveTxt = {
            if (state.result != null) {
                saveDocumentLauncher.launch(ExportActions.DEFAULT_REPORT_FILENAME)
            }
        },
        onCopyReport = {
            val report = state.result?.plainTextReport ?: return@CrtHbaScreen
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText("CRT HBA Report", report))
            coroutineScope.launch {
                snackbarHostState.showSnackbar(context.getString(R.string.msg_copied))
            }
        }
    )
}

@Composable
fun CrtHbaScreen(
    state: MainUiState,
    snackbarHostState: SnackbarHostState,
    onInputChanged: (String) -> Unit,
    onClearInput: () -> Unit,
    onAnalyzeClick: () -> Unit,
    onCancelClick: () -> Unit,
    onSelectHistoryDomain: (String, Boolean) -> Unit,
    onRequestClearHistory: () -> Unit,
    onDismissClearHistory: () -> Unit,
    onConfirmClearHistory: () -> Unit,
    onOpenAbout: () -> Unit,
    onDismissAbout: () -> Unit,
    onEmailDeveloper: () -> Unit,
    onCheckForUpdates: () -> Unit = {},
    onStoreStatusActionClick: () -> Unit = {},
    onUpdateNow: () -> Unit = {},
    onStoreUpdateNow: () -> Unit = {},
    onUpdateLater: () -> Unit = {},
    onCancelDownload: () -> Unit = {},
    onConfirmInstall: () -> Unit = {},
    onOpenUnknownSourcesSettings: () -> Unit = {},
    onDismissUnknownSourcesDialog: () -> Unit = {},
    onDismissUpdateError: () -> Unit = {},
    onShareReport: () -> Unit,
    onSaveTxt: () -> Unit,
    onCopyReport: () -> Unit
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        val bgBrush = remember {
            Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF0B182E),
                    NavyBackground,
                    Color(0xFF060D1A)
                )
            )
        }
        var historyExpanded by rememberSaveable { mutableStateOf(false) }
        val appVersionText = "v${BuildConfig.VERSION_NAME}"

        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .background(bgBrush),
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout),
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.imePadding()
                )
            }
        ) { innerPadding ->
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .background(bgBrush)
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding)
                    .imePadding()
            ) {
                val isWide = maxWidth >= 840.dp && maxHeight >= 480.dp

                if (isWide) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(20.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(0.43f)
                                    .fillMaxHeight()
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                HeaderSection()
                                InputAndProgressCard(
                                    inputText = state.inputText,
                                    isAnalyzing = state.isAnalyzing,
                                    progress = state.progress,
                                    domainHistory = state.domainHistory,
                                    historyExpanded = historyExpanded,
                                    onToggleHistory = { historyExpanded = !historyExpanded },
                                    onSelectHistoryDomain = { domain, analyzeNow ->
                                        onSelectHistoryDomain(domain, analyzeNow)
                                        historyExpanded = false
                                    },
                                    onRequestClearHistory = onRequestClearHistory,
                                    onInputChanged = onInputChanged,
                                    onClearInput = onClearInput,
                                    onAnalyzeClick = onAnalyzeClick,
                                    onCancelClick = onCancelClick
                                )
                                ErrorBanner(
                                    errorMessageFa = state.errorMessageFa,
                                    errorDetail = state.errorDetail
                                )
                                state.result?.let { result ->
                                    SecuritySummaryCard(result = result)
                                    ExportActionRow(
                                        onShareReport = onShareReport,
                                        onSaveTxt = onSaveTxt,
                                        onCopyReport = onCopyReport
                                    )
                                }
                            }

                            Column(
                                modifier = Modifier
                                    .weight(0.57f)
                                    .fillMaxHeight()
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                if (state.result != null) {
                                    state.result.sslCertificateInfo?.let { sslInfo ->
                                        SslCertificateInfoCard(info = sslInfo)
                                    }
                                    DetailedReportArea(result = state.result)
                                } else {
                                    EmptyReportPlaceholderCard()
                                }
                            }
                        }

                        AboutSectionCard(
                            versionText = appVersionText,
                            onOpenAboutDialog = onOpenAbout
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 680.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            HeaderSection()
                            InputAndProgressCard(
                                inputText = state.inputText,
                                isAnalyzing = state.isAnalyzing,
                                progress = state.progress,
                                domainHistory = state.domainHistory,
                                historyExpanded = historyExpanded,
                                onToggleHistory = { historyExpanded = !historyExpanded },
                                onSelectHistoryDomain = { domain, analyzeNow ->
                                    onSelectHistoryDomain(domain, analyzeNow)
                                    historyExpanded = false
                                },
                                onRequestClearHistory = onRequestClearHistory,
                                onInputChanged = onInputChanged,
                                onClearInput = onClearInput,
                                onAnalyzeClick = onAnalyzeClick,
                                onCancelClick = onCancelClick
                            )
                            ErrorBanner(
                                errorMessageFa = state.errorMessageFa,
                                errorDetail = state.errorDetail
                            )
                            state.result?.let { result ->
                                SecuritySummaryCard(result = result)
                                ExportActionRow(
                                    onShareReport = onShareReport,
                                    onSaveTxt = onSaveTxt,
                                    onCopyReport = onCopyReport
                                )
                                result.sslCertificateInfo?.let { sslInfo ->
                                    SslCertificateInfoCard(info = sslInfo)
                                }
                                DetailedReportArea(result = result)
                            }
                            if (state.result == null && state.errorMessageFa == null && !state.isAnalyzing) {
                                EmptyReportPlaceholderCard()
                            }
                            AboutSectionCard(
                                versionText = appVersionText,
                                onOpenAboutDialog = onOpenAbout
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                        }
                    }
                }
            }
        }

        if (state.showClearHistoryConfirm) {
            ClearHistoryConfirmDialog(
                onConfirm = onConfirmClearHistory,
                onDismiss = onDismissClearHistory
            )
        }

        if (state.showAboutDialog) {
            AboutDialog(
                distributionChannel = state.distributionChannel,
                isCheckingUpdate = state.isCheckingUpdate,
                updateStatusMessage = state.updateCheckStatusMessage,
                updateStatusIsError = state.updateCheckStatusIsError,
                updateStatusActionLabel = state.updateCheckStatusActionLabel,
                onStoreStatusActionClick = onStoreStatusActionClick,
                onEmailClick = onEmailDeveloper,
                onCheckForUpdates = onCheckForUpdates,
                onDismiss = onDismissAbout
            )
        }

        UpdateFlowDialogs(
            updateFlowState = state.updateFlowState,
            showUnknownSourcesPermissionDialog = state.showUnknownSourcesPermissionDialog,
            onUpdateNow = onUpdateNow,
            onStoreUpdateNow = onStoreUpdateNow,
            onLater = onUpdateLater,
            onCancelDownload = onCancelDownload,
            onConfirmInstall = onConfirmInstall,
            onOpenUnknownSourcesSettings = onOpenUnknownSourcesSettings,
            onDismissUnknownSourcesDialog = onDismissUnknownSourcesDialog,
            onDismissError = onDismissUpdateError
        )
    }
}

@Composable
private fun HeaderSection() {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = NavySurface,
        border = BorderStroke(1.dp, NavyBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.55f)),
                color = Color(0xFF07182C),
                modifier = Modifier.size(52.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.hba_ssl_analys_icon_1796984810375),
                    contentDescription = stringResource(R.string.cd_app_emblem),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(14.dp))
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineMedium,
                        color = GoldBright
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = GoldMutedContainer
                    ) {
                        Text(
                            text = stringResource(R.string.app_subtitle),
                            style = MaterialTheme.typography.labelMedium,
                            color = GoldPrimary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.app_description),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun InputAndProgressCard(
    inputText: String,
    isAnalyzing: Boolean,
    progress: AnalysisProgress?,
    domainHistory: List<DomainHistoryEntry>,
    historyExpanded: Boolean,
    onToggleHistory: () -> Unit,
    onSelectHistoryDomain: (String, Boolean) -> Unit,
    onRequestClearHistory: () -> Unit,
    onInputChanged: (String) -> Unit,
    onClearInput: () -> Unit,
    onAnalyzeClick: () -> Unit,
    onCancelClick: () -> Unit
) {
    val focusManager = LocalFocusManager.current
    val inputBringIntoViewRequester = remember { BringIntoViewRequester() }
    var isInputFocused by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val imeBottomPx = WindowInsets.ime.getBottom(density)

    LaunchedEffect(isInputFocused, imeBottomPx, inputText) {
        if (isInputFocused) {
            delay(50)
            inputBringIntoViewRequester.bringIntoView()
        }
    }

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = NavySurface),
        border = BorderStroke(1.dp, NavyBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.input_label),
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = onInputChanged,
                    singleLine = true,
                    enabled = !isAnalyzing,
                    placeholder = {
                        Text(
                            text = stringResource(R.string.input_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary.copy(alpha = 0.7f),
                            textAlign = TextAlign.Start
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Lock,
                            contentDescription = null,
                            tint = GoldPrimary
                        )
                    },
                    trailingIcon = {
                        if (inputText.isNotEmpty() && !isAnalyzing) {
                            IconButton(
                                onClick = onClearInput,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("clear_input_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Clear,
                                    contentDescription = stringResource(R.string.cd_clear_input),
                                    tint = TextSecondary
                                )
                            }
                        }
                    },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        color = TextPrimary
                    ),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Search,
                        autoCorrectEnabled = false
                    ),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            focusManager.clearFocus()
                            onAnalyzeClick()
                        }
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = GoldPrimary,
                        unfocusedBorderColor = NavyBorder,
                        focusedContainerColor = NavySurfaceElevated,
                        unfocusedContainerColor = NavySurfaceElevated,
                        disabledContainerColor = NavySurfaceElevated.copy(alpha = 0.6f),
                        cursorColor = GoldBright
                    ),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .bringIntoViewRequester(inputBringIntoViewRequester)
                        .onFocusChanged { focusState ->
                            isInputFocused = focusState.isFocused
                        }
                        .testTag("endpoint_input")
                )
            }

            DomainHistoryPanel(
                history = domainHistory,
                expanded = historyExpanded,
                isAnalyzing = isAnalyzing,
                onToggleExpanded = onToggleHistory,
                onSelectDomain = onSelectHistoryDomain,
                onRequestClearHistory = onRequestClearHistory
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = {
                        focusManager.clearFocus()
                        onAnalyzeClick()
                    },
                    enabled = !isAnalyzing,
                    shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GoldPrimary,
                        contentColor = OnGold,
                        disabledContainerColor = GoldPrimary.copy(alpha = 0.45f),
                        disabledContentColor = OnGold.copy(alpha = 0.7f)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .testTag("analyze_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isAnalyzing) "در حال آنالیز..." else stringResource(R.string.action_analyze),
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                if (isAnalyzing) {
                    OutlinedButton(
                        onClick = onCancelClick,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, ToneFailedFg.copy(alpha = 0.6f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ToneFailedFg),
                        modifier = Modifier
                            .heightIn(min = 52.dp)
                            .testTag("cancel_button")
                    ) {
                        Text(
                            text = stringResource(R.string.action_cancel),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }

            AnimatedVisibility(visible = isAnalyzing) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    LinearProgressIndicator(
                        color = GoldPrimary,
                        trackColor = NavySurfaceElevated,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .testTag("progress_indicator")
                    )
                    Text(
                        text = progress?.let { "مرحله ${it.stepIndex} از ${it.totalSteps}: ${it.messageFa}" }
                            ?: "در حال اتصال و بررسی گواهی...",
                        style = MaterialTheme.typography.bodySmall,
                        color = GoldBright,
                        modifier = Modifier.testTag("progress_status_text")
                    )
                }
            }
        }
    }
}
