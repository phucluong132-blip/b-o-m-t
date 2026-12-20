package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.location.MockLocationCoordinateParser
import com.example.location.MockLocationPreset
import com.example.location.MockLocationPresets
import com.example.location.MockLocationRouteMath
import com.example.location.MockLocationSampleGenerator
import com.example.location.MockLocationService
import com.example.location.MockMovementMode
import com.example.location.MockRoutePlan
import com.example.ui.strings.LocalAppStrings
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.VeloTheme
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun OfflineMockLocationCard(
    savedLat: String,
    savedLng: String,
    savedFavorites: List<MockLocationPreset> = emptyList(),
    onSaveCoordinates: (String, String) -> Unit,
    onSaveFavorites: (List<MockLocationPreset>) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    val mockState by MockLocationService.state.collectAsStateWithLifecycle()

    var latText by remember { mutableStateOf(savedLat) }
    var lngText by remember { mutableStateOf(savedLng) }
    var movementMode by remember { mutableStateOf(mockState.movementMode) }
    var targetAccuracy by remember { mutableFloatStateOf(mockState.accuracyRadiusMeters) }
    var intervalSeconds by remember { mutableIntStateOf(mockState.intervalSeconds) }
    var stepMeters by remember { mutableIntStateOf(20) }
    var wantJoystick by remember { mutableStateOf(mockState.isJoystickVisible) }
    var showOverlayWarning by remember { mutableStateOf(false) }
    var routeStartText by remember { mutableStateOf(if (savedLat.isNotBlank() && savedLng.isNotBlank()) "$savedLat, $savedLng" else "") }
    var routeEndText by remember { mutableStateOf("") }
    var routeLoop by remember { mutableStateOf(mockState.routeLoop) }
    var showSaveDialog by remember { mutableStateOf(false) }
    var pendingRouteStart by remember { mutableStateOf(false) }
    var inlineFeedback by remember { mutableStateOf<String?>(null) }

    val chipColors = FilterChipDefaults.filterChipColors(
        selectedContainerColor = veloColors.emeraldDim,
        selectedLabelColor = veloColors.emerald,
        selectedLeadingIconColor = veloColors.emerald
    )

    val allPresets = remember(savedFavorites) {
        savedFavorites + MockLocationPresets.builtIn
    }

    LaunchedEffect(savedLat, savedLng, mockState.isRunning) {
        if (!mockState.isRunning) {
            if (latText.isBlank()) latText = savedLat
            if (lngText.isBlank()) lngText = savedLng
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

    LaunchedEffect(mockState.isRunning, mockState.isJoystickVisible, mockState.needsOverlayPermission) {
        wantJoystick = if (mockState.isRunning) mockState.isJoystickVisible else false
        if (mockState.needsOverlayPermission) {
            showOverlayWarning = true
        }
    }

    LaunchedEffect(mockState.movementMode) {
        if (mockState.isRunning) {
            movementMode = mockState.movementMode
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
        inlineFeedback = null
        onSaveCoordinates(
            String.format(Locale.US, "%.6f", coords.first),
            String.format(Locale.US, "%.6f", coords.second)
        )
        recordRecent(coords.first, coords.second)
        val allowJoystick = wantJoystick && Settings.canDrawOverlays(context)
        if (wantJoystick && !allowJoystick) {
            showOverlayWarning = true
        }
        MockLocationService.start(
            context = context,
            latitude = coords.first,
            longitude = coords.second,
            movementMode = movementMode,
            accuracyMeters = targetAccuracy,
            intervalSeconds = intervalSeconds,
            showJoystick = allowJoystick
        )
    }

    fun startRouteWithValidation() {
        val startPair = MockLocationCoordinateParser.parsePair(routeStartText)
        val endPair = MockLocationCoordinateParser.parsePair(routeEndText)
        if (startPair == null || endPair == null) {
            inlineFeedback = strings.mockLocationRouteInvalidCoords
            return
        }
        if (MockLocationRouteMath.distanceMeters(startPair.first, startPair.second, endPair.first, endPair.second) < 1.0) {
            inlineFeedback = strings.mockLocationRouteSamePointsError
            return
        }
        inlineFeedback = null
        routeStartText = String.format(Locale.US, "%.6f, %.6f", startPair.first, startPair.second)
        routeEndText = String.format(Locale.US, "%.6f, %.6f", endPair.first, endPair.second)
        applyCoords(startPair.first, startPair.second, liveUpdate = false)
        recordRecent(startPair.first, startPair.second)
        val effectiveMode = if (movementMode == MockMovementMode.STATIONARY) {
            MockMovementMode.WALK.also { movementMode = it }
        } else {
            movementMode
        }
        MockLocationService.startRoute(
            context = context,
            plan = MockRoutePlan(
                startLat = startPair.first,
                startLng = startPair.second,
                endLat = endPair.first,
                endLng = endPair.second,
                loop = routeLoop
            ),
            movementMode = effectiveMode,
            accuracyMeters = targetAccuracy,
            intervalSeconds = intervalSeconds
        )
    }

    fun nudge(northMeters: Double, eastMeters: Double) {
        val baseLat = if (mockState.isRunning) mockState.latitude else (parseCurrentCoords()?.first ?: return)
        val baseLng = if (mockState.isRunning) mockState.longitude else (parseCurrentCoords()?.second ?: return)
        val (nextLat, nextLng) = MockLocationSampleGenerator.nudgeCoordinates(
            baseLat,
            baseLng,
            northMeters = northMeters,
            eastMeters = eastMeters
        )
        applyCoords(nextLat, nextLng, liveUpdate = true)
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val fineGranted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true
        val coarseGranted = grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (fineGranted || coarseGranted) {
            val shouldStartRoute = pendingRouteStart
            pendingRouteStart = false
            if (shouldStartRoute) startRouteWithValidation() else startWithValidation()
        } else {
            pendingRouteStart = false
            inlineFeedback = strings.mockLocationPermissionDenied
        }
    }

    VeloGlassCard(modifier = modifier.testTag("offline_mock_location_card")) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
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
                    Spacer(modifier = Modifier.width(10.dp))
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
                        color = veloColors.emeraldDim
                    ) {
                        Text(
                            text = strings.mockLocationActiveBadge,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = veloColors.emerald,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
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
                        val activeLat = latText.toDoubleOrNull()
                        val activeLng = lngText.toDoubleOrNull()
                        val isSelected = activeLat != null && activeLng != null &&
                            kotlin.math.abs(activeLat - preset.latitude) < 0.0005 &&
                            kotlin.math.abs(activeLng - preset.longitude) < 0.0005
                        FilterChip(
                            selected = isSelected,
                            onClick = { applyCoords(preset.latitude, preset.longitude, liveUpdate = true) },
                            colors = chipColors,
                            label = { Text(preset.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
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
            }

            // Lat / Lng inputs (supports pasting "lat, lng" into either field)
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
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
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
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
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

            // Save favorite action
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

            HorizontalDivider(color = veloColors.subtleDivider)

            // Movement Mode selector (4 compact chips: Stationary / Walk 1.4 / Bike 10 / Car 17)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = strings.mockLocationModeLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val modes = listOf(
                        MockMovementMode.STATIONARY to strings.mockLocationModeStationary,
                        MockMovementMode.WALK to strings.mockLocationModeWalk,
                        MockMovementMode.BIKE to strings.mockLocationModeBike,
                        MockMovementMode.DRIVE to strings.mockLocationModeDrive
                    )
                    modes.forEach { (mode, label) ->
                        FilterChip(
                            selected = movementMode == mode,
                            onClick = {
                                movementMode = mode
                                MockLocationService.updateOptions(context, mode, targetAccuracy, intervalSeconds)
                            },
                            colors = chipColors,
                            label = { Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("mock_mode_${mode.name}")
                        )
                    }
                }
            }

            // Floating Joystick toggle (safe overlay permission handling)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.OpenWith,
                            contentDescription = strings.mockLocationJoystickToggle,
                            tint = if (mockState.isJoystickVisible) veloColors.emerald else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = strings.mockLocationJoystickToggle,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Switch(
                        checked = if (mockState.isRunning) mockState.isJoystickVisible else wantJoystick,
                        onCheckedChange = { enable ->
                            if (!enable) {
                                wantJoystick = false
                                showOverlayWarning = false
                                MockLocationService.setJoystickVisible(context, false)
                            } else if (!Settings.canDrawOverlays(context)) {
                                wantJoystick = false
                                showOverlayWarning = true
                            } else {
                                showOverlayWarning = false
                                wantJoystick = true
                                if (mockState.isRunning) {
                                    MockLocationService.setJoystickVisible(context, true)
                                }
                            }
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                            checkedTrackColor = veloColors.emerald
                        ),
                        modifier = Modifier.testTag("mock_joystick_switch")
                    )
                }

                if (showOverlayWarning && !Settings.canDrawOverlays(context)) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = strings.mockLocationOverlayPermissionHint,
                            style = MaterialTheme.typography.bodySmall,
                            color = veloColors.amber
                        )
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(MockLocationService.buildOverlayPermissionIntent(context))
                                }
                            },
                            border = BorderStroke(1.dp, veloColors.glassBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("mock_overlay_permission_button")
                        ) {
                            Text(strings.mockLocationOpenOverlaySettings, maxLines = 1)
                        }
                    }
                }
            }

            HorizontalDivider(color = veloColors.subtleDivider)

            // Route Simulation section
            MockRouteSimulationSection(
                mockState = mockState,
                routeStartText = routeStartText,
                routeEndText = routeEndText,
                routeLoop = routeLoop,
                onStartTextChange = { raw ->
                    val pair = MockLocationCoordinateParser.parsePair(raw)
                    routeStartText = if (pair != null) {
                        String.format(Locale.US, "%.6f, %.6f", pair.first, pair.second)
                    } else {
                        raw
                    }
                    inlineFeedback = null
                },
                onEndTextChange = { raw ->
                    val pair = MockLocationCoordinateParser.parsePair(raw)
                    routeEndText = if (pair != null) {
                        String.format(Locale.US, "%.6f, %.6f", pair.first, pair.second)
                    } else {
                        raw
                    }
                    inlineFeedback = null
                },
                onUseCurrentAsStart = {
                    val curLat = if (mockState.isRunning) mockState.latitude else (parseCurrentCoords()?.first ?: return@MockRouteSimulationSection)
                    val curLng = if (mockState.isRunning) mockState.longitude else (parseCurrentCoords()?.second ?: return@MockRouteSimulationSection)
                    routeStartText = String.format(Locale.US, "%.6f, %.6f", curLat, curLng)
                    inlineFeedback = null
                },
                onToggleLoop = { routeLoop = it },
                onStartRoute = {
                    val hasFine = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.ACCESS_FINE_LOCATION
                    ) == PackageManager.PERMISSION_GRANTED
                    val hasCoarse = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    ) == PackageManager.PERMISSION_GRANTED
                    if (hasFine || hasCoarse) {
                        startRouteWithValidation()
                    } else {
                        pendingRouteStart = true
                        permissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        )
                    }
                },
                onStopRoute = { MockLocationService.stopRoute(context) }
            )

            HorizontalDivider(color = veloColors.subtleDivider)

            // Accuracy slider + Interval chips
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = String.format(strings.mockLocationAccuracyFormat, targetAccuracy.roundToInt()),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(
                    value = targetAccuracy,
                    onValueChange = { targetAccuracy = it },
                    onValueChangeFinished = {
                        MockLocationService.updateOptions(context, movementMode, targetAccuracy, intervalSeconds)
                    },
                    valueRange = MockLocationSampleGenerator.MIN_ACCURACY_METERS..MockLocationSampleGenerator.MAX_ACCURACY_METERS,
                    colors = SliderDefaults.colors(
                        thumbColor = veloColors.emerald,
                        activeTrackColor = veloColors.emerald
                    ),
                    modifier = Modifier.testTag("mock_accuracy_slider")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = strings.mockLocationIntervalLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1, 2, 5).forEach { sec ->
                        FilterChip(
                            selected = intervalSeconds == sec,
                            onClick = {
                                intervalSeconds = sec
                                MockLocationService.updateOptions(context, movementMode, targetAccuracy, sec)
                            },
                            colors = chipColors,
                            label = { Text("${sec}s", maxLines = 1) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("mock_interval_${sec}s")
                        )
                    }
                }
            }

            // Live Telemetry & Offline Nudge Pad when running
            if (mockState.isRunning) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(veloColors.emeraldDim.copy(alpha = 0.55f))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = String.format(
                            Locale.US,
                            "GPS + Network • %.5f, %.5f",
                            mockState.latitude,
                            mockState.longitude
                        ),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = veloColors.emerald
                    )
                    Text(
                        text = String.format(
                            Locale.US,
                            "±%.1fm • %.1f m/s (%.1f km/h) • %d° • %s",
                            mockState.lastAccuracyMeters,
                            mockState.lastSpeedMetersPerSec,
                            mockState.lastSpeedMetersPerSec * 3.6f,
                            mockState.lastBearingDegrees.roundToInt(),
                            String.format(strings.mockLocationTicksFormat, mockState.tickCount)
                        ),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = strings.mockLocationJoystickLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf(5, 20, 100).forEach { m ->
                                FilterChip(
                                    selected = stepMeters == m,
                                    onClick = { stepMeters = m },
                                    colors = chipColors,
                                    label = { Text("${m}m", style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { nudge(northMeters = 0.0, eastMeters = -stepMeters.toDouble()) },
                            border = BorderStroke(1.dp, veloColors.emerald.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("mock_nudge_west")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "West")
                        }
                        OutlinedButton(
                            onClick = { nudge(northMeters = stepMeters.toDouble(), eastMeters = 0.0) },
                            border = BorderStroke(1.dp, veloColors.emerald.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("mock_nudge_north")
                        ) {
                            Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "North")
                        }
                        OutlinedButton(
                            onClick = { nudge(northMeters = -stepMeters.toDouble(), eastMeters = 0.0) },
                            border = BorderStroke(1.dp, veloColors.emerald.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("mock_nudge_south")
                        ) {
                            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "South")
                        }
                        OutlinedButton(
                            onClick = { nudge(northMeters = 0.0, eastMeters = stepMeters.toDouble()) },
                            border = BorderStroke(1.dp, veloColors.emerald.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("mock_nudge_east")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "East")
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

            if (mockState.needsDeveloperOption) {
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
                            pendingRouteStart = false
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

            // Honest non-root disclosure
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
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            title = { Text(strings.mockLocationSaveDialogTitle) },
            text = {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = { Text(strings.mockLocationSaveNameHint) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mock_save_name_input")
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val coords = parseCurrentCoords()
                        val cleanLabel = nameInput.trim()
                        if (coords != null && cleanLabel.isNotEmpty()) {
                            val newPreset = MockLocationPreset(
                                id = "fav_${System.currentTimeMillis()}",
                                label = cleanLabel,
                                latitude = coords.first,
                                longitude = coords.second,
                                isBuiltIn = false
                            )
                            onSaveFavorites((listOf(newPreset) + savedFavorites).take(10))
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
