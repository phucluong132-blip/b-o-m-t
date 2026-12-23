package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.system.OemBatteryHelper
import com.example.ui.theme.CyberAmber
import com.example.ui.theme.CyberEmerald
import com.example.ui.theme.CyberEmeraldDim
import com.example.ui.theme.DeepSlateSurface
import com.example.ui.theme.SubtleBorderNavy
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.MainUiState
import com.example.ui.viewmodel.UpdateUiState
import com.example.update.AppReleaseInfo

@Composable
fun SettingsTab(
    state: MainUiState,
    onOpenPrivateDnsSettings: () -> Unit,
    onOpenBatteryOptimization: () -> Unit,
    onOpenOemAutoStart: () -> Unit,
    onCheckUpdates: () -> Unit,
    onDownloadRelease: (AppReleaseInfo) -> Unit,
    onOpenReleasesPage: (String?) -> Unit
) {
    val oemGuide = remember { OemBatteryHelper.getGuide(isVi = true) }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    text = "Cài đặt",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            }

            if (state.privateDns.isSupported && state.privateDns.systemPrivateDnsActive) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = DeepSlateSurface),
                        border = BorderStroke(1.dp, CyberAmber.copy(alpha = 0.55f)),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.Dns, contentDescription = "Private DNS", tint = CyberAmber, modifier = Modifier.size(20.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Đang bật Private DNS hệ thống",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = CyberAmber,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Text(
                                text = "Máy chủ: ${state.privateDns.systemPrivateDnsHost.ifBlank { "Tự động" }}. Private DNS của Android có thể bỏ qua bộ lọc quảng cáo/cá cược cục bộ.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                            OutlinedButton(
                                onClick = onOpenPrivateDnsSettings,
                                border = BorderStroke(1.dp, CyberAmber.copy(alpha = 0.6f)),
                                modifier = Modifier.height(48.dp).testTag("open_private_dns_button")
                            ) {
                                Text("Mở cài đặt mạng", color = CyberAmber)
                            }
                        }
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = DeepSlateSurface),
                    border = BorderStroke(1.dp, SubtleBorderNavy),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Outlined.BatteryAlert,
                                contentDescription = "Giữ app chạy nền",
                                tint = if (state.isIgnoringBattery) CyberEmerald else CyberAmber,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Giữ app chạy nền (${oemGuide.vendorName})",
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Text(
                            text = if (state.isIgnoringBattery) "Đã tắt tối ưu pin cho LDP VPN." else "Đang bị tối ưu pin — VPN dễ bị hệ thống tắt ngầm.",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.isIgnoringBattery) CyberEmerald else CyberAmber
                        )
                        Text(text = oemGuide.batteryStep, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        Text(text = oemGuide.autoStartStep, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        Text(text = oemGuide.recentsLockStep, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onOpenBatteryOptimization,
                                border = BorderStroke(1.dp, CyberEmerald.copy(alpha = 0.55f)),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("open_battery_button")
                            ) {
                                Text("Cài đặt pin", color = CyberEmerald, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = onOpenOemAutoStart,
                                border = BorderStroke(1.dp, SubtleBorderNavy),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("open_autostart_button")
                            ) {
                                Text("Tự khởi chạy", color = TextPrimary, maxLines = 1)
                            }
                        }
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = DeepSlateSurface),
                    border = BorderStroke(1.dp, SubtleBorderNavy),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.SystemUpdate, contentDescription = "Cập nhật", tint = CyberEmerald, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Phiên bản & Cập nhật",
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Text(
                            text = "Hiện tại: v${BuildConfig.VERSION_NAME} (b${BuildConfig.VERSION_CODE})",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )

                        when (val u = state.updateState) {
                            UpdateUiState.Idle -> Unit
                            UpdateUiState.Checking -> Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(color = CyberEmerald, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Đang kiểm tra GitHub Releases...", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                            }
                            is UpdateUiState.UpToDate -> Text(
                                text = "Đang dùng bản mới nhất (${u.label}).",
                                color = CyberEmerald,
                                style = MaterialTheme.typography.bodySmall
                            )
                            is UpdateUiState.Available -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "Có bản mới: ${u.release.tagName} (${u.release.apkName})",
                                    color = CyberEmerald,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Button(
                                    onClick = { onDownloadRelease(u.release) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = CyberEmeraldDim,
                                        contentColor = CyberEmerald
                                    ),
                                    border = BorderStroke(1.dp, CyberEmerald.copy(alpha = 0.6f)),
                                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("download_update_button")
                                ) {
                                    Text("Tải APK qua DownloadManager")
                                }
                            }
                            is UpdateUiState.Info -> Text(
                                text = u.message,
                                color = TextSecondary,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onCheckUpdates,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CyberEmeraldDim,
                                    contentColor = CyberEmerald
                                ),
                                border = BorderStroke(1.dp, CyberEmerald.copy(alpha = 0.55f)),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("check_update_button")
                            ) {
                                Text("Kiểm tra", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    val customUrl = (state.updateState as? UpdateUiState.Info)?.fallbackUrl
                                        ?: (state.updateState as? UpdateUiState.Available)?.release?.htmlUrl
                                    onOpenReleasesPage(customUrl)
                                },
                                border = BorderStroke(1.dp, SubtleBorderNavy),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("open_github_releases_button")
                            ) {
                                Icon(Icons.Outlined.OpenInBrowser, contentDescription = "Mở GitHub", tint = TextPrimary, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("GitHub", color = TextPrimary, maxLines = 1)
                            }
                        }
                        Text(
                            text = "Ứng dụng không dùng quyền REQUEST_INSTALL_PACKAGES; bạn luôn có thể tải thủ công trực tiếp trên GitHub Releases.",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = DeepSlateSurface),
                    border = BorderStroke(1.dp, SubtleBorderNavy),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Info, contentDescription = "Giới hạn kỹ thuật", tint = TextSecondary, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Giới hạn kỹ thuật (minh bạch)",
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        HorizontalDivider(color = SubtleBorderNavy)
                        Text(
                            text = "• DNS & Lọc: chỉ đổi & lọc truy vấn tên miền (cổng 53), không đổi IP thật và giữ tốc độ gốc. Không chặn quảng cáo nhúng trong luồng video (như YouTube/TikTok).",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        Text(
                            text = "• Tập trung Game: chặn mạng nền của app đã tick để giảm nghẽn băng thông khi chơi game, không chạy song song bộ lọc quảng cáo.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        Text(
                            text = "• WireGuard: mã hóa toàn bộ lưu lượng qua máy chủ .conf của bạn (GoBackend chính thức).",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        Text(
                            text = "• Quyền riêng tư: không ghi lịch sử tên miền xuống bộ nhớ máy, không chứa quảng cáo hay SDK theo dõi.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(8.dp)) }
        }
    }
}
