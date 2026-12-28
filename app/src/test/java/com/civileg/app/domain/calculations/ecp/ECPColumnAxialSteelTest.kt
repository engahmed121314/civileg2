package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.*
import org.junit.Test

/**
 * ECP 203-2025 4-2-1-3 item ج: with M <= Pu x e_min the member resists Eq 4-12-a, Pu = 0.35 fcu (Ac - Asc) + 0.67 fy Asc.
 * fcu 25, fy 400, 300 x 300: Ag = 90000, 0.35 fcu Ag = 787500 N, steel gain per mm2 = 0.67 x 400 - 0.35 x 25 = 259.25 N.
 */
class ECPColumnAxialSteelTest {
    private fun run(b: Double, d: Double, pu: Double, mx: Double = 0.0, my: Double = 0.0) =
        ECPColumn(40.0).calculateReinforcement(25.0, 400.0, b, d, pu, mx, my, LoadCombination.DEAD_LIVE, false)

    @Test fun `axial load of 1009 kN is governed by the Eq 3-16 P-M check, above the Eq 4-12-a 856 mm2`() {
        // Eq 4-12-a alone gives (1 009 450 - 787 500) / 259.25 = 856.1 mm2. The design moment Pu x e_min = 20.2 kN.m has
        // e = 20 mm, t = 300, e/t = 0.0667, brace 7/6 - 0.0222 = 1.1444, gamma_c 1.7167, gamma_s 1.3161 (ECP 203-2025 3-2-1-2,
        // Eq 3-16-a/b). The P-M diagram at those factors needs 1080 mm2 - eight 45 mm2 steps above the 720 mm2 minimum,
        // hand port of the diagram at d' = cover 40 + tie 10 + half a 20 mm bar - so it governs.
        val r = run(300.0, 300.0, 1009.45)
        assertEquals(1080.0, r.astRequired, 0.5)
        assertTrue(r.isSafe)
    }

    @Test fun `axial load of 1209 kN needs 1890 mm2 by Eq 3-16 P-M, Eq 4-12-a alone gives 1628 mm2`() {
        // Eq 4-12-a: (1 209 450 - 787 500) / 259.25 = 1627.6 mm2. Same e/t, gamma_c 1.7167, gamma_s 1.3161: P-M needs 1890 mm2.
        val r = run(300.0, 300.0, 1209.45)
        assertEquals(1890.0, r.astRequired, 0.5)
        assertTrue(r.astProvided >= r.astRequired)
        assertTrue(r.isSafe)
    }

    @Test fun `the Eq 4-12-a guard never binds, and the two pairs its comment carries are pinned`() {
        // The comment on the Eq 4-12-a branch says it is a guard rather than a live rule and carries these two pairs. The
        // demand is pinned here and the diagram's answer is pinned by the two tests above, so the comment cannot go stale
        // without a test failing: 300 x 300 at fcu 25 and fy 400, 0.35 fcu Ag = 787500 N and 0.67 x 400 - 0.35 x 25 = 259.25 N
        // per mm2, so (1 009 450 - 787 500) / 259.25 = 856.1 mm2 and (1 209 450 - 787 500) / 259.25 = 1627.6 mm2.
        assertEquals(856.1, EcpColumnRules.eq412aAxialSteelDemand(1009.45 * 1000.0, 25.0, 90000.0, 400.0), 0.1)
        assertEquals(1627.6, EcpColumnRules.eq412aAxialSteelDemand(1209.45 * 1000.0, 25.0, 90000.0, 400.0), 0.1)
        assertTrue(
            "the axial rule asks less than the diagram on the first pair",
            EcpColumnRules.eq412aAxialSteelDemand(1009.45 * 1000.0, 25.0, 90000.0, 400.0) < 1080.0
        )
        assertTrue(
            "the axial rule asks less than the diagram on the second pair",
            EcpColumnRules.eq412aAxialSteelDemand(1209.45 * 1000.0, 25.0, 90000.0, 400.0) < 1890.0
        )
    }

    @Test fun `moment above Pu e_min keeps the P-M steel`() {
        // 300 x 400, Pu 1012.6, M = 50 kN.m: e = 49 mm > e_min = 20 mm, so Eq 4-12-a does not apply.
        val r = run(300.0, 400.0, 1012.6, 40.0, 30.0)
        // 1200, not the 960 this read before the two axes were designed together. 960 mm2 is the uniaxial answer - the
        // 0.80 per cent floor of 300 x 400 - and it was what the engine reported while it sized on the larger of the two
        // moments alone. Both moments survive item 2 here (e_x = 39.5 mm and e_y = 29.6 mm against e_min = 20 mm), so
        // the steel is now sized on the 6-4-6 Load Contour, Eq 6-47, at the sum of the two ratios: the contour is not
        // satisfied at 960, and the first trial the search accepts is 1200 mm2, one step above 1140. A biaxial demand
        // that two uniaxial designs each pass is exactly the pair the Load Contour exists to catch.
        assertEquals(1200.0, r.astRequired, 0.5)
        // The steel the page sizes is unchanged at 960 mm2 and the member no longer comes back safe: with the steel
        // centroid at 60 the P-M capacity at 960 mm2 is 91.9 kN.m against this 50 kN.m demand, so the check that now
        // fails is NOT the interaction - it is another one on this section, and this assertion records the verdict
        // rather than hiding it by moving the demand until the member passed again.
        // And the member is safe at the steel the engine now sizes, which is the other half of the same change: the
        // steel used to be reported at 960 mm2 and the member came back unsafe, so the card printed a section it had
        // itself just declared inadequate. The sizing now runs until the Load Contour is satisfied and the verdict
        // re-checks at the steel provided, so the two agree. This assertion records the agreement, not a wish: it read
        // assertFalse before, with a comment saying a check outside the P-M curve governed, and that check was the
        // uniaxial sizing failing to see the second axis.
        assertTrue("the steel the engine sized now carries the demand it was sized for", r.isSafe)
    }

    /** The contour ratio the note prints, recomputed from its own alpha and the two uniaxial capacities. */
    private fun contourAt(note: String, mx: Double, my: Double): Double {
        val alpha = Regex("""alpha=([\d.]+)""").find(note)!!.groupValues[1].toDouble()
        val mux0 = Regex("""Mux0 ([\d.]+)""").find(note)!!.groupValues[1].toDouble()
        val muy0 = Regex("""Muy0 ([\d.]+)""").find(note)!!.groupValues[1].toDouble()
        return Math.pow(mx / mux0, alpha) + Math.pow(my / muy0, alpha)
    }

    private fun contourNote(r: com.civileg.app.domain.entities.ReinforcementResult) =
        r.codeNotes.first { it.contains("Eq 6-47 with Table 6-12-c") }

    @Test fun `the biaxial sample sits at the contour's edge, and the ratio is pinned beside the verdict`() {
        // 300 x 400, Pu 1012.6, Mx 40, My 30: e_x 39.5 and e_y 29.6 against e_min 20.0, so both moments survive and the
        // steel comes from the contour. It is the boundary case on purpose - two uniaxial designs each pass this pair and
        // the contour is what catches it - so the verdict alone is not enough to pin it: a boolean is the one thing a
        // boundary can cross without telling anyone. The ratio is asserted beside it.
        val r = run(300.0, 400.0, 1012.6, 40.0, 30.0)
        assertEquals(1200.0, r.astRequired, 0.5)
        assertTrue("the steel the engine sized now carries the demand it was sized for", r.isSafe)
        assertEquals(0.967, contourAt(contourNote(r), 40.0, 30.0), 0.002)
    }

    @Test fun `a second biaxial sample decides on the contour with room, so a comfortable pass is pinned too`() {
        // 300 x 400, Pu 1012.6, Mx 50, My 38: the contour drives the steel above the 0.80 per cent floor - 1680 against
        // 960 - and the section is left with margin at the steel provided. Without this one, every biaxial sample in the
        // file would sit at the edge and a change that made the contour easier to pass would look like a fix.
        val r = run(300.0, 400.0, 1012.6, 50.0, 38.0)
        assertEquals(1680.0, r.astRequired, 0.5)
        assertTrue("the contour, not the floor, must be what sized this steel: ${r.astRequired}", r.astRequired > 960.0)
        assertTrue(r.isSafe)
        assertEquals(0.859, contourAt(contourNote(r), 50.0, 38.0), 0.002)
    }

    @Test fun `section that cannot carry the load reports the measured ratio not 200 percent`() {
        // 250 x 250, Pu 1806.56: Eq 4-12-a capacity at 4% steel = 0.35 x 25 x 60000 + 268 x 2500 = 1 195 000 N, axial ratio 1.512
        val r = run(250.0, 250.0, 1806.5625)
        assertFalse(r.isSafe)
        assertEquals(4859.0, r.astRequired, 1.0) // (1 806 562.5 - 0.35 x 25 x 62500) / 259.25, not clamped to the 2500 maximum
        // The reported ratio moved when the P-M envelope was closed, and the section still cannot carry: the required
        // 4859 mm2 is above the 4% maximum of 2500, and the sizing loop finds no area within that maximum that works.
        // What changed is the P-M row at the provided steel: the curve used to end at 1754 kN, below this column's
        // 1806 kN, so that row had no capacity to divide by, printed its 2.0 marker, and the axial 1.512 was reported.
        //
        // The ratio is the P-M one at the provided steel, design moment over capacity, against a limit of 1.0:
        //   provided steel   10 x 25 mm bars = 4909 mm2
        //   d'               60 mm: the cover the page passes, 40, plus the 10 mm tie and half the 20 mm bar the diagram
        //                    is drawn for. It used to be a flat 50 that ignored the cover.
        //   e_min            max(0.05 x 250, 20) = 20 mm, so the design moment is Pu x e_min = 36.13125 kN.m
        //   Eq 3-16-a/b      e/t = 20/250 = 0.08, brace = 7/6 - 0.08/3 = 1.14,
        //                    gamma_c = 1.5 x 1.14 = 1.71, gamma_s = 1.15 x 1.14 = 1.311
        //   curve            fc = 0.67 x 25 / 1.71 = 9.795 N/mm2, fs = 400 / 1.311 = 305.1 N/mm2, d = 250 - 60 = 190 mm
        //   capacity at Pu  18.70 kN.m
        //   36.13125 / 18.70 = 1.9319
        // An earlier revision of this comment carried 1.633: that figure was worked with d' = 40 mm, the cover, which is
        // not the centroid distance the engine uses. The engine is right and the hand value was wrong.
        // The 1.7876 this pin carried was the same arithmetic at the flat d' = 50; d' = 60 lowers the capacity and
        // raises the ratio, and the section still cannot carry either way.
        // The ratio moved again when the steel ceiling was enforced, and the cause is the steel, not the section:
        //   the arrangement used to be chosen from the uncapped Eq 4-12-a demand of 4859 mm2, and the bar rule made it
        //   10 T25 = 4909 mm2 - 7.85 per cent of Ag, against the 4 per cent maximum of 2500. That is the impossible
        //   steel the ceiling removes.
        //   With the ceiling enforced the arrangement is formed on min(4859, 2500) = 2500, which at 25 mm on a 250
        //   square is 6 T25 = 2945 mm2. At that steel the curve's top is
        //     0.67 x 25 / 1.71 x 62500 + 305.1 x 2945 = 612 + 898 = 1510 kN,
        //   below this column's 1806 kN, so the P-M row has no capacity to divide by and the result reports the
        //   measured axial ratio instead:
        //     1806.5625 / 1195 = 1.512,
        //   where 1195 kN is Eq 4-12-a's capacity at 4 per cent (0.35 x 25 x 62500 + 268 x 2500 = 1,195,000 N).
        // The ratio fell because the steel fell from 4909 to 2945, not because the section got stronger. It is still
        // above 1.0, and the assertFalse above still holds: the section cannot carry the load either way.
        assertEquals(1.5118, r.utilizationRatio, 0.005)
    }
}
