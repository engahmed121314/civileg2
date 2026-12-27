// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 4-2-2-1-6(د)(٢): the design that lets the concrete carry the shear alone, on Eq (4-29)'s
 * q_cu(uncracked), is limited to the elements the clause names - footings and slabs, and beams whose depth does not
 * exceed max(250 mm, 2.5 x the flange thickness, half the web width), whichever is greater. The clause adds that the
 * case covers buried beams and hollow slabs.
 *
 * The beam path never asked. A 900 mm deep beam with a demand under the uncracked capacity took the minimum-stirrup
 * branch and reported "Shear reinforcement at minimum per code" - a sentence that reads as "the concrete is enough" -
 * exactly as a 250 mm beam does. Outside the limit the section is not in the concrete-only case at all and must be
 * designed with shear reinforcement on Eq (4-30)'s q_cu(cracked).
 *
 * Hand-computed; γc = 1.5, γs = 1.15, fcu = 30 gives q_unc = 0.16√20 = 0.715542 MPa and q_cr = 0.12√20 = 0.536656 MPa.
 * These assertions have never run.
 */
class EcpBeamConcreteOnlyGateTest {

    private val beam = ECPBeam()

    private fun shear(fcu: Double, fy: Double, b: Double, d: Double, vuKn: Double, h: Double) =
        beam.calculateShearReinforcement(
            fcu = fcu, fy = fy, width = b, effectiveDepth = d,
            designShear = vuKn, axialLoad = 0.0,
            loadCombination = LoadCombination.DEAD_LIVE, totalDepthMm = h
        )

    @Test
    fun `a deep beam under the concrete capacity is not reported as minimum stirrups`() {
        // b 300, d 850, h 900: limit = max(250, 2.5 x 0, 300/2) = 250 mm, and 900 > 250.
        // concrete-only capacity = 0.715542 x 300 x 850 / 1000 = 182.46 kN; q_cr x b x d = 136.85 kN.
        // Vu 90 kN is under both, so the stirrups are the minimum: mu_min = 0.4/400 = 0.001 -> 300 mm²/m,
        // above the 5Ø8/m floor of 251.33.
        val r = shear(30.0, 400.0, 300.0, 850.0, 90.0, 900.0)
        assertEquals(182.46, r.concreteShearCapacity, 0.05)
        assertEquals(300.0, r.requiredShearReinforcement, 0.5)
        assertFalse(
            "a deep beam must not claim the minimum-stirrup branch: ${r.warnings}",
            r.warnings.any { it.startsWith("Shear reinforcement at minimum per code") }
        )
        assertTrue(
            "the warning names the clause and the limit: ${r.warnings}",
            r.warnings.any { it.contains("4-2-2-1-6") && it.contains("250") && it.contains("900") }
        )
        assertTrue(
            "and a code note says which equation was used: ${r.codeNotes}",
            r.codeNotes.any { it.contains("4-2-2-1-6(d)(2)") && it.contains("4-30") }
        )
    }

    @Test
    fun `a beam inside the limit keeps the concrete-only branch`() {
        // b 300, h 250: limit = max(250, 150) = 250, and 250 <= 250.
        val r = shear(30.0, 400.0, 300.0, 210.0, 40.0, 250.0)
        assertTrue(
            "inside the clause the minimum-stirrup sentence is the right one: ${r.warnings}",
            r.warnings.any { it.startsWith("Shear reinforcement at minimum per code") }
        )
        assertFalse(r.warnings.any { it.contains("4-2-2-1-6") })
    }

    @Test
    fun `the limit is the greater of 250 and half the web width`() {
        // b 700 -> half the web is 350, so a 300 mm deep beam is inside and a 400 mm deep one is not.
        val inside = shear(30.0, 400.0, 700.0, 260.0, 40.0, 300.0)
        assertTrue(inside.warnings.any { it.startsWith("Shear reinforcement at minimum per code") })
        val outside = shear(30.0, 400.0, 700.0, 360.0, 40.0, 400.0)
        assertTrue(outside.warnings.any { it.contains("4-2-2-1-6") })
    }

    @Test
    fun `an unknown overall depth is not treated as inside the limit`() {
        // The seven-argument entry point carries no depth. Zero means it was not supplied, and the clause cannot be
        // satisfied by assuming it: the section is designed with stirrups and the note says why.
        val r = beam.calculateShearReinforcement(
            fcu = 30.0, fy = 400.0, width = 300.0, effectiveDepth = 550.0,
            designShear = 90.0, axialLoad = 0.0, loadCombination = LoadCombination.DEAD_LIVE
        )
        assertFalse(
            "no depth, no concrete-only claim: ${r.warnings}",
            r.warnings.any { it.startsWith("Shear reinforcement at minimum per code") }
        )
        assertTrue(r.warnings.any { it.contains("overall depth was not supplied") })
    }

    @Test
    fun `the demand above the uncracked capacity is unchanged`() {
        // 200 kN > 182.46 kN: the stirrup design on q_cu(cracked) is what the engine already did, and it still does.
        // excess = 200000 - 0.536656 x 300 x 850 = 63153.0 N; fyd = 400/1.15 = 347.826
        // req = 63153.0 / (347.826 x 850) x 1000 = 213.6 mm²/m, below the 300 mm²/m minimum, so the minimum governs.
        val r = shear(30.0, 400.0, 300.0, 850.0, 200.0, 900.0)
        assertEquals(300.0, r.requiredShearReinforcement, 0.5)
        assertFalse(r.warnings.any { it.startsWith("Shear reinforcement at minimum per code") })
    }
}
