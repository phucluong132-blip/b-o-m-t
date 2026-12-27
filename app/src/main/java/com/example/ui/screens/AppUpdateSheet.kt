package com.example.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.system.AppHealthHelper
import com.example.system.UpdateCheckResult
import com.example.system.UpdateDownloadState
import com.example.system.UpdateReleaseInfo
import com.example.ui.components.GlassActionButton
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassCompactActionButton
import com.example.ui.components.LiquidPhysics
import com.example.ui.theme.LiquidGlassColors
import com.example.ui.theme.tabularTextStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AppUpdateSheet(
    isChecking: Boolean,
    result: UpdateCheckResult?,
    downloadState: UpdateDownloadState,
    needsInstallPermission: Boolean,
    lastCheckedMs: Long,
    autoCheck24h: Boolean,
    hapticEnabled: Boolean,
    onCheckNow: () -> Unit,
    onDownloadAndInstall: (UpdateReleaseInfo) -> Unit,
    onCancelDownload: () -> Unit,
    onRetryInstall: () -> Unit,
    onOpenUnknownSources: () -> Unit,
    onOpenBackupJson: () -> Unit,
    onToggleAutoCheck24h: (Boolean) -> Unit,
    onOpenAboutSignatures: () -> Unit,
    onDismiss: () -> Unit
) {
    val currentLabel = "v${BuildConfig.VERSION_NAME} (b${BuildConfig.VERSION_CODE})"
    val lastCheckedText = if (lastCheckedMs > 0L) {
        SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date(lastCheckedMs))
    } else "Chưa kiểm tra"

    val isDownloading = downloadState is UpdateDownloadState.Downloading || downloadState is UpdateDownloadState.Verifying

    GlassModalSheet(
        title = "Cập nhật LDP VPN",
        subtitle = "Đang cài: $currentLabel · Kiểm tra: $lastCheckedText",
        accentColor = LiquidGlassColors.InfoCyan,
        onDismiss = onDismiss
    ) {
        when (result) {
            is UpdateCheckResult.UpdateAvailable -> {
                val r = result.release
                GlassCard(
                    cornerRadius = 18.dp,
                    accentColor = LiquidGlassColors.DnsPrimary,
                    highlighted = true,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.SystemUpdate,
                                contentDescription = null,
                                tint = LiquidGlassColors.DnsPrimary
                            )
                            Text(
                                text = "Có bản mới: v${r.versionName}" + if (r.versionCode > 0) " (b${r.versionCode})" else "",
                                color = LiquidGlassColors.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                style = tabularTextStyle(androidx.compose.ui.text.TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold))
                            )
                        }
                        if (!r.apkFileName.isNullOrBlank()) {
                            val sizePart = if (r.apkSizeBytes > 0L) " · ${AppHealthHelper.formatBytes(r.apkSizeBytes)}" else ""
                            Text(
                                text = "${r.apkFileName}$sizePart",
                                color = Color(0xFFA8B8CA),
                                fontSize = 12.sp,
                                style = tabularTextStyle(androidx.compose.ui.text.TextStyle(fontSize = 12.sp))
                            )
                        }
                        if (!r.expectedSha256.isNullOrBlank()) {
                            Text(
                                text = "SHA-256: ${r.expectedSha256.take(16)}…${r.expectedSha256.takeLast(12)}",
                                color = Color(0xFF94A3B8),
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        if (r.releaseNotes.isNotBlank()) {
                            HorizontalDivider(thickness = 0.5.dp, color = Color.White.copy(alpha = 0.08f))
                            Text(
                                text = r.releaseNotes.take(900),
                                color = LiquidGlassColors.TextSecondary,
                                fontSize = 12.5.sp,
                                lineHeight = 17.sp
                            )
                        }
                    }
                }

                when (downloadState) {
                    is UpdateDownloadState.Idle -> {
                        if (!r.apkDownloadUrl.isNullOrBlank()) {
                            GlassActionButton(
                                text = "Tải & Cài đặt ngay",
                                icon = Icons.Rounded.Download,
                                accentColor = LiquidGlassColors.DnsPrimary,
                                filled = true,
                                onClick = { onDownloadAndInstall(r) },
                                modifier = Modifier.fillMaxWidth().testTag("btn_download_update_apk")
                            )
                        } else {
                            GlassCard(
                                cornerRadius = 14.dp,
                                accentColor = LiquidGlassColors.WarningAmber,
                                contentPadding = PaddingValues(12.dp)
                            ) {
                                Text(
                                    text = "Bản phát hành chưa đính kèm tệp .apk trực tiếp để tải trong ứng dụng.",
                                    color = LiquidGlassColors.WarningAmber,
                                    fontSize = 12.5.sp,
                                    lineHeight = 17.sp
                                )
                            }
                        }
                    }

                    is UpdateDownloadState.Downloading -> {
                        val targetProgress = downloadState.progress ?: 0f
                        val animProgress by animateFloatAsState(
                            targetValue = targetProgress,
                            animationSpec = LiquidPhysics.springSpec(),
                            label = "updateDownloadProgress"
                        )
                        val percentText = downloadState.progress?.let { "${(it * 100f).toInt().coerceIn(0, 100)}%" } ?: "…"
                        val downloadedText = AppHealthHelper.formatBytes(downloadState.downloadedBytes)
                        val totalText = if (downloadState.totalBytes > 0L) AppHealthHelper.formatBytes(downloadState.totalBytes) else "?"
                        val speedText = if (downloadState.speedBps > 0L) "${AppHealthHelper.formatBytes(downloadState.speedBps)}/s" else "Đang kết nối…"

                        GlassCard(
                            cornerRadius = 16.dp,
                            accentColor = LiquidGlassColors.InfoCyan,
                            contentPadding = PaddingValues(14.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Đang tải… $percentText",
                                        color = LiquidGlassColors.TextPrimary,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        style = tabularTextStyle(androidx.compose.ui.text.TextStyle(fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold))
                                    )
                                    Text(
                                        text = speedText,
                                        color = LiquidGlassColors.InfoCyan,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        style = tabularTextStyle(androidx.compose.ui.text.TextStyle(fontSize = 12.sp))
                                    )
                                }
                                if (downloadState.progress != null) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(7.dp)
                                            .clip(CircleShape)
                                            .background(Color.White.copy(alpha = 0.12f))
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(animProgress.coerceIn(0.02f, 1f))
                                                .fillMaxHeight()
                                                .clip(CircleShape)
                                                .background(
                                                    Brush.horizontalGradient(
                                                        listOf(LiquidGlassColors.InfoCyan, LiquidGlassColors.DnsPrimary)
                                                    )
                                                )
                                        )
                                    }
                                } else {
                                    LinearProgressIndicator(
                                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                                        color = LiquidGlassColors.InfoCyan,
                                        trackColor = Color.White.copy(alpha = 0.12f)
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "$downloadedText / $totalText",
                                        color = Color(0xFFA8B8CA),
                                        fontSize = 12.sp,
                                        style = tabularTextStyle(androidx.compose.ui.text.TextStyle(fontSize = 12.sp))
                                    )
                                    GlassCompactActionButton(
                                        text = "Hủy",
                                        icon = Icons.Rounded.Close,
                                        accentColor = LiquidGlassColors.ErrorCoral,
                                        onClick = onCancelDownload,
                                        testTag = "btn_cancel_update_download"
                                    )
                                }
                            }
                        }
                    }

                    is UpdateDownloadState.Verifying -> {
                        GlassCard(
                            cornerRadius = 16.dp,
                            accentColor = LiquidGlassColors.InfoCyan,
                            contentPadding = PaddingValues(14.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "Đang xác minh tệp APK & SHA-256…",
                                    color = LiquidGlassColors.TextPrimary,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                LinearProgressIndicator(
                                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                                    color = LiquidGlassColors.DnsPrimary,
                                    trackColor = Color.White.copy(alpha = 0.12f)
                                )
                            }
                        }
                    }

                    is UpdateDownloadState.ReadyToInstall -> {
                        if (!downloadState.signatureMatches) {
                            GlassCard(
                                cornerRadius = 16.dp,
                                accentColor = LiquidGlassColors.WarningAmber,
                                highlighted = true,
                                contentPadding = PaddingValues(14.dp)
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.WarningAmber,
                                            contentDescription = null,
                                            tint = LiquidGlassColors.WarningAmber
                                        )
                                        Text(
                                            text = "Bản mới khác chữ ký APK",
                                            color = LiquidGlassColors.WarningAmber,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    Text(
                                        text = "Bản mới khác chữ ký — hãy sao lưu JSON và gỡ bản cũ trước khi cài.",
                                        color = LiquidGlassColors.TextSecondary,
                                        fontSize = 12.5.sp,
                                        lineHeight = 17.sp
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        GlassCompactActionButton(
                                            text = "Sao lưu JSON",
                                            icon = Icons.Rounded.Save,
                                            accentColor = LiquidGlassColors.DnsPrimary,
                                            filled = true,
                                            onClick = onOpenBackupJson,
                                            modifier = Modifier.weight(1f),
                                            testTag = "btn_update_sig_backup"
                                        )
                                        GlassCompactActionButton(
                                            text = "Vẫn mở cài đặt",
                                            accentColor = LiquidGlassColors.WarningAmber,
                                            onClick = onRetryInstall,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        } else if (needsInstallPermission) {
                            GlassCard(
                                cornerRadius = 16.dp,
                                accentColor = LiquidGlassColors.InfoCyan,
                                highlighted = true,
                                contentPadding = PaddingValues(14.dp)
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.Security,
                                            contentDescription = null,
                                            tint = LiquidGlassColors.InfoCyan
                                        )
                                        Text(
                                            text = "Cần quyền cài đặt bản cập nhật",
                                            color = LiquidGlassColors.TextPrimary,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    Text(
                                        text = "Hãy bật \"Cho phép từ nguồn này\" cho LDP VPN. Sau khi quay lại ứng dụng, trình cài đặt sẽ tự mở ngay (không cần tải lại).",
                                        color = LiquidGlassColors.TextSecondary,
                                        fontSize = 12.5.sp,
                                        lineHeight = 17.sp
                                    )
                                    GlassActionButton(
                                        text = "Cấp quyền & Cài đặt",
                                        icon = Icons.Rounded.Security,
                                        accentColor = LiquidGlassColors.InfoCyan,
                                        filled = true,
                                        onClick = onOpenUnknownSources,
                                        modifier = Modifier.fillMaxWidth().testTag("btn_grant_install_permission")
                                    )
                                }
                            }
                        } else {
                            GlassCard(
                                cornerRadius = 16.dp,
                                accentColor = LiquidGlassColors.DnsPrimary,
                                contentPadding = PaddingValues(14.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = LiquidGlassColors.DnsPrimary
                                    )
                                    Column {
                                        Text(
                                            text = "Đã xác minh chữ ký & gói APK",
                                            color = LiquidGlassColors.TextPrimary,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "Đang mở cài đặt hệ thống… Nếu đã đóng hộp thoại, nhấn bên dưới.",
                                            color = Color(0xFFA8B8CA),
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            }
                            GlassActionButton(
                                text = "Cài đặt ngay",
                                icon = Icons.Rounded.InstallMobile,
                                accentColor = LiquidGlassColors.DnsPrimary,
                                filled = true,
                                onClick = onRetryInstall,
                                modifier = Modifier.fillMaxWidth().testTag("btn_install_ready_apk")
                            )
                        }
                    }

                    is UpdateDownloadState.Error -> {
                        GlassCard(
                            cornerRadius = 16.dp,
                            accentColor = LiquidGlassColors.ErrorCoral,
                            contentPadding = PaddingValues(14.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = downloadState.messageVi,
                                    color = Color(0xFFFFB4B4),
                                    fontSize = 12.5.sp,
                                    lineHeight = 17.sp
                                )
                                GlassCompactActionButton(
                                    text = "Thử lại",
                                    icon = Icons.Rounded.Refresh,
                                    accentColor = LiquidGlassColors.DnsPrimary,
                                    filled = true,
                                    onClick = { onDownloadAndInstall(r) },
                                    modifier = Modifier.fillMaxWidth().testTag("btn_retry_download_apk")
                                )
                            }
                        }
                    }
                }
            }

            is UpdateCheckResult.UpToDate -> {
                GlassCard(
                    cornerRadius = 16.dp,
                    accentColor = LiquidGlassColors.DnsPrimary,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = LiquidGlassColors.DnsPrimary
                        )
                        Column {
                            Text(
                                text = "Bạn đang dùng bản mới nhất",
                                color = LiquidGlassColors.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Bản mới nhất trên máy chủ: ${result.latestVersionLabel}",
                                color = Color(0xFFA8B8CA),
                                fontSize = 12.sp,
                                style = tabularTextStyle(androidx.compose.ui.text.TextStyle(fontSize = 12.sp))
                            )
                        }
                    }
                }
            }

            is UpdateCheckResult.Error -> {
                GlassCard(
                    cornerRadius = 16.dp,
                    accentColor = LiquidGlassColors.WarningAmber,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = result.messageVi,
                            color = LiquidGlassColors.WarningAmber,
                            fontSize = 13.sp,
                            lineHeight = 18.sp
                        )
                        GlassCompactActionButton(
                            text = "Thử lại",
                            icon = Icons.Rounded.Refresh,
                            accentColor = LiquidGlassColors.InfoCyan,
                            onClick = onCheckNow,
                            modifier = Modifier.fillMaxWidth().testTag("btn_retry_check_update")
                        )
                    }
                }
            }

            null -> {
                Text(
                    text = "Tải và xác minh bản cập nhật APK hoàn toàn ngay trong ứng dụng qua kết nối HTTPS an toàn (kiểm tra mã PK, kích thước, SHA-256 và đối chiếu chữ ký). Không chuyển hướng sang trình duyệt.",
                    color = LiquidGlassColors.TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
            }
        }

        if (!isDownloading) {
            GlassActionButton(
                text = if (isChecking) "Đang kiểm tra…" else "Kiểm tra ngay",
                icon = Icons.Rounded.Refresh,
                accentColor = LiquidGlassColors.InfoCyan,
                isLoading = isChecking,
                onClick = onCheckNow,
                modifier = Modifier.fillMaxWidth().testTag("btn_check_update_now")
            )
        }

        ToggleSettingRow(
            title = "Tự kiểm tra khi mở app (1 lần/24h)",
            subtitle = "Im lặng khi mất mạng, không chạy nền WorkManager.",
            checked = autoCheck24h,
            accentColor = LiquidGlassColors.InfoCyan,
            hapticEnabled = hapticEnabled,
            testTag = "toggle_auto_check_update",
            onCheckedChange = onToggleAutoCheck24h
        )

        HorizontalDivider(thickness = 0.5.dp, color = Color.White.copy(alpha = 0.08f))
        TextButton(
            onClick = onOpenAboutSignatures,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) {
            Icon(
                Icons.Rounded.VerifiedUser,
                contentDescription = null,
                tint = Color(0xFFA8B8CA)
            )
            Text(
                text = "  Đối chiếu chữ ký APK (SHA-256)",
                color = Color(0xFFA8B8CA),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}
