package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.preferences.MockLocationMode
import com.example.location.MockLocationCoordinateParser
import com.example.location.MockLocationPreset
import com.example.location.MockLocationPresets
import com.example.location.MockLocationService
import com.example.system.SystemDiagnosticsHelper
import com.example.ui.strings.LocalAppStrings
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.VeloTheme
import java.util.Locale
import kotlin.math.abs

private val JUMP_INTERVAL_OPTIONS = listOf(10, 30, 60, 300)
private val JUMP_RADIUS_OPTIONS = listOf(500, 2000, 10000, 50000)

@Composable
fun OfflineMockLocationCard(
    savedLat: String,
    savedLng: String,
    savedFavorites: List<MockLocationPreset> = emptyList(),
    mockMode: MockLocationMode = MockLocationMode.STATIC,
    jumpIntervalSeconds: Int = 30,
    jumpRadiusMeters: Int = 2000,
    shuffleSavedList: Boolean = false,
    autoOffMinutes: Int = 0,
    onSaveCoordinates: (String, String) -> Unit,
    onSaveFavorites: (List<MockLocationPreset>) -> Unit = {},
    onSelectMode: (MockLocationMode) -> Unit = {},
    onSelectIntervalSeconds: (Int) -> Unit = {},
    onSelectRadiusMeters: (Int) -> Unit = {},
    onToggleShuffleSaved: (Boolean) -> Unit = {},
    onSelectAutoOffMinutes: (Int) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    val mockState by MockLocationService.state.collectAsStateWithLifecycle()

    var defaultAppliedOnce by rememberSaveable { mutableStateOf(false) }
    var latText by remember { mutableStateOf(savedLat) }
    var lngText by remember { mutableStateOf(savedLng) }
    var showSaveDialog by remember { mutableStateOf(false) }
    var inlineFeedback by remember { mutableStateOf<String?>(null) }
    var isMockAppSelected by remember {
        mutableStateOf(SystemDiagnosticsHelper.isMockLocationAppSelected(context))
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isMockAppSelected = SystemDiagnosticsHelper.isMockLocationAppSelected(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Push config updates live if Fake GPS is already running
    LaunchedEffect(mockMode, jumpIntervalSeconds, jumpRadiusMeters, shuffleSavedList, savedFavorites, autoOffMinutes) {
        if (mockState.isRunning) {
            MockLocationService.updateConfig(
                context = context,
                mode = mockMode,
                intervalSeconds = jumpIntervalSeconds,
                radiusMeters = jumpRadiusMeters,
                shuffleSavedList = shuffleSavedList,
                favorites = savedFavorites,
                autoOffMinutes = autoOffMinutes
            )
        }
    }

    val chipColors = FilterChipDefaults.filterChipColors(
        selectedContainerColor = veloColors.emeraldDim,
        selectedLabelColor = veloColors.emerald,
        selectedLeadingIconColor = veloColors.emerald
    )

    val allPresets = remember(savedFavorites) {
        savedFavorites + MockLocationPresets.builtIn
    }

    LaunchedEffect(savedFavorites, mockState.isRunning) {
        if (!defaultAppliedOnce && !mockState.isRunning) {
            val defaultPreset = MockLocationPresets.findDefault(savedFavorites)
            if (defaultPreset != null) {
                latText = String.format(Locale.US, "%.6f", defaultPreset.latitude)
                lngText = String.format(Locale.US, "%.6f", defaultPreset.longitude)
                defaultAppliedOnce = true
            } else {
                if (latText.isBlank()) latText = savedLat
                if (lngText.isBlank()) lngText = savedLng
            }
        }
    }

    fun parseCurrentCoords(): Pair<Double, Double>? {
        val lat = latText.replace('\u2212', '-').replace('\u2013', '-').trim().replace(',', '.').toDoubleOrNull()
        val lng = lngText.replace('\u2212', '-').replace('\u2013', '-').trim().replace(',', '.').toDoubleOrNull()
        if (lat == null || lng == null || !lat.isFinite() || !lng.isFinite() || lat !in -90.0..90.0 || lng !in -180.0..180.0) {
            return null
        }
        return lat to lng
    }

    val selectedFavorite = remember(latText, lngText, savedFavorites) {
        val pair = parseCurrentCoords() ?: return@remember null
        savedFavorites.firstOrNull {
            abs(it.latitude - pair.first) < 0.0005 && abs(it.longitude - pair.second) < 0.0005
        }
    }

    fun applyCoords(lat: Double, lng: Double, liveUpdate: Boolean) {
        latText = String.format(Locale.US, "%.6f", lat)
        lngText = String.format(Locale.US, "%.6f", lng)
        inlineFeedback = null
        onSaveCoordinates(latText, lngText)
        if (liveUpdate && mockState.isRunning) {
            MockLocationService.updateTarget(context, lat, lng)
        }
    }

    fun handleCoordinateInput(raw: String, isLat: Boolean) {
        val pair = MockLocationCoordinateParser.parsePair(raw)
        if (pair != null) {
            applyCoords(pair.first, pair.second, liveUpdate = false)
        } else {
            if (isLat) latText = raw else lngText = raw
            inlineFeedback = null
        }
    }

    fun recordRecent(lat: Double, lng: Double) {
        onSaveFavorites(MockLocationPresets.mergeRecent(savedFavorites, lat, lng))
    }

    fun startWithValidation() {
        val coords = parseCurrentCoords()
        if (coords == null) {
            inlineFeedback = strings.mockLocationInvalidCoords
            return
        }
        isMockAppSelected = SystemDiagnosticsHelper.isMockLocationAppSelected(context)
        if (!isMockAppSelected) {
            inlineFeedback = strings.mockLocationDevOptionsHint
            runCatching {
                context.startActivity(MockLocationService.buildDeveloperOptionsIntent())
            }
            return
        }
        inlineFeedback = null
        onSaveCoordinates(
            String.format(Locale.US, "%.6f", coords.first),
            String.format(Locale.US, "%.6f", coords.second)
        )
        recordRecent(coords.first, coords.second)
        val started = MockLocationService.start(
            context = context,
            latitude = coords.first,
            longitude = coords.second,
            mode = mockMode,
            intervalSeconds = jumpIntervalSeconds,
            radiusMeters = jumpRadiusMeters,
            shuffleSavedList = shuffleSavedList,
            favorites = savedFavorites,
            autoOffMinutes = autoOffMinutes
        )
        if (!started) {
            isMockAppSelected = SystemDiagnosticsHelper.isMockLocationAppSelected(context)
            inlineFeedback = strings.mockLocationDevOptionsHint
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val fineGranted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true
        val coarseGranted = grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (fineGranted || coarseGranted) {
            startWithValidation()
        } else {
            inlineFeedback = strings.mockLocationPermissionDenied
        }
    }

    val showDevOptionsReminder = mockState.needsDeveloperOption || !isMockAppSelected
    val isFusedSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    VeloGlassCard(modifier = modifier.testTag("offline_mock_location_card")) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.LocationOn,
                        contentDescription = strings.mockLocationTitle,
                        tint = if (mockState.isRunning) veloColors.emerald else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = strings.mockLocationTitle,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = strings.mockLocationSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (mockState.isRunning) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (mockState.isPaused) veloColors.amberDim else veloColors.emeraldDim
                    ) {
                        Text(
                            text = if (mockState.isPaused) strings.mockPausedBadge else strings.mockLocationActiveBadge,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (mockState.isPaused) veloColors.amber else veloColors.emerald,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // 3-Provider Status Dots (GPS / Network / Fused)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .testTag("mock_location_provider_health_row"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ProviderStatusDot(
                    label = "GPS",
                    active = mockState.isRunning && mockState.gpsInjected,
                    colorActive = veloColors.emerald,
                    colorInactive = if (mockState.isRunning) veloColors.amber else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                )
                ProviderStatusDot(
                    label = "Network",
                    active = mockState.isRunning && mockState.networkInjected,
                    colorActive = veloColors.emerald,
                    colorInactive = if (mockState.isRunning) veloColors.amber else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                )
                if (isFusedSupported) {
                    ProviderStatusDot(
                        label = "Fused",
                        active = mockState.isRunning && mockState.fusedInjected,
                        colorActive = veloColors.emerald,
                        colorInactive = if (mockState.isRunning) veloColors.amber else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    )
                }
            }

            // 3-Mode Selector Chips: Static / Auto Random / Auto Saved List
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .testTag("mock_location_mode_row"),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = mockMode == MockLocationMode.STATIC,
                    onClick = { onSelectMode(MockLocationMode.STATIC) },
                    colors = chipColors,
                    label = { Text(strings.mockModeStatic, maxLines = 1) },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("mock_mode_static_chip")
                )
                FilterChip(
                    selected = mockMode == MockLocationMode.AUTO_RANDOM,
                    onClick = { onSelectMode(MockLocationMode.AUTO_RANDOM) },
                    colors = chipColors,
                    label = { Text(strings.mockModeAutoRandom, maxLines = 1) },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("mock_mode_random_chip")
                )
                FilterChip(
                    selected = mockMode == MockLocationMode.AUTO_SAVED_LIST,
                    onClick = { onSelectMode(MockLocationMode.AUTO_SAVED_LIST) },
                    colors = chipColors,
                    label = { Text(strings.mockModeAutoSaved, maxLines = 1) },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("mock_mode_saved_chip")
                )
            }

            // Interval selector (shown for AUTO_RANDOM or AUTO_SAVED_LIST)
            if (mockMode != MockLocationMode.STATIC) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = strings.mockIntervalLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        JUMP_INTERVAL_OPTIONS.forEach { sec ->
                            val label = if (sec >= 60) "${sec / 60}m" else "${sec}s"
                            FilterChip(
                                selected = jumpIntervalSeconds == sec,
                                onClick = { onSelectIntervalSeconds(sec) },
                                colors = chipColors,
                                label = { Text(label, maxLines = 1) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("mock_interval_${sec}s")
                            )
                        }
                    }
                }
            }

            // Radius selector (shown for AUTO_RANDOM)
            if (mockMode == MockLocationMode.AUTO_RANDOM) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = strings.mockRadiusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        JUMP_RADIUS_OPTIONS.forEach { meters ->
                            val label = if (meters >= 1000) "${meters / 1000}km" else "${meters}m"
                            FilterChip(
                                selected = jumpRadiusMeters == meters,
                                onClick = { onSelectRadiusMeters(meters) },
                                colors = chipColors,
                                label = { Text(label, maxLines = 1) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("mock_radius_${meters}m")
                            )
                        }
                    }
                }
            }

            // Shuffle toggle & warning hint for AUTO_SAVED_LIST
            if (mockMode == MockLocationMode.AUTO_SAVED_LIST) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = strings.mockShuffleSavedLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = shuffleSavedList,
                        onCheckedChange = onToggleShuffleSaved,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = veloColors.emerald,
                            checkedTrackColor = veloColors.emeraldDim
                        ),
                        modifier = Modifier.testTag("mock_shuffle_switch")
                    )
                }
                if (savedFavorites.size < 2 || mockState.savedListTooShort) {
                    Text(
                        text = strings.mockSavedListTooShortHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = veloColors.amber
                    )
                }
            }

            // Quick Presets & Saved Favorites
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = strings.mockLocationPresetsLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.testTag("mock_location_presets_row")
                ) {
                    items(allPresets, key = { it.id }) { preset ->
                        val parsedCoords = parseCurrentCoords()
                        val isSelected = parsedCoords != null &&
                            abs(parsedCoords.first - preset.latitude) < 0.0005 &&
                            abs(parsedCoords.second - preset.longitude) < 0.0005
                        FilterChip(
                            selected = isSelected,
                            onClick = { applyCoords(preset.latitude, preset.longitude, liveUpdate = true) },
                            colors = chipColors,
                            leadingIcon = if (preset.isDefault) {
                                {
                                    Icon(
                                        imageVector = Icons.Filled.Star,
                                        contentDescription = strings.mockLocationDefaultBadge,
                                        tint = veloColors.amber,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            } else {
                                null
                            },
                            label = {
                                Text(preset.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            trailingIcon = if (!preset.isBuiltIn) {
                                {
                                    IconButton(
                                        onClick = {
                                            onSaveFavorites(savedFavorites.filterNot { it.id == preset.id })
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = strings.cancelAction,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            } else {
                                null
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("mock_preset_${preset.id}")
                        )
                    }
                }

                selectedFavorite?.let { fav ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (fav.isDefault) "${fav.label} • ${strings.mockLocationDefaultBadge}" else fav.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (fav.note.isNotBlank()) {
                                Text(
                                    text = fav.note,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                val nextTargetId = if (fav.isDefault) null else fav.id
                                onSaveFavorites(MockLocationPresets.setDefaultPreset(savedFavorites, nextTargetId))
                            },
                            modifier = Modifier.testTag("mock_favorite_default_toggle")
                        ) {
                            Icon(
                                imageVector = if (fav.isDefault) Icons.Filled.Star else Icons.Outlined.StarOutline,
                                contentDescription = strings.mockLocationSetDefaultLabel,
                                tint = if (fav.isDefault) veloColors.amber else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Lat / Lng inputs (smart coordinate parser)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = latText,
                    onValueChange = { handleCoordinateInput(it, isLat = true) },
                    label = { Text(strings.mockLocationLatLabel, maxLines = 1) },
                    singleLine = true,
                    enabled = !mockState.isRunning,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("mock_location_lat_input")
                )
                OutlinedTextField(
                    value = lngText,
                    onValueChange = { handleCoordinateInput(it, isLat = false) },
                    label = { Text(strings.mockLocationLngLabel, maxLines = 1) },
                    singleLine = true,
                    enabled = !mockState.isRunning,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("mock_location_lng_input")
                )
            }

            Text(
                text = strings.mockLocationPasteHint,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedButton(
                onClick = {
                    if (parseCurrentCoords() == null) {
                        inlineFeedback = strings.mockLocationInvalidCoords
                    } else {
                        showSaveDialog = true
                    }
                },
                border = BorderStroke(1.dp, veloColors.glassBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("mock_location_save_favorite_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.BookmarkAdd,
                    contentDescription = strings.mockLocationSaveFavoriteButton,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(strings.mockLocationSaveFavoriteButton, maxLines = 1)
            }

            // Live status banner + Jump Now / Pause controls when running
            if (mockState.isRunning) {
                val countdownPart = if (mockState.mode != MockLocationMode.STATIC && !mockState.isPaused && mockState.nextJumpCountdownSeconds > 0) {
                    " • " + String.format(Locale.getDefault(), strings.mockCountdownFormat, mockState.nextJumpCountdownSeconds)
                } else {
                    ""
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(veloColors.emeraldDim.copy(alpha = 0.55f))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = String.format(
                            Locale.US,
                            "%.5f, %.5f%s",
                            mockState.latitude,
                            mockState.longitude,
                            countdownPart
                        ),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = veloColors.emerald
                    )
                    val autoOffPart = if (mockState.autoOffRemainingSeconds > 0) {
                        val mm = mockState.autoOffRemainingSeconds / 60
                        val ss = mockState.autoOffRemainingSeconds % 60
                        " • " + String.format(Locale.getDefault(), strings.autoOffRemainingFormat, mm, ss)
                    } else {
                        ""
                    }
                    Text(
                        text = String.format(
                            Locale.US,
                            "±%.1fm • 0.0 m/s • %s%s",
                            mockState.accuracyMeters,
                            String.format(strings.mockLocationTicksFormat, mockState.tickCount),
                            autoOffPart
                        ),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (mockState.mode != MockLocationMode.STATIC) {
                            OutlinedButton(
                                onClick = { MockLocationService.jumpNow(context) },
                                border = BorderStroke(1.dp, veloColors.glassBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("mock_jump_now_button")
                            ) {
                                Icon(Icons.Filled.SkipNext, contentDescription = strings.mockJumpNowAction, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(strings.mockJumpNowAction, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        OutlinedButton(
                            onClick = { MockLocationService.togglePause(context) },
                            border = BorderStroke(1.dp, veloColors.glassBorder),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("mock_pause_resume_button")
                        ) {
                            Icon(
                                imageVector = if (mockState.isPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                                contentDescription = if (mockState.isPaused) strings.mockResumeAction else strings.mockPauseAction,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (mockState.isPaused) strings.mockResumeAction else strings.mockPauseAction,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            if (!inlineFeedback.isNullOrBlank()) {
                Text(
                    text = inlineFeedback.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = veloColors.amber
                )
            }

            if (showDevOptionsReminder) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = strings.mockLocationDevOptionsHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = veloColors.amber
                    )
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(MockLocationService.buildDeveloperOptionsIntent())
                            }
                        },
                        border = BorderStroke(1.dp, veloColors.glassBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("mock_location_dev_options_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Settings,
                            contentDescription = strings.mockLocationOpenDevOptionsButton,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = strings.mockLocationOpenDevOptionsButton,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Auto-Off Timer chips (15m / 30m / 60m / Unlimited)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = strings.autoOffTimerLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(0, 15, 30, 60).forEach { mins ->
                        val label = if (mins == 0) strings.autoOffUnlimited else "${mins}m"
                        FilterChip(
                            selected = autoOffMinutes == mins,
                            onClick = { onSelectAutoOffMinutes(mins) },
                            colors = chipColors,
                            label = { Text(label, maxLines = 1) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("mock_auto_off_chip_$mins")
                        )
                    }
                }
            }

            // Primary Start / Stop CTA
            if (mockState.isRunning) {
                OutlinedButton(
                    onClick = { MockLocationService.stop(context) },
                    border = BorderStroke(1.dp, veloColors.glassBorder),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = veloColors.crimson),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("mock_location_toggle_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Stop,
                        contentDescription = strings.mockLocationStopButton,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(strings.mockLocationStopButton, maxLines = 1)
                }
            } else {
                Button(
                    onClick = {
                        val hasFine = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.ACCESS_FINE_LOCATION
                        ) == PackageManager.PERMISSION_GRANTED
                        val hasCoarse = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                        ) == PackageManager.PERMISSION_GRANTED
                        if (hasFine || hasCoarse) {
                            startWithValidation()
                        } else {
                            permissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                )
                            )
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = veloColors.emerald,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("mock_location_toggle_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = strings.mockLocationStartButton,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(strings.mockLocationStartButton, maxLines = 1)
                }
            }

            Text(
                text = strings.mockLocationRubberbandHint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("mock_location_rubberband_hint")
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                    .padding(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = Icons.Filled.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = strings.mockLocationNonRootNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    if (showSaveDialog) {
        var nameInput by remember { mutableStateOf("") }
        var noteInput by remember { mutableStateOf("") }
        var setAsDefault by remember { mutableStateOf(savedFavorites.isEmpty()) }
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            title = { Text(strings.mockLocationSaveDialogTitle) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        label = { Text(strings.mockLocationSaveNameHint) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("mock_save_name_input")
                    )
                    OutlinedTextField(
                        value = noteInput,
                        onValueChange = { noteInput = it.take(80) },
                        label = { Text(strings.mockLocationSaveNoteHint) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("mock_save_note_input")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = setAsDefault,
                            onCheckedChange = { setAsDefault = it },
                            colors = CheckboxDefaults.colors(checkedColor = veloColors.emerald),
                            modifier = Modifier.testTag("mock_save_default_checkbox")
                        )
                        Text(
                            text = strings.mockLocationSetDefaultLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val coords = parseCurrentCoords()
                        val cleanLabel = nameInput.trim()
                        if (coords != null && cleanLabel.isNotEmpty()) {
                            val newId = "fav_${System.currentTimeMillis()}"
                            val newPreset = MockLocationPreset(
                                id = newId,
                                label = cleanLabel,
                                latitude = coords.first,
                                longitude = coords.second,
                                isBuiltIn = false,
                                note = noteInput.trim(),
                                isDefault = setAsDefault
                            )
                            val updatedBase = if (setAsDefault) {
                                savedFavorites.map { it.copy(isDefault = false) }
                            } else {
                                savedFavorites
                            }
                            onSaveFavorites((listOf(newPreset) + updatedBase).take(MockLocationPresets.MAX_SAVED))
                        }
                        showSaveDialog = false
                    },
                    modifier = Modifier.testTag("mock_save_confirm_button")
                ) {
                    Text(strings.mockLocationSaveConfirmButton)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) {
                    Text(strings.cancelAction)
                }
            }
        )
    }
}

@Composable
private fun ProviderStatusDot(
    label: String,
    active: Boolean,
    colorActive: Color,
    colorInactive: Color
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (active) colorActive else colorInactive)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
            ),
            color = if (active) colorActive else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
