package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.ReinforcementResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The SBC advanced beam's development length, on hand numbers, with the coating factor gone.
 *
 * The function passes CoatingType.UNCOATED for both bars - it has no coating input at all - so the length it
 * returns must be the uncoated length of SBC 304-CR-18 25.4.2 and nothing else. It used to multiply that by 1.1
 * and print "Galv: x1.1", which applied the galvanised factor to a bar it had just declared uncoated.
 *
 * Ld = fy x min(psi_t x psi_e, 1.7) / (k x lambda x sqrt(f'c)) x db, not less than 300 mm, rounded up to 25 mm,
 * with psi_e = 1.0 uncoated, psi_t = 1.3 for a top bar, k = 1.4 for db <= 20 and 1.1 above, and f'c = 0.8 fcu.
 * At fcu 30 that is f'c = 24 and sqrt(f'c) = 4.898979.
 */
class SBCAdvancedBeamDevelopmentLengthTest {

    private fun steel(dia: Double) = ReinforcementResult(
        astRequired = 600.0, astProvided = 1200.0, barDiameter = dia, numberOfBars = 4,
        tiesDiameter = 8.0, tiesSpacing = 200.0, isSafe = true, utilizationRatio = 0.7
    )

    @Test
    fun a16mmBarIsAnchoredToTheUncoatedLengthOf25_4_2() {
        // bottom: 420 x 1.0 x 16 / (1.4 x 4.898979) = 979.8 -> 1000 mm
        // top:    420 x 1.3 x 16 / (1.4 x 4.898979) = 1273.7 -> 1275 mm, and the top bar governs
        // The number this test replaced was 1.1 x 1275 = 1402.5 mm.
        val r = SBCAdvancedBeam().checkDevelopmentLength(steel(16.0), fcPrime = 24.0, fy = 420.0, span = 5.0)
        assertEquals(1275.0, r.requiredLength, 1e-9)
        assertEquals("half the span", 2500.0, r.availableLength, 1e-9)
        assertTrue(r.isSafe)
    }

    @Test
    fun a25mmBarTakesKOf1_1AndIsAnchoredToItsOwnUncoatedLength() {
        // db 25 > 20, so k = 1.1. bottom: 420 x 25 / (1.1 x 4.898979) = 1948.5 -> 1950 mm
        // top: 1.3 x that = 2533.0 -> 2550 mm, which governs. The number this replaced was 1.1 x 2550 = 2805 mm.
        val r = SBCAdvancedBeam().checkDevelopmentLength(steel(25.0), fcPrime = 24.0, fy = 420.0, span = 6.0)
        assertEquals(2550.0, r.requiredLength, 1e-9)
        assertEquals(3000.0, r.availableLength, 1e-9)
        assertTrue(r.isSafe)
    }

    @Test
    fun aSectionThatOnlyFailedOnTheCoatingFactorNowPasses() {
        // span 2.6 m gives 1300 mm available. The uncoated requirement is 1275 mm, so it passes; the 1402.5 mm
        // this function used to report would have failed it. The change is in the unsafe direction and this is the
        // case where it decides the verdict.
        val r = SBCAdvancedBeam().checkDevelopmentLength(steel(16.0), fcPrime = 24.0, fy = 420.0, span = 2.6)
        assertEquals(1300.0, r.availableLength, 1e-9)
        assertEquals(1275.0, r.requiredLength, 1e-9)
        assertTrue("1275 <= 1300", r.isSafe)
        assertFalse("the old 1402.5 mm would not have fitted in 1300 mm", 1402.5 <= r.availableLength)
    }

    @Test
    fun theResultNamesTheSectionItImplementsAndClaimsNoCoatingFactor() {
        val r = SBCAdvancedBeam().checkDevelopmentLength(steel(16.0), fcPrime = 24.0, fy = 420.0, span = 5.0)
        val ref = r.codeReference
        assertTrue("the section the function implements: $ref", ref.contains("25.4.2"))
        assertFalse("the old string cited Section 12, which is not this rule: $ref", ref.contains("Section 12"))
        assertFalse("no coating factor is applied, so none may be claimed: $ref", ref.contains("Galv"))
        assertFalse("and not the number either: $ref", ref.contains("1.1"))
        assertTrue("it says the bars are uncoated: $ref", ref.contains("uncoated"))
    }
}
