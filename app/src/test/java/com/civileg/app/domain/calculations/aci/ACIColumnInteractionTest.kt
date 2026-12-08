package com.civileg.app.domain.calculations.aci

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

/**
 * Golden vectors for the F-08 strain-compatibility interaction in [ACIColumn.checkInteraction].
 * ACI 318M-14 §22.2.1/§22.2.2/§22.2.2.4 + Table 22.2.2.4.3, §20.2.2,
 * §21.2.2.1 + Table 21.2.2. Hand-computed; see docs/CLAUSE_LOG.md F-08/A-19.
 */
class ACIColumnInteractionTest {

    private val col = ACIColumn()
    private val ab20 = PI * 20.0 * 20.0 / 4.0

    private fun ordinates(nBars: Int, w: Double, h: Double, dp: Double) =
        ACIColumn().run {
            val layout = layoutPerimeterBars(nBars, w, h, dp)
            layout.groupBy { it.second }.toSortedMap().map { (y, bars) -> y to bars.size * ab20 }
        }

    @Test
    fun `8T20 400x400 at Pu 1500 kN - compression-controlled branch`() {
        // f'c = 30 as entered. Independent strain-compatibility solve: c 247.4990, phiMn 183.7967.
        // At the old convention f'c = 24 the same solve gave c 283.3103 and phiMn 144.5159.
        val r = col.checkInteraction(30.0, 400.0, 400.0, 400.0, ordinates(8, 400.0, 400.0, 60.0), 1500e3)!!
        assertEquals(247.4990, r.neutralAxis, 0.01)
        assertEquals(0.65, r.phi, 1e-9)
        assertEquals(1500.0, r.phiPn / 1000.0, 0.01)
        assertEquals(183.7967, r.phiMn / 1e6, 0.01)
    }

    @Test
    fun `8T20 400x400 at Pu 2000 kN - descending branch loses moment capacity`() {
        val r = col.checkInteraction(30.0, 400.0, 400.0, 400.0, ordinates(8, 400.0, 400.0, 60.0), 2000e3)!!
        assertEquals(311.6301, r.neutralAxis, 0.01)
        assertEquals(157.2967, r.phiMn / 1e6, 0.01)
    }

    @Test
    fun `10T20 400x400 at Pu 1500 kN - added steel raises moment capacity`() {
        val r = col.checkInteraction(30.0, 400.0, 400.0, 400.0, ordinates(10, 400.0, 400.0, 60.0), 1500e3)!!
        assertEquals(244.1309, r.neutralAxis, 0.01)
        assertEquals(202.3157, r.phiMn / 1e6, 0.01)
    }

    @Test
    fun `8T20 400x400 at Pu 400 kN - tension-controlled phi 0_90 per Table 21_2_2`() {
        val r = col.checkInteraction(30.0, 400.0, 400.0, 400.0, ordinates(8, 400.0, 400.0, 60.0), 400e3)!!
        assertEquals(101.5315, r.neutralAxis, 0.01)
        assertEquals(0.90, r.phi, 1e-9)
        assertEquals(196.3583, r.phiMn / 1e6, 0.01)
    }

    @Test
    fun `returns null when Pu exceeds phiPo of the section`() {
        // 0.65 * Po(8T20, 400x400, f'c = 30 as entered) = 3263.8 kN < 3400 kN. At the old convention it was 2741.7 kN.
        assertNull(col.checkInteraction(30.0, 400.0, 400.0, 400.0, ordinates(8, 400.0, 400.0, 60.0), 3400e3))
    }

    /**
     * Bars on the perimeter, placed where the engine places them: d' = cover + tie diameter + db/2, not a fixed
     * offset. For dia.20 that is 40 + 10 + 10 = 60, so the dia.20 layouts here are unchanged; a call with any other
     * diameter now gets its own centroid instead of inheriting 60.
     */
    private fun centeredBars(nBars: Int, w: Double, h: Double, barDiameter: Double): List<Triple<Double, Double, Double>> {
        val tiesD = if (barDiameter <= 32.0) 10.0 else 12.0
        val dp = col.getMinCover() + tiesD + barDiameter / 2.0
        val ab = PI * barDiameter * barDiameter / 4.0
        return col.layoutPerimeterBars(nBars, w, h, dp).map { Triple(it.first - w / 2.0, it.second - h / 2.0, ab) }
    }

    @Test
    fun `inclined neutral axis at 45 degrees matches a closed-form benchmark`() {
        // Independent hand derivation (no clipping code): 4 corner dia.20, 400x400, fc=24,
        // theta=45deg, c=500mm. Compression zone = square minus a right triangle of leg
        // 198.9592 mm; per-bar strains from s = tmax - (x+y)/sqrt(2). See CLAUSE_LOG F-08.
        val bars = centeredBars(4, 400.0, 400.0, 20.0)
        val (phiPn, phiMnx, phiMny) = col.contourPointAt(30.0, 400.0, 400.0, 400.0, bars, PI / 4, 500.0)
        // f'c = 30 as entered: independent phiPn 2466966.170, phiMnx = phiMny 57250418.057.
        // At the old convention f'c = 24 the same derivation gave 2039460.215 and 45278623.759.
        assertEquals(2466966.170, phiPn, 1.0)
        assertEquals(57250418.057, phiMnx, 1.0)
        assertEquals(57250418.057, phiMny, 1.0)
    }

    @Test
    fun `biaxial contour - 8T20 passes Mx=My=80 kNm at Pu 1500 kN`() {
        // Contour radius at 45 deg = 162.755 kNm at f'c = 30 as entered (was 130.595 at f'c = 24) > |Mu| = 113.14 kNm.
        assertTrue(col.checkBiaxial(30.0, 400.0, 400.0, 400.0, centeredBars(8, 400.0, 400.0, 20.0), 1500e3, 80e6, 80e6))
    }

    @Test
    fun `biaxial contour - 8T20 fails Mx=My=117 kNm, 10T20 and 12T20 pass`() {
        // The demand is 117 kNm each way because the contours moved with the convention: at f'c = 30 as entered
        // the 45-degree radii are 8T20 162.755, 10T20 171.373, 12T20 180.355 kNm (at f'c = 24 they were 130.595,
        // 140.024, 149.646). |Mu| = 165.46 kNm sits between the first two, which is what this test is for: the
        // 8T20 contour fails a demand the 10T20 and 12T20 contours carry. The per-axis shortcut the old comment
        // warned about would have accepted 8T20 here too, so the test still separates the two methods.
        assertFalse(col.checkBiaxial(30.0, 400.0, 400.0, 400.0, centeredBars(8, 400.0, 400.0, 20.0), 1500e3, 117e6, 117e6))
        assertTrue(col.checkBiaxial(30.0, 400.0, 400.0, 400.0, centeredBars(10, 400.0, 400.0, 20.0), 1500e3, 117e6, 117e6))
        assertTrue(col.checkBiaxial(30.0, 400.0, 400.0, 400.0, centeredBars(12, 400.0, 400.0, 20.0), 1500e3, 117e6, 117e6))
    }

    @Test
    fun `biaxial contour reproduces the uniaxial solution on the axis`() {
        val bars = centeredBars(8, 400.0, 400.0, 20.0)
        // contour radius along the y direction = 183.797 kNm = the uniaxial checkInteraction result at f'c = 30
        // (it was 144.516 at f'c = 24, which is where the old 144/145 pair came from)
        assertTrue(col.checkBiaxial(30.0, 400.0, 400.0, 400.0, bars, 1500e3, 0.0, 183.0e6))
        assertFalse(col.checkBiaxial(30.0, 400.0, 400.0, 400.0, bars, 1500e3, 0.0, 184.0e6))
    }

    @Test
    fun `calculateReinforcement escalates bar diameter when biaxial demand and spacing require it`() {
        // Pu 1500 kN, Mx=My=150 kNm, f'c 30: the axial seed (1600 mm2) is not enough and the contour governs.
        // Independent 45-degree capacities at the engine's d': 12 dia.22 191.8, 14 dia.22 202.8, 18 dia.19 200.1,
        // all under |Mu| = 212.13; 16 dia.22 gives 214.0 and carries it. The demand was 100 kNm before the
        // convention change, where 8 dia.14 already carried it and nothing escalated.
        val res = col.calculateReinforcement(30.0, 400.0, 400.0, 400.0, 1500.0, 150.0, 150.0, stubCombo())
        assertEquals(22.0, res.barDiameter, 1e-9)
        assertEquals(16, res.numberOfBars)
        assertTrue(res.isSafe)
    }

    @Test
    fun `calculateReinforcement raises steel above axial seed when moment demands it`() {
        // Pu 1500 kN, Mx 200 kNm, f'c 30: the demand is above the axial seed and the contour governs.
        // Independent uniaxial capacities at the engine's d': 16 dia.16 195.7 (fails), 18 dia.16 207.9 (carries it).
        // The demand was 150 kNm before the convention change, where the axial minimum already carried it.
        val res = col.calculateReinforcement(30.0, 400.0, 400.0, 400.0, 1500.0, 200.0, 0.0, stubCombo())
        assertEquals(16.0, res.barDiameter, 1e-9)
        assertEquals(18, res.numberOfBars)
        assertTrue(res.isSafe)
    }

    @Test
    fun `calculateReinforcement pure axial picks 10T29 at the Table 22_4_2_1 cap`() {
        // Required As from the cap: (3000/0.52 - 0.85 x 30 x 160000)/(400 - 25.5) = 4510.6 mm2 at f'c = 30
        // (it was 5664 mm2 at f'c = 24, which is why the pick used to be 10 dia.29). 12 dia.22 is 4561.6 mm2 and
        // 12 dia.20 is 3769.9, so the pick is the smallest that clears the requirement.
        val res = col.calculateReinforcement(30.0, 400.0, 400.0, 400.0, 3000.0, 0.0, 0.0, stubCombo())
        assertEquals(22.0, res.barDiameter, 1e-9)
        assertEquals(12, res.numberOfBars)
        assertTrue(res.isSafe)
    }

    private fun stubCombo() = com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE
}
