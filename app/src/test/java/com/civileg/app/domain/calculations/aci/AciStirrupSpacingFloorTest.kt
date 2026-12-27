// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.sbc.SBCBeam
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/**
 * The 50 mm stirrup-spacing floor must not turn a shortfall into a pass.
 *
 * Both engines clamp the adopted spacing at 50 mm and then compare Vu only against the section ceiling
 * phiVc + phi 0.66 sqrt(f'c) b d. Where the required spacing is below 50 mm the floor lifts it, the steel provided falls
 * below the steel required, and the row was reported safe with the shortfall inside it. The floor stays - a 50 mm minimum
 * is detailing - but the verdict now reads the shortfall, and the warning says which of the two things happened.
 *
 * The two cases, from the engine's own expressions, fcu 30 so f'c = 0.8 x 30 = 24 MPa and sqrt = 4.899:
 *
 * b 600, d 550, Vu 1000 kN:
 *   Vc = 0.17 x 4.899 x 600 x 550 = 274,833 N = 274.8 kN, phiVc = 206.1 kN
 *   Vs = (1000 - 206.1) / 0.75 = 1058.5 kN, required = 1058.5e3 x 1000 / (420 x 550) = 4582 mm2/m
 *   provided at 50 mm with two 10 mm legs = 157.08 x 1000 / 50 = 3142 mm2/m, short by 1440 (31 per cent)
 *   the section ceiling is phiVc + 0.75 x 0.66 x 4.899 x 600 x 550 / 1000 = 206.1 + 800.1 = 1006.2 kN, so Vu 1000
 *   passes the ceiling and the row used to come back safe.
 *
 * b 600, d 600, Vu 1050 kN, worked again rather than copied: Vc = 0.17 x 4.899 x 600 x 600 = 299,817 N = 299.8 kN,
 *   phiVc = 224.9 kN, Vs = (1050 - 224.9) / 0.75 = 1100.2 kN, required = 1,100,190 x 1000 / (420 x 600) = 4365 mm2/m,
 *   provided 3142 at 50 mm, 1223 short (28 per cent).
 */
class AciStirrupSpacingFloorTest {
    private val beam = ACIBeam()

    private fun shear(vuKn: Double, d: Double) = beam.calculateShearReinforcement(
        fcu = 30.0, fy = 420.0, width = 600.0, effectiveDepth = d, designShear = vuKn, axialLoad = 0.0,
        loadCombination = LoadCombination.DEAD_LIVE
    )

    @Test
    fun aWideBeamAtTheSectionCeilingIsNotSafeWhenTheFloorLiftsTheSpacing() {
        val r = shear(1000.0, 550.0)
        assertEquals("the required steel", 4582.0, r.requiredShearReinforcement, 1.0)
        assertEquals("the steel the 50 mm floor provides", 3142.0, r.providedShearReinforcement, 1.0)
        assertTrue("the floor must bind on this section", r.providedShearReinforcement < r.requiredShearReinforcement)
        assertFalse("a shortfall must not report safe", r.isSafe)
        assertTrue(r.warnings.toString(), r.warnings.any { it.contains("Stirrup spacing") && it.contains("short") })
    }

    @Test
    fun theSecondWideBeamCaseIsAlsoRefused() {
        val r = shear(1050.0, 600.0)
        assertEquals(4365.0, r.requiredShearReinforcement, 1.0)
        assertEquals(3142.0, r.providedShearReinforcement, 1.0)
        assertFalse(r.isSafe)
        assertTrue(r.warnings.toString(), r.warnings.any { it.contains("short") })
    }

    @Test
    fun aSectionTheFloorDoesNotBindOnStaysSafe() {
        // The control: a narrower, lightly sheared beam where the design spacing is well above 50 mm, so the floor never
        // touches it and the row must keep the verdict it had.
        val r = shear(200.0, 550.0)
        assertTrue("provided ${r.providedShearReinforcement} against required ${r.requiredShearReinforcement}",
            r.providedShearReinforcement >= r.requiredShearReinforcement - 1e-6)
        assertTrue(r.isSafe)
        assertTrue(r.warnings.none { it.contains("Stirrup spacing") })
    }

    @Test
    fun theSbcTwinCarriesTheSameVerdict() {
        // SBC 304 is the ACI text under another cover, and it had the same silent floor. Same section and demand: the
        // required steel is its own (the SBC factors differ) but the provided at 50 mm is the same 3142 mm2/m, so the
        // shortfall and the refusal must be there too.
        val r = SBCBeam().calculateShearReinforcement(
            fcu = 30.0, fy = 420.0, width = 600.0, effectiveDepth = 550.0, designShear = 1000.0, axialLoad = 0.0,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        assertEquals(3142.0, r.providedShearReinforcement, 1.0)
        assertTrue("required ${r.requiredShearReinforcement}", r.requiredShearReinforcement > r.providedShearReinforcement)
        assertFalse(r.isSafe)
        assertTrue(r.warnings.toString(), r.warnings.any { it.contains("short") })
    }
}
