package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.automirrored.filled.AltRoute
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.location.MockLocationState
import com.example.location.MockRouteNotice
import com.example.ui.strings.LocalAppStrings
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.VeloTheme
import java.util.Locale

@Composable
internal fun MockRouteSimulationSection(
    mockState: MockLocationState,
    routeStartText: String,
    routeEndText: String,
    routeLoop: Boolean,
    onStartTextChange: (String) -> Unit,
    onEndTextChange: (String) -> Unit,
    onUseCurrentAsStart: () -> Unit,
    onToggleLoop: (Boolean) -> Unit,
    onStartRoute: () -> Unit,
    onStopRoute: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val veloColors = VeloTheme.colors
    val chipColors = FilterChipDefaults.filterChipColors(
        selectedContainerColor = veloColors.emeraldDim,
        selectedLabelColor = veloColors.emerald,
        selectedLeadingIconColor = veloColors.emerald
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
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
                    imageVector = Icons.AutoMirrored.Filled.AltRoute,
                    contentDescription = strings.mockLocationRouteTitle,
                    tint = if (mockState.isRouteActive) veloColors.emerald else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = strings.mockLocationRouteTitle,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TextButton(
                onClick = onUseCurrentAsStart,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("mock_route_use_current_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.MyLocation,
                    contentDescription = strings.mockLocationRouteUseCurrent,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = strings.mockLocationRouteUseCurrent,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1
                )
            }
        }

        val routeBusy = mockState.isRouteActive || mockState.isFetchingRoute

        OutlinedTextField(
            value = routeStartText,
            onValueChange = onStartTextChange,
            label = { Text(strings.mockLocationRouteStartLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            singleLine = true,
            enabled = !routeBusy,
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("mock_route_start_input")
        )

        OutlinedTextField(
            value = routeEndText,
            onValueChange = onEndTextChange,
            label = { Text(strings.mockLocationRouteEndLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            singleLine = true,
            enabled = !routeBusy,
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("mock_route_end_input")
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = routeLoop,
                onClick = { onToggleLoop(!routeLoop) },
                enabled = !routeBusy,
                colors = chipColors,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Repeat,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = { Text(strings.mockLocationRouteLoopLabel, maxLines = 1) },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("mock_route_loop_chip")
            )

            if (routeBusy) {
                OutlinedButton(
                    onClick = onStopRoute,
                    border = BorderStroke(1.dp, veloColors.glassBorder),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = veloColors.crimson),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("mock_route_toggle_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Stop,
                        contentDescription = strings.mockLocationRouteStopButton,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(strings.mockLocationRouteStopButton, maxLines = 1)
                }
            } else {
                OutlinedButton(
                    onClick = onStartRoute,
                    border = BorderStroke(1.dp, veloColors.emerald.copy(alpha = 0.6f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = veloColors.emerald),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("mock_route_toggle_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = strings.mockLocationRouteStartButton,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(strings.mockLocationRouteStartButton, maxLines = 1)
                }
            }
        }

        if (mockState.isFetchingRoute) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = veloColors.emerald
                )
                Text(
                    text = strings.mockLocationRouteLoading,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        when (mockState.routeNotice) {
            MockRouteNotice.SAME_POINTS -> {
                Text(
                    text = strings.mockLocationRouteSamePointsError,
                    style = MaterialTheme.typography.bodySmall,
                    color = veloColors.amber
                )
            }
            MockRouteNotice.OFFLINE_FALLBACK -> {
                Text(
                    text = strings.mockLocationRouteFallbackNotice,
                    style = MaterialTheme.typography.bodySmall,
                    color = veloColors.amber
                )
            }
            else -> Unit
        }

        if (mockState.isRouteActive && mockState.routeTotalMeters > 0.0) {
            val progress = (mockState.routeTraveledMeters / mockState.routeTotalMeters).toFloat().coerceIn(0f, 1f)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(veloColors.emeraldDim.copy(alpha = 0.4f))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = String.format(
                            Locale.US,
                            strings.mockLocationRouteProgressFormat,
                            mockState.routeTraveledMeters,
                            mockState.routeTotalMeters
                        ),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = veloColors.emerald
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (mockState.isRouteRoadMatched) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = veloColors.emerald.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = strings.mockLocationRouteRoadBadge,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = veloColors.emerald,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = "${(progress * 100f).toInt()}%",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = veloColors.emerald,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            }
        }
    }
}
