package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.preferences.QuickPreset
import com.example.ui.theme.AccentDns
import com.example.ui.theme.AccentGame
import com.example.ui.theme.DeepSlateSurface
import com.example.ui.theme.ElevatedNavySurface
import com.example.ui.theme.SubtleBorderNavy
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

/**
 * Lightweight 3-step first-launch guide (no splash screen delay, skippable immediately).
 */
@Composable
fun OnboardingDialog(
    onComplete: (QuickPreset?) -> Unit
) {
    var step by remember { mutableIntStateOf(0) }
    var chosenPreset by remember { mutableStateOf(QuickPreset.DAILY) }
    val presetChoices = remember { listOf(QuickPreset.DAILY, QuickPreset.FAMILY, QuickPreset.GAMING) }

    AlertDialog(
        onDismissRequest = { onComplete(null) },
        containerColor = DeepSlateSurface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val icon = when (step) {
                    0 -> Icons.Outlined.Shield
                    1 -> Icons.Outlined.BatteryAlert
                    else -> Icons.Outlined.Tune
                }
                Icon(icon, contentDescription = null, tint = AccentDns, modifier = Modifier.size(22.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = when (step) {
                        0 -> "Riêng tư & Cục bộ (1/3)"
                        1 -> "Pin & Private DNS (2/3)"
                        else -> "Chọn cấu hình khởi đầu (3/3)"
                    },
                    color = TextPrimary,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (step) {
                    0 -> {
                        Text(
                            text = "LDP VPN chạy hoàn toàn cục bộ trên thiết bị, không quảng cáo, không thu thập lịch sử duyệt web và không tự cập nhật ngầm.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        Text(
                            text = "Mọi ứng dụng đều dùng chung 1 danh sách \"Ứng dụng được bỏ qua\" (addDisallowedApplication) để dễ kiểm soát và không gây nhầm lẫn.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary
                        )
                    }
                    1 -> {
                        Text(
                            text = "• Nên TẮT \"DNS riêng tư (Private DNS)\" trong cài đặt Android 9+ để tránh bỏ qua bộ lọc DNS của LDP VPN.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary
                        )
                        Text(
                            text = "• Nếu dùng máy Xiaomi/OPPO/vivo/Samsung, hãy cấp quyền \"Không tối ưu pin\" trong tab Cài đặt để tránh bị ngắt VPN khi khóa màn hình.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    else -> {
                        Text(
                            text = "Chọn nhanh một chế độ ban đầu (có thể đổi bất cứ lúc nào):",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        presetChoices.forEach { preset ->
                            val selected = preset == chosenPreset
                            val accent = if (preset == QuickPreset.GAMING) AccentGame else AccentDns
                            Surface(
                                color = if (selected) accent.copy(alpha = 0.16f) else ElevatedNavySurface,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, if (selected) accent else SubtleBorderNavy),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("onboarding_preset_${preset.name.lowercase()}")
                                    .clickable { chosenPreset = preset }
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = preset.labelVi,
                                        color = if (selected) accent else TextPrimary,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = preset.subtitleVi,
                                        color = TextSecondary,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = { onComplete(null) },
                modifier = Modifier.height(48.dp).testTag("onboarding_skip_button")
            ) {
                Text("Bỏ qua", color = TextSecondary)
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (step < 2) step++ else onComplete(chosenPreset)
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = AccentDns.copy(alpha = 0.2f),
                    contentColor = AccentDns
                ),
                border = BorderStroke(1.dp, AccentDns.copy(alpha = 0.7f)),
                modifier = Modifier.height(48.dp).testTag("onboarding_next_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(if (step < 2) "Tiếp theo" else "Bắt đầu", color = Color(0xFF4ADE80), fontWeight = FontWeight.SemiBold)
                }
            }
        }
    )
}
