package com.example

import com.example.system.OemBatteryHelper
import com.example.system.OemVendor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OemBatteryHelperTest {

    @Test
    fun detectVendor_identifiesKnownOemSkins() {
        assertEquals(OemVendor.XIAOMI, OemBatteryHelper.detectVendor("Xiaomi", "xiaomi"))
        assertEquals(OemVendor.XIAOMI, OemBatteryHelper.detectVendor("Xiaomi", "Redmi"))
        assertEquals(OemVendor.XIAOMI, OemBatteryHelper.detectVendor("POCO", "POCO"))
        assertEquals(OemVendor.XIAOMI, OemBatteryHelper.detectVendor("BlackShark", "blackshark"))

        assertEquals(OemVendor.SAMSUNG, OemBatteryHelper.detectVendor("samsung", "samsung"))

        assertEquals(OemVendor.OPPO_REALME, OemBatteryHelper.detectVendor("OPPO", "OPPO"))
        assertEquals(OemVendor.OPPO_REALME, OemBatteryHelper.detectVendor("realme", "realme"))
        assertEquals(OemVendor.OPPO_REALME, OemBatteryHelper.detectVendor("OnePlus", "OnePlus"))

        assertEquals(OemVendor.VIVO, OemBatteryHelper.detectVendor("vivo", "vivo"))
        assertEquals(OemVendor.VIVO, OemBatteryHelper.detectVendor("iQOO", "vivo"))

        assertEquals(OemVendor.HUAWEI_HONOR, OemBatteryHelper.detectVendor("HUAWEI", "HUAWEI"))
        assertEquals(OemVendor.HUAWEI_HONOR, OemBatteryHelper.detectVendor("HONOR", "HONOR"))

        assertEquals(OemVendor.GENERIC, OemBatteryHelper.detectVendor("Google", "google"))
        assertEquals(OemVendor.GENERIC, OemBatteryHelper.detectVendor("", ""))
    }

    @Test
    fun getGuide_returnsCompleteCopyForEveryVendorInBothLanguages() {
        for (vendor in OemVendor.entries) {
            for (isVi in listOf(true, false)) {
                val guide = OemBatteryHelper.getGuide(vendor = vendor, isVi = isVi, manufacturer = "TestBrand")
                assertEquals(vendor, guide.vendor)
                assertTrue("vendorName empty for $vendor/$isVi", guide.vendorName.isNotBlank())
                assertTrue("title empty for $vendor/$isVi", guide.title.isNotBlank())
                assertTrue("batteryStep empty for $vendor/$isVi", guide.batteryStep.isNotBlank())
                assertTrue("autoStartStep empty for $vendor/$isVi", guide.autoStartStep.isNotBlank())
                assertTrue("recentsLockStep empty for $vendor/$isVi", guide.recentsLockStep.isNotBlank())
                assertTrue("batteryButtonLabel empty for $vendor/$isVi", guide.batteryButtonLabel.isNotBlank())
                assertTrue("autoStartButtonLabel empty for $vendor/$isVi", guide.autoStartButtonLabel.isNotBlank())
            }
        }
    }

    @Test
    fun autoStartCandidatesForVendor_nonEmptyForAllVendors() {
        for (vendor in OemVendor.entries) {
            val candidates = OemBatteryHelper.autoStartCandidatesForVendor(vendor)
            assertTrue("Expected candidates for $vendor", candidates.isNotEmpty())
        }
    }
}
