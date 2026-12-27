package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassCompactActionButton
import com.example.ui.components.GlassSheetPanel
import com.example.ui.components.LiquidPhysics
import com.example.ui.components.LiquidSheetDragHandle
import com.example.ui.theme.LiquidGlassColors

/**
 * Sleek translucent refractive Liquid Glass 3-step onboarding sheet.
 * Uses the unified GlassSheetPanel (API 31+ blur & API 33+ AGSL refraction) + Tinted Glass Pill button.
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
    val accent = if (step == 2 && chosenPreset == QuickPreset.GAMING) {
        LiquidGlassColors.GamePrimary
    } else {
        LiquidGlassColors.DnsPrimary
    }

    ModalBottomSheet(
        onDismissRequest = { onComplete(null) },
        sheetState = sheetState,
        containerColor = Color.Transparent,
        scrimColor = Color(0x40020610),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = null
    ) {
        GlassSheetPanel(accentColor = accent) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center
                ) {
                    LiquidSheetDragHandle(accentColor = accent)
                }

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
                        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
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
                        color = accent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                AnimatedContent(
                    targetState = step,
                    transitionSpec = {
                        val forward = targetState >= initialState
                        (slideInHorizontally(animationSpec = LiquidPhysics.springSpec()) { w ->
                            if (forward) w / 4 else -w / 4
                        } + fadeIn(animationSpec = LiquidPhysics.springSpec()) +
                            scaleIn(initialScale = LiquidPhysics.MODAL_ENTER_SCALE, animationSpec = LiquidPhysics.springSpec())) togetherWith
                            (slideOutHorizontally(animationSpec = LiquidPhysics.springSpec()) { w ->
                                if (forward) -w / 5 else w / 5
                            } + fadeOut(animationSpec = LiquidPhysics.springSpec()))
                    },
                    label = "onboardingStep"
                ) { activeStep ->
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        when (activeStep) {
                            0 -> {
                                Text(
                                    text = "LDP VPN chạy cục bộ trên máy — không quảng cáo, không theo dõi lịch sử web và không tự cập nhật ngầm.",
                                    color = LiquidGlassColors.TextSecondary,
                                    fontSize = 13.5.sp,
                                    lineHeight = 19.sp
                                )
                                Text(
                                    text = "Dùng duy nhất 1 danh sách \"Ứng dụng được bỏ qua\" cho cả 3 chế độ.",
                                    color = LiquidGlassColors.TextPrimary,
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp
                                )
                            }
                            1 -> {
                                Text(
                                    text = "• Nên TẮT \"Private DNS\" ép tên máy chủ trên Android 9+ để bộ lọc DNS hoạt động đầy đủ.",
                                    color = LiquidGlassColors.TextPrimary,
                                    fontSize = 13.5.sp,
                                    lineHeight = 19.sp
                                )
                                Text(
                                    text = "• Bật \"Không tối ưu pin\" trong Cài đặt để tránh hệ thống tự ngắt VPN khi khóa màn hình.",
                                    color = LiquidGlassColors.TextSecondary,
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp
                                )
                            }
                            else -> {
                                presetChoices.forEach { preset ->
                                    val selected = preset == chosenPreset
                                    val pAccent = if (preset == QuickPreset.GAMING) LiquidGlassColors.GamePrimary else LiquidGlassColors.DnsPrimary
                                    GlassCard(
                                        cornerRadius = 16.dp,
                                        accentColor = pAccent,
                                        highlighted = selected,
                                        fillColor = if (selected) pAccent.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.04f),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("onboarding_preset_${preset.name.lowercase()}")
                                            .clickable { chosenPreset = preset }
                                    ) {
                                        Text(
                                            text = preset.labelVi,
                                            color = if (selected) Color.White else LiquidGlassColors.TextPrimary,
                                            fontSize = 14.5.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = preset.subtitleVi,
                                            color = LiquidGlassColors.TextSecondary,
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = { onComplete(null) },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("onboarding_skip_button")
                    ) {
                        Text(
                            "Bỏ qua",
                            color = LiquidGlassColors.TextPrimary.copy(alpha = 0.88f),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    GlassCompactActionButton(
                        text = if (step < 2) "Tiếp theo" else "Bắt đầu",
                        filled = true,
                        accentColor = accent,
                        onClick = { if (step < 2) step++ else onComplete(chosenPreset) },
                        modifier = Modifier.width(128.dp),
                        testTag = "onboarding_next_button"
                    )
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}
