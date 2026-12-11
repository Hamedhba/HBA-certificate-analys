package com.hba.crt.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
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
import com.hba.crt.ui.theme.ToneFailedFg
import com.hba.crt.ui.theme.ToneVerifiedFg
import java.util.Locale

@Composable
fun UpdateFlowDialogs(
    updateFlowState: UpdateFlowState,
    showUnknownSourcesPermissionDialog: Boolean,
    onUpdateNow: () -> Unit,
    onStoreUpdateNow: () -> Unit = {},
    onLater: () -> Unit,
    onCancelDownload: () -> Unit,
    onConfirmInstall: () -> Unit,
    onOpenUnknownSourcesSettings: () -> Unit,
    onDismissUnknownSourcesDialog: () -> Unit,
    onDismissError: () -> Unit
) {
    when (updateFlowState) {
        is UpdateFlowState.Idle -> Unit

        is UpdateFlowState.StoreUpdateAvailable -> {
            AlertDialog(
                onDismissRequest = onLater,
                containerColor = NavySurface,
                titleContentColor = TextPrimary,
                textContentColor = TextSecondary,
                modifier = Modifier.testTag("store_update_available_dialog"),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = GoldMutedContainer
                        ) {
                            Icon(
                                imageVector = Icons.Filled.SystemUpdate,
                                contentDescription = null,
                                tint = GoldPrimary,
                                modifier = Modifier
                                    .padding(8.dp)
                                    .size(22.dp)
                            )
                        }
                        Text(
                            text = "به‌روزرسانی از طریق ${updateFlowState.storeTitle}",
                            style = MaterialTheme.typography.titleMedium,
                            color = GoldBright
                        )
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
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "Installed: v${updateFlowState.installedVersion} (${updateFlowState.installedVersionCode})",
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = JetBrainsMonoFontFamily
                                        ),
                                        color = TextSecondary
                                    )
                                    updateFlowState.availableVersionCode?.let { remoteCode ->
                                        Text(
                                            text = "Available build: #$remoteCode (${updateFlowState.storeTitle})",
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                fontFamily = JetBrainsMonoFontFamily,
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = GoldBright
                                        )
                                    }
                                }
                            }
                        }

                        Text(
                            text = updateFlowState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = onStoreUpdateNow,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GoldPrimary,
                            contentColor = OnGold
                        ),
                        modifier = Modifier.testTag("store_update_now_button")
                    ) {
                        Text("به‌روزرسانی در ${updateFlowState.storeTitle}")
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = onLater,
                        colors = ButtonDefaults.textButtonColors(contentColor = TextSecondary),
                        modifier = Modifier.testTag("store_update_later_button")
                    ) {
                        Text(stringResource(R.string.update_later_button))
                    }
                }
            )
        }

        is UpdateFlowState.UpdateAvailable -> {
            AlertDialog(
                onDismissRequest = onLater,
                containerColor = NavySurface,
                titleContentColor = TextPrimary,
                textContentColor = TextSecondary,
                modifier = Modifier.testTag("update_available_dialog"),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = GoldMutedContainer
                        ) {
                            Icon(
                                imageVector = Icons.Filled.SystemUpdate,
                                contentDescription = null,
                                tint = GoldPrimary,
                                modifier = Modifier
                                    .padding(8.dp)
                                    .size(22.dp)
                            )
                        }
                        Text(
                            text = stringResource(R.string.update_available_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = GoldBright
                        )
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
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "Installed version: v${updateFlowState.installedVersion}",
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = JetBrainsMonoFontFamily
                                        ),
                                        color = TextSecondary
                                    )
                                    Text(
                                        text = "Latest version: v${updateFlowState.release.version.displayString}",
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = GoldBright
                                    )
                                    if (updateFlowState.release.apkAsset.sizeBytes > 0) {
                                        Text(
                                            text = "APK: ${updateFlowState.release.apkAsset.name} (${formatBytes(updateFlowState.release.apkAsset.sizeBytes)})",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontFamily = JetBrainsMonoFontFamily
                                            ),
                                            color = TextSecondary
                                        )
                                    }
                                }
                            }
                        }

                        updateFlowState.release.body?.takeIf { it.isNotBlank() }?.let { notes ->
                            Text(
                                text = notes.take(400),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextPrimary
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = onUpdateNow,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GoldPrimary,
                            contentColor = OnGold
                        ),
                        modifier = Modifier.testTag("update_now_button")
                    ) {
                        Text(stringResource(R.string.update_now_button))
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = onLater,
                        colors = ButtonDefaults.textButtonColors(contentColor = TextSecondary),
                        modifier = Modifier.testTag("update_later_button")
                    ) {
                        Text(stringResource(R.string.update_later_button))
                    }
                }
            )
        }

        is UpdateFlowState.Downloading -> {
            val total = updateFlowState.totalBytes
            val downloaded = updateFlowState.downloadedBytes
            val fraction = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else null

            AlertDialog(
                onDismissRequest = {},
                containerColor = NavySurface,
                titleContentColor = TextPrimary,
                textContentColor = TextSecondary,
                modifier = Modifier.testTag("update_downloading_dialog"),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CloudDownload,
                            contentDescription = null,
                            tint = GoldPrimary
                        )
                        Text(
                            text = stringResource(R.string.update_downloading_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = GoldBright
                        )
                    }
                },
                text = {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (fraction != null) {
                            LinearProgressIndicator(
                                progress = { fraction },
                                color = GoldPrimary,
                                trackColor = NavySurfaceElevated,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .testTag("update_download_progress")
                            )
                            val pct = (fraction * 100f).toInt()
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Text(
                                    text = "$pct% (${formatBytes(downloaded)} / ${formatBytes(total)})",
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = JetBrainsMonoFontFamily
                                    ),
                                    color = GoldBright
                                )
                            }
                        } else {
                            LinearProgressIndicator(
                                color = GoldPrimary,
                                trackColor = NavySurfaceElevated,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .testTag("update_download_progress")
                            )
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Text(
                                    text = formatBytes(downloaded),
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = JetBrainsMonoFontFamily
                                    ),
                                    color = GoldBright
                                )
                            }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(
                        onClick = onCancelDownload,
                        colors = ButtonDefaults.textButtonColors(contentColor = ToneFailedFg),
                        modifier = Modifier.testTag("cancel_download_button")
                    ) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            )
        }

        is UpdateFlowState.Verifying -> {
            AlertDialog(
                onDismissRequest = {},
                containerColor = NavySurface,
                titleContentColor = TextPrimary,
                textContentColor = TextSecondary,
                modifier = Modifier.testTag("update_verifying_dialog"),
                title = {
                    Text(
                        text = stringResource(R.string.update_verifying_apk),
                        style = MaterialTheme.typography.titleMedium,
                        color = GoldBright
                    )
                },
                text = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(color = GoldPrimary, modifier = Modifier.size(24.dp))
                        Text(
                            text = "بررسی شناسه بسته و تطابق امضای دیجیتال...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary
                        )
                    }
                },
                confirmButton = {}
            )
        }

        is UpdateFlowState.ReadyToInstall -> {
            if (showUnknownSourcesPermissionDialog) {
                AlertDialog(
                    onDismissRequest = onDismissUnknownSourcesDialog,
                    containerColor = NavySurface,
                    titleContentColor = TextPrimary,
                    textContentColor = TextSecondary,
                    modifier = Modifier.testTag("unknown_sources_dialog"),
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.Security, contentDescription = null, tint = GoldPrimary)
                            Text(
                                text = stringResource(R.string.update_unknown_sources_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = GoldBright
                            )
                        }
                    },
                    text = {
                        Text(
                            text = stringResource(R.string.update_unknown_sources_message),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary
                        )
                    },
                    confirmButton = {
                        Button(
                            onClick = onOpenUnknownSourcesSettings,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = GoldPrimary,
                                contentColor = OnGold
                            ),
                            modifier = Modifier.testTag("open_install_settings_button")
                        ) {
                            Text(stringResource(R.string.update_open_settings))
                        }
                    },
                    dismissButton = {
                        TextButton(
                            onClick = onDismissUnknownSourcesDialog,
                            colors = ButtonDefaults.textButtonColors(contentColor = TextSecondary)
                        ) {
                            Text(stringResource(R.string.action_cancel))
                        }
                    }
                )
            } else {
                AlertDialog(
                    onDismissRequest = onCancelDownload,
                    containerColor = NavySurface,
                    titleContentColor = TextPrimary,
                    textContentColor = TextSecondary,
                    modifier = Modifier.testTag("install_confirm_dialog"),
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = ToneVerifiedFg
                            )
                            Text(
                                text = stringResource(R.string.update_install_confirm_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = GoldBright
                            )
                        }
                    },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "فایل به‌روزرسانی نسخه v${updateFlowState.release.version.displayString} با موفقیت دانلود شد و اصالت امضای دیجیتال آن تأیید گردید. آیا مایل به اجرای نصب‌کننده رسمی اندروید هستید؟",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary
                            )
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = NavySurfaceElevated,
                                border = BorderStroke(1.dp, NavyBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    Text(
                                        text = "SHA-256: ${updateFlowState.sha256Hex.take(24)}...",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = JetBrainsMonoFontFamily
                                        ),
                                        color = TextSecondary,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = onConfirmInstall,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = GoldPrimary,
                                contentColor = OnGold
                            ),
                            modifier = Modifier.testTag("confirm_install_button")
                        ) {
                            Text(stringResource(R.string.update_install_confirm_button))
                        }
                    },
                    dismissButton = {
                        TextButton(
                            onClick = onCancelDownload,
                            colors = ButtonDefaults.textButtonColors(contentColor = TextSecondary),
                            modifier = Modifier.testTag("cancel_install_button")
                        ) {
                            Text(stringResource(R.string.action_cancel))
                        }
                    }
                )
            }
        }

        is UpdateFlowState.Error -> {
            AlertDialog(
                onDismissRequest = onDismissError,
                containerColor = NavySurface,
                titleContentColor = TextPrimary,
                textContentColor = TextSecondary,
                modifier = Modifier.testTag("update_error_dialog"),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Error,
                            contentDescription = null,
                            tint = ToneFailedFg
                        )
                        Text(
                            text = "خطا در به‌روزرسانی",
                            style = MaterialTheme.typography.titleMedium,
                            color = ToneFailedFg
                        )
                    }
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = updateFlowState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary
                        )
                        if (!updateFlowState.technicalDetail.isNullOrBlank()) {
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Text(
                                    text = updateFlowState.technicalDetail,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = JetBrainsMonoFontFamily
                                    ),
                                    color = TextSecondary
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = onDismissError,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GoldPrimary,
                            contentColor = OnGold
                        ),
                        modifier = Modifier.testTag("close_update_error_button")
                    ) {
                        Text(stringResource(R.string.action_close))
                    }
                }
            )
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = 1024.0
    val mb = kb * 1024.0
    return when {
        bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
        bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
        else -> "$bytes B"
    }
}
