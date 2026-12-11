package ir.hba.crt.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Dangerous
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.hba.crt.R
import ir.hba.crt.model.AnalysisProgress
import ir.hba.crt.model.AnalysisResult
import ir.hba.crt.model.MarkTone
import ir.hba.crt.model.ReportLine
import ir.hba.crt.model.ReportSection
import ir.hba.crt.model.SecurityVerdict
import ir.hba.crt.ui.theme.GoldBright
import ir.hba.crt.ui.theme.GoldMutedContainer
import ir.hba.crt.ui.theme.GoldPrimary
import ir.hba.crt.ui.theme.JetBrainsMonoFontFamily
import ir.hba.crt.ui.theme.NavyBackground
import ir.hba.crt.ui.theme.NavyBorder
import ir.hba.crt.ui.theme.NavySurface
import ir.hba.crt.ui.theme.NavySurfaceElevated
import ir.hba.crt.ui.theme.OnGold
import ir.hba.crt.ui.theme.TextPrimary
import ir.hba.crt.ui.theme.TextSecondary
import ir.hba.crt.ui.theme.TextTechnical
import ir.hba.crt.ui.theme.ToneFailedBg
import ir.hba.crt.ui.theme.ToneFailedFg
import ir.hba.crt.ui.theme.ToneInfoBg
import ir.hba.crt.ui.theme.ToneInfoFg
import ir.hba.crt.ui.theme.ToneRevokedBg
import ir.hba.crt.ui.theme.ToneRevokedFg
import ir.hba.crt.ui.theme.ToneUnknownBg
import ir.hba.crt.ui.theme.ToneUnknownFg
import ir.hba.crt.ui.theme.ToneVerifiedBg
import ir.hba.crt.ui.theme.ToneVerifiedFg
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

    CrtHbaScreen(
        state = state,
        snackbarHostState = snackbarHostState,
        onInputChanged = viewModel::onInputChanged,
        onClearInput = viewModel::clearInput,
        onAnalyzeClick = viewModel::startAnalysis,
        onCancelClick = viewModel::cancelAnalysis,
        onOpenAbout = { viewModel.setAboutVisible(true) },
        onDismissAbout = { viewModel.setAboutVisible(false) },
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
    onOpenAbout: () -> Unit,
    onDismissAbout: () -> Unit,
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

        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .background(bgBrush),
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
        ) { innerPadding ->
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .background(bgBrush)
                    .padding(innerPadding)
                    .imePadding()
            ) {
                val isWide = maxWidth >= 840.dp

                if (isWide) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp, vertical = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(0.43f)
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            HeaderSection(onOpenAbout = onOpenAbout)
                            InputAndProgressCard(
                                inputText = state.inputText,
                                isAnalyzing = state.isAnalyzing,
                                progress = state.progress,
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
                                DetailedReportArea(result = state.result)
                            } else {
                                EmptyReportPlaceholderCard()
                            }
                        }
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
                            HeaderSection(onOpenAbout = onOpenAbout)
                            InputAndProgressCard(
                                inputText = state.inputText,
                                isAnalyzing = state.isAnalyzing,
                                progress = state.progress,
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
                                DetailedReportArea(result = result)
                            }
                            if (state.result == null && state.errorMessageFa == null && !state.isAnalyzing) {
                                EmptyReportPlaceholderCard()
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                        }
                    }
                }
            }
        }

        if (state.showAboutDialog) {
            AboutDialog(onDismiss = onDismissAbout)
        }
    }
}

@Composable
private fun HeaderSection(onOpenAbout: () -> Unit) {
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
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.weight(1f)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.55f)),
                    color = Color(0xFF091627),
                    modifier = Modifier.size(52.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.crt_hba_icon_1796978432391),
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

            OutlinedButton(
                onClick = onOpenAbout,
                border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.45f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldBright),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .heightIn(min = 48.dp)
                    .testTag("about_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Info,
                    contentDescription = stringResource(R.string.cd_about_button),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.action_about),
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

@Composable
private fun InputAndProgressCard(
    inputText: String,
    isAnalyzing: Boolean,
    progress: AnalysisProgress?,
    onInputChanged: (String) -> Unit,
    onClearInput: () -> Unit,
    onAnalyzeClick: () -> Unit,
    onCancelClick: () -> Unit
) {
    val focusManager = LocalFocusManager.current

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
                        .testTag("endpoint_input")
                )
            }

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

@Composable
private fun ErrorBanner(
    errorMessageFa: String?,
    errorDetail: String?
) {
    AnimatedVisibility(visible = errorMessageFa != null) {
        if (errorMessageFa != null) {
            Card(
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = ToneFailedBg),
                border = BorderStroke(1.dp, ToneFailedFg.copy(alpha = 0.55f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("error_card")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Filled.Error,
                        contentDescription = null,
                        tint = ToneFailedFg,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = errorMessageFa,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = TextPrimary
                        )
                        if (!errorDetail.isNullOrBlank()) {
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Text(
                                    text = errorDetail,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = JetBrainsMonoFontFamily
                                    ),
                                    color = ToneFailedFg.copy(alpha = 0.9f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SecuritySummaryCard(result: AnalysisResult) {
    val (bg, fg, icon) = verdictVisuals(result.verdict)

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = bg),
        border = BorderStroke(1.2.dp, fg.copy(alpha = 0.65f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("summary_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(26.dp)
                )
                Column {
                    Text(
                        text = stringResource(R.string.section_summary),
                        style = MaterialTheme.typography.labelMedium,
                        color = fg
                    )
                    Text(
                        text = result.summaryHeadlineFa,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                }
            }

            HorizontalDivider(color = fg.copy(alpha = 0.25f))

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (bullet in result.summaryBulletsFa) {
                    Text(
                        text = "• $bullet",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextTechnical
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuickMetaChip(
                    label = result.tlsProtocol,
                    modifier = Modifier.weight(1f)
                )
                QuickMetaChip(
                    label = "${result.certificates.size} گواهی",
                    modifier = Modifier.weight(0.7f)
                )
            }
        }
    }
}

@Composable
private fun QuickMetaChip(
    label: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = NavySurface.copy(alpha = 0.75f),
        border = BorderStroke(1.dp, NavyBorder),
        modifier = modifier
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
            color = GoldBright,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun ExportActionRow(
    onShareReport: () -> Unit,
    onSaveTxt: () -> Unit,
    onCopyReport: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedButton(
            onClick = onShareReport,
            shape = MaterialTheme.shapes.medium,
            border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.6f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldBright),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("share_report_button")
        ) {
            Icon(
                imageVector = Icons.Filled.Share,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.action_share),
                style = MaterialTheme.typography.labelMedium
            )
        }

        OutlinedButton(
            onClick = onSaveTxt,
            shape = MaterialTheme.shapes.medium,
            border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.6f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldBright),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("save_txt_button")
        ) {
            Icon(
                imageVector = Icons.Filled.Save,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.action_save_txt),
                style = MaterialTheme.typography.labelMedium
            )
        }

        TextButton(
            onClick = onCopyReport,
            colors = ButtonDefaults.textButtonColors(contentColor = TextSecondary),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .heightIn(min = 48.dp)
                .testTag("copy_report_button")
        ) {
            Icon(
                imageVector = Icons.Filled.ContentCopy,
                contentDescription = stringResource(R.string.action_copy),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun DetailedReportArea(result: AnalysisResult) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("report_container"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = stringResource(R.string.section_report),
            style = MaterialTheme.typography.titleMedium,
            color = GoldBright,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        SelectionContainer {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                for (section in result.reportSections) {
                    ReportSectionCard(section = section)
                }
            }
        }
    }
}

@Composable
private fun ReportSectionCard(section: ReportSection) {
    val (badgeBg, accentColor) = toneColors(section.tone)

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = NavySurface),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = badgeBg
            ) {
                Text(
                    text = section.titleFa,
                    style = MaterialTheme.typography.titleMedium,
                    fontSize = 15.sp,
                    color = accentColor,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (line in section.lines) {
                    ReportLineRow(line = line)
                }
            }
        }
    }
}

@Composable
private fun ReportLineRow(line: ReportLine) {
    val (_, lineColor) = toneColors(line.tone)
    val valueColor = if (line.tone == MarkTone.INFO) TextTechnical else lineColor

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        if (line.labelFa != null) {
            Text(
                text = line.labelFa,
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary
            )
        }

        val valueStyle = if (line.isMonospace) {
            MaterialTheme.typography.bodySmall.copy(
                fontFamily = JetBrainsMonoFontFamily,
                lineHeight = 19.sp
            )
        } else {
            MaterialTheme.typography.bodyMedium
        }

        if (line.isLtrValue) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = NavySurfaceElevated.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = line.value,
                        style = valueStyle,
                        color = valueColor,
                        textAlign = TextAlign.Start,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        } else {
            Text(
                text = line.value,
                style = valueStyle,
                color = valueColor
            )
        }
    }
}

@Composable
private fun EmptyReportPlaceholderCard() {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = NavySurface),
        border = BorderStroke(1.dp, NavyBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = GoldMutedContainer
            ) {
                Icon(
                    imageVector = Icons.Filled.Shield,
                    contentDescription = null,
                    tint = GoldPrimary,
                    modifier = Modifier
                        .padding(14.dp)
                        .size(34.dp)
                )
            }
            Text(
                text = "آماده تحلیل گواهی HTTPS",
                style = MaterialTheme.typography.titleMedium,
                color = GoldBright,
                textAlign = TextAlign.Center
            )
            Text(
                text = "نشانی دامنه، IP یا آدرس https:// را وارد کنید تا اتصال TLS برقرار شده، زنجیره اعتماد سیستم، تطابق نام میزبان، جزئیات کامل X.509 و وضعیت ابطال OCSP/CRL بررسی شود.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                textAlign = TextAlign.Center
            )
        }
    }
}

private fun verdictVisuals(verdict: SecurityVerdict): Triple<Color, Color, ImageVector> {
    return when (verdict) {
        SecurityVerdict.VERIFIED -> Triple(ToneVerifiedBg, ToneVerifiedFg, Icons.Filled.CheckCircle)
        SecurityVerdict.QUALIFIED_UNKNOWN_REVOCATION -> Triple(ToneUnknownBg, ToneUnknownFg, Icons.Filled.HelpOutline)
        SecurityVerdict.FAILED -> Triple(ToneFailedBg, ToneFailedFg, Icons.Filled.Warning)
        SecurityVerdict.REVOKED -> Triple(ToneRevokedBg, ToneRevokedFg, Icons.Filled.Dangerous)
    }
}

private fun toneColors(tone: MarkTone): Pair<Color, Color> {
    return when (tone) {
        MarkTone.VERIFIED -> ToneVerifiedBg to ToneVerifiedFg
        MarkTone.FAILED -> ToneFailedBg to ToneFailedFg
        MarkTone.REVOKED -> ToneRevokedBg to ToneRevokedFg
        MarkTone.UNKNOWN -> ToneUnknownBg to ToneUnknownFg
        MarkTone.INFO -> ToneInfoBg to ToneInfoFg
    }
}
