package com.civileg.app.domain.calculations.base.posttensioned

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The export row compares required and provided bursting steel in mm2. Hand values:
 * 2 legs, dia 10: Av = 2 x pi x 100 / 4 = 157.080 mm2. Zone length 300, spacing 100: 157.080 x 300 / 100 = 471.239 mm2.
 * Dia 8, spacing 150, zone 450: Av = 2 x pi x 64 / 4 = 100.531; x 450 / 150 = 301.593 mm2.
 * Before the change the row printed the bursting FORCE (kN) in the required column against steel (mm2).
 */
class AnchorageProvidedSteelTest {
    @Test fun dia10_spacing100_zone300() {
        val az = AnchorageZoneResult(stirrupDiameter = 10.0, stirrupSpacing = 100.0, stirrupLegs = 2, zoneLength = 300.0)
        assertEquals(471.239, az.providedBurstingSteel, 0.001)
    }
    @Test fun dia8_spacing150_zone450() {
        val az = AnchorageZoneResult(stirrupDiameter = 8.0, stirrupSpacing = 150.0, stirrupLegs = 2, zoneLength = 450.0)
        assertEquals(301.593, az.providedBurstingSteel, 0.001)
    }
    @Test fun zeroSpacing_isZero() {
        assertEquals(0.0, AnchorageZoneResult(stirrupDiameter = 10.0, stirrupSpacing = 0.0, zoneLength = 300.0).providedBurstingSteel, 0.0)
    }
}
