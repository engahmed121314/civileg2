package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.SlabType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Punching shear for a flat slab with a drop panel, ACI 22.6.4.1, on a 6 x 6 m panel with 8.4 kN/m2 dead and
 * 5.6 kN/m2 live (wu = 19.6 kN/m2 after the 1.4 factor) and fc' = 0.8 x 30 = 24 MPa.
 *
 * The flexure design chooses a 14 mm bar. ACI 318-14 22.6.2.1 forms the punching depth as the average of the two
 * orthogonal effective depths: the two layers sit at cover + db/2 and cover + db + db/2, so their average is
 * h - cover - db, one full chosen bar below the cover. Both depths below are that average. They used to be formed
 * from half of a 12 mm bar (h - 26), which was 8 mm too deep in both sections.
 *
 * Hand check, worked independently of the engine:
 *  - column section: c = 400 mm, d = 200 + 150 - 20 - 14 = 316 mm, bo = 4(400+316) = 2864 mm,
 *    loaded area (400+316)^2 = 0.5127 m2, net area 36 - 0.5127 = 35.4873 m2, Vu = 695.55 kN.
 *    beta = 1 so vc1 = 0.51 sqrt(24) = 2.498, vc2 = 0.083(40*316/2864 + 2) sqrt(24) = 2.608,
 *    vc3 = 0.33 sqrt(24) = 1.6167 -> vc = 1.6167, capacity = 1.6167 x 2864 x 316 / 1000 = 1463.1 kN,
 *    vu/(phi vc) = 0.7686 / (0.75 x 1.6167) = 0.634.
 *  - section outside the drop: c = 2000 mm, d = 200 - 20 - 14 = 166 mm (the slab's depth), bo = 4(2000+166)
 *    = 8664 mm, loaded area (2000+166)^2 = 4.6916 m2, Vu = 19.6 x 31.3084 = 613.65 kN,
 *    vc2 = 0.083(40*166/8664 + 2) sqrt(24) = 1.1249 -> vc = 1.1249, capacity = 1617.8 kN, ratio 0.506.
 */
class ACIAdvancedSlabDropPunchingTest {
    private val engine = ACIAdvancedSlab()

    private fun design(slab: SlabType.FlatSlab) =
        engine.designSlab(slab, 30.0, 420.0, 8.4, 5.6, null, LoadCombination.DEAD_LIVE)

    @Test
    fun columnSectionUsesTheColumnSizeAndTheDropDepth() {
        val p = design(SlabType.FlatSlab(200.0, 150.0, 2000.0, 6.0, 6.0, 400.0)).punchingShearCheck!!
        assertEquals(2864.0, p.criticalPerimeter, 1e-6)     // 4(400 + 316), not 4(2000 + 316) = 9264
        assertEquals(695.552, p.appliedShear, 0.01)
        assertEquals(1463.12, p.shearCapacity, 0.1)
        assertEquals(0.6339, p.utilizationRatio, 1e-3)
        assertTrue(p.isSafe)
    }

    @Test
    fun outerSectionUsesTheSlabDepthAndTheDropPlanSize() {
        val p = design(SlabType.FlatSlab(200.0, 150.0, 2000.0, 6.0, 6.0, 400.0)).punchingShearCheck!!
        val outer = p.warnings.first { it.startsWith("Section outside the drop") }
        assertTrue(outer, outer.contains("d = 166 mm"))      // slab depth, not 316
        assertTrue(outer, outer.contains("bo = 8664 mm"))
        assertTrue(outer, outer.contains("Vu = 613.6 kN"))
        assertTrue(outer, outer.contains("1617.8 kN"))
    }

    @Test
    fun theTwoSectionsAreBothReportedWithTheirDepth() {
        val p = design(SlabType.FlatSlab(200.0, 150.0, 2000.0, 6.0, 6.0, 400.0)).punchingShearCheck!!
        assertTrue(p.warnings.any { it.startsWith("Section at the column") && it.contains("d = 316 mm") })
        assertTrue(p.warnings.any { it.startsWith("Governing section: at the column") })
    }

    @Test
    fun aSmallDropMakesTheOuterSectionGovern() {
        val p = design(SlabType.FlatSlab(200.0, 150.0, 1200.0, 6.0, 6.0, 400.0)).punchingShearCheck!!
        assertEquals(5464.0, p.criticalPerimeter, 1e-6)      // 4(1200 + 166)
        assertEquals(669.027, p.appliedShear, 0.01)
        assertEquals(1185.81, p.shearCapacity, 0.1)
        assertEquals(0.7523, p.utilizationRatio, 1e-3)
        assertTrue(p.warnings.any { it.startsWith("Governing section: outside the drop") })
    }

    @Test
    fun aSectionThatDoesNotFitThePanelRefusesInsteadOfPassing() {
        val p = design(SlabType.FlatSlab(200.0, 150.0, 2000.0, 0.5, 0.5, 400.0)).punchingShearCheck!!
        assertFalse(p.isSafe)
        assertTrue(p.warnings.any { it.contains("NOT ASSESSED") })
    }
}
