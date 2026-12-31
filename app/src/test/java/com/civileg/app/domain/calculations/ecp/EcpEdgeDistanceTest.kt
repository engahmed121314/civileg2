package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * ECP 205 8.4.3: the edge distance shall not be less than 1.5d, and 8.4.2 says the same for the end
 * distance. The print has no table by diameter.
 *
 * The AISC J3.4M table the engine carried gave less at every diameter it listed, and its fallback for
 * unlisted diameters was lower again (1.25d, floor 19 mm). Every value here is the code's own rule applied
 * to a diameter, so the numbers are hand numbers and not a record of what the code prints.
 */
class EcpEdgeDistanceTest {

    private val design = SteelConnectionDesign()

    @Test
    fun `the minimum edge distance is 1_5 d`() {
        assertEquals(24.0, design.getMinEdgeDistance(16.0), 1e-9)   // AISC's table said 22
        assertEquals(30.0, design.getMinEdgeDistance(20.0), 1e-9)   // 26
        assertEquals(36.0, design.getMinEdgeDistance(24.0), 1e-9)   // 30
        assertEquals(54.0, design.getMinEdgeDistance(36.0), 1e-9)   // 46
    }

    @Test
    fun `an unlisted diameter follows the same rule rather than the old fallback`() {
        // 1.5 x 39 = 58.5, where the old fallback gave max(1.25 x 39, 19) = 48.75.
        assertEquals(58.5, design.getMinEdgeDistance(39.0), 1e-9)
    }

    @Test
    fun `the minimum spacing stays 3d as 8_4_5 prints`() {
        assertEquals(48.0, design.getMinBoltSpacing(16.0), 1e-9)
    }
}
