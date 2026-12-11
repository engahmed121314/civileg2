package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIAdvancedBeam
import com.civileg.app.domain.calculations.ecp.ECPAdvancedBeam
import com.civileg.app.domain.calculations.sbc.SBCAdvancedBeam
import com.civileg.app.domain.entities.BeamSectionType
import com.civileg.app.domain.entities.BeamType
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A distributed load in kN/m is the same number in N/mm (1000 N over 1000 mm), so a deflection written in N and mm
 * takes it unchanged. The three advanced beam engines divided it by 1000 and the deflection came out a thousand
 * times too small, so no beam could fail it.
 *
 * Every expectation below is a hand number, not a value the code printed. Ie never exceeds Ig, so the uncracked
 * deflection 5 w L^4 / (384 Ec Ig) is a floor under the real immediate deflection, and the long-term deflection
 * is that floor times (1 + xi). The floors are worked on the entered service load, so they stay true whichever load
 * the ECP check is later fed (the factored-load question is a separate row and only raises the number).
 *
 * Section 300 x 700, d is not needed for the floor. Ec: ECP 4400 sqrt(fcu) = 24099.79; SBC and ACI 4700 sqrt(0.8 fcu)
 * = 23025.20 (the 0.8 fcu cylinder conversion the engines use; it is the app's input and not checked here). Ig = 8.575e9 mm4.
 */
class AdvancedBeamDeflectionUnitsTest {
    private val rect = BeamSectionType.RECTANGULAR
    private val combo = LoadCombination.DEAD_LIVE

    // --- Long slender beam: 9 m, D 20 + L 15 = 35 kN/m service. Floors: ECP 43.406 mm vs 36.0 allowed (L/250);
    //     SBC 53.004 mm vs 37.5 (L/240, xi 2.5); ACI 45.432 mm vs 37.5 (L/240, xi 2.0). Each floor alone exceeds the limit.

    @Test fun ecpLongBeamFails() {
        val r = ECPAdvancedBeam().designBeam(BeamType.SimplySupported(9.0), rect, 30.0, 400.0, 20.0, 15.0, 300.0, 700.0, null, combo).deflectionCheck
        assertTrue("long-term ${r.longTermDeflection} must reach the hand floor 43.4 mm", r.longTermDeflection >= 43.4)
        assertEquals(36.0, r.allowableDeflection, 1e-6)
        assertFalse("a beam whose uncracked long-term deflection alone is 43.4 mm against 36.0 cannot pass", r.isSafe)
    }

    @Test fun sbcLongBeamFails() {
        val r = SBCAdvancedBeam().designBeam(BeamType.SimplySupported(9.0), rect, 30.0, 420.0, 20.0, 15.0, 300.0, 700.0, null, combo).deflectionCheck
        assertTrue("long-term ${r.longTermDeflection} must reach the hand floor 53.0 mm", r.longTermDeflection >= 53.0)
        assertEquals(37.5, r.allowableDeflection, 1e-6)
        assertFalse(r.isSafe)
    }

    @Test fun aciLongBeamFails() {
        val r = ACIAdvancedBeam().designBeam(BeamType.SimplySupported(9.0), rect, 30.0, 420.0, 20.0, 15.0, 300.0, 700.0, null, combo).deflectionCheck
        assertTrue("long-term ${r.longTermDeflection} must reach the hand floor 45.4 mm", r.longTermDeflection >= 45.4)
        assertEquals(37.5, r.allowableDeflection, 1e-6)
        assertFalse(r.isSafe)
    }

    // --- Controls: 5 m, D 10 + L 5 = 15 kN/m. Floors: ECP 1.772 mm, SBC 2.164, ACI 1.855 long-term; allowed 20.0 / 20.83.
    //     They pass, and the number is on the right scale (the old value was about 0.002 mm).

    @Test fun ecpShortBeamPassesAtTheRightScale() {
        val r = ECPAdvancedBeam().designBeam(BeamType.SimplySupported(5.0), rect, 30.0, 400.0, 10.0, 5.0, 300.0, 700.0, null, combo).deflectionCheck
        assertTrue(r.longTermDeflection >= 1.77)
        assertTrue(r.isSafe)
    }

    @Test fun sbcShortBeamPassesAtTheRightScale() {
        val r = SBCAdvancedBeam().designBeam(BeamType.SimplySupported(5.0), rect, 30.0, 420.0, 10.0, 5.0, 300.0, 700.0, null, combo).deflectionCheck
        assertTrue(r.longTermDeflection >= 2.16)
        assertTrue(r.isSafe)
    }

    @Test fun aciShortBeamPassesAtTheRightScale() {
        val r = ACIAdvancedBeam().designBeam(BeamType.SimplySupported(5.0), rect, 30.0, 420.0, 10.0, 5.0, 300.0, 700.0, null, combo).deflectionCheck
        assertTrue(r.longTermDeflection >= 1.85)
        assertTrue(r.isSafe)
    }

    // --- SBC deep beam: no cracking in that check (Ig only), so the number is exact. 3 m, 300 x 900, D 40 + L 20 = 60 kN/m:
    //     immediate 5 x 60 x 3000^4 / (384 x 23025.20 x 1.8225e10) = 0.15080 mm, long-term x 3.5 = 0.52780 mm.

    @Test fun sbcDeepBeamDeflectionIsTheHandNumber() {
        val r = SBCAdvancedBeam().designDeepBeam(3.0, 300.0, 900.0, 30.0, 420.0, 40.0, 20.0, combo).deflectionCheck
        assertEquals(0.15080, r.immediateDeflection, 0.0005)
        assertEquals(0.52780, r.longTermDeflection, 0.002)
    }
}
