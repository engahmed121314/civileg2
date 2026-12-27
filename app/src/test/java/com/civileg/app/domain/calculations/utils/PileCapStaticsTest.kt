// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

/** Hand-checked statics of the shared pile cap helper. Spacing 1800 mm, pile D 600 mm unless stated. */
class PileCapStaticsTest {
    private val s = 1800.0

    @Test fun threePilesFormATriangleAboutTheirCentroid() {
        val l = PileCapStatics.layout(3, s, null)
        assertEquals(0.0, l.piles.sumOf { it.x }, 1e-9)
        assertEquals(0.0, l.piles.sumOf { it.y }, 1e-9)
        assertEquals(s, hypot(l.piles[0].x - l.piles[1].x, l.piles[0].y - l.piles[1].y), 1e-9)
        assertEquals(s, hypot(l.piles[0].x - l.piles[2].x, l.piles[0].y - l.piles[2].y), 1e-9)
        assertEquals(s * Math.sqrt(3.0) / 2.0, l.extentY, 1e-9)
    }

    @Test fun everyStandardLayoutHasNPilesNoCloserThanTheSpacing() {
        for (n in 1..13) {
            val l = PileCapStatics.layout(n, s, null)
            assertEquals(n, l.piles.size)
            for (i in l.piles.indices) for (j in i + 1 until l.piles.size) {
                val d = hypot(l.piles[i].x - l.piles[j].x, l.piles[i].y - l.piles[j].y)
                assertTrue("n=$n piles $i,$j are ${d} mm apart", d >= s - 1e-6)
            }
            assertEquals(0.0, l.piles.sumOf { it.x } / n, 1e-6)
            assertEquals(0.0, l.piles.sumOf { it.y } / n, 1e-6)
        }
    }

    @Test fun patternIsUsedOnlyWhenItGivesNPiles() {
        val ok = PileCapStatics.layout(6, s, "3x2")
        assertNull(ok.note)
        assertEquals(3.0 * 0 + 2 * s, ok.extentX, 1e-9)
        assertEquals(s, ok.extentY, 1e-9)
        val bad = PileCapStatics.layout(2, s, "2x2")
        assertNotNull(bad.note)
        assertEquals(2, bad.piles.size)
    }

    @Test fun reactionsFollowPOverNPlusMomentOverSumOfSquares() {
        // 2x2, P = 3200, My = 180 kN.m: Sum(x^2) = 4 x 0.81 = 3.24 -> +/- 180 x 0.9 / 3.24 = +/- 50 kN
        val l = PileCapStatics.layout(4, s, null)
        val r = PileCapStatics.reactions(l, 3200.0, 0.0, 180.0)
        for (i in l.piles.indices) assertEquals(800.0 + (if (l.piles[i].x > 0) 50.0 else -50.0), r[i], 1e-9)
        assertEquals(3200.0, r.sum(), 1e-9)
        // Mx loads the piles by y, not by x
        val r2 = PileCapStatics.reactions(l, 3200.0, 180.0, 0.0)
        for (i in l.piles.indices) assertEquals(800.0 + (if (l.piles[i].y > 0) 50.0 else -50.0), r2[i], 1e-9)
    }

    @Test fun faceMomentIsReactionTimesLeverArmOfThePilesBeyondTheFace() {
        // 2x2, R = 800 each, face at 200 mm, pile centres at 900: 2 x 800 x 0.7 = 1120 kN.m
        val l = PileCapStatics.layout(4, s, null)
        val r = PileCapStatics.reactions(l, 3200.0, 0.0, 0.0)
        assertEquals(1120.0, PileCapStatics.faceMoment(l, r, PileCapStatics.Axis.X, 200.0), 1e-9)
        // 3x2: piles at x = 1800 only lie beyond a 200 mm face on each side along x? No: x = 0 is inside, x = 1800 outside.
        val l6 = PileCapStatics.layout(6, s, "3x2")
        val r6 = PileCapStatics.reactions(l6, 4800.0, 0.0, 0.0)  // 800 each
        assertEquals(2 * 800.0 * 1.6, PileCapStatics.faceMoment(l6, r6, PileCapStatics.Axis.X, 200.0), 1e-9)
        assertEquals(3 * 800.0 * 0.7, PileCapStatics.faceMoment(l6, r6, PileCapStatics.Axis.Y, 200.0), 1e-9)
    }

    @Test fun sectionShearUsesThePileFractionRule() {
        // Section at 855 mm, pile centres at 900: (900 - 855 + 300) / 600 = 0.575 of each of 2 piles
        val l = PileCapStatics.layout(4, s, null)
        val r = PileCapStatics.reactions(l, 3200.0, 0.0, 0.0)
        assertEquals(2 * 800.0 * 0.575, PileCapStatics.sectionShear(l, r, PileCapStatics.Axis.X, 855.0, 600.0), 1e-9)
        // far inside the pile row: all of it; far outside: none
        assertEquals(1600.0, PileCapStatics.sectionShear(l, r, PileCapStatics.Axis.X, 200.0, 600.0), 1e-9)
        assertEquals(0.0, PileCapStatics.sectionShear(l, r, PileCapStatics.Axis.X, 1300.0, 600.0), 1e-9)
    }

    @Test fun momentTakesTheWorseSideAndSkipsUpliftPiles() {
        // 2x2, P = 400, My = 400 kN.m: R = 100 +/- 400 x 0.9 / 3.24 = 100 +/- 111.11 -> piles at x < 0 are in uplift
        val l = PileCapStatics.layout(4, s, null)
        val r = PileCapStatics.reactions(l, 400.0, 0.0, 400.0)
        assertTrue(PileCapStatics.hasUplift(r))
        val m = PileCapStatics.faceMoment(l, r, PileCapStatics.Axis.X, 200.0)
        assertEquals(2 * (100.0 + 400.0 * 0.9 / 3.24) * 0.7, m, 1e-9)
    }

    @Test fun reactionInsideCountsOnlyPilesInTheCriticalPerimeter() {
        val l = PileCapStatics.layout(5, s, null)  // centre pile at the origin
        val r = PileCapStatics.reactions(l, 5000.0, 0.0, 0.0)
        assertEquals(1000.0, PileCapStatics.reactionInside(l, r, 700.0, 700.0), 1e-9)
        assertEquals(0.0, PileCapStatics.reactionInside(PileCapStatics.layout(4, s, null), r.take(4), 700.0, 700.0), 1e-9)
    }

    @Test fun cornerPilePunchingSectionIsCutByTheCapOutline() {
        // 2x2, R = 800, D600, d = 655, cap 2760 x 2760, piles at 900 from the centre. Equivalent square of the pile:
        // 600 x sqrt(pi)/2 = 531.74 mm. Two faces cut, so the figure's corner section is (b + d/2) + (a + d/2) =
        // 2 x (531.7362 + 327.5) = 1718.4724 mm, and 800e3/(1718.4724 x 655) = 0.7107 MPa.
        //
        // This used to assert 2146.74 mm and 0.5690 MPa: the perimeter the section has inside the cap outline, which is
        // longer than the printed expression by the set-back plus d/2 a side and reads a lower demand than the code's
        // figure. At the recorded capacity of 1.290 MPa the printed section turns red at 1452 kN where the old one
        // turned red at 1814 kN.
        val l = PileCapStatics.layout(4, s, null)
        val r = PileCapStatics.reactions(l, 3200.0, 0.0, 0.0)
        val p = PileCapStatics.pilePunching(l, r, 600.0, 655.0, 2760.0, 2760.0) { _, _ -> 1.2125 }!!
        assertEquals(2, p.sidesCut)
        // The exact value of the printed expression at a = 600 x sqrt(pi)/2 = 531.7362 mm: 2 x (531.7362 + 327.5) =
        // 1718.4724 mm. Asserted to 0.001, which is a double-precision allowance, not a rounding of the number.
        assertEquals(1718.4724, p.perimeterMm, 0.001)
        assertEquals(0.7107, p.stressMpa, 0.0005)
        assertTrue(p.ok)
    }

    @Test fun edgePilePunchingSectionTakesThePrintedPerimeter() {
        // The same 2x2 at 900 from the centre, in a cap 2760 wide and 3400 long: the section reaches past the cap on the
        // x faces only. One face cut, so the figure's edge section is (b + d) + 2(a + d/2) = 1186.74 + 1718.48 =
        // 2905.2085 mm, and 800e3/(2905.2085 x 655) = 0.4205 MPa. At the recorded capacity of 1.290 MPa it turns red at
        // 2455 kN, where the section clipped to the cap outline turned red at 2817 kN.
        val l = PileCapStatics.layout(4, s, null)
        val r = PileCapStatics.reactions(l, 3200.0, 0.0, 0.0)
        val p = PileCapStatics.pilePunching(l, r, 600.0, 655.0, 2760.0, 3400.0) { _, _ -> 1.2125 }!!
        assertEquals(1, p.sidesCut)
        // The same exact value, one cut face: (531.7362 + 655) + 2 x (531.7362 + 327.5) = 2905.2085 mm, to 0.001.
        assertEquals(2905.2085, p.perimeterMm, 0.001)
        assertEquals(0.4205, p.stressMpa, 0.0005)
    }

    @Test fun interiorPilePunchingHasAFullPerimeter() {
        val l = PileCapStatics.layout(5, s, null)
        val r = PileCapStatics.reactions(l, 5000.0, 0.0, 0.0)
        val p = PileCapStatics.pilePunching(l, r, 600.0, 655.0, 20000.0, 20000.0) { _, _ -> 1.0 }!!
        assertEquals(0, p.sidesCut)
        assertEquals(8 * 593.368, p.perimeterMm, 0.01)  // 8 x (265.87 + 327.5)
    }

    @Test fun aCircularPileUnderEcpEntersTheSectionAsItsDiameter() {
        // ECP 203 4-2-4-3: for a loaded area that is not rectangular, a and b are the loaded area's own longer and
        // shorter dimensions, so a 600 mm pile enters as 600 and not as the 531.7362 equal-area square ACI and SBC use.
        // Interior: 2 x (600 + 605) + 2 x (600 + 605) = 4820 mm. Corner: (600 + 302.5) + (600 + 302.5) = 1805 mm.
        val l = PileCapStatics.layout(5, s, null)
        val r = PileCapStatics.reactions(l, 5000.0, 0.0, 0.0)
        val inside = PileCapStatics.pilePunching(l, r, 600.0, 605.0, 20000.0, 20000.0, loadedSideMm = 600.0) { _, _ -> 1.0 }!!
        assertEquals(0, inside.sidesCut)
        assertEquals(4820.0, inside.perimeterMm, 0.01)
        val four = PileCapStatics.layout(4, s, null)
        val rf = PileCapStatics.reactions(four, 3200.0, 0.0, 0.0)
        val corner = PileCapStatics.pilePunching(four, rf, 600.0, 605.0, 2000.0, 2000.0, loadedSideMm = 600.0) { _, _ -> 1.0 }!!
        assertEquals(2, corner.sidesCut)
        assertEquals(1805.0, corner.perimeterMm, 0.01)
    }

    @Test fun pilePunchingRefusesASectionWithNoClosedPerimeterAndSkipsUpliftPiles() {
        val l = PileCapStatics.layout(1, s, null)
        val tight = PileCapStatics.pilePunching(l, listOf(500.0), 600.0, 655.0, 700.0, 700.0) { _, _ -> 1.0 }!!
        assertEquals(4, tight.sidesCut)
        assertFalse(tight.ok)
        // Three or four cut sides have no closed perimeter, so the check is refused by name with the geometry it would need:
        // no stress, no capacity and no ratio, because a number here would be one nobody computed.
        assertFalse(tight.assessed)
        assertNotNull("the refusal is named", tight.refusal)
        assertTrue(tight.refusal!!.contains("not assessed"))
        assertEquals(0.0, tight.stressMpa, 0.0)
        assertEquals(0.0, tight.capacityMpa, 0.0)
        assertEquals(0.0, tight.ratio, 0.0)
        assertEquals(null, PileCapStatics.pilePunching(l, listOf(-50.0), 600.0, 655.0, 2000.0, 2000.0) { _, _ -> 1.0 })
    }
}
