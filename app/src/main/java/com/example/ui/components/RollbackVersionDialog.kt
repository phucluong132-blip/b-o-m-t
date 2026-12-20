package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.ui.strings.LocalAppStrings
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.VeloTheme
import com.example.update.AppReleaseInfo
import com.example.update.AppUpdateManager
import com.example.update.RollbackStatus
import java.util.Locale

@Composable
fun RollbackVersionDialog(
    status: RollbackStatus,
    onRetryFetch: () -> Unit,
    onOpenVersionInBrowser: (AppReleaseInfo) -> Unit,
    onBackToList: () -> Unit,
    onDismiss: () -> Unit
) {
    if (status is RollbackStatus.Hidden) return
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = veloColors.glassSurfaceElevated,
        icon = {
            Icon(
                imageVector = Icons.Filled.History,
                contentDescription = strings.rollbackDialogTitle,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(28.dp)
            )
        },
        title = {
            Text(
                text = strings.rollbackDialogTitle,
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            when (status) {
                RollbackStatus.Hidden -> Unit
                RollbackStatus.LoadingHistory -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.5.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = strings.rollbackLoadingHistory,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                is RollbackStatus.SelectingVersion -> {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = strings.rollbackDialogSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (status.releases.isEmpty()) {
                            Text(
                                text = strings.rollbackEmptyHistory,
                                style = MaterialTheme.typography.bodyMedium,
                                color = veloColors.amber
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 320.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(status.releases, key = { it.tagName }) { release ->
                                    RollbackReleaseRow(
                                        release = release,
                                        onOpenInBrowser = { onOpenVersionInBrowser(release) }
                                    )
                                }
                            }
                        }
                    }
                }
                is RollbackStatus.Error -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(veloColors.amberDim)
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.WarningAmber,
                            contentDescription = null,
                            tint = veloColors.amber,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = status.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = veloColors.amber
                        )
                    }
                }
            }
        },
        confirmButton = {
            when (status) {
                is RollbackStatus.Error -> {
                    TextButton(
                        onClick = if (status.releases.isNotEmpty()) onBackToList else onRetryFetch
                    ) {
                        Text(
                            if (status.releases.isNotEmpty()) strings.rollbackBackToListButton
                            else strings.rollbackRetryButton
                        )
                    }
                }
                else -> Unit
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.closeAction)
            }
        }
    )
}

@Composable
private fun RollbackReleaseRow(
    release: AppReleaseInfo,
    onOpenInBrowser: () -> Unit
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    val cmp = AppUpdateManager.compareVersions(release.versionName, BuildConfig.VERSION_NAME)
    val isCurrent = cmp == 0
    val isNewer = cmp > 0

    val badgeLabel = when {
        isCurrent -> strings.rollbackInstalledBadge
        isNewer -> strings.rollbackNewerBadge
        else -> strings.rollbackOlderBadge
    }
    val badgeColor = when {
        isCurrent -> veloColors.emerald
        isNewer -> MaterialTheme.colorScheme.primary
        else -> veloColors.amber
    }
    val dateLabel = release.publishedAt.take(10).takeIf { it.length == 10 } ?: ""
    val sizeLabel = if (release.apkSizeBytes > 0L) {
        String.format(Locale.US, "%.1f MB", release.apkSizeBytes / (1024.0 * 1024.0))
    } else {
        ""
    }
    val metaLine = listOf(dateLabel, sizeLabel).filter { it.isNotBlank() }.joinToString(" • ")

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = release.tagName,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = badgeColor.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = badgeLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = badgeColor,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            if (metaLine.isNotBlank()) {
                Text(
                    text = metaLine,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        OutlinedButton(
            onClick = onOpenInBrowser,
            border = BorderStroke(1.dp, veloColors.glassBorder),
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("rollback_download_${release.tagName}")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                contentDescription = strings.rollbackDownloadVersionButton,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = strings.rollbackDownloadVersionButton,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}
