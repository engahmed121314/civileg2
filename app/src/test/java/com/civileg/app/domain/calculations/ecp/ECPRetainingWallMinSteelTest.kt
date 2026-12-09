package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.RetainingWallDesign
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sqrt

/**
 * ECP 203 minimum steel for the retaining wall, read from the printed code. Every rule is carried on every
 * element and the greatest governs:
 *  - 6-5-2-2 with Table (6-14) for the stem, on the gross Ac = b x t;
 *  - 6-7-1-1 item 2 for the toe and heel, on Ac, plus five 12 mm bars per metre;
 *  - 4-2-1-2-4-c item 1, which is CONDITIONAL: where the flexural steel the section requires is below the
 *    Eq (4-9) area, the minimum is that requirement increased by 30 per cent, and the increased value may not
 *    pass the Eq (4-9) value. Where the requirement already reaches Eq (4-9) the item adds nothing at all.
 *    The requirement itself is a term of the same max, so a minimum can raise it and never lower it.
 * The 0.26 sqrt(fcu)/fy form these sites used to carry appears on no printed page.
 *
 * Hand numbers, b = 1000 mm, d = t - 58, Eq (4-9) = max(0.225 sqrt(fcu)/fy, 1.1/fy) x b x d:
 *   fcu 30, fy 420, stem t 300 (d 242): Eq (4-9) 0.00293423 x 242000 = 710.1; Table (6-14) 0.15% of 300000 =
 *     450; both faces 0.40% of 300000 = 1200 -> 600 per face; total vertical 0.50% of 300000 = 1500 -> 750 per
 *     face; requirement 400 -> 1.3 x 400 = 520, under the 710.1 cap. Governing 750.
 *   fcu 30, fy 420, footing t 400 (d 342): Eq (4-9) 0.00293423 x 342000 = 1003.5; 0.15% of 400000 = 600;
 *     five 12 mm = 565.5. Requirement 600 -> 1.3 x 600 = 780, under the cap -> 780. Requirement 900 ->
 *     1.3 x 900 = 1170, over the cap -> 1003.5. Requirement 1200 -> the item does not apply, 1200 stands.
 *   fcu 30, fy 420, footing d 306.72 (t 364.72): Eq (4-9) 0.00293423 x 306720 = 900.0; 0.15% = 547.1;
 *     five 12 mm = 565.5. Requirement 600 -> 1.3 x 600 = 780, under the 900 cap -> 780; requirement 1200 ->
 *     the item does not apply -> 1200.
 *   fcu 25, fy 400, stem t 400 (d 342): Eq (4-9) 0.0028125 x 342000 = 961.9; 0.15% = 600; both faces 800 per
 *     face; total vertical 1000 per face. Governing 1000 at any requirement below it.
 *   fcu 45, fy 400, stem t 400: floor 0.18% = 720; Eq (4-9) 0.00377334 x 342000 = 1290.5; requirement 1000 ->
 *     1.3 x 1000 = 1300, over the cap -> 1290.5 governs.
 *   fcu 30, fy 240 (ordinary mild steel), stem t 400: floor 0.25% = 1000; Eq (4-9) 0.00513490 x 342000 =
 *     1756.1; requirement 1400 -> 1.3 x 1400 = 1820, over the cap -> 1756.1 governs.
 *   fcu 30, fy 1000 (hypothetical), footing t 400, requirement 200: Eq (4-9) 421.5, 1.3 x 200 = 260; the
 *     0.15% floor of 600 governs.
 *   Horizontal steel 6-5-2-2-2: 0.30% of Ac at fy 240, 0.25% above; bar not smaller than 0.25 x the vertical
 *     and not less than 8 mm; spacing not more than 15 x the vertical or 200 mm.
 *   Spacing floors on the count: 6-2-1-3-2 item 4 gives 5 bars per metre (200 mm) on the toe and heel,
 *     6-5-2-2-1 gives 4 bars per metre (250 mm) on the stem's vertical bars.
 */
class ECPRetainingWallMinSteelTest {

    private val b = 1000.0

    private fun dOf(t: Double) = t - 58.0

    @Test
    fun `stem minimum carries the wall clause, the conditional 30 per cent term and the requirement`() {
        val m = EcpWallMinSteel.stem(30.0, 420.0, b, dOf(300.0), 300.0, 400.0)
        assertEquals(750.0, m.area, 0.01)
        assertTrue("the governing rule is named: ${m.governing}", m.governing.startsWith("6-5-2-2-1"))
        assertTrue("the Eq (4-9) cap is carried: ${m.statement}", m.statement.contains("710"))
        assertTrue(m.statement.contains("600"))
        assertTrue(m.statement.contains("450"))
        assertTrue("the 30 per cent term is 1.3 x the requirement: ${m.statement}", m.statement.contains("520"))
        assertTrue("the requirement itself is a term: ${m.statement}", m.statement.contains("400"))
        assertTrue("no page number in app text", !m.statement.contains("page") && !m.statement.contains("printed"))
        assertFalse("the unsourced 0.26 form is gone", m.statement.contains("0.26"))
    }

    @Test
    fun `the 30 per cent term is taken from the requirement and stops at the Eq 4-9 value`() {
        // 1.3 x 600 = 780, under the 1003.5 cap: the term is 780, not the cap and not the requirement.
        val under = EcpWallMinSteel.footing(30.0, 420.0, b, dOf(400.0), 400.0, 600.0, "Toe bottom")
        assertEquals(780.0, under.area, 0.01)
        assertTrue("the 30 per cent term governs: ${under.governing}", under.governing.startsWith("4-2-1-2-4-c item 1"))
        assertTrue("the arithmetic is printed: ${under.statement}", under.statement.contains("780"))
        // 1.3 x 900 = 1170 would pass the 1003.5 cap, so the cap holds it: the statement has to say so.
        val capped = EcpWallMinSteel.footing(30.0, 420.0, b, dOf(400.0), 400.0, 900.0, "Heel top")
        assertEquals(1003.5, capped.area, 0.1)
        assertTrue("the cap is named on the page: ${capped.statement}", capped.statement.contains("cap binds"))
    }

    @Test
    fun `required 600 against an Eq 4-9 area of 900 lands on 780`() {
        // d 306.72 gives Eq (4-9) = 0.00293423 x 306720 = 900.0 exactly, so the two ends of the rule can be
        // checked against round numbers: 1.3 x 600 = 780 stays under the cap.
        val d = 306.72
        val t = d + 58.0
        assertEquals("Eq (4-9) on this section is the 900 the case is built on", 900.0,
            EcpWallMinSteel.eq49Area(30.0, 420.0, b, d), 0.5)
        val m = EcpWallMinSteel.footing(30.0, 420.0, b, d, t, 600.0, "Toe bottom")
        assertEquals("1.3 x 600 = 780, not 900 and not 600", 780.0, m.area, 0.01)
        assertTrue("the 0.15 per cent floor of ${0.0015 * b * t} is below the 780", m.area > 0.0015 * b * t)
    }

    @Test
    fun `a requirement at or above the Eq 4-9 area adds no minimum and is never reduced`() {
        val d = 306.72
        val t = d + 58.0
        val atCap = EcpWallMinSteel.footing(30.0, 420.0, b, d, t, 1200.0, "Heel top")
        assertEquals("the requirement stands untouched", 1200.0, atCap.area, 0.01)
        assertTrue("the governing term is the requirement itself: ${atCap.governing}",
            atCap.governing.startsWith("the flexural steel this section requires"))
        assertTrue("the item is reported as not applying: ${atCap.statement}", atCap.statement.contains("does not apply"))

        val far = EcpWallMinSteel.footing(30.0, 420.0, b, dOf(400.0), 400.0, 5000.0, "Heel top")
        assertEquals("a minimum may raise a requirement and never lower it", 5000.0, far.area, 0.01)
        val stemFar = EcpWallMinSteel.stem(25.0, 400.0, b, dOf(400.0), 400.0, 3000.0)
        assertEquals("same on the stem", 3000.0, stemFar.area, 0.01)
    }

    @Test
    fun `the section floor governs the foundation when the 30 per cent term is below it`() {
        // fcu 30, fy 1000 (hypothetical): Eq (4-9) 421.5, 1.3 x 200 = 260, the 0.15% floor of 600 governs.
        val m = EcpWallMinSteel.footing(30.0, 1000.0, b, dOf(400.0), 400.0, 200.0, "Heel top")
        assertEquals(600.0, m.area, 0.01)
        assertTrue(m.governing.startsWith("6-7-1-1 item 2"))
    }

    @Test
    fun `the wall minimum follows fcu and fy, and never falls below its own clause`() {
        // fcu 25, fy 400, t 400: the 0.50% total vertical line governs at 1000 per face.
        assertEquals(1000.0, EcpWallMinSteel.stem(25.0, 400.0, b, dOf(400.0), 400.0, 500.0).area, 0.01)
        // fcu 45, fy 400: 1.3 x 1000 = 1300 passes the Eq (4-9) 1290.5, so the cap holds it there.
        assertEquals(1290.5, EcpWallMinSteel.stem(45.0, 400.0, b, dOf(400.0), 400.0, 1000.0).area, 0.5)
        // Ordinary mild steel: 1.3 x 1400 = 1820 passes the Eq (4-9) 1756.1, capped there.
        assertEquals(1756.1, EcpWallMinSteel.stem(30.0, 240.0, b, dOf(400.0), 400.0, 1400.0).area, 1.0)
    }

    @Test
    fun `Eq 4-9 uses the same two bases as the beam and footing engines`() {
        // Eq (4-9) on b x d, the percentage floors on the gross Ac - ECPBeam's split, not one area for both.
        val fcu = 30.0
        val fy = 420.0
        val d = dOf(400.0)
        assertEquals(maxOf(0.225 * sqrt(fcu) / fy, 1.1 / fy) * b * d, EcpWallMinSteel.eq49Area(fcu, fy, b, d), 1e-9)
        assertEquals(0.0015 * b * 400.0, EcpWallMinSteel.floorArea(fcu, fy, b, 400.0), 1e-9)
        assertEquals(0.00165 * b * 400.0, EcpWallMinSteel.floorArea(35.0, fy, b, 400.0), 1e-9)
    }

    @Test
    fun `horizontal steel follows 6-5-2-2-2`() {
        assertEquals(0.0030, EcpWallMinSteel.horizontalRatio(240.0), 1e-12)
        assertEquals(0.0025, EcpWallMinSteel.horizontalRatio(420.0), 1e-12)
        assertEquals("0.25 x a 12 mm vertical bar is 3 mm, so the 8 mm floor governs", 8.0, EcpWallMinSteel.horizontalMinDiameter(12), 1e-12)
        assertEquals(8.0, EcpWallMinSteel.horizontalMinDiameter(32), 1e-12)
        assertEquals(150.0, EcpWallMinSteel.horizontalMaxSpacing(10), 1e-12)
        assertEquals(180.0, EcpWallMinSteel.horizontalMaxSpacing(12), 1e-12)
        assertEquals("15 x 16 = 240, capped at 200", 200.0, EcpWallMinSteel.horizontalMaxSpacing(16), 1e-12)
    }

    @Test
    fun `the spacing limits are counts per metre and the picker obeys them`() {
        assertEquals("6-2-1-3-2 item 4: 200 mm apart is 5 bars per metre", 5, EcpWallMinSteel.minBarsPerMetre(EcpWallMinSteel.SLAB_MAX_SPACING_MM))
        assertEquals("6-5-2-2-1: 250 mm apart is 4 bars per metre", 4, EcpWallMinSteel.minBarsPerMetre(EcpWallMinSteel.WALL_MAX_SPACING_MM))
        // The area alone is covered by one 28 mm bar at 1000 mm spacing, which no printed rule allows.
        assertEquals(1 to 28, RetainingWallDesign.selectBars(600.0))
        // With the slab floor the same 600 mm2/m becomes five bars: 5 x 132.7 = 663.7 at 200 mm.
        val floored = RetainingWallDesign.selectBars(600.0, minBars = EcpWallMinSteel.minBarsPerMetre(EcpWallMinSteel.SLAB_MAX_SPACING_MM))
        assertEquals(5 to 13, floored)
        assertTrue("5 phi 13 = ${5 * PI * 6.5 * 6.5}", 5 * PI * 6.5 * 6.5 >= 600.0)
        assertEquals("1000 / 5 = 200 mm", 200.0, 1000.0 / floored.first, 1e-9)
    }

    @Test
    fun `the page carries the minimum statement and the drawn horizontal bars obey the spacing limit`() {
        val r = CalculatorEngine(mockk(relaxed = true)).designRetainingWall(
            height = 4.0, soilDensity = 18.0, frictionAngle = 30.0, surcharge = 10.0,
            fcu = 25.0, fy = 400.0, preferredDiameter = 16, code = DesignCode.ECP
        )
        assertEquals("stem, toe and heel", 3, r.minSteelStatements.size)
        assertTrue("the sheet prints the engine's notes: ${r.codeNotes}", r.codeNotes.any { it.contains("minimum steel") })
        val step = r.calculationSteps.firstOrNull { it.title == "Minimum Steel" }
        assertTrue("the statement reaches the printed steps", step != null)
        assertTrue(step!!.formulaWithValues.contains("governs"))
        assertTrue("clause numbers are printed", step.codeReference.contains("6-5-2-2") && step.codeReference.contains("Eq (4-9)"))

        val dist = r.stemDistribution!!
        assertTrue("horizontal bar ${dist.diameter} mm >= 8 mm", dist.diameter >= 8)
        assertTrue("horizontal spacing ${dist.spacing} mm <= 200 mm", dist.spacing <= 200.0 + 1e-9)
        assertTrue("0.25% of the gross Ac at fy 400", dist.area >= 0.0025 * 1000.0 * 400.0 - 1e-6)
        assertEquals("spacing = 1000 / bars", 1000.0 / dist.numBars, dist.spacing, 1e-9)
        // 6-5-2-2-2's five-bar and area rules are on the horizontal steel, not on the main bars.
        assertTrue(dist.area >= 5 * PI * 36.0 - 1e-6)
    }
}
