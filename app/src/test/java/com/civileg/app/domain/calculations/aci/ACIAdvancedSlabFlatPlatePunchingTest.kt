package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.SlabType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Plain flat plate punching demand, ACI 22.6.4.1. The page enters the panel in metres and the punching arithmetic
 * works in millimetres; feeding metres made the net loaded area negative, so the demand came out negative and the
 * check passed. Panel 6 x 6 m, 200 mm slab, 400 mm column, 8.4 kN/m2 dead and 5.6 kN/m2 live (wu = 19.6 kN/m2),
 * fc' = 0.8 x 30 = 24 MPa.
 *
 * The flexure design chooses a 16 mm bar for this panel, and ACI 318-14 22.6.2.1 forms the punching depth from
 * that bar: d = 200 - 20 - 16 = 164 mm, one full chosen bar. It used to be 200 - 26 = 174 mm, which is half of a
 * 12 mm bar the design did not choose; 10 mm deeper and 40 mm longer on the perimeter, both of which overstate
 * the capacity.
 *
 * Hand check with d = 164 mm: bo = 4(400 + 164) = 2256 mm, loaded area (400+164)^2 = 0.3181 m2, net area
 * 36 - 0.3181 = 35.6819 m2, Vu = 19.6 x 35.6819 = 699.37 kN (the metres bug returned -6.9 kN).
 * vc1 = 0.51 sqrt(24) = 2.498, vc2 = 0.083(40*164/2256 + 2) sqrt(24) = 1.996, vc3 = 0.33 sqrt(24) = 1.6167,
 * so vc = 1.6167 and the capacity is 1.6167 x 2256 x 164 / 1000 = 598.1 kN.
 * vu = 699.37e3 / (2256 x 164) = 1.8903 MPa against phi vc = 0.75 x 1.6167 = 1.2125 MPa, utilization 1.559: FAIL.
 */
class ACIAdvancedSlabFlatPlatePunchingTest {
    private val engine = ACIAdvancedSlab()

    private fun design(panel: Double = 6.0, column: Double = 400.0) = engine.designSlab(
        SlabType.FlatPlate(200.0, panel, panel, column), 30.0, 420.0, 8.4, 5.6, null, LoadCombination.DEAD_LIVE
    )

    @Test
    fun theDemandIsPositiveAndOfTheRightMagnitude() {
        val p = design().punchingShearCheck!!
        assertTrue("demand must be positive, was ${p.appliedShear}", p.appliedShear > 0.0)
        assertEquals(699.37, p.appliedShear, 0.2)
        assertEquals(2256.0, p.criticalPerimeter, 1e-6)
        assertEquals(598.1, p.shearCapacity, 0.2)
        assertEquals(1.559, p.utilizationRatio, 2e-3)
        assertFalse("a 200 mm flat plate on a 6 m panel with a 400 mm column is over the ACI punching limit", p.isSafe)
    }

    @Test
    fun aThickerSlabAndABiggerColumnBringItUnderTheLimit() {
        val p = engine.designSlab(
            SlabType.FlatPlate(300.0, 6.0, 6.0, 700.0), 30.0, 420.0, 8.4, 5.6, null, LoadCombination.DEAD_LIVE
        ).punchingShearCheck!!
        assertTrue(p.appliedShear > 0.0)
        assertTrue(p.isSafe)
    }

    @Test
    fun aLargerPanelCarriesMoreDemand() {
        val small = design(panel = 5.0).punchingShearCheck!!
        val large = design(panel = 8.0).punchingShearCheck!!
        assertTrue(large.appliedShear > small.appliedShear)
        // The loaded area follows the bar that panel's own design chose: 22 mm on the 8 m panel, so d = 158 mm and
        // (400 + 158)^2 = 0.3114 m2, not the 0.3295 m2 of a 174 mm depth.
        assertEquals(19.6 * (64.0 - 0.3114), large.appliedShear, 0.3)
    }
}
