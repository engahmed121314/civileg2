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
 * Hand check, worked independently of the engine:
 *  - column section: c = 400 mm, d = 200 + 150 - 26 = 324 mm, bo = 4(400+324) = 2896 mm,
 *    loaded area (400+324)^2 = 0.5242 m2, net area 36 - 0.5242 = 35.4758 m2, Vu = 695.33 kN.
 *    beta = 1 so vc1 = 0.51 sqrt(24) = 2.498, vc2 = 0.083(40*324/2896 + 2) sqrt(24) = 2.634,
 *    vc3 = 0.33 sqrt(24) = 1.6167 -> vc = 1.6167, capacity = 1.6167 x 2896 x 324 / 1000 = 1516.9 kN,
 *    vu/(phi vc) = 0.7408 / (0.75 x 1.6167) = 0.611.
 *  - section outside the drop: c = 2000 mm, d = 200 - 26 = 174 mm (the slab's depth), bo = 4(2000+174) = 8696 mm,
 *    loaded area (2000+174)^2 = 4.726 m2, Vu = 19.6 x 31.274 = 613.0 kN,
 *    vc2 = 0.083(40*174/8696 + 2) sqrt(24) = 1.1387 -> vc = 1.1387, capacity = 1722.9 kN, ratio 0.47.
 */
class ACIAdvancedSlabDropPunchingTest {
    private val engine = ACIAdvancedSlab()

    private fun design(slab: SlabType.FlatSlab) =
        engine.designSlab(slab, 30.0, 420.0, 8.4, 5.6, null, LoadCombination.DEAD_LIVE)

    @Test
    fun columnSectionUsesTheColumnSizeAndTheDropDepth() {
        val p = design(SlabType.FlatSlab(200.0, 150.0, 2000.0, 6.0, 6.0, 400.0)).punchingShearCheck!!
        assertEquals(2896.0, p.criticalPerimeter, 1e-6)     // 4(400 + 324), not 4(2000 + 324) = 9296
        assertEquals(695.326, p.appliedShear, 0.01)
        assertEquals(1516.92, p.shearCapacity, 0.1)
        // utilization = vu / (0.75 vc) = (695.326 / 1516.92) / 0.75 = 0.6112: the capacity on the
        // line above is the nominal vc bo d, and the ratio divides by the reduced phi vc (22.5.5.1)
        assertEquals(0.6112, p.utilizationRatio, 1e-3)
        assertTrue(p.isSafe)
    }

    @Test
    fun outerSectionUsesTheSlabDepthAndTheDropPlanSize() {
        val p = design(SlabType.FlatSlab(200.0, 150.0, 2000.0, 6.0, 6.0, 400.0)).punchingShearCheck!!
        val outer = p.warnings.first { it.startsWith("Section outside the drop") }
        assertTrue(outer, outer.contains("d = 174 mm"))      // slab depth, not 324
        assertTrue(outer, outer.contains("bo = 8696 mm"))
        assertTrue(outer, outer.contains("Vu = 613.0 kN"))
        assertTrue(outer, outer.contains("1722.9 kN"))
    }

    @Test
    fun theTwoSectionsAreBothReportedWithTheirDepth() {
        val p = design(SlabType.FlatSlab(200.0, 150.0, 2000.0, 6.0, 6.0, 400.0)).punchingShearCheck!!
        assertTrue(p.warnings.any { it.startsWith("Section at the column") && it.contains("d = 324 mm") })
        assertTrue(p.warnings.any { it.startsWith("Governing section: at the column") })
    }

    @Test
    fun aSmallDropMakesTheOuterSectionGovern() {
        val p = design(SlabType.FlatSlab(200.0, 150.0, 1200.0, 6.0, 6.0, 400.0)).punchingShearCheck!!
        assertEquals(5496.0, p.criticalPerimeter, 1e-6)      // 4(1200 + 174)
        assertEquals(668.598, p.appliedShear, 0.01)
        assertEquals(1270.12, p.shearCapacity, 0.1)
        // utilization = (668.598 / 1270.12) / 0.75 = 0.7019, same phi Vc comparison as above
        assertEquals(0.7019, p.utilizationRatio, 1e-3)
        assertTrue(p.warnings.any { it.startsWith("Governing section: outside the drop") })
    }

    @Test
    fun aSectionThatDoesNotFitThePanelRefusesInsteadOfPassing() {
        val p = design(SlabType.FlatSlab(200.0, 150.0, 2000.0, 0.5, 0.5, 400.0)).punchingShearCheck!!
        assertFalse(p.isSafe)
        assertTrue(p.warnings.any { it.contains("NOT CALCULATED") })
    }
}
