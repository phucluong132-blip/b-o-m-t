package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import com.example.ui.theme.AccentDns
import com.example.ui.theme.AccentError
import com.example.ui.theme.AccentGame
import com.example.ui.theme.AccentWireGuard
import com.example.ui.theme.DeepSlateSurface
import com.example.ui.theme.ElevatedNavySurface
import com.example.ui.theme.SubtleBorderNavy
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.vpn.WireGuardConfigParser

/**
 * Multi-profile WireGuard manager section & editor dialogs.
 * Strictly NO QR scanning / CAMERA permission; supports .conf file import & clipboard paste.
 * Adds Quick Probe, AllowedIPs IPv4-only/exclude-LAN toggles, smart warnings, and 2-step delete confirm.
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
    onDeleteProfile: (String) -> Unit,
    onQuickProbe: (String) -> Unit = {}
) {
    var pendingDeleteProfile by remember { mutableStateOf<WireGuardProfile?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onImportFile,
                colors = ButtonDefaults.buttonColors(
                    containerColor = AccentWireGuard.copy(alpha = 0.16f),
                    contentColor = AccentWireGuard
                ),
                border = BorderStroke(1.dp, AccentWireGuard.copy(alpha = 0.6f)),
                contentPadding = PaddingValues(horizontal = 10.dp),
                modifier = Modifier.weight(1f).height(48.dp).testTag("wg_import_file_button")
            ) {
                Icon(Icons.Outlined.FolderOpen, contentDescription = "Nhập tệp .conf", modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Chọn .conf", maxLines = 1, fontSize = 12.sp)
            }
            OutlinedButton(
                onClick = onAddProfile,
                border = BorderStroke(1.dp, AccentWireGuard.copy(alpha = 0.55f)),
                contentPadding = PaddingValues(horizontal = 10.dp),
                modifier = Modifier.weight(1f).height(48.dp).testTag("wg_paste_button")
            ) {
                Icon(Icons.Outlined.Add, contentDescription = "Thêm hồ sơ", tint = AccentWireGuard, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Thêm / Dán", color = AccentWireGuard, maxLines = 1, fontSize = 12.sp)
            }
        }

        if (profilesState.profiles.isEmpty()) {
            Surface(
                color = ElevatedNavySurface,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, SubtleBorderNavy),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Chưa có hồ sơ WireGuard nào. Nhập file .conf hoặc dán cấu hình để tạo hồ sơ đầu tiên.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    modifier = Modifier.padding(12.dp)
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
                Surface(
                    color = if (isActive) AccentWireGuard.copy(alpha = 0.12f) else ElevatedNavySurface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, if (isActive) AccentWireGuard else SubtleBorderNavy),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("wg_profile_item_${profile.id}")
                        .clickable { onSelectProfile(profile.id) }
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isActive) {
                                    Icon(
                                        imageVector = Icons.Outlined.CheckCircle,
                                        contentDescription = "Hồ sơ đang chọn",
                                        tint = AccentWireGuard,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                }
                                Text(
                                    text = profile.name,
                                    color = if (isActive) AccentWireGuard else TextPrimary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (profile.regionTag.isNotBlank()) {
                                Surface(
                                    color = DeepSlateSurface,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, SubtleBorderNavy)
                                ) {
                                    Text(
                                        text = profile.regionTag,
                                        color = TextSecondary,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }

                        if (summary != null) {
                            Text(
                                text = "Endpoint: ${summary.endpoint} • DNS: ${summary.dns}" +
                                    (if (summary.mtu != null) " • MTU ${summary.mtu}" else "") +
                                    (if (summary.hasPresharedKey) " • PSK" else ""),
                                color = TextSecondary,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        warnings.forEach { warn ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(Icons.Outlined.WarningAmber, contentDescription = "Cảnh báo cấu hình", tint = AccentGame, modifier = Modifier.size(14.dp))
                                Text(warn, color = AccentGame, style = MaterialTheme.typography.labelSmall)
                            }
                        }

                        if (isActive && !probeMessage.isNullOrBlank()) {
                            Text(
                                text = probeMessage,
                                color = AccentDns,
                                style = MaterialTheme.typography.labelSmall
                            )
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
                                    CircularProgressIndicator(color = AccentDns, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                                } else {
                                    Icon(Icons.Outlined.Speed, contentDescription = "Thử nhanh hồ sơ", tint = AccentDns, modifier = Modifier.size(18.dp))
                                }
                            }
                            IconButton(
                                onClick = { onDuplicateProfile(profile.id) },
                                modifier = Modifier.testTag("wg_duplicate_${profile.id}")
                            ) {
                                Icon(Icons.Outlined.ContentCopy, contentDescription = "Nhân bản hồ sơ", tint = TextSecondary, modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = { onEditProfile(profile) },
                                modifier = Modifier.testTag("wg_edit_${profile.id}")
                            ) {
                                Icon(Icons.Outlined.Edit, contentDescription = "Sửa / Đổi tên hồ sơ", tint = AccentWireGuard, modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = { pendingDeleteProfile = profile },
                                modifier = Modifier.testTag("wg_delete_${profile.id}")
                            ) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Xóa hồ sơ", tint = AccentError, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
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

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DeepSlateSurface,
        title = {
            Text(
                text = if (existing == null) "Thêm hồ sơ WireGuard" else "Chỉnh sửa hồ sơ",
                color = TextPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Tên hồ sơ") },
                        singleLine = true,
                        modifier = Modifier.weight(1.4f).testTag("wg_dialog_name_input")
                    )
                    OutlinedTextField(
                        value = regionTag,
                        onValueChange = { regionTag = it },
                        label = { Text("Vùng (vd: SG)") },
                        singleLine = true,
                        modifier = Modifier.weight(0.9f).testTag("wg_dialog_region_input")
                    )
                }

                OutlinedButton(
                    onClick = {
                        val pasted = clipboard.getText()?.text.orEmpty()
                        if (pasted.isNotBlank()) {
                            text = pasted
                            errorMsg = null
                        }
                    },
                    border = BorderStroke(1.dp, SubtleBorderNavy),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("wg_dialog_paste_clipboard")
                ) {
                    Icon(Icons.Outlined.ContentPaste, contentDescription = "Dán từ bộ nhớ tạm", tint = AccentWireGuard, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Dán từ bộ nhớ tạm", color = AccentWireGuard, fontSize = 12.sp)
                }

                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it
                        if (errorMsg != null) errorMsg = null
                    },
                    label = { Text("[Interface] ... [Peer] ...") },
                    minLines = 5,
                    maxLines = 9,
                    isError = errorMsg != null,
                    modifier = Modifier.fillMaxWidth().testTag("wg_dialog_config_input")
                )

                // AllowedIPs quick rewrite toggles
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                val next = !ipv4Only
                                ipv4Only = next
                                if (text.isNotBlank()) {
                                    text = WireGuardConfigParser.rewriteAllowedIps(text, next, excludeLan)
                                }
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = ipv4Only,
                            onCheckedChange = { next ->
                                ipv4Only = next
                                if (text.isNotBlank()) text = WireGuardConfigParser.rewriteAllowedIps(text, next, excludeLan)
                            },
                            colors = CheckboxDefaults.colors(checkedColor = AccentWireGuard, checkmarkColor = Color.Black)
                        )
                        Text("Chỉ IPv4", color = TextPrimary, fontSize = 11.sp)
                    }
                    Row(
                        modifier = Modifier
                            .weight(1.2f)
                            .clickable {
                                val next = !excludeLan
                                excludeLan = next
                                if (text.isNotBlank()) {
                                    text = WireGuardConfigParser.rewriteAllowedIps(text, ipv4Only, next)
                                }
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = excludeLan,
                            onCheckedChange = { next ->
                                excludeLan = next
                                if (text.isNotBlank()) text = WireGuardConfigParser.rewriteAllowedIps(text, ipv4Only, next)
                            },
                            colors = CheckboxDefaults.colors(checkedColor = AccentWireGuard, checkmarkColor = Color.Black)
                        )
                        Text("Loại trừ LAN", color = TextPrimary, fontSize = 11.sp)
                    }
                }

                smartWarnings.forEach { w ->
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Text("⚠ $w", color = AccentGame, style = MaterialTheme.typography.labelSmall)
                    }
                }

                errorMsg?.let { err ->
                    Text(
                        text = err,
                        color = Color(0xFFFCA5A5),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.testTag("wg_dialog_error_text")
                    )
                }

                Text(
                    text = "Khóa bí mật PrivateKey/PresharedKey chỉ lưu cục bộ trong MODE_PRIVATE, không ghi log và không xuất ra tệp sao lưu JSON.",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val err = onSave(name.trim(), regionTag.trim(), text.trim())
                    if (err == null) onDismiss() else errorMsg = err
                },
                modifier = Modifier.height(48.dp).testTag("wg_dialog_save_button")
            ) {
                Text("Lưu hồ sơ", color = AccentWireGuard, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.height(48.dp)) {
                Text("Hủy", color = TextSecondary)
            }
        }
    )
}
