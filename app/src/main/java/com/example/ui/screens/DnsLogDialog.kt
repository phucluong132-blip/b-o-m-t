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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.CyberAmber
import com.example.ui.theme.CyberEmerald
import com.example.ui.theme.CyberEmeraldDim
import com.example.ui.theme.DeepSlateSurface
import com.example.ui.theme.ElevatedNavySurface
import com.example.ui.theme.SubtleBorderNavy
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.vpn.DnsLogEntry
import com.example.vpn.DnsLogFilter
import com.example.vpn.DnsLogOutcome
import com.example.vpn.DnsQueryLogBuffer
import com.example.vpn.DomainCount
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DnsLogDialog(
    enabled: Boolean,
    capacity: Int,
    entries: List<DnsLogEntry>,
    topBlocked: List<DomainCount>,
    topQueried: List<DomainCount>,
    onDialogOpenChanged: (Boolean) -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectCapacity: (Int) -> Unit,
    onExportTxt: () -> Unit,
    onExportCsv: () -> Unit,
    onClear: () -> Unit,
    onQuickAllow: (String) -> Unit,
    onQuickBlock: (String) -> Unit,
    onDismiss: () -> Unit
) {
    DisposableEffect(Unit) {
        onDialogOpenChanged(true)
        onDispose { onDialogOpenChanged(false) }
    }

    var filter by remember { mutableStateOf(DnsLogFilter.ALL) }
    var searchQuery by remember { mutableStateOf("") }
    var showStatsView by remember { mutableStateOf(false) }

    val filtered = remember(entries, filter, searchQuery) {
        DnsQueryLogBuffer.filterEntries(entries, filter, searchQuery)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DeepSlateSurface,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Nhật ký DNS (chỉ RAM)",
                        color = TextPrimary,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Tối đa $capacity truy vấn • Tự xóa khi tắt VPN",
                        color = TextSecondary,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                Switch(
                    checked = enabled,
                    onCheckedChange = onToggleEnabled,
                    modifier = Modifier.testTag("toggle_dns_log_enabled"),
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.Black,
                        checkedTrackColor = CyberEmerald,
                        uncheckedThumbColor = TextSecondary,
                        uncheckedTrackColor = ElevatedNavySurface
                    )
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Capacity chips: 300 / 1000 / 3000 + Top 10 toggle
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    DnsQueryLogBuffer.ALLOWED_CAPACITIES.forEach { cap ->
                        val sel = cap == capacity
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("dns_log_cap_$cap")
                                .clickable { onSelectCapacity(cap) },
                            shape = RoundedCornerShape(10.dp),
                            color = if (sel) CyberEmeraldDim else ElevatedNavySurface,
                            border = BorderStroke(1.dp, if (sel) CyberEmerald else SubtleBorderNavy)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text("$cap", fontSize = 11.sp, color = if (sel) CyberEmerald else TextSecondary)
                            }
                        }
                    }
                    Surface(
                        modifier = Modifier
                            .weight(1.2f)
                            .height(48.dp)
                            .testTag("dns_log_top10_toggle")
                            .clickable { showStatsView = !showStatsView },
                        shape = RoundedCornerShape(10.dp),
                        color = if (showStatsView) CyberAmber.copy(alpha = 0.16f) else ElevatedNavySurface,
                        border = BorderStroke(1.dp, if (showStatsView) CyberAmber else SubtleBorderNavy)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("Top 10", fontSize = 11.sp, color = if (showStatsView) CyberAmber else TextPrimary)
                        }
                    }
                }

                if (showStatsView) {
                    HorizontalDivider(color = SubtleBorderNavy)
                    LazyColumn(modifier = Modifier.fillMaxWidth().height(250.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            Text("Top 10 bị chặn nhiều nhất", color = AlertCrimson, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        }
                        if (topBlocked.isEmpty()) {
                            item { Text("Chưa có dữ liệu.", color = TextMuted, style = MaterialTheme.typography.labelSmall) }
                        } else {
                            items(topBlocked) { item ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(item.domain, color = TextPrimary, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    Text("${item.count}", color = AlertCrimson, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        item {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text("Top 10 truy vấn nhiều nhất", color = CyberEmerald, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        }
                        if (topQueried.isEmpty()) {
                            item { Text("Chưa có dữ liệu.", color = TextMuted, style = MaterialTheme.typography.labelSmall) }
                        } else {
                            items(topQueried) { item ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(item.domain, color = TextPrimary, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    Text("${item.count}", color = CyberEmerald, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        DnsLogFilter.entries.forEach { f ->
                            val selected = f == filter
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("dns_log_filter_${f.name.lowercase()}")
                                    .clickable { filter = f },
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) CyberEmeraldDim else ElevatedNavySurface,
                                border = BorderStroke(1.dp, if (selected) CyberEmerald else SubtleBorderNavy)
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 2.dp)) {
                                    Text(
                                        text = f.labelVi,
                                        color = if (selected) CyberEmerald else TextSecondary,
                                        fontSize = 10.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Lọc theo tên miền...") },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = "Tìm tên miền trong nhật ký") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("dns_log_search_input")
                    )

                    HorizontalDivider(color = SubtleBorderNavy)

                    if (!enabled) {
                        Text(
                            text = "Nhật ký đang TẮT (mặc định) để tiết kiệm RAM. Bật công tắc phía trên để theo dõi truy vấn trực tiếp trong bộ nhớ RAM.",
                            color = TextSecondary,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                    } else if (filtered.isEmpty()) {
                        Text(
                            text = "Chưa có truy vấn phù hợp.",
                            color = TextMuted,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().height(220.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(filtered, key = { it.id }) { entry ->
                                DnsLogEntryRow(
                                    entry = entry,
                                    onQuickAllow = { onQuickAllow(entry.domain) },
                                    onQuickBlock = { onQuickBlock(entry.domain) }
                                )
                            }
                        }
                    }
                }

                // Manual SAF export buttons
                if (entries.isNotEmpty()) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = onExportTxt,
                            border = BorderStroke(1.dp, SubtleBorderNavy),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("export_dns_log_txt_button")
                        ) {
                            Text("Xuất .txt", color = TextPrimary, fontSize = 11.sp)
                        }
                        OutlinedButton(
                            onClick = onExportCsv,
                            border = BorderStroke(1.dp, CyberEmerald.copy(alpha = 0.5f)),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("export_dns_log_csv_button")
                        ) {
                            Text("Xuất .csv", color = CyberEmerald, fontSize = 11.sp)
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onClear,
                enabled = entries.isNotEmpty(),
                modifier = Modifier.height(48.dp).testTag("clear_dns_log_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "Xóa nhật ký DNS",
                    tint = if (entries.isNotEmpty()) AlertCrimson else TextMuted,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("Xóa", color = if (entries.isNotEmpty()) AlertCrimson else TextMuted)
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.height(48.dp).testTag("close_dns_log_button")
            ) {
                Text("Đóng", color = CyberEmerald)
            }
        }
    )
}

@Composable
private fun DnsLogEntryRow(
    entry: DnsLogEntry,
    onQuickAllow: () -> Unit,
    onQuickBlock: () -> Unit
) {
    val badgeColor = when (entry.outcome) {
        DnsLogOutcome.BLOCKED_FILTER,
        DnsLogOutcome.BLOCKED_CUSTOM,
        DnsLogOutcome.BLOCKED_CNAME,
        DnsLogOutcome.BLOCKED_REBINDING -> AlertCrimson
        DnsLogOutcome.ALLOWED_CUSTOM, DnsLogOutcome.SAFESEARCH -> CyberAmber
        DnsLogOutcome.CACHE_HIT, DnsLogOutcome.CACHE_STALE -> CyberEmerald
        DnsLogOutcome.ALLOWED -> TextSecondary
    }
    val timeText = remember(entry.timestampMs) {
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(entry.timestampMs))
    }

    Surface(
        color = ElevatedNavySurface,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, SubtleBorderNavy),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = entry.domain,
                color = TextPrimary,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "$timeText • ${entry.qTypeName} • ${entry.protocolLabel} • ${entry.latencyMs}ms",
                    color = TextMuted,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = entry.detailVi,
                    color = badgeColor,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedButton(
                    onClick = onQuickAllow,
                    border = BorderStroke(1.dp, CyberEmerald.copy(alpha = 0.5f)),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = "Cho phép tên miền", tint = CyberEmerald, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("+ Cho phép", color = CyberEmerald, fontSize = 11.sp, maxLines = 1)
                }
                OutlinedButton(
                    onClick = onQuickBlock,
                    border = BorderStroke(1.dp, AlertCrimson.copy(alpha = 0.5f)),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Icon(Icons.Outlined.Block, contentDescription = "Chặn tên miền", tint = AlertCrimson, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("+ Chặn", color = AlertCrimson, fontSize = 11.sp, maxLines = 1)
                }
            }
        }
    }
}
