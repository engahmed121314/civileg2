package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The minimum-steel floors of ECP 203-2025 clause 4-2-1-2-ح item 1, read off the printed table.
 *
 * The print gives 0.25% of Ac for ordinary mild steel, and for high-grade ribbed steel 0.15% at fcu <= 30 N/mm2 and
 * 0.18% at fcu >= 40. It then states, in its own words, that the ratio between those two is taken from the LINEAR
 * RELATION - so this interpolation is the code's, not the app's, and that is why it is pinned rather than removed.
 */
class EcpMinSteelFloorPrintTest {

    @Test
    fun `ordinary mild steel takes the printed 0_25 per cent`() {
        assertEquals(0.0025, EcpMinSteel.floorRatio(30.0, 240.0), 1e-12)
        assertEquals(0.0025, EcpMinSteel.floorRatio(50.0, 240.0), 1e-12)
    }

    @Test
    fun `high grade steel takes the printed ends and the printed linear relation between them`() {
        assertEquals(0.0015, EcpMinSteel.floorRatio(30.0, 400.0), 1e-12)
        assertEquals(0.0018, EcpMinSteel.floorRatio(40.0, 400.0), 1e-12)
        // The clause's linear relation: halfway between 30 and 40 is halfway between the two ratios.
        assertEquals(0.00165, EcpMinSteel.floorRatio(35.0, 400.0), 1e-12)
        // Outside the printed range the end values hold.
        assertEquals(0.0015, EcpMinSteel.floorRatio(25.0, 400.0), 1e-12)
        assertEquals(0.0018, EcpMinSteel.floorRatio(60.0, 400.0), 1e-12)
    }
}
