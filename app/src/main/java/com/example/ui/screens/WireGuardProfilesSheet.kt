package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.preferences.WireGuardProfile
import com.example.data.preferences.WireGuardProfilesState
import com.example.ui.components.GlassActionButton
import com.example.ui.components.GlassCard
import com.example.ui.components.LiquidGlassDialog
import com.example.ui.theme.LiquidGlassColors
import com.example.vpn.WireGuardConfigParser

/**
 * Multi-profile WireGuard manager section & editor dialog styled in Liquid Glass.
 * Strictly NO QR scanning / CAMERA permission; supports .conf file import & clipboard paste.
 */
@Composable
fun WireGuardProfilesList(
    profilesState: WireGuardProfilesState,
    activeFilterDnsIp: String? = null,
    isProbing: Boolean = false,
    probeMessage: String? = null,
    onSelectProfile: (String) -> Unit,
    onAddProfile: () -> Unit,
    onImportFile: () -> Unit,
    onEditProfile: (WireGuardProfile) -> Unit,
    onDuplicateProfile: (String) -> Unit,
    onRenameProfile: (String, String) -> Unit = { _, _ -> },
    onExportProfile: (String) -> Unit = {},
    onDeleteProfile: (String) -> Unit,
    onQuickProbe: (String) -> Unit = {}
) {
    var pendingDeleteProfile by remember { mutableStateOf<WireGuardProfile?>(null) }
    var pendingRenameProfile by remember { mutableStateOf<WireGuardProfile?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GlassActionButton(
                text = "Chọn .conf",
                icon = Icons.Rounded.FolderOpen,
                accentColor = LiquidGlassColors.WgPrimary,
                filled = profilesState.profiles.isEmpty(),
                onClick = onImportFile,
                modifier = Modifier.weight(1f),
                testTag = "wg_import_file_button"
            )
            GlassActionButton(
                text = "Thêm / Dán",
                icon = Icons.Rounded.Add,
                accentColor = LiquidGlassColors.WgPrimary,
                onClick = onAddProfile,
                modifier = Modifier.weight(1f),
                testTag = "wg_paste_button"
            )
        }

        if (profilesState.profiles.isEmpty()) {
            GlassCard(
                cornerRadius = 16.dp,
                accentColor = LiquidGlassColors.WgPrimary,
                contentPadding = PaddingValues(12.dp)
            ) {
                Text(
                    text = "Chưa có hồ sơ WireGuard. Ứng dụng không kèm máy chủ miễn phí — hãy nhập tệp .conf của riêng bạn.",
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = LiquidGlassColors.TextSecondary
                )
            }
        } else {
            profilesState.profiles.forEach { profile ->
                val isActive = profile.id == profilesState.activeProfile?.id
                val summary = remember(profile.configText) {
                    WireGuardConfigParser.extractSafeSummary(profile.configText)
                }
                val warnings = remember(profile.configText, activeFilterDnsIp) {
                    WireGuardConfigParser.buildConfigWarnings(profile.configText, activeFilterDnsIp)
                }
                GlassCard(
                    cornerRadius = 16.dp,
                    accentColor = LiquidGlassColors.WgPrimary,
                    highlighted = isActive,
                    fillColor = if (isActive) LiquidGlassColors.WgPrimary.copy(alpha = 0.16f) else LiquidGlassColors.GlassBase,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("wg_profile_item_${profile.id}")
                        .clickable { onSelectProfile(profile.id) }
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                if (isActive) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = "Hồ sơ đang chọn",
                                        tint = LiquidGlassColors.WgPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                }
                                Text(
                                    text = profile.name,
                                    color = if (isActive) LiquidGlassColors.WgGlow else LiquidGlassColors.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (profile.regionTag.isNotBlank()) {
                                Box(
                                    modifier = Modifier
                                        .background(
                                            color = LiquidGlassColors.WgPrimary.copy(alpha = 0.20f),
                                            shape = RoundedCornerShape(999.dp)
                                        )
                                        .padding(horizontal = 9.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = profile.regionTag,
                                        color = LiquidGlassColors.WgGlow,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }

                        if (summary != null) {
                            Text(
                                text = "Endpoint: ${summary.endpoint} · DNS: ${summary.dns}" +
                                    (if (summary.mtu != null) " · MTU ${summary.mtu}" else "") +
                                    (if (summary.hasPresharedKey) " · PSK" else ""),
                                color = LiquidGlassColors.TextMuted,
                                fontSize = 13.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        warnings.forEach { warn ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(Icons.Rounded.WarningAmber, contentDescription = "Cảnh báo cấu hình", tint = LiquidGlassColors.WarningAmber, modifier = Modifier.size(16.dp))
                                Text(warn, color = LiquidGlassColors.WarningAmber, fontSize = 13.sp)
                            }
                        }

                        if (isActive && !probeMessage.isNullOrBlank()) {
                            Text(probeMessage, color = LiquidGlassColors.DnsPrimary, fontSize = 13.sp)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = { onQuickProbe(profile.configText) },
                                enabled = !isProbing,
                                modifier = Modifier.testTag("wg_probe_${profile.id}")
                            ) {
                                if (isProbing && isActive) {
                                    CircularProgressIndicator(color = LiquidGlassColors.DnsPrimary, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                                } else {
                                    Icon(Icons.Rounded.Speed, contentDescription = "Thử nhanh hồ sơ", tint = LiquidGlassColors.DnsPrimary, modifier = Modifier.size(20.dp))
                                }
                            }
                            IconButton(
                                onClick = { onExportProfile(profile.id) },
                                modifier = Modifier.testTag("wg_export_${profile.id}")
                            ) {
                                Icon(Icons.Rounded.FileUpload, contentDescription = "Xuất tệp .conf", tint = LiquidGlassColors.InfoCyan, modifier = Modifier.size(19.dp))
                            }
                            IconButton(
                                onClick = { onDuplicateProfile(profile.id) },
                                modifier = Modifier.testTag("wg_duplicate_${profile.id}")
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Nhân bản hồ sơ", tint = LiquidGlassColors.TextSecondary, modifier = Modifier.size(19.dp))
                            }
                            IconButton(
                                onClick = { pendingRenameProfile = profile },
                                modifier = Modifier.testTag("wg_rename_${profile.id}")
                            ) {
                                Icon(Icons.Rounded.Edit, contentDescription = "Đổi tên hồ sơ", tint = LiquidGlassColors.WgPrimary, modifier = Modifier.size(19.dp))
                            }
                            IconButton(
                                onClick = { pendingDeleteProfile = profile },
                                modifier = Modifier.testTag("wg_delete_${profile.id}")
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Xóa hồ sơ", tint = LiquidGlassColors.ErrorCoral, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    pendingRenameProfile?.let { target ->
        var newName by remember(target.id) { mutableStateOf(target.name) }
        LiquidGlassDialog(
            onDismissRequest = { pendingRenameProfile = null },
            accentColor = LiquidGlassColors.WgPrimary,
            title = {
                Text("Đổi tên hồ sơ WireGuard", color = LiquidGlassColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("Tên hồ sơ mới", fontSize = 13.sp) },
                        singleLine = true,
                        colors = glassTextFieldColors(LiquidGlassColors.WgPrimary),
                        modifier = Modifier.fillMaxWidth().testTag("wg_rename_input")
                    )
                    TextButton(
                        onClick = {
                            pendingRenameProfile = null
                            onEditProfile(target)
                        },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Chỉnh sửa đầy đủ nội dung .conf", color = LiquidGlassColors.WgGlow, fontSize = 12.5.sp)
                    }
                }
            },
            confirmButton = {
                GlassActionButton(
                    text = "Lưu tên",
                    filled = true,
                    accentColor = LiquidGlassColors.WgPrimary,
                    onClick = {
                        val trimmed = newName.trim()
                        if (trimmed.isNotEmpty()) {
                            onRenameProfile(target.id, trimmed)
                            pendingRenameProfile = null
                        }
                    }
                )
            },
            dismissButton = {
                TextButton(onClick = { pendingRenameProfile = null }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Hủy", color = LiquidGlassColors.TextSecondary, fontSize = 14.sp)
                }
            }
        )
    }

    pendingDeleteProfile?.let { target ->
        ConfirmDestructiveDialog(
            title = "Xóa hồ sơ WireGuard?",
            message = "Hồ sơ \"${target.name}\" sẽ bị xóa vĩnh viễn khỏi thiết bị (không thể hoàn tác).",
            confirmLabel = "Xóa hồ sơ",
            onConfirm = { onDeleteProfile(target.id) },
            onDismiss = { pendingDeleteProfile = null }
        )
    }
}

@Composable
fun WireGuardProfileEditorDialog(
    existing: WireGuardProfile?,
    onDismiss: () -> Unit,
    onSave: (name: String, regionTag: String, configText: String) -> String?
) {
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    var name by remember(existing) { mutableStateOf(existing?.name.orEmpty()) }
    var regionTag by remember(existing) { mutableStateOf(existing?.regionTag.orEmpty()) }
    var text by remember(existing) { mutableStateOf(existing?.configText.orEmpty()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val initialAllowed = remember(existing) {
        existing?.let { WireGuardConfigParser.extractSafeSummary(it.configText)?.allowedIps }.orEmpty()
    }
    var ipv4Only by remember(existing) { mutableStateOf(initialAllowed.isNotBlank() && !initialAllowed.contains("::/0")) }
    var excludeLan by remember(existing) { mutableStateOf(initialAllowed.contains("192.192.0.0/10")) }

    val smartWarnings = remember(text) { WireGuardConfigParser.buildConfigWarnings(text) }

    LiquidGlassDialog(
        onDismissRequest = onDismiss,
        accentColor = LiquidGlassColors.WgPrimary,
        title = {
            Text(
                text = if (existing == null) "Thêm hồ sơ WireGuard" else "Chỉnh sửa hồ sơ",
                color = LiquidGlassColors.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Tên hồ sơ", fontSize = 13.sp) },
                        singleLine = true,
                        colors = glassTextFieldColors(LiquidGlassColors.WgPrimary),
                        modifier = Modifier.weight(1.4f).testTag("wg_dialog_name_input")
                    )
                    OutlinedTextField(
                        value = regionTag,
                        onValueChange = { regionTag = it },
                        label = { Text("Vùng", fontSize = 13.sp) },
                        singleLine = true,
                        colors = glassTextFieldColors(LiquidGlassColors.WgPrimary),
                        modifier = Modifier.weight(0.9f).testTag("wg_dialog_region_input")
                    )
                }

                GlassActionButton(
                    text = "Dán từ bộ nhớ tạm",
                    icon = Icons.Rounded.ContentPaste,
                    accentColor = LiquidGlassColors.WgPrimary,
                    onClick = {
                        val pasted = clipboard.getText()?.text.orEmpty()
                        if (pasted.isNotBlank()) {
                            text = pasted
                            errorMsg = null
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "wg_dialog_paste_clipboard"
                )

                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it
                        if (errorMsg != null) errorMsg = null
                    },
                    label = { Text("[Interface] ... [Peer] ...", fontSize = 13.sp) },
                    minLines = 5,
                    maxLines = 9,
                    isError = errorMsg != null,
                    colors = glassTextFieldColors(LiquidGlassColors.WgPrimary),
                    modifier = Modifier.fillMaxWidth().testTag("wg_dialog_config_input")
                )

                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clickable {
                                val next = !ipv4Only
                                ipv4Only = next
                                if (text.isNotBlank()) text = WireGuardConfigParser.rewriteAllowedIps(text, next, excludeLan)
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = ipv4Only,
                            onCheckedChange = { next ->
                                ipv4Only = next
                                if (text.isNotBlank()) text = WireGuardConfigParser.rewriteAllowedIps(text, next, excludeLan)
                            },
                            colors = CheckboxDefaults.colors(checkedColor = LiquidGlassColors.WgPrimary, checkmarkColor = Color.Black)
                        )
                        Text("Chỉ IPv4", color = LiquidGlassColors.TextPrimary, fontSize = 13.sp)
                    }
                    Row(
                        modifier = Modifier
                            .weight(1.2f)
                            .heightIn(min = 48.dp)
                            .clickable {
                                val next = !excludeLan
                                excludeLan = next
                                if (text.isNotBlank()) text = WireGuardConfigParser.rewriteAllowedIps(text, ipv4Only, next)
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = excludeLan,
                            onCheckedChange = { next ->
                                excludeLan = next
                                if (text.isNotBlank()) text = WireGuardConfigParser.rewriteAllowedIps(text, ipv4Only, next)
                            },
                            colors = CheckboxDefaults.colors(checkedColor = LiquidGlassColors.WgPrimary, checkmarkColor = Color.Black)
                        )
                        Text("Loại trừ LAN", color = LiquidGlassColors.TextPrimary, fontSize = 13.sp)
                    }
                }

                smartWarnings.forEach { w ->
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Text("⚠ $w", color = LiquidGlassColors.WarningAmber, fontSize = 13.sp)
                    }
                }

                errorMsg?.let { err ->
                    Text(
                        text = err,
                        color = Color(0xFFFCA5A5),
                        fontSize = 13.sp,
                        modifier = Modifier.testTag("wg_dialog_error_text")
                    )
                }

                Text(
                    text = "Khóa PrivateKey/PresharedKey chỉ lưu cục bộ trong MODE_PRIVATE, không ghi log và không xuất ra JSON.",
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = LiquidGlassColors.TextMuted
                )
            }
        },
        confirmButton = {
            GlassActionButton(
                text = "Lưu hồ sơ",
                filled = true,
                accentColor = LiquidGlassColors.WgPrimary,
                onClick = {
                    val err = onSave(name.trim(), regionTag.trim(), text.trim())
                    if (err == null) onDismiss() else errorMsg = err
                },
                testTag = "wg_dialog_save_button"
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Hủy", color = LiquidGlassColors.TextSecondary, fontSize = 14.sp)
            }
        }
    )
}
