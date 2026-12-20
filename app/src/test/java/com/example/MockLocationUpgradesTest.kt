package com.example

import android.location.LocationManager
import com.example.location.MockJoystickOverlay
import com.example.location.MockLocationCoordinateParser
import com.example.location.MockLocationRouteMath
import com.example.location.MockLocationSampleGenerator
import com.example.location.MockMovementMode
import com.example.location.OsrmRouteFetcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class MockLocationUpgradesTest {

    @Test
    fun stationaryExactMode_locksCoordinatesZeroSpeedAndStableAccuracy() {
        val baseLat = 21.028511
        val baseLng = 105.854444
        val lastBearing = 132.5f

        val step = MockLocationSampleGenerator.stepMovement(
            latitude = baseLat,
            longitude = baseLng,
            mode = MockMovementMode.STATIONARY,
            intervalSeconds = 1,
            previousBearingDegrees = lastBearing,
            random = Random(99)
        )
        assertEquals(baseLat, step.latitude, 0.0)
        assertEquals(baseLng, step.longitude, 0.0)
        assertEquals(0f, step.speedMetersPerSec, 0.0f)
        assertEquals(lastBearing, step.bearingDegrees, 0.0f)

        val sample1 = MockLocationSampleGenerator.buildSample(
            provider = LocationManager.GPS_PROVIDER,
            baseLatitude = baseLat,
            baseLongitude = baseLng,
            timeMillis = 1_700_000_001_000L,
            elapsedRealtimeNanos = 100L,
            random = Random(1),
            targetAccuracyMeters = 6.0f,
            speedOverrideMps = 0f,
            bearingOverrideDeg = lastBearing,
            stationaryExact = true
        )
        val sample2 = MockLocationSampleGenerator.buildSample(
            provider = LocationManager.NETWORK_PROVIDER,
            baseLatitude = baseLat,
            baseLongitude = baseLng,
            timeMillis = 1_700_000_002_000L,
            elapsedRealtimeNanos = 200L,
            random = Random(999),
            targetAccuracyMeters = 6.0f,
            speedOverrideMps = 0f,
            bearingOverrideDeg = lastBearing,
            stationaryExact = true
        )
        for (s in listOf(sample1, sample2)) {
            assertEquals(baseLat, s.latitude, 0.0)
            assertEquals(baseLng, s.longitude, 0.0)
            assertEquals(0f, s.speedMetersPerSec, 0.0f)
            assertEquals(6.0f, s.accuracyMeters, 0.0f)
            assertEquals(lastBearing, s.bearingDegrees, 0.0f)
        }
    }

    @Test
    fun osrmRouteFetcher_buildsUrlAndParsesGeoJsonSafely() {
        val url = OsrmRouteFetcher.buildRouteUrl(
            startLat = 21.028511,
            startLng = 105.854444,
            endLat = 21.035511,
            endLng = 105.864444
        )
        assertEquals(
            "https://router.project-osrm.org/route/v1/driving/105.854444,21.028511;105.864444,21.035511?overview=full&geometries=geojson",
            url
        )

        val validJson = """
            {"code":"Ok","routes":[{"geometry":{"coordinates":[[105.854444,21.028511],[105.855444,21.030511],[105.860444,21.030511]],"type":"LineString"},"distance":800.0}]}
        """.trimIndent()
        val pts = OsrmRouteFetcher.parseGeoJsonCoordinates(validJson)
        assertEquals(3, pts.size)
        // Verifies [lng, lat] -> (lat, lng) swap
        assertEquals(21.028511, pts[0].first, 1e-6)
        assertEquals(105.854444, pts[0].second, 1e-6)
        assertEquals(21.030511, pts[2].first, 1e-6)
        assertEquals(105.860444, pts[2].second, 1e-6)

        val errorJson = """{"code":"NoRoute","message":"Impossible route"}"""
        assertTrue(OsrmRouteFetcher.parseGeoJsonCoordinates(errorJson).isEmpty())
        assertTrue(OsrmRouteFetcher.parseGeoJsonCoordinates("not json").isEmpty())

        val invalidCoordsJson = """{"code":"Ok","routes":[{"geometry":{"coordinates":[[200.0,10.0],[105.8,95.0]]}}]}"""
        assertTrue(OsrmRouteFetcher.parseGeoJsonCoordinates(invalidCoordsJson).isEmpty())
    }

    @Test
    fun polylineRouteMath_followsTurnsUpdatesBearingAndHandlesSamePoints() {
        // Coincident points safely return null (no divide-by-zero)
        assertNull(
            MockLocationRouteMath.buildPolylineRoute(
                rawPoints = listOf(21.0285 to 105.8544, 21.0285 to 105.8544),
                loop = true,
                isRoadMatched = false
            )
        )

        // L-shaped road: North leg (~111m), then East leg (~104m)
        val route = MockLocationRouteMath.buildPolylineRoute(
            rawPoints = listOf(
                21.0000 to 105.0000,
                21.0010 to 105.0000,
                21.0010 to 105.0010
            ),
            loop = false,
            isRoadMatched = true
        )
        assertNotNull(route)
        route!!
        assertTrue(route.isRoadMatched)

        val leg1 = MockLocationRouteMath.advancePolylineRoute(
            route = route,
            currentDistanceMeters = 20.0,
            speedMps = 10.0f,
            intervalSeconds = 1,
            reverseLeg = false
        )
        assertFalse(leg1.reachedEnd)
        assertEquals(10.0f, leg1.speedMetersPerSec, 0.001f)
        assertTrue("Expected north bearing, got ${leg1.bearingDegrees}", leg1.bearingDegrees < 2f || leg1.bearingDegrees > 358f)

        val leg2 = MockLocationRouteMath.advancePolylineRoute(
            route = route,
            currentDistanceMeters = 140.0,
            speedMps = 10.0f,
            intervalSeconds = 1,
            reverseLeg = false
        )
        assertFalse(leg2.reachedEnd)
        assertEquals(10.0f, leg2.speedMetersPerSec, 0.001f)
        assertTrue("Expected east bearing, got ${leg2.bearingDegrees}", leg2.bearingDegrees in 88f..92f)

        val end = MockLocationRouteMath.advancePolylineRoute(
            route = route,
            currentDistanceMeters = route.totalMeters - 5.0,
            speedMps = 10.0f,
            intervalSeconds = 1,
            reverseLeg = false
        )
        assertTrue(end.reachedEnd)
        assertEquals(0f, end.speedMetersPerSec, 0.0f)
        assertEquals(21.0010, end.latitude, 1e-6)
        assertEquals(105.0010, end.longitude, 1e-6)

        // Loop mode reverses smoothly on overshoot
        val loopRoute = MockLocationRouteMath.buildPolylineRoute(route.points, loop = true, isRoadMatched = true)!!
        val looped = MockLocationRouteMath.advancePolylineRoute(
            route = loopRoute,
            currentDistanceMeters = loopRoute.totalMeters - 4.0,
            speedMps = 10.0f,
            intervalSeconds = 1,
            reverseLeg = false
        )
        assertFalse(looped.reachedEnd)
        assertTrue(looped.directionReversed)
        assertEquals(6.0, looped.traveledMeters, 1e-4)
        assertTrue("Expected west bearing when reversed, got ${looped.bearingDegrees}", looped.bearingDegrees in 268f..272f)
    }

    @Test
    fun coordinateParser_handlesProtoNegativeSpacesAndUnicodeMinus() {
        val protoNegative = MockLocationCoordinateParser.parsePair(
            "  https://www.google.com/maps/place/Sydney/@-33.8600,151.2000,14z/data=!4m5!3m4!1s0x0!8m2!3d-33.868820!4d151.209296  "
        )
        assertNotNull(protoNegative)
        assertEquals(-33.868820, protoNegative!!.first, 1e-6)
        assertEquals(151.209296, protoNegative.second, 1e-6)

        val encodedProto = MockLocationCoordinateParser.parsePair(
            "https://maps.google.com/maps/place/Test/data=%213d10.776889%214d-106.700806"
        )
        assertNotNull(encodedProto)
        assertEquals(10.776889, encodedProto!!.first, 1e-6)
        assertEquals(-106.700806, encodedProto.second, 1e-6)

        val unicodeMinusAndSpaces = MockLocationCoordinateParser.parsePair("   \u221233.8688 ,   151.2093   ")
        assertNotNull(unicodeMinusAndSpaces)
        assertEquals(-33.8688, unicodeMinusAndSpaces!!.first, 1e-5)
        assertEquals(151.2093, unicodeMinusAndSpaces.second, 1e-5)
    }

    @Test
    fun joystickClampOffset_keepsOverlayWithinScreenBoundsOnRotation() {
        // Portrait 1080x2400 with 150px wide overlay
        assertEquals(930, MockJoystickOverlay.clampOffset(value = 1200, viewSize = 150, screenSize = 1080))
        assertEquals(0, MockJoystickOverlay.clampOffset(value = -40, viewSize = 150, screenSize = 1080))
        // Landscape rotation where previous y=1800 must clamp inside 1080 height minus 120px status bar & 200px overlay
        assertEquals(760, MockJoystickOverlay.clampOffset(value = 1800, viewSize = 200, screenSize = 1080, minMargin = 40, maxMargin = 120))
        // Margin respected when view smaller than bounds
        assertEquals(48, MockJoystickOverlay.clampOffset(value = 10, viewSize = 150, screenSize = 1080, minMargin = 48, maxMargin = 48))
    }
}
