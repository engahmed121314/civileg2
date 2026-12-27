// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.calculations.ecp.ECPAdvancedBeam
import com.civileg.app.domain.entities.BeamSectionType
import com.civileg.app.domain.entities.BeamType
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The deflection check on the print's basis, ECP 203 4-3-1:
 *   the member's own elastic shape (a cantilever is w L^4 / 8 E I, not 5 w L^4 / 384 E I);
 *   the limit of the member type (L/450 for a cantilever, Eq 4-75; L/250 for a beam, Eq 4-74);
 *   the long-term increment on the sustained load only, xi x delta(D) added to delta(D + L) (Eq 4-73);
 *   the live-load share delta(D + L) - delta(D) against L/360 as its own verdict (Eq 4-76/4-77).
 *
 * Hand numbers, section 250 x 600, d = 600 - 50 = 550, fcu 30, span 4.0 m, dead 5 kN/m, live 0:
 *   Ec = 4400 sqrt(30) = 24,099.8 MPa, Ig = 250 x 600^3 / 12 = 4.5e9 mm4, yt = 300 mm,
 *   Mcr = 0.62 sqrt(30) x Ig / yt = 50.94 kN.m, against a service moment of w L^2 / 8 = 10 kN.m simply supported
 *   and w L^2 / 2 = 40 kN.m for the cantilever. Both are below Mcr, so the section stays uncracked and Ie = Ig.
 *   simply supported: 5 x 5 x 4000^4 / (384 x 24,099.8 x 4.5e9) = 0.1537 mm
 *   cantilever:       1 x 5 x 4000^4 / (8   x 24,099.8 x 4.5e9) = 1.4753 mm, which is 9.6 times the other
 *   with no live load the sustained load is the whole load, so the total is 3 x the immediate deflection:
 *   simply supported 0.4610 mm against L/250 = 16.000 mm, cantilever 4.4260 mm against L/450 = 8.889 mm.
 *
 * Hand numbers for the sustained-load basis, section 300 x 900, d = 850, fcu 30, span 4.0 m, dead 5, live 5:
 *   Ig = 300 x 900^3 / 12 = 1.8225e10 mm4, Mcr = 0.62 sqrt(30) x Ig / 450 = 137.5 kN.m against w L^2 / 8 = 20 kN.m,
 *   so uncracked and Ie = Ig again, which is what makes the dead-only run and the dead+live run share one inertia.
 *   delta(D + L) = 5 x 10 x 4000^4 / (384 x 24,099.8 x 1.8225e10) = 0.0759 mm
 *   delta(D)     = half of it, 0.0379 mm, and total = 0.0759 + 2 x 0.0379 = 0.1518 mm, against 3 x 0.0759 = 0.2277 mm
 *   on the old basis that put xi on the whole D + L deflection.
 */
class EcpBeamDeflectionBasisTest {

    private fun design(
        beamType: BeamType,
        dead: Double,
        live: Double,
        width: Double = 250.0,
        depth: Double = 600.0
    ) = ECPAdvancedBeam().designBeam(
        beamType = beamType,
        sectionType = BeamSectionType.RECTANGULAR,
        fcu = 30.0,
        fy = 400.0,
        deadLoad = dead,
        liveLoad = live,
        width = width,
        depth = depth,
        inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE
    ).deflectionCheck

    @Test
    fun `a simply supported span uses the beam shape and the L over 250 limit`() {
        val d = design(BeamType.SimplySupported(4.0), dead = 5.0, live = 0.0)
        assertEquals("immediate deflection, uncracked section", 0.1537, d.immediateDeflection, 1e-3)
        assertEquals("total with no live load is 3 x the immediate", 0.4610, d.calculatedDeflection, 1e-3)
        assertEquals("L/250 of 4.0 m", 16.0, d.allowableDeflection, 1e-9)
        assertTrue("the note names the L/250 basis: ${d.message}", d.message.contains("L/250"))
    }

    @Test
    fun `a cantilever uses wL4 over 8EI and the L over 450 limit`() {
        val d = design(BeamType.Cantilever(4.0), dead = 5.0, live = 0.0)
        assertEquals("immediate deflection of the cantilever shape", 1.4753, d.immediateDeflection, 1e-3)
        assertEquals("total with no live load is 3 x the immediate", 4.4260, d.calculatedDeflection, 1e-3)
        assertEquals("L/450 of 4.0 m", 4000.0 / 450.0, d.allowableDeflection, 1e-9)
        assertTrue("the note names the L/450 basis: ${d.message}", d.message.contains("L/450"))
    }

    @Test
    fun `the cantilever immediate deflection is 9_6 times the simply supported one on the same span`() {
        val ss = design(BeamType.SimplySupported(4.0), dead = 5.0, live = 0.0)
        val cant = design(BeamType.Cantilever(4.0), dead = 5.0, live = 0.0)
        assertEquals(
            "w L^4 / 8 E I over 5 w L^4 / 384 E I on one uncracked section",
            9.6,
            cant.immediateDeflection / ss.immediateDeflection,
            1e-6
        )
    }

    @Test
    fun `the long-term increment sits on the sustained load and not on the whole D plus L deflection`() {
        val withLive = design(BeamType.SimplySupported(4.0), dead = 5.0, live = 5.0, width = 300.0, depth = 900.0)
        val deadOnly = design(BeamType.SimplySupported(4.0), dead = 5.0, live = 0.0, width = 300.0, depth = 900.0)
        assertEquals("delta(D + L), uncracked section", 0.0759, withLive.immediateDeflection, 1e-4)
        assertEquals("delta(D), the same inertia because the section is uncracked", 0.0379, deadOnly.immediateDeflection, 1e-4)
        assertEquals(
            "total = delta(D + L) + xi x delta(D) with xi = 2.0",
            0.0759 + 2.0 * 0.0379,
            withLive.calculatedDeflection,
            1e-4
        )
        assertTrue(
            "the total is below 3 x delta(D + L) = 0.2277 mm, the basis that applied xi to the whole load: " +
                "${withLive.calculatedDeflection}",
            withLive.calculatedDeflection < 3.0 * withLive.immediateDeflection - 1e-3
        )
    }

    @Test
    fun `the live-load share has its own limit and its own verdict`() {
        val d = design(BeamType.SimplySupported(4.0), dead = 5.0, live = 5.0, width = 300.0, depth = 900.0)
        assertEquals("the share is delta(D + L) - delta(D)", 0.0379, d.liveLoadDeflection, 1e-4)
        assertEquals("L/360 of 4.0 m", 4000.0 / 360.0, d.liveLoadAllowable, 1e-9)
        assertEquals("the verdict is the share against its own limit", d.liveLoadDeflection <= d.liveLoadAllowable, d.liveLoadOk)
        assertTrue("the note carries the share and its limit: ${d.message}", d.message.contains("L/360"))
    }

    @Test
    fun `a member that is over its limit fails the check instead of printing a pass`() {
        // 300 x 700 over 9.0 m at 35 kN/m of dead load and no live load. The uncracked floor is
        // 5 x 35 x 9000^4 / (384 x 24,099.8 x 8.575e9) = 14.47 mm, so the total is at least 3 x that = 43.4 mm
        // against L/250 = 36.0 mm. The section is cracked here (Ma = 354 kN.m against Mcr = 83.2 kN.m), which
        // only makes the real numbers larger, so the assertions hold whatever bar layout the design picks.
        val d = design(BeamType.SimplySupported(9.0), dead = 35.0, live = 0.0, width = 300.0, depth = 700.0)
        assertTrue(
            "immediate deflection is at least the uncracked floor: ${d.immediateDeflection}",
            d.immediateDeflection >= 14.46
        )
        assertTrue(
            "the total exceeds L/250 = 36.0 mm: ${d.calculatedDeflection}",
            d.calculatedDeflection > 36.0
        )
        assertFalse("the verdict cannot be a pass on this member", d.isSafe)
    }
}
