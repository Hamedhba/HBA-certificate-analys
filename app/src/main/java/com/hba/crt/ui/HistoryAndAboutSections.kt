package com.hba.crt.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.hba.crt.R
import com.hba.crt.data.DomainHistoryEntry
import com.hba.crt.ui.theme.GoldBright
import com.hba.crt.ui.theme.GoldPrimary
import com.hba.crt.ui.theme.JetBrainsMonoFontFamily
import com.hba.crt.ui.theme.NavyBorder
import com.hba.crt.ui.theme.NavySurface
import com.hba.crt.ui.theme.NavySurfaceElevated
import com.hba.crt.ui.theme.OnGold
import com.hba.crt.ui.theme.TextPrimary
import com.hba.crt.ui.theme.TextSecondary
import com.hba.crt.ui.theme.ToneFailedFg

@Composable
fun DomainHistoryPanel(
    history: List<DomainHistoryEntry>,
    expanded: Boolean,
    isAnalyzing: Boolean,
    onToggleExpanded: () -> Unit,
    onSelectDomain: (String, Boolean) -> Unit,
    onRequestClearHistory: () -> Unit
) {
    if (history.isEmpty()) return

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = NavySurfaceElevated,
                border = BorderStroke(1.dp, NavyBorder),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clickable(enabled = !isAnalyzing, onClick = onToggleExpanded)
                    .testTag("history_dropdown_toggle")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.History,
                            contentDescription = null,
                            tint = GoldPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "${stringResource(R.string.history_recent_title)} (${history.size})",
                            style = MaterialTheme.typography.labelLarge,
                            color = TextPrimary
                        )
                    }
                    Icon(
                        imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = stringResource(R.string.cd_toggle_history),
                        tint = GoldBright,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            TextButton(
                onClick = onRequestClearHistory,
                enabled = !isAnalyzing,
                colors = ButtonDefaults.textButtonColors(contentColor = ToneFailedFg),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .heightIn(min = 48.dp)
                    .testTag("clear_history_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.DeleteOutline,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.history_clear),
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }

        AnimatedVisibility(visible = expanded) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = NavySurfaceElevated,
                border = BorderStroke(1.dp, NavyBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("history_list")
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    history.forEachIndexed { index, entry ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable(enabled = !isAnalyzing) {
                                    onSelectDomain(entry.domain, false)
                                }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                .testTag("history_item_$index"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Text(
                                    text = entry.domain,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontFamily = JetBrainsMonoFontFamily
                                    ),
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 8.dp)
                                )
                            }

                            IconButton(
                                onClick = { onSelectDomain(entry.domain, true) },
                                enabled = !isAnalyzing,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("history_analyze_$index")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = stringResource(R.string.history_analyze_now),
                                    tint = GoldBright
                                )
                            }
                        }

                        if (index < history.lastIndex) {
                            HorizontalDivider(color = NavyBorder.copy(alpha = 0.65f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ClearHistoryConfirmDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = NavySurface,
        titleContentColor = TextPrimary,
        textContentColor = TextSecondary,
        modifier = Modifier.testTag("clear_history_confirm_dialog"),
        title = {
            Text(
                text = stringResource(R.string.history_clear_confirm_title),
                style = MaterialTheme.typography.titleMedium,
                color = GoldBright
            )
        },
        text = {
            Text(
                text = stringResource(R.string.history_clear_confirm_message),
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ToneFailedFg,
                    contentColor = OnGold
                ),
                modifier = Modifier.testTag("confirm_clear_history_button")
            ) {
                Text(stringResource(R.string.history_confirm_action))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = TextSecondary),
                modifier = Modifier.testTag("cancel_clear_history_button")
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

/**
 * Minimal bottom About footer displaying only the current version outside the button
 * and a single "About / Developer" button. Developer details are inside the dialog only.
 */
@Composable
fun AboutSectionCard(
    versionText: String,
    onOpenAboutDialog: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 4.dp)
            .testTag("about_section"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Text(
                text = versionText,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontFamily = JetBrainsMonoFontFamily
                ),
                color = TextSecondary,
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .testTag("app_version_text")
            )
        }

        OutlinedButton(
            onClick = onOpenAboutDialog,
            border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.5f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldBright),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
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
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.about_developer_button),
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}
