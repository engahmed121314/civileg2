// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACITank
import com.civileg.app.domain.calculations.base.TankType
import com.civileg.app.domain.calculations.sbc.SBCTank
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import kotlin.math.min

/**
 * The crack-control check reads the working (unfactored) fluid moment, and reads it without dividing a factored
 * moment back down.
 *
 * Both engines used to compute `serviceMoment = maxMoment / 1.4`, where maxMoment was the same expression times 1.4.
 * That was exact while fluid was the only load in maxMoment, which is exactly what made it dangerous: the next load
 * added there - self weight, soil - would have been divided out of the service moment silently, and fs and the
 * spacing limit the page prints follow it.
 *
 * These tests recompute the spacing limit from the working moment and require the engine's own row to match it, then
 * require it to differ from what the factored moment gives. A divide-back, or a factored moment handed to the crack
 * check, fails here instead of on a sheet.
 */
class TankServiceMomentTest {

    private val gammaW = 9.81
    private val fluidFactor = 1.4
    private val coverMm = 50.0

    /** SBC 304 / ACI 318 Table 24.3.2 as both engines apply it, from the moment the check is supposed to read. */
    private fun expectedSMax(momentKnM: Double, asProvidedMm2: Double, wallThicknessMm: Double): Double {
        val d = wallThicknessMm - coverMm - 10.0
        val fs = momentKnM * 1e6 / (asProvidedMm2 * d * 0.875)
        return if (fs > 1.0) min(380.0 * (280.0 / fs) - 2.5 * coverMm, 300.0 * (280.0 / fs)) else 300.0
    }

    private fun workingMomentKnM(waterDepthM: Double): Double = gammaW * waterDepthM * waterDepthM * waterDepthM / 6.0

    @Test
    fun `SBC tank crack control reads the working moment`() {
        val r = SBCTank().calculateTank(
            length = 6000.0, width = 4000.0, height = 3000.0, waterDepth = 2800.0,
            fcu = 30.0, fy = 420.0, type = TankType.RECTANGULAR_GROUND
        )
        val row = r.safetyChecks.first { it.name == "Crack Control (spacing)" }
        val working = workingMomentKnM(2.8)
        assertEquals(
            "sMax computed from the working moment",
            expectedSMax(working, r.wallReinforcement.astProvided, r.wallThickness),
            row.limit, 0.5
        )
        assertNotEquals(
            "a factored moment would give a different limit",
            expectedSMax(working * fluidFactor, r.wallReinforcement.astProvided, r.wallThickness),
            row.limit, 0.5
        )
    }

    @Test
    fun `ACI tank crack control reads the working moment`() {
        val r = ACITank().calculateTank(
            length = 6000.0, width = 4000.0, height = 3000.0, waterDepth = 2500.0,
            fcu = 30.0, fy = 420.0, type = TankType.RECTANGULAR_GROUND
        )
        val row = r.safetyChecks.first { it.name == "Crack Control (spacing)" }
        val working = workingMomentKnM(2.5)
        assertEquals(
            "sMax computed from the working moment",
            expectedSMax(working, r.wallReinforcement.astProvided, r.wallThickness),
            row.limit, 0.5
        )
        assertNotEquals(
            "a factored moment would give a different limit",
            expectedSMax(working * fluidFactor, r.wallReinforcement.astProvided, r.wallThickness),
            row.limit, 0.5
        )
    }
}
