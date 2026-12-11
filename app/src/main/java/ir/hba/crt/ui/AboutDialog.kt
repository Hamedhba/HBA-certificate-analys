package ir.hba.crt.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import ir.hba.crt.R
import ir.hba.crt.ui.theme.GoldBright
import ir.hba.crt.ui.theme.GoldMutedContainer
import ir.hba.crt.ui.theme.GoldPrimary
import ir.hba.crt.ui.theme.JetBrainsMonoFontFamily
import ir.hba.crt.ui.theme.NavyBorder
import ir.hba.crt.ui.theme.NavySurface
import ir.hba.crt.ui.theme.NavySurfaceElevated
import ir.hba.crt.ui.theme.OnGold
import ir.hba.crt.ui.theme.TextPrimary
import ir.hba.crt.ui.theme.TextSecondary

@Composable
fun AboutDialog(
    onEmailClick: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = NavySurface,
        titleContentColor = TextPrimary,
        textContentColor = TextSecondary,
        modifier = Modifier.testTag("about_dialog"),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = GoldMutedContainer
                ) {
                    Icon(
                        imageVector = Icons.Filled.Security,
                        contentDescription = null,
                        tint = GoldPrimary,
                        modifier = Modifier
                            .padding(8.dp)
                            .size(24.dp)
                    )
                }
                Column {
                    Text(
                        text = stringResource(R.string.about_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = GoldBright
                    )
                    Text(
                        text = stringResource(R.string.about_version),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = NavySurfaceElevated,
                    border = BorderStroke(1.dp, NavyBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Person,
                                    contentDescription = null,
                                    tint = GoldPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = stringResource(R.string.about_developer_label),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextPrimary
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable(onClick = onEmailClick)
                                    .padding(vertical = 4.dp)
                                    .testTag("about_dialog_email_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Email,
                                    contentDescription = stringResource(R.string.cd_email_developer),
                                    tint = GoldPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = stringResource(R.string.about_email_label),
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        textDecoration = TextDecoration.Underline
                                    ),
                                    color = GoldBright
                                )
                            }
                        }
                    }
                }

                Text(
                    text = "ابزار تخصصی بررسی گواهی‌های HTTPS (TLS / X.509)، اعتبارسنجی زنجیره اعتماد سیستم، تطابق نام میزبان و بررسی وضعیت ابطال از طریق OCSP و CRL.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary
                )
                HorizontalDivider(color = NavyBorder)
                AboutBullet(
                    title = "تحلیل کاملاً محلی روی دستگاه",
                    body = "تمامی مراحل اتصال TLS، بررسی زنجیره گواهی، استخراج فیلدها و ارزیابی ابطال مستقیماً از دستگاه اندرویدی شما انجام می‌شود و هیچ سرور تحلیل ابری یا واسطی وجود ندارد."
                )
                AboutBullet(
                    title = "عدم ارسال اطلاعات ورود",
                    body = "فرآیند Diagnostic Handshake صرفاً برای دریافت زنجیره گواهی عمومی سرور انجام می‌شود و هیچ‌گونه نام کاربری، رمز عبور یا فرم ورود وب‌سایت ارسال یا ثبت نمی‌شود."
                )
                AboutBullet(
                    title = "تفاوت نام‌های گواهی با WHOIS",
                    body = "مقادیر SAN و CN درون گواهی صرفاً شناسه فنی گواهی هستند و اطلاعات ثبت دامنه (WHOIS) یا مالکیت حقوقی دامنه به شمار نمی‌آیند."
                )
                AboutBullet(
                    title = "وابستگی اعتماد به مخزن دستگاه",
                    body = "تأیید اعتماد زنجیره بر اساس فهرست مراجع صدور گواهی (Trust Store) موجود در سیستم‌عامل دستگاه انجام می‌شود."
                )
                AboutBullet(
                    title = "منبع داده‌های OCSP و CRL",
                    body = "نتایج ابطال به داده‌های منتشرشده توسط صادرکننده گواهی در زمان تحلیل وابسته است. وضعیت نامشخص (UNKNOWN) به هیچ وجه دلیل بر معتبر یا امن بودن گواهی نیست."
                )
                Spacer(modifier = Modifier.height(2.dp))
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = NavySurfaceElevated
                ) {
                    Text(
                        text = "Hamed Bazargani / CRT HBA",
                        style = MaterialTheme.typography.labelMedium,
                        color = GoldPrimary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(
                    containerColor = GoldPrimary,
                    contentColor = OnGold
                ),
                modifier = Modifier.testTag("about_close_button")
            ) {
                Text(stringResource(R.string.action_close))
            }
        }
    )
}

@Composable
private fun AboutBullet(
    title: String,
    body: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = "• $title",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = GoldBright
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )
    }
}
