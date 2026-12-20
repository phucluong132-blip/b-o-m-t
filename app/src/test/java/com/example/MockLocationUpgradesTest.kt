package com.example

import android.location.LocationManager
import android.os.Build
import com.example.location.MockLocationCoordinateParser
import com.example.location.MockLocationService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class MockLocationUpgradesTest {

    @Test
    fun targetProviders_includesFusedOnAndroid12PlusOnly() {
        val preS = MockLocationService.targetProviders(sdkInt = Build.VERSION_CODES.R)
        assertEquals(
            listOf(
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER
            ),
            preS
        )

        val apiSAndAbove = MockLocationService.targetProviders(sdkInt = Build.VERSION_CODES.S)
        assertEquals(
            listOf(
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
                LocationManager.FUSED_PROVIDER
            ),
            apiSAndAbove
        )
    }

    @Test
    fun fixedStationaryConstants_matchAntiRubberbandSpec() {
        assertEquals(300L, MockLocationService.INJECT_INTERVAL_MS)
        assertEquals(3.0f, MockLocationService.FIXED_ACCURACY_METERS, 0.0f)
        assertEquals(10.0, MockLocationService.FIXED_ALTITUDE_METERS, 0.0)
        assertEquals(0f, MockLocationService.FIXED_SPEED_MPS, 0.0f)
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
}
