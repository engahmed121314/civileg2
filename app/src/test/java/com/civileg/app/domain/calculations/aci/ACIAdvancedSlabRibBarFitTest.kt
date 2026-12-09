package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The rib bar is the smallest diameter whose bars fit one row in the rib, and the rib's effective depth follows that
 * bar. The rule is ACI 25.2.1 clear spacing (greatest of 25 mm, db and 4/3 of the 20 mm aggregate = 26.7 mm here) read
 * through BeamBarLayout, the same helper SBCHordiSlabDesign's rib uses; the two-bars-per-row floor and the one-row
 * limit are the app's, and the one-row limit exists because this page measures d to a single layer's centroid.
 *
 * A 120 mm rib with 20 mm cover holds two bars of any diameter up to phi20 at that clear spacing, so the count cannot
 * absorb the steel: once the steel passes two bars of a diameter, the diameter steps up and d moves with it.
 */
class ACIAdvancedSlabRibBarFitTest {

    private lateinit var engine: ACIAdvancedSlab
    private lateinit var rib: SlabType.Hordi

    @Before
    fun setup() {
        engine = ACIAdvancedSlab()
        val supports = SlabSupportConditions(
            EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED,
            EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED
        )
        // 300 mm total, 120 mm rib, 500 mm c/c, 400 x 200 block, 6.0 m span: the page's own rib.
        rib = SlabType.Hordi(300.0, 120.0, 500.0, 400.0, 200.0, 6.0, supports)
    }

    private fun design(dead: Double, live: Double) = engine.designSlab(rib, 30.0, 400.0, dead, live, null, LoadCombination.DEAD_LIVE)

    private fun depth(f: SlabDesignResult): Double {
        val note = f.codeNotes.first { it.startsWith("Shear:") }
        return note.substringAfter("d=").substringBefore(")").trim().toDouble()
    }

    @Test
    fun threeDemands_threeDiameters_threeDepths() {
        // Loads -> wu = 1.4 (D + L), per rib = wu x 0.5, Mu = perRib x 6.0^2 / 10. f'c 24, fy 400, phi 0.90, bw 120.
        //
        // Light, D 2.0 + L 1.0: wu 4.2, 2.1 kN/m, Mu 7.56 kN.m. Flexure asks 78.2 mm2 at d = 275 (Rn 0.9256, rho
        //   0.002369), the 7.6.1.1 floor is the greater of 0.0030619 x 120 x 275 = 101.0 and 0.0015 x 120 x 300 = 54.0,
        //   so As = 101.0. 2 phi10 = 157.1 fit one row: phi10, d = 300 - 20 - 5 = 275.
        val light = design(2.0, 1.0).flexureResult
        assertEquals(101.0, light.requiredReinforcement, 0.5)
        assertEquals(10.0, light.barDiameter, 0.0)
        assertEquals(275.0, depth(light), 0.0)
        assertEquals(157.1, light.providedReinforcement, 0.1)

        // Default, D 6.0 + L 3.0: wu 12.6, 6.3 kN/m, Mu 22.68 kN.m. At phi10 the steel is 4 phi10 = 314.2 mm2, which
        //   needs two rows (2 per row at 27 mm clear); 3 phi12 needs two rows too; 2 phi14 = 307.9 fits one.
        //   d = 300 - 20 - 7 = 273, Rn 2.8177, rho 0.0076124, As 249.4.
        val normal = design(6.0, 3.0).flexureResult
        assertEquals(249.4, normal.requiredReinforcement, 0.5)
        assertEquals(14.0, normal.barDiameter, 0.0)
        assertEquals(273.0, depth(normal), 0.0)
        assertEquals(307.9, normal.providedReinforcement, 0.1)

        // Heavy, D 8.0 + L 6.0: wu 19.6, 9.8 kN/m, Mu 35.28 kN.m. 3 phi14 = 461.8 mm2 needs two rows, 2 phi16 = 402.1
        //   is short of the steel, so 2 phi18 = 508.9: d = 300 - 20 - 9 = 271, Rn 4.4480, rho 0.0127016, As 413.1.
        val heavy = design(8.0, 6.0).flexureResult
        assertEquals(413.1, heavy.requiredReinforcement, 0.5)
        assertEquals(18.0, heavy.barDiameter, 0.0)
        assertEquals(271.0, depth(heavy), 0.0)
        assertEquals(508.9, heavy.providedReinforcement, 0.1)
    }

    @Test
    fun aSectionNoDiameterFits_fallsBackToTheLargestBarAndWarns() {
        // The reachable end of the rule. D 12.0 + L 10.0: wu = 1.4 x 22 = 30.8, 15.4 kN/m per rib, Mu = 15.4 x 3.6 =
        // 55.44 kN.m. One row of the largest bar, 2 phi20, is 628.3 mm2; at d = 300 - 20 - 10 = 270 the section asks
        // Rn 7.0416 -> rho 0.022621 -> As = 0.022621 x 120 x 270 = 732.9 mm2, more than one row of anything holds.
        // The chooser must take phi20 (the largest) and the page must warn, not quietly print a two-row section.
        val r = design(12.0, 10.0)
        val f = r.flexureResult
        assertEquals(20.0, f.barDiameter, 0.0)
        assertEquals(732.9, f.requiredReinforcement, 1.0)
        assertEquals(270.0, depth(f), 0.0)
        assertEquals(942.5, f.providedReinforcement, 0.1)   // 3 phi20
        assertTrue("the fit warning must be reachable: ${f.warnings}", f.warnings.any { it.contains("25.2.1") && it.contains("rows") })
        assertTrue("and the arrangement is printed with the bar: ${f.codeNotes}", f.codeNotes.any { it.contains("3 dia 20") })
    }

    @Test
    fun everyChosenBarFitsTheRibInOneRow() {
        for ((dead, live) in listOf(2.0 to 1.0, 4.0 to 2.0, 6.0 to 3.0, 7.0 to 5.0, 8.0 to 6.0)) {
            val f = design(dead, live).flexureResult
            val note = f.codeNotes.first { it.startsWith("Rib steel:") }
            assertTrue("$dead/$live: ${note}", note.contains("one row of 2"))
            assertTrue("$dead/$live: no fit warning", design(dead, live).flexureResult.warnings.none { it.contains("25.2.1") })
        }
    }
}
