package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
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

    val chipColors = FilterChipDefaults.filterChipColors(
        selectedContainerColor = veloColors.emeraldDim,
        selectedLabelColor = veloColors.emerald,
        selectedLeadingIconColor = veloColors.emerald
    )

    val allPresets = remember(savedFavorites) {
        savedFavorites + MockLocationPresets.builtIn
    }

    // Auto-select default saved location once when opening app while service is stopped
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
        val lat = latText.toDoubleOrNull()
        val lng = lngText.toDoubleOrNull()
        if (lat == null || lng == null) null
        else savedFavorites.firstOrNull {
            abs(it.latitude - lat) < 0.0005 && abs(it.longitude - lng) < 0.0005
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
        inlineFeedback = null
        isMockAppSelected = SystemDiagnosticsHelper.isMockLocationAppSelected(context)
        onSaveCoordinates(
            String.format(Locale.US, "%.6f", coords.first),
            String.format(Locale.US, "%.6f", coords.second)
        )
        recordRecent(coords.first, coords.second)
        MockLocationService.start(
            context = context,
            latitude = coords.first,
            longitude = coords.second
        )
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

    val targetProviderCount = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) 3 else 2
    val showDevOptionsReminder = mockState.needsDeveloperOption || !isMockAppSelected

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

            // Offline 3-Provider Health Dot Row
            val statusDotColor = when {
                mockState.isRunning && mockState.allProvidersInjected -> veloColors.emerald
                mockState.isRunning || showDevOptionsReminder -> veloColors.amber
                else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
            }
            val providerStatusText = when {
                mockState.isRunning && mockState.allProvidersInjected ->
                    String.format(Locale.getDefault(), strings.mockLocationAllProvidersOkFormat, targetProviderCount)
                mockState.isRunning ->
                    String.format(
                        Locale.getDefault(),
                        strings.mockLocationPartialProvidersFormat,
                        mockState.activeProvidersLabel.ifBlank { "--" }
                    )
                else -> strings.mockLocationStandbyHint
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(statusDotColor.copy(alpha = 0.10f))
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .testTag("mock_location_provider_health_row"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(statusDotColor)
                )
                Text(
                    text = providerStatusText,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                    color = if (mockState.isRunning && mockState.allProvidersInjected) {
                        veloColors.emerald
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    modifier = Modifier.weight(1f)
                )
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
                            abs(activeLat - preset.latitude) < 0.0005 &&
                            abs(activeLng - preset.longitude) < 0.0005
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

                // Selected saved favorite note + quick default pin toggle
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

            // Lat / Lng inputs (supports pasting "lat, lng" or Google Maps links into either field)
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

            // Live stationary status banner when running
            if (mockState.isRunning) {
                val providersLabel = mockState.activeProvidersLabel.ifBlank { "GPS + Network" }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(veloColors.emeraldDim.copy(alpha = 0.55f))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = String.format(
                            Locale.US,
                            "%s • %.5f, %.5f",
                            providersLabel,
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
                            "±%.1fm • 0.0 m/s • %s",
                            mockState.accuracyMeters,
                            String.format(strings.mockLocationTicksFormat, mockState.tickCount)
                        ),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurface
                    )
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

            // Short guidance right under Start/Stop Fake GPS button to avoid Google Maps rubberbanding
            Text(
                text = strings.mockLocationRubberbandHint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("mock_location_rubberband_hint")
            )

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
