package com.example

import com.example.data.preferences.DnsProvider
import com.example.data.preferences.SplitTunnelMode
import com.example.data.preferences.UserSecurityPreferences
import com.example.data.repository.SecurityDataRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VeloFeaturesTest {

    @Test
    fun gameBooster_bypassesTunForGameAndPlayServicesViaExcludeSelected() {
        val prefs = UserSecurityPreferences(
            splitTunnelMode = SplitTunnelMode.FIREWALL_BLOCK_SELECTED,
            gameBoosterEnabled = true,
            gameBoosterPackage = "com.dts.freefireth",
            gameWhitelistPackages = setOf("com.zing.zalo")
        )
        assertEquals(
            SplitTunnelMode.EXCLUDE_SELECTED,
            SecurityDataRepository.resolveEffectiveSplitMode(prefs)
        )
        val bypassPackages = SecurityDataRepository.resolveEffectiveSplitPackages(
            prefs = prefs,
            storedSplitPackages = listOf("com.android.chrome")
        )
        assertTrue(bypassPackages.contains("com.dts.freefireth"))
        assertTrue(bypassPackages.contains("com.google.android.gms"))
        assertTrue(bypassPackages.contains("com.zing.zalo"))
        assertTrue(!bypassPackages.contains("com.android.chrome"))
    }

    @Test
    fun dnsProviders_includeDefaultAndStandardDohResolvers() {
        assertTrue(DnsProvider.DEFAULT.dohUrl.isBlank())
        assertTrue(DnsProvider.CLOUDFLARE.dohUrl.startsWith("https://"))
        assertTrue(DnsProvider.ADGUARD.dohUrl.startsWith("https://"))
        assertTrue(DnsProvider.GOOGLE.dohUrl.startsWith("https://"))
    }

    @Test
    fun vpnStateHolder_tracksAndResetsGameNetworkFirewallAndWifiLock() {
        val stateHolder = com.example.vpn.VpnStateHolder()
        val defaults = UserSecurityPreferences()
        assertEquals(false, defaults.gameNetworkFirewallEnabled)
        assertEquals(false, stateHolder.state.value.isGameNetworkFirewallActive)
        assertEquals(false, stateHolder.state.value.isWifiLowLatencyLocked)

        stateHolder.setGameNetworkFirewallState(
            active = true,
            wifiLocked = true,
            blockedPackets = 42L
        )
        assertTrue(stateHolder.state.value.isGameNetworkFirewallActive)
        assertTrue(stateHolder.state.value.isWifiLowLatencyLocked)
        assertEquals(42L, stateHolder.state.value.gameFirewallBlockedPackets)

        stateHolder.clearGameBoosterState()
        assertEquals(false, stateHolder.state.value.isGameNetworkFirewallActive)
        assertEquals(false, stateHolder.state.value.isWifiLowLatencyLocked)
        assertEquals(0L, stateHolder.state.value.gameFirewallBlockedPackets)
    }

    @Test
    fun firewallAndGameWhitelist_includeCustomChatAppsAndFirewallEnum() {
        val modes = com.example.data.preferences.SplitTunnelMode.entries
        assertTrue(modes.contains(com.example.data.preferences.SplitTunnelMode.FIREWALL_BLOCK_SELECTED))

        val whitelist = com.example.data.repository.SecurityDataRepository.buildGameFocusWhitelist(
            gamePackage = "com.dts.freefireth",
            extraWhitelistPackages = setOf("com.zing.zalo", "com.facebook.orca")
        )
        assertTrue(whitelist.contains("com.dts.freefireth"))
        assertTrue(whitelist.contains("com.zing.zalo"))
        assertTrue(whitelist.contains("com.facebook.orca"))
        assertTrue(whitelist.contains("com.google.android.gms"))

        val ipInfo = com.example.vpn.PublicIpInfo(
            ip = "203.0.113.10",
            country = "Vietnam",
            countryCode = "VN",
            isp = "VNPT"
        )
        assertEquals("VNPT", ipInfo.isp)
        val report = com.example.vpn.NetworkAuditReport(
            overallScore = 95,
            publicIp = "203.0.113.10 (Vietnam)",
            transportLabel = "Wi-Fi + VPN",
            dnsServers = listOf("94.140.14.14"),
            vpnActive = true,
            items = emptyList(),
            publicIpInfo = ipInfo
        )
        assertEquals("VNPT", report.isp)
    }

    @Test
    fun gameBoosterSystemController_enforcesRealPermissionGuardsAndReadsRamTelemetry() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val controller = com.example.game.GameBoosterSystemController(context)

        // When WRITE_SETTINGS is granted in Robolectric, locking landscape writes system settings and restores cleanly
        assertTrue(controller.hasWriteSettingsPermission())
        assertTrue(controller.applyRotationLock(lockLandscape = true, activity = null))
        assertEquals(
            0,
            android.provider.Settings.System.getInt(
                context.contentResolver,
                android.provider.Settings.System.ACCELEROMETER_ROTATION,
                1
            )
        )
        assertEquals(
            android.view.Surface.ROTATION_90,
            android.provider.Settings.System.getInt(
                context.contentResolver,
                android.provider.Settings.System.USER_ROTATION,
                android.view.Surface.ROTATION_0
            )
        )
        assertTrue(controller.applyRotationLock(lockLandscape = false, activity = null))
        assertEquals(
            1,
            android.provider.Settings.System.getInt(
                context.contentResolver,
                android.provider.Settings.System.ACCELEROMETER_ROTATION,
                0
            )
        )

        // Without Notification Policy access, DND must return false (no fake toggle)
        assertEquals(false, controller.hasDndPermission())
        assertEquals(false, controller.setDndEnabled(enable = true))

        val am = context.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val gb = 1024L * 1024L * 1024L
        org.robolectric.Shadows.shadowOf(am).setMemoryInfo(
            android.app.ActivityManager.MemoryInfo().apply {
                totalMem = 4L * gb
                availMem = 1536L * 1024L * 1024L
            }
        )

        val telemetry = controller.readSystemTelemetry()
        assertEquals(4096L, telemetry.ramTotalMb)
        assertEquals(1536L, telemetry.ramAvailMb)
        assertEquals(2560L, telemetry.ramUsedMb)
        assertEquals(63, telemetry.ramUsagePercent)
    }

    @Test
    fun vpnStateHolder_markAndClearSplitTunnelDirty() {
        val stateHolder = com.example.vpn.VpnStateHolder()
        assertEquals(false, stateHolder.state.value.splitTunnelPendingApply)

        // Disconnected: marking dirty is a no-op
        stateHolder.markSplitTunnelDirty()
        assertEquals(false, stateHolder.state.value.splitTunnelPendingApply)

        // Connected: marking dirty sets pending flag, clearing resets it
        stateHolder.setConnected("10.88.0.1")
        stateHolder.markSplitTunnelDirty()
        assertTrue(stateHolder.state.value.splitTunnelPendingApply)

        stateHolder.clearSplitTunnelDirty()
        assertEquals(false, stateHolder.state.value.splitTunnelPendingApply)
    }

    @Test
    fun hudAlertTracker_enforcesConsecutiveHitsAndCooldowns() {
        val tracker = com.example.game.HudAlertTracker(
            thermalCooldownMs = 300_000L,
            lowRamCooldownMs = 180_000L,
            lowRamThresholdMb = 450L
        )

        // Thermal alert requires 2 consecutive samples above threshold
        assertEquals(false, tracker.onThermalSample(43.5f, 42, nowMs = 1_000L))
        assertTrue(tracker.onThermalSample(44.0f, 42, nowMs = 2_000L))
        // Cooldown suppresses repeated alert
        assertEquals(false, tracker.onThermalSample(45.0f, 42, nowMs = 10_000L))
        // Below threshold resets counter
        assertEquals(false, tracker.onThermalSample(40.0f, 42, nowMs = 20_000L))
        assertEquals(0, tracker.consecutiveThermalHits)
        // After cooldown expires, still needs 2 consecutive hits
        assertEquals(false, tracker.onThermalSample(43.0f, 42, nowMs = 310_000L))
        assertTrue(tracker.onThermalSample(43.2f, 42, nowMs = 312_000L))

        // Low RAM alert requires 2 consecutive valid samples below threshold
        assertEquals(false, tracker.onLowRamSample(availRamMb = 300L, ramValid = false, nowMs = 1_000L))
        assertEquals(false, tracker.onLowRamSample(availRamMb = 350L, ramValid = true, nowMs = 2_000L))
        assertTrue(tracker.onLowRamSample(availRamMb = 320L, ramValid = true, nowMs = 3_000L))
        assertEquals(false, tracker.onLowRamSample(availRamMb = 250L, ramValid = true, nowMs = 5_000L))
        assertEquals(false, tracker.onLowRamSample(availRamMb = 600L, ramValid = true, nowMs = 6_000L))
        assertEquals(0, tracker.consecutiveLowRamHits)
    }

    @Test
    fun gameBoosterSystemController_appliesAndRestoresBrightnessLock() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val controller = com.example.game.GameBoosterSystemController(context)
        android.provider.Settings.System.putInt(
            context.contentResolver,
            android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE,
            android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
        )
        android.provider.Settings.System.putInt(
            context.contentResolver,
            android.provider.Settings.System.SCREEN_BRIGHTNESS,
            110
        )

        assertTrue(controller.applyBrightnessLock(lockBrightness = true, targetBrightness = 180))
        assertEquals(
            android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
            android.provider.Settings.System.getInt(
                context.contentResolver,
                android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE,
                -1
            )
        )
        assertEquals(
            180,
            android.provider.Settings.System.getInt(
                context.contentResolver,
                android.provider.Settings.System.SCREEN_BRIGHTNESS,
                -1
            )
        )

        assertTrue(controller.applyBrightnessLock(lockBrightness = false, targetBrightness = null))
        assertEquals(
            android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC,
            android.provider.Settings.System.getInt(
                context.contentResolver,
                android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE,
                -1
            )
        )
        assertEquals(
            110,
            android.provider.Settings.System.getInt(
                context.contentResolver,
                android.provider.Settings.System.SCREEN_BRIGHTNESS,
                -1
            )
        )
    }

    @Test
    fun userSecurityPreferences_newFeatureDefaultsMatchSpec() {
        val defaults = UserSecurityPreferences()
        assertEquals(5, defaults.snoozeDurationMinutes)
        assertEquals(false, defaults.hudPositionLocked)
        assertEquals(true, defaults.hudAutoFadeEnabled)
        assertEquals(42, defaults.thermalAlertThresholdC)
        assertTrue(defaults.perGameProfiles.isEmpty())
        assertTrue(defaults.gameSessionSummaries.isEmpty())
    }

    @Test
    fun preGameCheckMetrics_classifiesStableModerateAndOffline() {
        val stable = com.example.vpn.NetworkAuditEngine.computePreGameCheckMetrics(listOf(40, 42, 38, 41, 39))
        assertTrue(stable.online)
        assertEquals(0, stable.packetLossPercent)
        assertEquals(com.example.vpn.NetworkStability.STABLE, stable.stability)

        val moderate = com.example.vpn.NetworkAuditEngine.computePreGameCheckMetrics(listOf(90, 120, 100, null, 110))
        assertTrue(moderate.online)
        assertEquals(20, moderate.packetLossPercent)
        assertEquals(com.example.vpn.NetworkStability.MODERATE, moderate.stability)

        val offline = com.example.vpn.NetworkAuditEngine.computePreGameCheckMetrics(listOf(null, null, null, null, null))
        assertEquals(false, offline.online)
        assertEquals(100, offline.packetLossPercent)
        assertEquals(com.example.vpn.NetworkStability.UNSTABLE, offline.stability)
    }

    @Test
    fun gameTurboCompatMode_defaultsToFalseAndMockLocationCoordsValid() {
        val defaults = UserSecurityPreferences()
        assertEquals(false, defaults.gameTurboCompatMode)
        val lat = defaults.mockLocationLat.toDoubleOrNull()
        val lng = defaults.mockLocationLng.toDoubleOrNull()
        assertTrue(lat != null && lat in -90.0..90.0)
        assertTrue(lng != null && lng in -180.0..180.0)
        assertEquals(
            android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS,
            com.example.location.MockLocationService.buildDeveloperOptionsIntent().action
        )
    }

    @Test
    fun mockLocationSampleGenerator_producesNaturalOfflineJitterForBothProviders() {
        val random = kotlin.random.Random(42)
        val baseLat = 21.028511
        val baseLng = 105.854444
        val gps = com.example.location.MockLocationSampleGenerator.buildSample(
            provider = android.location.LocationManager.GPS_PROVIDER,
            baseLatitude = baseLat,
            baseLongitude = baseLng,
            timeMillis = 1_700_000_000_000L,
            elapsedRealtimeNanos = 999_000_000L,
            random = random
        )
        val net = com.example.location.MockLocationSampleGenerator.buildSample(
            provider = android.location.LocationManager.NETWORK_PROVIDER,
            baseLatitude = baseLat,
            baseLongitude = baseLng,
            timeMillis = 1_700_000_000_000L,
            elapsedRealtimeNanos = 999_000_000L,
            random = random
        )

        listOf(gps, net).forEach { sample ->
            assertTrue(sample.accuracyMeters in 3.0f..8.0f)
            assertTrue(sample.bearingDegrees in 0.0f..360.0f)
            assertTrue(sample.speedMetersPerSec >= 0.0f)
            assertEquals(999_000_000L, sample.elapsedRealtimeNanos)
            // Coordinate stays close to base (~±1-2m)
            val latDeltaMeters = kotlin.math.abs(sample.latitude - baseLat) * 111_320.0
            assertTrue(latDeltaMeters in 0.9..2.1)
        }
        assertEquals(android.location.LocationManager.GPS_PROVIDER, gps.provider)
        assertEquals(android.location.LocationManager.NETWORK_PROVIDER, net.provider)
    }

    @Test
    fun networkTransitionTracker_detectsWifiCellularSwitchAndDebounces() {
        val tracker = com.example.vpn.NetworkTransitionTracker(debounceMs = 600L)

        // Initial connect does not trigger restart
        assertEquals(
            false,
            tracker.onPhysicalNetworkAvailable(com.example.vpn.NetworkTransportKind.WIFI, nowMs = 1_000L)
        )
        // Same transport does not trigger restart
        assertEquals(
            false,
            tracker.onPhysicalNetworkAvailable(com.example.vpn.NetworkTransportKind.WIFI, nowMs = 2_000L)
        )
        // Wi-Fi -> Cellular triggers seamless VPN rebuild
        assertTrue(
            tracker.onPhysicalNetworkAvailable(com.example.vpn.NetworkTransportKind.CELLULAR, nowMs = 3_000L)
        )
        // Rapid flip inside debounce window is suppressed
        assertEquals(
            false,
            tracker.onPhysicalNetworkAvailable(com.example.vpn.NetworkTransportKind.WIFI, nowMs = 3_300L)
        )
        // Switch after debounce window triggers rebuild
        assertTrue(
            tracker.onPhysicalNetworkAvailable(com.example.vpn.NetworkTransportKind.CELLULAR, nowMs = 4_200L)
        )
        // Losing all networks resets lastTransport so recovery reconnects cleanly without spurious double-restart
        tracker.onAllPhysicalNetworksLost()
        assertEquals(com.example.vpn.NetworkTransportKind.NONE, tracker.lastTransport)
        assertEquals(
            false,
            tracker.onPhysicalNetworkAvailable(com.example.vpn.NetworkTransportKind.WIFI, nowMs = 5_000L)
        )
    }

    @Test
    fun mockLocationUpgrades_parseCoordsNudgeStepAndFavoritesRoundTrip() {
        val parsed = com.example.location.MockLocationCoordinateParser.parsePair("21.028511, 105.854444")
        assertTrue(parsed != null)
        assertEquals(21.028511, parsed!!.first, 0.000001)
        assertEquals(105.854444, parsed.second, 0.000001)
        assertEquals(null, com.example.location.MockLocationCoordinateParser.parsePair("99.0, 200.0"))
        assertEquals(null, com.example.location.MockLocationCoordinateParser.parsePair("not-a-coord"))

        val (nudgedLat, nudgedLng) = com.example.location.MockLocationSampleGenerator.nudgeCoordinates(
            latitude = 21.028511,
            longitude = 105.854444,
            northMeters = 111.32,
            eastMeters = 0.0
        )
        assertTrue(nudgedLat > 21.0294 && nudgedLat < 21.0296)
        assertEquals(105.854444, nudgedLng, 0.000001)

        val walkStep = com.example.location.MockLocationSampleGenerator.stepMovement(
            latitude = 21.028511,
            longitude = 105.854444,
            mode = com.example.location.MockMovementMode.WALK,
            intervalSeconds = 2,
            previousBearingDegrees = 0f,
            random = kotlin.random.Random(7)
        )
        assertTrue(walkStep.speedMetersPerSec > 0.8f)
        assertTrue(walkStep.latitude != 21.028511 || walkStep.longitude != 105.854444)

        val favorites = listOf(
            com.example.location.MockLocationPreset("fav_1", "Home", 21.02, 105.85, isBuiltIn = false),
            com.example.location.MockLocationPreset("fav_2", "Office", 10.77, 106.70, isBuiltIn = false)
        )
        val encoded = com.example.data.preferences.UserPreferencesRepository.encodeMockFavorites(favorites)
        val decoded = com.example.data.preferences.UserPreferencesRepository.decodeMockFavorites(encoded)
        assertEquals(2, decoded.size)
        assertEquals("Home", decoded[0].label)
        assertEquals(106.70, decoded[1].longitude, 0.0001)
    }

    @Test
    fun mockLocationSmartPaste_parsesGoogleMapsLinksAndRejectsInvalid() {
        val parser = com.example.location.MockLocationCoordinateParser

        val atLink = parser.parsePair("https://www.google.com/maps/place/Hanoi/@21.028511,105.854444,17z/data=!3m1")
        assertTrue(atLink != null)
        assertEquals(21.028511, atLink!!.first, 0.000001)
        assertEquals(105.854444, atLink.second, 0.000001)

        val qLink = parser.parsePair("https://maps.google.com/?q=10.776889,106.700806")
        assertTrue(qLink != null)
        assertEquals(10.776889, qLink!!.first, 0.000001)
        assertEquals(106.700806, qLink.second, 0.000001)

        val queryEncoded = parser.parsePair("https://www.google.com/maps/search/?api=1&query=16.054407%2C108.202167")
        assertTrue(queryEncoded != null)
        assertEquals(16.054407, queryEncoded!!.first, 0.000001)
        assertEquals(108.202167, queryEncoded.second, 0.000001)

        val llPlus = parser.parsePair("https://maps.google.com/maps?ll=35.676192+139.650311&z=15")
        assertTrue(llPlus != null)
        assertEquals(35.676192, llPlus!!.first, 0.000001)
        assertEquals(139.650311, llPlus.second, 0.000001)

        val centerLink = parser.parsePair("https://maps.google.com/?center=-33.8688,151.2093")
        assertTrue(centerLink != null)
        assertEquals(-33.8688, centerLink!!.first, 0.0001)
        assertEquals(151.2093, centerLink.second, 0.0001)

        val protoLink = parser.parsePair(
            "https://www.google.com/maps/place/Spot/@21.0200,105.8400,15z/data=!4m5!3m4!1s0x0!8m2!3d21.028511!4d105.854444"
        )
        assertTrue(protoLink != null)
        assertEquals(21.028511, protoLink!!.first, 0.000001)
        assertEquals(105.854444, protoLink.second, 0.000001)

        assertEquals(null, parser.parsePair("https://www.google.com/maps/?q=invalid,text"))
        assertEquals(null, parser.parsePair("https://www.google.com/maps/@95.0,105.0,14z"))
    }

    @Test
    fun mockLocationMovementSpeeds_andRouteSimulationMath() {
        assertEquals(1.4f, com.example.location.MockMovementMode.WALK.baseSpeedMps, 0.001f)
        assertEquals(10.0f, com.example.location.MockMovementMode.BIKE.baseSpeedMps, 0.001f)
        assertEquals(17.0f, com.example.location.MockMovementMode.DRIVE.baseSpeedMps, 0.001f)

        val math = com.example.location.MockLocationRouteMath
        val dist = math.distanceMeters(21.0285, 105.8544, 21.0385, 105.8544)
        assertTrue(dist in 1050.0..1150.0)

        val bearingNorth = math.bearingDegrees(21.0285, 105.8544, 21.0385, 105.8544)
        assertTrue(bearingNorth < 2f || bearingNorth > 358f)
        val bearingEast = math.bearingDegrees(21.0285, 105.8544, 21.0285, 105.8644)
        assertTrue(bearingEast in 88f..92f)

        val mid = math.interpolate(21.0, 105.0, 22.0, 106.0, 0.5)
        assertEquals(21.5, mid.first, 0.000001)
        assertEquals(105.5, mid.second, 0.000001)

        // Advance without loop stops at endpoint
        val oneWayRoute = com.example.location.MockRoutePlan(21.0, 105.0, 21.0001, 105.0, loop = false)
        val stopResult = math.advanceRoute(
            route = oneWayRoute,
            currentDistanceMeters = 0.0,
            speedMps = 17.0f,
            intervalSeconds = 1,
            reverseLeg = false,
            random = kotlin.random.Random(1)
        )
        assertTrue(stopResult.reachedEnd)
        assertEquals(0f, stopResult.speedMetersPerSec, 0.001f)
        assertEquals(21.0001, stopResult.latitude, 0.000001)

        // Advance with loop reverses direction cleanly at end
        val loopRoute = com.example.location.MockRoutePlan(21.0, 105.0, 21.0001, 105.0, loop = true)
        val loopResult = math.advanceRoute(
            route = loopRoute,
            currentDistanceMeters = 0.0,
            speedMps = 17.0f,
            intervalSeconds = 1,
            reverseLeg = false,
            random = kotlin.random.Random(1)
        )
        assertEquals(false, loopResult.reachedEnd)
        assertTrue(loopResult.directionReversed)
        assertEquals(0.0, loopResult.traveledMeters, 0.001)
        assertTrue(loopResult.speedMetersPerSec > 10f)

        assertEquals(0f, math.vectorToBearing(0f, 1f), 0.1f)
        assertEquals(90f, math.vectorToBearing(1f, 0f), 0.1f)
        assertEquals(180f, math.vectorToBearing(0f, -1f), 0.1f)
        assertEquals(270f, math.vectorToBearing(-1f, 0f), 0.1f)
    }

    @Test
    fun mockLocationPresets_mergeRecentDedupesPreservesLabelAndCapsAtTen() {
        val existing = (1..10).map { i ->
            com.example.location.MockLocationPreset(
                id = "p_$i",
                label = "Spot $i",
                latitude = 10.0 + i * 0.01,
                longitude = 106.0,
                isBuiltIn = false
            )
        }
        // Matching Spot 5 within ~11m moves it to front and preserves its custom label
        val mergedMatch = com.example.location.MockLocationPresets.mergeRecent(
            existing = existing,
            latitude = 10.05005,
            longitude = 106.00002,
            nowMillis = 1234L
        )
        assertEquals(10, mergedMatch.size)
        assertEquals("Spot 5", mergedMatch[0].label)
        assertEquals("p_5", mergedMatch[0].id)

        // Adding a brand new coordinate caps list at 10 and drops oldest
        val mergedNew = com.example.location.MockLocationPresets.mergeRecent(
            existing = existing,
            latitude = 21.0285,
            longitude = 105.8544,
            nowMillis = 5678L
        )
        assertEquals(10, mergedNew.size)
        assertEquals("rec_5678", mergedNew[0].id)
        assertEquals("21.0285, 105.8544", mergedNew[0].label)
        assertTrue(mergedNew.none { it.id == "p_10" })
    }
}
