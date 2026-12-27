// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow
import kotlin.math.tan

/**
 * Three things the wall page used to leave the reader to work out, each pinned here.
 *
 * 1. The concrete volume the engine returns is cubic metres PER METRE RUN, and the page printed it under a bare
 *    "m3". The whole-wall figure is that number times the wall length the page holds.
 * 2. The friction angle the design ran with is carried on the result. The sheet used to recover it from ka, which
 *    is the same number rounded for display and says nothing at all when ka is 0.
 * 3. The pressure diagram printed a ka of its own, floored at 0.25. Above about 36.9 degrees of friction the
 *    engine's ka is below that floor, so the diagram printed a coefficient the design did not use.
 *
 * Hand values for the default 4 m wall (B 2.0, stem 0.4 -> 0.25, base 0.4, toe 0.6, heel 1.0):
 *   volume per m run = B*tF + (tBase+tTop)/2*H = 2.0*0.4 + 0.325*4.0 = 0.80 + 1.30 = 2.10 m3/m
 *   whole wall at 10 m = 21.0 m3
 *   ka at phi 40    = tan^2(45 - 20) = 0.21742   (the diagram's floor printed 0.25)
 */
class RetainingWallVolumeAndPhiTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun wall(phi: Double = 30.0) = engine.designRetainingWall(
        height = 4.0, soilDensity = 18.0, frictionAngle = phi, surcharge = 10.0,
        fcu = 25.0, fy = 400.0, preferredDiameter = 16, code = DesignCode.ECP
    )

    @Test
    fun concreteVolumeIsPerMetreRunAndTheWallVolumeIsThatTimesTheLength() {
        val r = wall()
        // 2.0*0.4 + (0.4+0.25)/2*4.0 = 2.10 m3 per metre run
        assertEquals(2.10, r.concreteVolume, 1e-9)
        // A 10 m wall of that section is 21.0 m3. If the engine ever returns a whole-wall volume instead, the
        // "per m run" label becomes a lie and this fails.
        assertEquals(21.0, r.concreteVolume * 10.0, 1e-9)
        assertTrue("a per-metre volume cannot scale with a length the engine never saw", r.concreteVolume < 10.0)
    }

    @Test
    fun theFrictionAngleTheDesignRanWithIsCarriedOnTheResult() {
        assertEquals(30.0, wall(30.0).frictionAngleDeg, 1e-9)
        assertEquals(40.0, wall(40.0).frictionAngleDeg, 1e-9)
        // and it is not a round-trip through ka: at 40 degrees ka is 0.2174, and the angle must still read 40
        assertEquals(tan(Math.toRadians(45.0 - 40.0 / 2.0)).pow(2), wall(40.0).ka, 1e-9)
    }

    @Test
    fun theKaAt40DegreesIsBelowTheFloorTheDiagramUsedToPrint() {
        val ka = wall(40.0).ka
        assertEquals(0.21742, ka, 1e-4)
        // The diagram's old formula floored this at 0.25, a coefficient 15 percent above the design's. It now
        // prints the result's ka, so the number on the drawing is the number the checks were computed with.
        assertTrue("ka at phi 40 is below the old 0.25 floor", ka < 0.25)
    }
}
