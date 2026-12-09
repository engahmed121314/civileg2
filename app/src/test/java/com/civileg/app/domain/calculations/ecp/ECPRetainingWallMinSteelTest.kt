package com.civileg.app.domain.calculations.ecp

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
 * ECP 203-2025 minimum steel for the retaining wall, read from the printed code. Both rules are carried on
 * every element and the greater governs:
 *  - 6-5-2-2 with Table (6-14) for the stem (printed 6-61 and 6-62), on the gross Ac = b x t;
 *  - 6-7-1-1 item 2 for the toe and heel (printed 6-69), on Ac, plus five 12 mm bars per metre;
 *  - 4-2-1-2-4-c item 1 with Eq (4-9) (printed 4-10), mu_min = 0.225 sqrt(fcu)/fy not less than 1.1/fy, on
 *    b x d - the basis ECPBeam and ECPFooting already use.
 * The 0.26 sqrt(fcu)/fy form these sites used to carry appears on no printed page.
 *
 * Hand numbers, b = 1000 mm, d = t - 58:
 *   fcu 30, fy 420, stem t 300 (d 242): Eq (4-9) max(0.225*5.47723/420, 1.1/420) * 242000 = 710.1;
 *     Table (6-14) 0.15% of 300000 = 450; both faces 0.40% of 300000 = 1200 -> 600 per face; total vertical
 *     0.50% of 300000 = 1500 -> 750 per face. Governing 750.
 *   fcu 30, fy 420, footing t 400 (d 342): Eq (4-9) 0.00293423 * 342000 = 1003.5; 0.15% of 400000 = 600;
 *     five 12 mm = 565.5. Governing 1003.5.
 *   fcu 25, fy 400, stem t 400 (d 342): Eq (4-9) max(0.0028125, 0.00275) * 342000 = 961.9; 0.15% = 600;
 *     both faces 800 per face; total vertical 1000. Governing 1000.
 *   fcu 45, fy 400, stem t 400: floor 0.18% = 720; Eq (4-9) max(0.225*6.70820/400, 0.00275) * 342000 = 1290.5.
 *     Governing 1290.5.
 *   fcu 30, fy 240 (ordinary mild steel), stem t 400: floor 0.25% = 1000; Eq (4-9)
 *     max(0.0046875, 0.00458333) * 342000 = 1756.1. Governing 1756.1.
 *   fcu 30, fy 1000 (hypothetical), footing t 400: Eq (4-9) max(0.00123233, 0.0011) * 342000 = 421.5;
 *     floor 0.15% = 600; five 12 mm = 565.5. Governing 600, the section floor.
 *   Horizontal steel 6-5-2-2-2: 0.30% of Ac at fy 240, 0.25% above; bar not smaller than 0.25 x the vertical
 *     and not less than 8 mm; spacing not more than 15 x the vertical or 200 mm.
 */
class ECPRetainingWallMinSteelTest {

    private val b = 1000.0

    private fun dOf(t: Double) = t - 58.0

    @Test
    fun `stem minimum carries the wall clause and Eq 4-9, and the total vertical governs at 300 mm`() {
        val m = EcpWallMinSteel.stem(30.0, 420.0, b, dOf(300.0), 300.0)
        assertEquals(750.0, m.area, 0.01)
        assertTrue("the governing rule is named: ${m.governing}", m.governing.startsWith("6-5-2-2-1"))
        assertTrue("the other rules are carried with their areas: ${m.statement}", m.statement.contains("710"))
        assertTrue(m.statement.contains("600"))
        assertTrue(m.statement.contains("450"))
        assertTrue("no page number in app text", !m.statement.contains("page") && !m.statement.contains("printed"))
        assertFalse("the unsourced 0.26 form is gone", m.statement.contains("0.26"))
    }

    @Test
    fun `toe and heel minimum is Eq 4-9 at 400 mm, above the section floor and the five bar floor`() {
        val m = EcpWallMinSteel.footing(30.0, 420.0, b, dOf(400.0), 400.0, "Toe bottom")
        assertEquals(1003.5, m.area, 0.1)
        assertTrue(m.governing.startsWith("4-2-1-2-4-c"))
        assertTrue(m.statement.contains("600"))
        assertTrue(m.statement.contains("565"))
    }

    @Test
    fun `the section floor governs the foundation when Eq 4-9 falls below it`() {
        val m = EcpWallMinSteel.footing(30.0, 1000.0, b, dOf(400.0), 400.0, "Heel top")
        assertEquals(600.0, m.area, 0.01)
        assertTrue(m.governing.startsWith("6-7-1-1 item 2"))
    }

    @Test
    fun `the wall minimum follows fcu and fy, and never falls below its own clause`() {
        // fcu 25, fy 400, t 400: the 0.50% total vertical line governs at 1000 per face.
        assertEquals(1000.0, EcpWallMinSteel.stem(25.0, 400.0, b, dOf(400.0), 400.0).area, 0.01)
        // fcu 45, fy 400: Eq (4-9) governs at 1290.5, above the 0.18% floor and the 0.50% line.
        assertEquals(1290.5, EcpWallMinSteel.stem(45.0, 400.0, b, dOf(400.0), 400.0).area, 0.5)
        // Ordinary mild steel: Eq (4-9) governs at 1756.1, above the 0.25% floor of 1000.
        assertEquals(1756.1, EcpWallMinSteel.stem(30.0, 240.0, b, dOf(400.0), 400.0).area, 1.0)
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
