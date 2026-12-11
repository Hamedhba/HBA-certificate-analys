package com.hba.crt.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Dangerous
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hba.crt.R
import com.hba.crt.model.AnalysisResult
import com.hba.crt.model.ExpirationUrgency
import com.hba.crt.model.MarkTone
import com.hba.crt.model.ReportLine
import com.hba.crt.model.ReportSection
import com.hba.crt.model.SecurityVerdict
import com.hba.crt.model.SslCertificateInfo
import com.hba.crt.ui.theme.GoldBright
import com.hba.crt.ui.theme.GoldMutedContainer
import com.hba.crt.ui.theme.GoldPrimary
import com.hba.crt.ui.theme.JetBrainsMonoFontFamily
import com.hba.crt.ui.theme.NavyBorder
import com.hba.crt.ui.theme.NavySurface
import com.hba.crt.ui.theme.NavySurfaceElevated
import com.hba.crt.ui.theme.TextPrimary
import com.hba.crt.ui.theme.TextSecondary
import com.hba.crt.ui.theme.TextTechnical
import com.hba.crt.ui.theme.ToneFailedBg
import com.hba.crt.ui.theme.ToneFailedFg
import com.hba.crt.ui.theme.ToneInfoBg
import com.hba.crt.ui.theme.ToneInfoFg
import com.hba.crt.ui.theme.ToneRevokedBg
import com.hba.crt.ui.theme.ToneRevokedFg
import com.hba.crt.ui.theme.ToneUnknownBg
import com.hba.crt.ui.theme.ToneUnknownFg
import com.hba.crt.ui.theme.ToneVerifiedBg
import com.hba.crt.ui.theme.ToneVerifiedFg

@Composable
fun ErrorBanner(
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
fun SecuritySummaryCard(result: AnalysisResult) {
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
fun SslCertificateInfoCard(info: SslCertificateInfo) {
    val (urgencyBg, urgencyFg, urgencyIcon) = when (info.expirationUrgency) {
        ExpirationUrgency.NORMAL -> Triple(ToneVerifiedBg, ToneVerifiedFg, Icons.Filled.CheckCircle)
        ExpirationUrgency.APPROACHING_EXPIRATION -> Triple(ToneUnknownBg, ToneUnknownFg, Icons.Filled.Warning)
        ExpirationUrgency.EXPIRED -> Triple(ToneRevokedBg, ToneRevokedFg, Icons.Filled.EventBusy)
        ExpirationUrgency.NOT_YET_VALID -> Triple(ToneFailedBg, ToneFailedFg, Icons.Filled.Warning)
    }

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = NavySurface),
        border = BorderStroke(1.2.dp, GoldPrimary.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ssl_certificate_info_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = GoldMutedContainer
                ) {
                    Icon(
                        imageVector = Icons.Filled.VerifiedUser,
                        contentDescription = null,
                        tint = GoldPrimary,
                        modifier = Modifier
                            .padding(8.dp)
                            .size(22.dp)
                    )
                }
                Column {
                    Text(
                        text = stringResource(R.string.ssl_info_section_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = GoldBright
                    )
                    Text(
                        text = stringResource(R.string.ssl_info_section_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }

            HorizontalDivider(color = NavyBorder)

            // Separate, prominent Expiration Date + Remaining Validity highlight
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = urgencyBg,
                border = BorderStroke(1.dp, urgencyFg.copy(alpha = 0.65f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ssl_expiration_highlight")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = urgencyIcon,
                            contentDescription = null,
                            tint = urgencyFg,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "تاریخ انقضای گواهی (Expiration Date / Valid Until)",
                            style = MaterialTheme.typography.labelMedium,
                            color = urgencyFg
                        )
                    }

                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Text(
                            text = info.validUntilFormatted,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = TextPrimary
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = NavySurface.copy(alpha = 0.72f),
                        border = BorderStroke(1.dp, urgencyFg.copy(alpha = 0.35f))
                    ) {
                        Text(
                            text = "اعتبار باقی‌مانده: ${info.expirationStatusFa}",
                            style = MaterialTheme.typography.labelLarge,
                            color = urgencyFg,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            SslInfoFieldRow(
                icon = Icons.Filled.Shield,
                labelFa = "صادرکننده گواهی (Certificate Authority)",
                value = info.issuerCaName,
                isLtr = true
            )

            SslInfoFieldRow(
                icon = Icons.Filled.Storefront,
                labelFa = "فروشنده / ارائه‌دهنده خرید گواهی (Purchase Provider)",
                value = info.purchaseProvider ?: info.purchaseProviderNoteFa,
                isLtr = info.purchaseProvider != null,
                valueColor = if (info.purchaseProvider != null) TextPrimary else ToneUnknownFg
            )

            SslInfoFieldRow(
                icon = Icons.Filled.CalendarToday,
                labelFa = "تاریخ شروع اعتبار (Valid From)",
                value = info.validFromFormatted,
                isLtr = true
            )

            if (info.policyCpsUrls.isNotEmpty()) {
                SslInfoFieldRow(
                    icon = Icons.Filled.VerifiedUser,
                    labelFa = "نشانی سیاست صدور CA (Policy CPS)",
                    value = info.policyCpsUrls.joinToString("\n"),
                    isLtr = true,
                    isMonospace = true
                )
            }
        }
    }
}

@Composable
private fun SslInfoFieldRow(
    icon: ImageVector,
    labelFa: String,
    value: String,
    isLtr: Boolean = false,
    isMonospace: Boolean = false,
    valueColor: Color = TextPrimary
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = NavySurfaceElevated.copy(alpha = 0.75f),
        border = BorderStroke(1.dp, NavyBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = GoldPrimary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = labelFa,
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
            }

            val style = if (isMonospace) {
                MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily)
            } else {
                MaterialTheme.typography.bodyMedium
            }

            if (isLtr) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(
                        text = value,
                        style = style,
                        color = valueColor,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            } else {
                Text(
                    text = value,
                    style = style,
                    color = valueColor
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
fun ExportActionRow(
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
fun DetailedReportArea(result: AnalysisResult) {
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
fun EmptyReportPlaceholderCard() {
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
        SecurityVerdict.QUALIFIED_UNKNOWN_REVOCATION -> Triple(ToneUnknownBg, ToneUnknownFg, Icons.AutoMirrored.Filled.HelpOutline)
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
