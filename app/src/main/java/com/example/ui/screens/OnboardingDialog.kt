package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.unit.sp
import com.example.data.preferences.QuickPreset
import com.example.ui.components.GlassActionButton
import com.example.ui.components.GlassCard
import com.example.ui.theme.LiquidGlassColors

/**
 * Sleek Liquid Glass Bottom Sheet 3-step onboarding (gentle scrim keeps backdrop legible).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingDialog(
    onComplete: (QuickPreset?) -> Unit
) {
    var step by remember { mutableIntStateOf(0) }
    var chosenPreset by remember { mutableStateOf(QuickPreset.DAILY) }
    val presetChoices = remember { listOf(QuickPreset.DAILY, QuickPreset.FAMILY, QuickPreset.GAMING) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = { onComplete(null) },
        sheetState = sheetState,
        containerColor = Color(0xEC0C1422),
        scrimColor = LiquidGlassColors.GlassScrim
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val icon = when (step) {
                        0 -> Icons.Rounded.Shield
                        1 -> Icons.Rounded.BatteryAlert
                        else -> Icons.Rounded.Tune
                    }
                    Icon(icon, contentDescription = null, tint = LiquidGlassColors.DnsPrimary, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = when (step) {
                            0 -> "Riêng tư & Cục bộ"
                            1 -> "Pin & Private DNS"
                            else -> "Cấu hình khởi đầu"
                        },
                        color = LiquidGlassColors.TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = "${step + 1}/3",
                    color = LiquidGlassColors.DnsPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            when (step) {
                0 -> {
                    GlassCard(cornerRadius = 18.dp, contentPadding = PaddingValues(14.dp)) {
                        Text(
                            text = "LDP VPN chạy cục bộ trên máy, không quảng cáo, không theo dõi lịch sử web và không tự cập nhật ngầm.",
                            color = LiquidGlassColors.TextSecondary,
                            fontSize = 14.sp,
                            lineHeight = 20.sp
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Dùng duy nhất 1 danh sách \"Ứng dụng được bỏ qua\" (addDisallowedApplication) cho cả 3 chế độ.",
                            color = LiquidGlassColors.TextPrimary,
                            fontSize = 13.sp,
                            lineHeight = 19.sp
                        )
                    }
                }
                1 -> {
                    GlassCard(cornerRadius = 18.dp, accentColor = LiquidGlassColors.GamePrimary, contentPadding = PaddingValues(14.dp)) {
                        Text(
                            text = "• Nên TẮT \"Private DNS\" ép tên máy chủ trong Android 9+ để bộ lọc DNS hoạt động đầy đủ.",
                            color = LiquidGlassColors.TextPrimary,
                            fontSize = 14.sp,
                            lineHeight = 20.sp
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "• Cấp quyền \"Không tối ưu pin\" trong tab Cài đặt để tránh bị hệ điều hành ngắt VPN khi khóa màn hình.",
                            color = LiquidGlassColors.TextSecondary,
                            fontSize = 13.sp,
                            lineHeight = 19.sp
                        )
                    }
                }
                else -> {
                    presetChoices.forEach { preset ->
                        val selected = preset == chosenPreset
                        val accent = if (preset == QuickPreset.GAMING) LiquidGlassColors.GamePrimary else LiquidGlassColors.DnsPrimary
                        Surface(
                            color = if (selected) accent.copy(alpha = 0.16f) else LiquidGlassColors.GlassBase,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, if (selected) accent else Color.White.copy(alpha = 0.14f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("onboarding_preset_${preset.name.lowercase()}")
                                .clickable { chosenPreset = preset }
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    text = preset.labelVi,
                                    color = if (selected) accent else LiquidGlassColors.TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = preset.subtitleVi,
                                    color = LiquidGlassColors.TextMuted,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = { onComplete(null) },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("onboarding_skip_button")
                ) {
                    Text("Bỏ qua", color = LiquidGlassColors.TextSecondary, fontSize = 14.sp)
                }
                Spacer(Modifier.weight(1f))
                GlassActionButton(
                    text = if (step < 2) "Tiếp theo" else "Bắt đầu",
                    filled = true,
                    accentColor = LiquidGlassColors.DnsPrimary,
                    onClick = { if (step < 2) step++ else onComplete(chosenPreset) },
                    modifier = Modifier.width(150.dp),
                    testTag = "onboarding_next_button"
                )
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}
