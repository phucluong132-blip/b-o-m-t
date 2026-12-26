package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.preferences.CustomDnsEntry
import com.example.system.PinLockManager
import com.example.ui.theme.AccentDns
import com.example.ui.theme.AccentError
import com.example.ui.theme.AccentGame
import com.example.ui.theme.AccentWireGuard
import com.example.ui.theme.DeepSlateSurface
import com.example.ui.theme.ElevatedNavySurface
import com.example.ui.theme.SubtleBorderNavy
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.InstalledAppItem
import com.example.vpn.BlockCategory
import com.example.vpn.DailyStatEntry
import com.example.vpn.DomainFilterEngine
import com.example.vpn.DomainTraceResult
import com.example.vpn.FocusSchedule
import com.example.vpn.NetworkDiagnostics
import com.example.vpn.SplitTunnelVerdict
import java.util.Calendar
import java.util.UUID

/** Pure Compose Canvas line chart for 15s/30s live ping monitoring (zero external chart libs). */
@Composable
fun LivePingLineChart(
    result: NetworkDiagnostics.LivePingResult,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val samples = result.samplesMs
    val maxVal = (samples.filterNotNull().maxOrNull() ?: 100).coerceAtLeast(50).toFloat()
    val totalSlots = result.durationSec.coerceAtLeast(15)

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp)
                .padding(vertical = 4.dp)
        ) {
            val w = size.width
            val h = size.height
            // Subtle baseline & midpoint guides
            drawLine(color = SubtleBorderNavy, start = Offset(0f, h), end = Offset(w, h), strokeWidth = 1.5f)
            drawLine(color = SubtleBorderNavy.copy(alpha = 0.55f), start = Offset(0f, h / 2f), end = Offset(w, h / 2f), strokeWidth = 1f)

            if (samples.isEmpty()) return@Canvas
            val stepX = w / (totalSlots - 1).coerceAtLeast(1)
            val path = Path()
            var penDown = false

            samples.forEachIndexed { idx, value ->
                val x = idx * stepX
                if (value == null) {
                    penDown = false
                    drawCircle(color = AccentError, radius = 4.dp.toPx(), center = Offset(x, h - 6f))
                } else {
                    val norm = (value / maxVal).coerceIn(0f, 1f)
                    val y = h - (norm * (h - 10f)) - 4f
                    if (!penDown) {
                        path.moveTo(x, y)
                        penDown = true
                    } else {
                        path.lineTo(x, y)
                    }
                    val dotColor = if (value >= 120) AccentGame else accent
                    drawCircle(color = dotColor, radius = 2.8.dp.toPx(), center = Offset(x, y))
                }
            }
            drawPath(
                path = path,
                color = accent,
                style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = "TB: ${result.avgMs?.let { "${it}ms" } ?: "—"} • Max: ${result.maxMs?.let { "${it}ms" } ?: "—"}",
                style = MaterialTheme.typography.labelSmall,
                color = TextPrimary
            )
            Text(
                text = "Gai: ${result.spikeCount} • Rớt: ${result.lossCount}/${samples.size}",
                style = MaterialTheme.typography.labelSmall,
                color = if (result.lossCount > 0) AccentError else if (result.spikeCount > 0) AccentGame else AccentDns
            )
        }
    }
}

/** Pure Compose Canvas bar chart for 7-day / 30-day aggregate stats (zero domains stored). */
@Composable
fun DailyStatsBarChart(
    series: List<DailyStatEntry>,
    showWireGuard: Boolean,
    modifier: Modifier = Modifier
) {
    val maxVal = if (showWireGuard) {
        series.maxOfOrNull { it.wgRxBytes + it.wgTxBytes } ?: 1L
    } else {
        series.maxOfOrNull { it.totalQueries } ?: 1L
    }.coerceAtLeast(1L).toFloat()

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(84.dp)
        ) {
            if (series.isEmpty()) return@Canvas
            val w = size.width
            val h = size.height
            drawLine(color = SubtleBorderNavy, start = Offset(0f, h), end = Offset(w, h), strokeWidth = 1.5f)
            val slotW = w / series.size.toFloat()
            val barW = (slotW * 0.65f).coerceAtLeast(3f)
            series.forEachIndexed { i, entry ->
                val x = i * slotW + (slotW - barW) / 2f
                if (showWireGuard) {
                    val total = (entry.wgRxBytes + entry.wgTxBytes).toFloat()
                    val barH = (total / maxVal) * (h - 6f)
                    if (barH > 0f) {
                        drawRect(
                            color = AccentWireGuard,
                            topLeft = Offset(x, h - barH),
                            size = Size(barW, barH)
                        )
                    }
                } else {
                    val qH = (entry.totalQueries.toFloat() / maxVal) * (h - 6f)
                    val bH = (entry.totalBlocked.toFloat() / maxVal) * (h - 6f)
                    if (qH > 0f) {
                        drawRect(
                            color = AccentDns.copy(alpha = 0.35f),
                            topLeft = Offset(x, h - qH),
                            size = Size(barW, qH)
                        )
                    }
                    if (bH > 0f) {
                        drawRect(
                            color = AccentError.copy(alpha = 0.85f),
                            topLeft = Offset(x, h - bH),
                            size = Size(barW, bH)
                        )
                    }
                }
            }
        }
        val firstLabel = series.firstOrNull()?.dateKey?.takeLast(5).orEmpty()
        val lastLabel = series.lastOrNull()?.dateKey?.takeLast(5).orEmpty()
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(firstLabel, style = MaterialTheme.typography.labelSmall, color = TextMuted)
            Text(
                text = if (showWireGuard) "WireGuard (↓+↑)" else "Truy vấn (xanh) • Bị chặn (đỏ)",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary
            )
            Text(lastLabel, style = MaterialTheme.typography.labelSmall, color = TextMuted)
        }
    }
}

@Composable
fun ConfirmDestructiveDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DeepSlateSurface,
        title = { Text(title, color = Color(0xFFFCA5A5), fontWeight = FontWeight.Bold) },
        text = { Text(message, style = MaterialTheme.typography.bodySmall, color = TextSecondary) },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.height(48.dp)) {
                Text("Hủy", color = TextSecondary)
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(); onDismiss() },
                colors = ButtonDefaults.buttonColors(
                    containerColor = AccentError.copy(alpha = 0.25f),
                    contentColor = Color(0xFFFCA5A5)
                ),
                border = BorderStroke(1.dp, AccentError.copy(alpha = 0.7f)),
                modifier = Modifier.height(48.dp).testTag("confirm_destructive_button")
            ) {
                Text(confirmLabel, fontWeight = FontWeight.SemiBold)
            }
        }
    )
}

@Composable
fun PinPromptDialog(
    title: String,
    subtitle: String = "Nhập mã PIN 4–6 chữ số để tiếp tục.",
    isSetupMode: Boolean = false,
    onVerify: (String) -> PinLockManager.VerifyOutcome = { PinLockManager.VerifyOutcome.Success },
    onSetup: (String) -> String? = { null },
    onSuccess: () -> Unit,
    onDismiss: () -> Unit
) {
    var pin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DeepSlateSurface,
        title = { Text(title, color = TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                OutlinedTextField(
                    value = pin,
                    onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) { pin = it; errorMsg = null } },
                    label = { Text(if (isSetupMode) "Mã PIN mới (4–6 số)" else "Mã PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("pin_input_field")
                )
                if (isSetupMode) {
                    OutlinedTextField(
                        value = confirmPin,
                        onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) { confirmPin = it; errorMsg = null } },
                        label = { Text("Xác nhận mã PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("pin_confirm_field")
                    )
                    Text(
                        text = "Lưu ý: Không có khôi phục đám mây. Nếu quên PIN, bạn cần xóa dữ liệu ứng dụng trong Cài đặt Android.",
                        style = MaterialTheme.typography.labelSmall,
                        color = AccentGame
                    )
                }
                errorMsg?.let { err ->
                    Text(err, color = Color(0xFFFCA5A5), style = MaterialTheme.typography.labelSmall, modifier = Modifier.testTag("pin_error_text"))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.height(48.dp)) {
                Text("Hủy", color = TextSecondary)
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (isSetupMode) {
                        if (pin != confirmPin) {
                            errorMsg = "Hai mã PIN không khớp."
                            return@TextButton
                        }
                        val err = onSetup(pin)
                        if (err != null) errorMsg = err else onSuccess()
                    } else {
                        when (val out = onVerify(pin)) {
                            PinLockManager.VerifyOutcome.Success -> onSuccess()
                            is PinLockManager.VerifyOutcome.WrongPin ->
                                errorMsg = "Sai mã PIN (còn ${out.attemptsLeft} lần trước khi khóa 30s)."
                            is PinLockManager.VerifyOutcome.LockedOut ->
                                errorMsg = "Tạm khóa do nhập sai 5 lần. Thử lại sau ${out.remainingSec} giây."
                        }
                    }
                },
                modifier = Modifier.height(48.dp).testTag("pin_submit_button")
            ) {
                Text(if (isSetupMode) "Lưu PIN" else "Xác nhận", color = AccentDns, fontWeight = FontWeight.SemiBold)
            }
        }
    )
}

@Composable
fun BulkPasteDialog(
    isAllowlist: Boolean,
    onApply: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var rawText by remember { mutableStateOf("") }
    val preview = remember(rawText) { DomainFilterEngine.parseBulkPasteReport(rawText) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DeepSlateSurface,
        title = {
            Text(
                text = if (isAllowlist) "Dán hàng loạt (Luôn cho phép)" else "Dán hàng loạt (Luôn chặn)",
                color = TextPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = rawText,
                    onValueChange = { rawText = it },
                    minLines = 5,
                    maxLines = 10,
                    placeholder = { Text("Mỗi dòng 1 tên miền (bỏ qua dòng trống & #)") },
                    modifier = Modifier.fillMaxWidth().testTag("bulk_paste_input")
                )
                Text(
                    text = "Xem trước: ${preview.validDomains.size} hợp lệ • ${preview.skippedBlankOrComment} bỏ qua (#/trống) • ${preview.invalidCount} dòng lỗi",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (preview.invalidCount > 0) AccentGame else AccentDns
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.height(48.dp)) {
                Text("Hủy", color = TextSecondary)
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onApply(rawText); onDismiss() },
                enabled = preview.validDomains.isNotEmpty(),
                modifier = Modifier.height(48.dp).testTag("bulk_paste_apply_button")
            ) {
                Text("Áp dụng", color = AccentDns, fontWeight = FontWeight.SemiBold)
            }
        }
    )
}

@Composable
fun DomainTraceDialog(
    isTracing: Boolean,
    result: DomainTraceResult?,
    onTrace: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DeepSlateSurface,
        title = { Text("Kiểm tra & truy vết tên miền", color = TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("vd: example.com") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("trace_domain_input")
                    )
                    Button(
                        onClick = { onTrace(query) },
                        enabled = !isTracing && query.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = AccentDns.copy(alpha = 0.2f), contentColor = AccentDns),
                        border = BorderStroke(1.dp, AccentDns.copy(alpha = 0.65f)),
                        modifier = Modifier.height(48.dp).testTag("trace_domain_run_button")
                    ) {
                        if (isTracing) CircularProgressIndicator(color = AccentDns, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                        else Text("Dò")
                    }
                }
                result?.let { r ->
                    Surface(
                        color = ElevatedNavySurface,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, if (r.blocked) AccentError.copy(alpha = 0.6f) else AccentDns.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = r.matchedRuleVi,
                                color = if (r.blocked) Color(0xFFFCA5A5) else AccentDns,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (r.cnameChain.isNotEmpty()) {
                                Text("CNAME: ${r.cnameChain.joinToString(" → ")}", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            }
                            if (r.resolvedIps.isNotEmpty()) {
                                Text("IP: ${r.resolvedIps.joinToString(", ")}", style = MaterialTheme.typography.labelSmall, color = TextPrimary)
                            }
                            val meta = buildString {
                                if (r.serverLabel.isNotBlank()) append(r.serverLabel)
                                if (r.protocolLabel.isNotBlank()) append(" • ${r.protocolLabel}")
                                if (r.ttlSec != null) append(" • TTL ${r.ttlSec}s")
                                append(" • ${r.latencyMs}ms")
                            }
                            Text(meta, style = MaterialTheme.typography.labelSmall, color = TextMuted)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.height(48.dp)) {
                Text("Đóng", color = AccentDns)
            }
        }
    )
}

@Composable
fun SplitTunnelCheckerDialog(
    apps: List<InstalledAppItem>,
    verdict: SplitTunnelVerdict?,
    onCheckApp: (InstalledAppItem) -> Unit,
    onCheckTarget: (String) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    var input by remember { mutableStateOf("") }
    val matchingApp = remember(input, apps) {
        val q = input.trim().lowercase()
        if (q.isEmpty()) null else apps.firstOrNull { it.label.lowercase().contains(q) || it.packageName.lowercase() == q }
    }

    AlertDialog(
        onDismissRequest = { onClear(); onDismiss() },
        containerColor = DeepSlateSurface,
        title = { Text("Kiểm tra định tuyến (Split-Tunnel)", color = TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Nhập tên app, IPv4 (vd: 192.168.1.1 / 1.1.1.1) hoặc tên miền để kiểm tra có đi qua WireGuard hay không.",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    placeholder = { Text("vd: 192.168.1.1 hoặc tên app") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("split_tunnel_input")
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onCheckTarget(input) },
                        enabled = input.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = AccentWireGuard.copy(alpha = 0.2f), contentColor = AccentWireGuard),
                        border = BorderStroke(1.dp, AccentWireGuard.copy(alpha = 0.65f)),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text("Kiểm tra IP/Tên miền", fontSize = 11.sp, maxLines = 1)
                    }
                    if (matchingApp != null) {
                        Button(
                            onClick = { onCheckApp(matchingApp) },
                            colors = ButtonDefaults.buttonColors(containerColor = AccentDns.copy(alpha = 0.2f), contentColor = AccentDns),
                            border = BorderStroke(1.dp, AccentDns.copy(alpha = 0.65f)),
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Text("App: ${matchingApp.label}", fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                verdict?.let { v ->
                    Surface(
                        color = ElevatedNavySurface,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, if (v.throughWireGuard) AccentWireGuard else AccentGame),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(v.titleVi, color = if (v.throughWireGuard) AccentWireGuard else AccentGame, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                            Text(v.reasonVi, color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onClear(); onDismiss() }, modifier = Modifier.height(48.dp)) {
                Text("Đóng", color = AccentDns)
            }
        }
    )
}

@Composable
fun CustomDnsEditorDialog(
    existing: CustomDnsEntry?,
    onSave: (name: String, ipv4: String, dohUrl: String, dotHost: String) -> String?,
    onDismiss: () -> Unit
) {
    var name by remember(existing) { mutableStateOf(existing?.label.orEmpty()) }
    var ipv4 by remember(existing) { mutableStateOf(existing?.ipv4.orEmpty()) }
    var dohUrl by remember(existing) { mutableStateOf(existing?.dohUrl.orEmpty()) }
    var dotHost by remember(existing) { mutableStateOf(existing?.dotHost.orEmpty()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DeepSlateSurface,
        title = { Text(if (existing == null) "Thêm DNS riêng" else "Sửa DNS riêng", color = TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it; errorMsg = null }, label = { Text("Tên gợi nhớ") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = ipv4, onValueChange = { ipv4 = it; errorMsg = null }, label = { Text("Địa chỉ IPv4 (bắt buộc)") }, placeholder = { Text("vd: 9.9.9.9") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = dohUrl, onValueChange = { dohUrl = it; errorMsg = null }, label = { Text("DoH HTTPS URL (tùy chọn)") }, placeholder = { Text("https://...") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = dotHost, onValueChange = { dotHost = it; errorMsg = null }, label = { Text("DoT hostname (tùy chọn)") }, placeholder = { Text("dns.example.com") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                errorMsg?.let { Text(it, color = Color(0xFFFCA5A5), style = MaterialTheme.typography.labelSmall) }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.height(48.dp)) { Text("Hủy", color = TextSecondary) }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val err = onSave(name, ipv4, dohUrl, dotHost)
                    if (err == null) onDismiss() else errorMsg = err
                },
                modifier = Modifier.height(48.dp).testTag("custom_dns_save_button")
            ) {
                Text("Lưu", color = AccentDns, fontWeight = FontWeight.SemiBold)
            }
        }
    )
}

@Composable
fun FocusScheduleEditorDialog(
    existing: FocusSchedule?,
    onSave: (FocusSchedule) -> String?,
    onDismiss: () -> Unit
) {
    var name by remember(existing) { mutableStateOf(existing?.name ?: "Giờ ngủ / Học") }
    var startHour by remember(existing) { mutableIntStateOf((existing?.startMinute ?: 22 * 60) / 60) }
    var endHour by remember(existing) { mutableIntStateOf((existing?.endMinute ?: 6 * 60) / 60) }
    var blockAdult by remember(existing) { mutableStateOf(existing?.extraCategories?.contains(BlockCategory.ADULT_NSFW) ?: true) }
    var blockGambling by remember(existing) { mutableStateOf(existing?.extraCategories?.contains(BlockCategory.GAMBLING) ?: true) }
    var blockAds by remember(existing) { mutableStateOf(existing?.extraCategories?.contains(BlockCategory.ADS_TRACKERS) ?: false) }
    var extraDomainsText by remember(existing) { mutableStateOf(existing?.extraBlockedDomains?.sorted()?.joinToString("\n").orEmpty()) }
    var selectedDays by remember(existing) {
        mutableStateOf(
            existing?.daysOfWeek ?: setOf(
                Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY,
                Calendar.THURSDAY, Calendar.FRIDAY, Calendar.SATURDAY, Calendar.SUNDAY
            )
        )
    }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val dayLabels = remember {
        listOf(
            Calendar.MONDAY to "T2", Calendar.TUESDAY to "T3", Calendar.WEDNESDAY to "T4",
            Calendar.THURSDAY to "T5", Calendar.FRIDAY to "T6", Calendar.SATURDAY to "T7", Calendar.SUNDAY to "CN"
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DeepSlateSurface,
        title = { Text(if (existing == null) "Thêm khung giờ tập trung" else "Sửa khung giờ", color = TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Tên lịch") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Bắt đầu: ${String.format(java.util.Locale.US, "%02d:00", startHour)}", color = TextPrimary, style = MaterialTheme.typography.bodySmall)
                    Row {
                        TextButton(onClick = { startHour = (startHour + 23) % 24 }, modifier = Modifier.size(48.dp)) { Text("-", color = AccentDns) }
                        TextButton(onClick = { startHour = (startHour + 1) % 24 }, modifier = Modifier.size(48.dp)) { Text("+", color = AccentDns) }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Kết thúc: ${String.format(java.util.Locale.US, "%02d:00", endHour)}", color = TextPrimary, style = MaterialTheme.typography.bodySmall)
                    Row {
                        TextButton(onClick = { endHour = (endHour + 23) % 24 }, modifier = Modifier.size(48.dp)) { Text("-", color = AccentDns) }
                        TextButton(onClick = { endHour = (endHour + 1) % 24 }, modifier = Modifier.size(48.dp)) { Text("+", color = AccentDns) }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    dayLabels.forEach { (calDay, lbl) ->
                        val on = calDay in selectedDays
                        Surface(
                            color = if (on) AccentDns.copy(alpha = 0.2f) else ElevatedNavySurface,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, if (on) AccentDns else SubtleBorderNavy),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clickable {
                                    selectedDays = if (on) selectedDays - calDay else selectedDays + calDay
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(lbl, fontSize = 10.sp, color = if (on) AccentDns else TextSecondary)
                            }
                        }
                    }
                }
                HorizontalDivider(color = SubtleBorderNavy)
                Text("Tự động siết chặt nhóm lọc:", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = blockAdult, onCheckedChange = { blockAdult = it }, colors = CheckboxDefaults.colors(checkedColor = AccentDns, checkmarkColor = Color.Black))
                    Text("18+", color = TextPrimary, style = MaterialTheme.typography.bodySmall)
                    Spacer(modifier = Modifier.width(8.dp))
                    Checkbox(checked = blockGambling, onCheckedChange = { blockGambling = it }, colors = CheckboxDefaults.colors(checkedColor = AccentDns, checkmarkColor = Color.Black))
                    Text("Cá cược", color = TextPrimary, style = MaterialTheme.typography.bodySmall)
                    Spacer(modifier = Modifier.width(8.dp))
                    Checkbox(checked = blockAds, onCheckedChange = { blockAds = it }, colors = CheckboxDefaults.colors(checkedColor = AccentDns, checkmarkColor = Color.Black))
                    Text("QC", color = TextPrimary, style = MaterialTheme.typography.bodySmall)
                }
                OutlinedTextField(
                    value = extraDomainsText,
                    onValueChange = { extraDomainsText = it },
                    label = { Text("Tên miền chặn thêm (mỗi dòng 1)") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
                errorMsg?.let { Text(it, color = Color(0xFFFCA5A5), style = MaterialTheme.typography.labelSmall) }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.height(48.dp)) { Text("Hủy", color = TextSecondary) }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val cats = buildSet {
                        if (blockAdult) add(BlockCategory.ADULT_NSFW)
                        if (blockGambling) add(BlockCategory.GAMBLING)
                        if (blockAds) add(BlockCategory.ADS_TRACKERS)
                    }
                    val schedule = FocusSchedule(
                        id = existing?.id ?: UUID.randomUUID().toString(),
                        name = name.trim().ifBlank { "Khung giờ tập trung" },
                        enabled = existing?.enabled ?: true,
                        startMinute = startHour * 60,
                        endMinute = endHour * 60,
                        daysOfWeek = selectedDays,
                        extraCategories = cats,
                        extraBlockedDomains = DomainFilterEngine.parseMultiLineDomains(extraDomainsText)
                    )
                    val err = onSave(schedule)
                    if (err == null) onDismiss() else errorMsg = err
                },
                modifier = Modifier.height(48.dp).testTag("focus_schedule_save_button")
            ) {
                Text("Lưu lịch", color = AccentDns, fontWeight = FontWeight.SemiBold)
            }
        }
    )
}
