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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import com.example.ui.components.GlassActionButton
import com.example.ui.components.GlassSwitch
import com.example.ui.theme.LiquidGlassColors
import com.example.ui.theme.tabularTextStyle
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
        containerColor = Color(0xF00C1422),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = "Nhật ký DNS (chỉ RAM)",
                        color = LiquidGlassColors.TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Tối đa $capacity · Tự xóa khi tắt VPN",
                        color = LiquidGlassColors.TextMuted,
                        fontSize = 13.sp
                    )
                }
                GlassSwitch(
                    checked = enabled,
                    accentColor = LiquidGlassColors.DnsPrimary,
                    onCheckedChange = onToggleEnabled,
                    modifier = Modifier.testTag("toggle_dns_log_enabled"),
                    contentDescriptionText = "Bật nhật ký DNS"
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    DnsQueryLogBuffer.ALLOWED_CAPACITIES.forEach { cap ->
                        val sel = cap == capacity
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("dns_log_cap_$cap")
                                .clickable { onSelectCapacity(cap) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (sel) LiquidGlassColors.DnsPrimary.copy(alpha = 0.22f) else Color(0x55060C16),
                            border = BorderStroke(1.dp, if (sel) LiquidGlassColors.DnsPrimary else Color.White.copy(alpha = 0.14f))
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "$cap",
                                    style = tabularTextStyle(MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp)),
                                    color = if (sel) LiquidGlassColors.DnsGlow else LiquidGlassColors.TextSecondary
                                )
                            }
                        }
                    }
                    Surface(
                        modifier = Modifier
                            .weight(1.2f)
                            .heightIn(min = 48.dp)
                            .testTag("dns_log_top10_toggle")
                            .clickable { showStatsView = !showStatsView },
                        shape = RoundedCornerShape(12.dp),
                        color = if (showStatsView) LiquidGlassColors.GamePrimary.copy(alpha = 0.22f) else Color(0x55060C16),
                        border = BorderStroke(1.dp, if (showStatsView) LiquidGlassColors.GamePrimary else Color.White.copy(alpha = 0.14f))
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "Top 10",
                                fontSize = 13.sp,
                                color = if (showStatsView) LiquidGlassColors.GameGlow else LiquidGlassColors.TextPrimary
                            )
                        }
                    }
                }

                if (showStatsView) {
                    HorizontalDivider(color = Color.White.copy(alpha = 0.10f))
                    LazyColumn(modifier = Modifier.fillMaxWidth().height(230.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            Text("Top 10 bị chặn", color = LiquidGlassColors.ErrorCoral, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                        if (topBlocked.isEmpty()) {
                            item { Text("Chưa có dữ liệu.", color = LiquidGlassColors.TextMuted, fontSize = 13.sp) }
                        } else {
                            items(topBlocked) { item ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(item.domain, color = LiquidGlassColors.TextPrimary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    Text(
                                        text = "${item.count}",
                                        style = tabularTextStyle(MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold)),
                                        color = LiquidGlassColors.ErrorCoral
                                    )
                                }
                            }
                        }
                        item {
                            Spacer(Modifier.height(6.dp))
                            Text("Top 10 truy vấn", color = LiquidGlassColors.DnsPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                        if (topQueried.isEmpty()) {
                            item { Text("Chưa có dữ liệu.", color = LiquidGlassColors.TextMuted, fontSize = 13.sp) }
                        } else {
                            items(topQueried) { item ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(item.domain, color = LiquidGlassColors.TextPrimary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    Text(
                                        text = "${item.count}",
                                        style = tabularTextStyle(MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold)),
                                        color = LiquidGlassColors.DnsPrimary
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        DnsLogFilter.entries.forEach { f ->
                            val selected = f == filter
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("dns_log_filter_${f.name.lowercase()}")
                                    .clickable { filter = f },
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) LiquidGlassColors.DnsPrimary.copy(alpha = 0.22f) else Color(0x55060C16),
                                border = BorderStroke(1.dp, if (selected) LiquidGlassColors.DnsPrimary else Color.White.copy(alpha = 0.14f))
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 2.dp)) {
                                    Text(
                                        text = f.labelVi,
                                        color = if (selected) LiquidGlassColors.DnsGlow else LiquidGlassColors.TextSecondary,
                                        fontSize = 13.sp,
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
                        placeholder = { Text("Lọc tên miền...", fontSize = 13.sp) },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = "Tìm tên miền trong nhật ký", tint = LiquidGlassColors.TextMuted) },
                        singleLine = true,
                        colors = glassTextFieldColors(LiquidGlassColors.DnsPrimary),
                        modifier = Modifier.fillMaxWidth().testTag("dns_log_search_input")
                    )

                    HorizontalDivider(color = Color.White.copy(alpha = 0.10f))

                    if (!enabled) {
                        Text(
                            text = "Nhật ký đang TẮT (mặc định) để tiết kiệm RAM. Bật công tắc trên để theo dõi truy vấn trực tiếp.",
                            color = LiquidGlassColors.TextSecondary,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    } else if (filtered.isEmpty()) {
                        Text(
                            text = "Chưa có truy vấn phù hợp.",
                            color = LiquidGlassColors.TextMuted,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().height(210.dp),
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

                if (entries.isNotEmpty()) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        GlassActionButton(
                            text = "Xuất .txt",
                            onClick = onExportTxt,
                            modifier = Modifier.weight(1f),
                            testTag = "export_dns_log_txt_button"
                        )
                        GlassActionButton(
                            text = "Xuất .csv",
                            accentColor = LiquidGlassColors.DnsPrimary,
                            onClick = onExportCsv,
                            modifier = Modifier.weight(1f),
                            testTag = "export_dns_log_csv_button"
                        )
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onClear,
                enabled = entries.isNotEmpty(),
                modifier = Modifier.heightIn(min = 48.dp).testTag("clear_dns_log_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Xóa nhật ký DNS",
                    tint = if (entries.isNotEmpty()) LiquidGlassColors.ErrorCoral else LiquidGlassColors.TextMuted,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text("Xóa", color = if (entries.isNotEmpty()) LiquidGlassColors.ErrorCoral else LiquidGlassColors.TextMuted, fontSize = 13.sp)
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp).testTag("close_dns_log_button")
            ) {
                Text("Đóng", color = LiquidGlassColors.DnsPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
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
        DnsLogOutcome.BLOCKED_REBINDING -> LiquidGlassColors.ErrorCoral
        DnsLogOutcome.ALLOWED_CUSTOM, DnsLogOutcome.SAFESEARCH -> LiquidGlassColors.WarningAmber
        DnsLogOutcome.CACHE_HIT, DnsLogOutcome.CACHE_STALE -> LiquidGlassColors.DnsPrimary
        DnsLogOutcome.ALLOWED -> LiquidGlassColors.TextSecondary
    }
    val timeText = remember(entry.timestampMs) {
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(entry.timestampMs))
    }

    Surface(
        color = Color(0x66060C16),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = entry.domain,
                color = LiquidGlassColors.TextPrimary,
                fontSize = 13.sp,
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
                    text = "$timeText · ${entry.qTypeName} · ${entry.latencyMs}ms",
                    style = tabularTextStyle(MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp)),
                    color = LiquidGlassColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = entry.detailVi,
                    color = badgeColor,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                GlassActionButton(
                    text = "Cho phép",
                    icon = Icons.Rounded.Add,
                    accentColor = LiquidGlassColors.DnsPrimary,
                    onClick = onQuickAllow,
                    modifier = Modifier.weight(1f)
                )
                GlassActionButton(
                    text = "Chặn",
                    icon = Icons.Rounded.Block,
                    accentColor = LiquidGlassColors.ErrorCoral,
                    onClick = onQuickBlock,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
