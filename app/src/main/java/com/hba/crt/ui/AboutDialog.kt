package com.hba.crt.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.hba.crt.BuildConfig
import com.hba.crt.R
import com.hba.crt.ui.theme.GoldBright
import com.hba.crt.ui.theme.GoldMutedContainer
import com.hba.crt.ui.theme.GoldPrimary
import com.hba.crt.ui.theme.JetBrainsMonoFontFamily
import com.hba.crt.ui.theme.NavyBorder
import com.hba.crt.ui.theme.NavySurface
import com.hba.crt.ui.theme.NavySurfaceElevated
import com.hba.crt.ui.theme.OnGold
import com.hba.crt.ui.theme.TextPrimary
import com.hba.crt.ui.theme.TextSecondary
import com.hba.crt.ui.theme.ToneFailedBg
import com.hba.crt.ui.theme.ToneFailedFg
import com.hba.crt.ui.theme.ToneVerifiedBg
import com.hba.crt.ui.theme.ToneVerifiedFg

@Composable
fun AboutDialog(
    distributionChannel: com.hba.crt.updater.DistributionChannel = com.hba.crt.updater.DistributionChannel.GITHUB,
    isCheckingUpdate: Boolean,
    updateStatusMessage: String?,
    updateStatusIsError: Boolean,
    updateStatusActionLabel: String? = null,
    onStoreStatusActionClick: () -> Unit = {},
    onEmailClick: () -> Unit,
    onCheckForUpdates: () -> Unit,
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
                            .size(22.dp)
                    )
                }
                Column {
                    Text(
                        text = stringResource(R.string.about_developer_button),
                        style = MaterialTheme.typography.titleMedium,
                        color = GoldBright
                    )
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Text(
                            text = "CRT HBA • v${BuildConfig.VERSION_NAME} • ${distributionChannel.displayLabel}",
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = JetBrainsMonoFontFamily
                            ),
                            color = TextSecondary
                        )
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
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
                            verticalArrangement = Arrangement.spacedBy(6.dp)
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

                OutlinedButton(
                    onClick = onCheckForUpdates,
                    enabled = !isCheckingUpdate,
                    border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.6f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldBright),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("check_updates_button")
                ) {
                    if (isCheckingUpdate) {
                        val checkingRes = when (distributionChannel) {
                            com.hba.crt.updater.DistributionChannel.GITHUB -> R.string.update_checking
                            com.hba.crt.updater.DistributionChannel.GOOGLE_PLAY -> R.string.update_checking_google_play
                            com.hba.crt.updater.DistributionChannel.BAZAAR -> R.string.update_checking_bazaar
                        }
                        CircularProgressIndicator(
                            color = GoldBright,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(checkingRes),
                            style = MaterialTheme.typography.labelLarge
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.SystemUpdate,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.update_check_button),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }

                if (!updateStatusMessage.isNullOrBlank()) {
                    val bg = if (updateStatusIsError) ToneFailedBg else ToneVerifiedBg
                    val fg = if (updateStatusIsError) ToneFailedFg else ToneVerifiedFg
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = bg,
                        border = BorderStroke(1.dp, fg.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("update_check_status_text")
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = updateStatusMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = fg
                            )
                            if (!updateStatusActionLabel.isNullOrBlank()) {
                                TextButton(
                                    onClick = onStoreStatusActionClick,
                                    colors = ButtonDefaults.textButtonColors(contentColor = GoldBright),
                                    modifier = Modifier.testTag("store_update_action_button")
                                ) {
                                    Text(
                                        text = updateStatusActionLabel,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                        }
                    }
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
