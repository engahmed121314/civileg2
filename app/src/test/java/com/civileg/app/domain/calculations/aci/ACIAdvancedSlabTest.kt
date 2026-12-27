// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ACIAdvancedSlabTest {

    private lateinit var engine: ACIAdvancedSlab
    private val supportConditions = SlabSupportConditions(
        edgeA = EdgeCondition.SIMPLY_SUPPORTED,
        edgeB = EdgeCondition.SIMPLY_SUPPORTED,
        edgeC = EdgeCondition.SIMPLY_SUPPORTED,
        edgeD = EdgeCondition.SIMPLY_SUPPORTED
    )

    @Before
    fun setUp() {
        engine = ACIAdvancedSlab()
    }

    @Test
    fun testSolidSlab_goldenVector() {
        val slabType = SlabType.Solid(
            thickness = 160.0,
            shortSpan = 4.5,
            longSpan = 5.5,
            supportConditions = supportConditions
        )

        val result = engine.designSlab(
            slabType = slabType,
            fcu = 30.0,
            fy = 420.0,
            deadLoad = 4.5,
            liveLoad = 3.5,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )

        assertNotNull(result)
        assertTrue(result.flexureResult.requiredReinforcement > 0.0)
        assertTrue(result.flexureResult.providedReinforcement >= result.flexureResult.requiredReinforcement)
    }

    @Test(expected = IllegalArgumentException::class)
    fun testNegativeDeadLoad_rejectedByInputGuard() {
        val slabType = SlabType.Solid(
            thickness = 160.0,
            shortSpan = 4.5,
            longSpan = 5.5,
            supportConditions = supportConditions
        )

        engine.designSlab(
            slabType = slabType,
            fcu = 30.0,
            fy = 420.0,
            deadLoad = -4.5,
            liveLoad = 3.5,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )
    }

    @Test
    fun testFlatPlate_goldenVector() {
        val slabType = SlabType.FlatPlate(
            thickness = 200.0,
            panelLength = 6.0,
            panelWidth = 6.0,
            columnSize = 450.0
        )

        val result = engine.designSlab(
            slabType = slabType,
            fcu = 30.0,
            fy = 420.0,
            deadLoad = 5.0,
            liveLoad = 3.0,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )

        assertNotNull(result)

        // The panel is entered in metres. 6 x 6 m at wu = 1.2 x 5 + 1.6 x 3 = 6.0 + 4.8 = 10.8 kN/m2 gives
        // Mo = 10.8 x 6 x 36 / 8 = 291.6 kN.m, and ACI Table 8.3.1.1 gives h_min = 6000 / 30 = 200 mm.
        // Reading the panel as millimetres made those 3.02e-7 kN.m and 0.2 mm.
        assertEquals(200.0, result.flexureResult.minThickness, 1e-6)
        val moNote = result.flexureResult.codeNotes.single { it.startsWith("Mo = wu") }
        assertEquals(291.6, moNote.substringAfterLast("= ").removeSuffix(" kN.m").toDouble(), 0.05)

        // ACI 8.10.4: M- = 0.70 x 291.6 = 204.12 kN.m, the governing negative share of Table 8.10.4.2 for a slab
        // without beams, because the page states neither the span position nor the edge restraint. 75% of it sits
        // in the column strip (8.10.5.1 at alpha_f1 l2/l1 = 0), which is min(ln/2, l2/2) = 3.0 m wide, so
        // 0.75 x 204.12 / 3.0 = 51.03 kN.m/m. With d = 200 - 20 - 6 = 174 mm, fc' = 24 MPa and fy = 420:
        // Rn = 51.03e6 / (0.9 x 1000 x 174^2) = 1.8728, rho = 0.0046845, As = 0.0046845 x 1000 x 174 = 815.2 mm2/m.
        // The positive side is 45.97 x 10.8 / 11.2 = 44.33 kN.m/m in the middle strip, below that, so the negative
        // governs. The interior-span pair of 8.10.4.1 would give 754.1 and understate the support moment.
        assertEquals(815.2, result.flexureResult.requiredReinforcement, 0.1)
    }

    /**
     * The page enters the one-way span in metres - the field is labelled Span (m) and AdvancedDesignScreen.kt:570
     * passes it through unchanged - so 6.0 is a six-metre span. The engine used to divide it by a thousand for
     * the moment and hand it to the base engine as millimetres, which designed a 6 mm slab: As = 328.9 mm2/m,
     * minimum thickness 0.30 mm, utilization 2.75e-06, and a green result on every row.
     *
     * Executed against the engine, 6.0 now gives As = 908.5 mm2/m and a minimum thickness from ACI 318 Table 7.3.1.1
     * for a one-way slab: 6000 / 20 = 300 mm, times the printed fy modifier 0.4 + 400/700 = 0.9714285714, which is
     * 291.43 mm at fy 400. So a 200 mm section is below the minimum and the utilization is 2.770 - the honest answer
     * for this thickness, not a pass.
     */
    @Test
    fun aSixMetreOneWaySpanIsDesignedAsSixMetres() {
        val slab = SlabType.OneWay(thickness = 200.0, span = 6.0, width = 4.0)
        val f = engine.designSlab(slab, 30.0, 400.0, 6.0, 3.0, null, LoadCombination.DEAD_LIVE).flexureResult
        assertEquals("steel for a 6 m span on a 200 mm slab", 908.5, f.requiredReinforcement, 1.0)
        // 6000 / 20 = 300 mm, x (0.4 + 400/700) = 0.9714285714 -> 291.43 mm at fy 400.
        assertEquals("Table 7.3.1.1 minimum thickness for a 6 m one-way span at fy 400", 291.43, f.minThickness, 0.05)
        assertTrue("a 200 mm slab is below that minimum, so the design does not pass", f.utilizationRatio > 1.0)
    }

    /** The millimetre reading of the same field must not read as a design at all: 0.006 m is a 6 mm span. */
    @Test
    fun aSixMillimetreSpanIsNotAOneWayDesign() {
        val slab = SlabType.OneWay(thickness = 200.0, span = 0.006, width = 4.0)
        val f = engine.designSlab(slab, 30.0, 400.0, 6.0, 3.0, null, LoadCombination.DEAD_LIVE).flexureResult
        assertTrue("a 6 mm span cannot carry a 300 mm minimum thickness", f.minThickness < 1.0)
        assertTrue("and its utilization is numerically meaningless", f.utilizationRatio < 1e-3)
    }

    /**
     * The shear demand used to be computed on the span divided by a thousand, so a 6.0 m panel reported
     * appliedShear = 0.0378 kN/m against a capacity of 144.9 and passed on a number no panel produces.
     *
     * Hand: the engine's factored load for dead 6.0 and live 3.0 is 1.2 x 6.0 + 1.6 x 3.0 = 7.2 + 4.8 = 12.0 kN/m2, so
     * Vu = wu l / 2 = 12.0 x 6.0 / 2 = 36.0 kN/m for every slab type on the page. Executed against the engine
     * after the fix, all three report 36.0.
     */
    @Test
    fun theShearDemandIsTheRealShearOnTheRealSpan() {
        val hand = 36.0
        val cases = listOf(
            "OneWay" to SlabType.OneWay(thickness = 200.0, span = 6.0, width = 4.0),
            "Solid" to SlabType.Solid(thickness = 200.0, shortSpan = 6.0, longSpan = 7.0, supportConditions = supportConditions),
            "TwoWay" to SlabType.TwoWay(thickness = 200.0, shortSpan = 6.0, longSpan = 7.0, supportConditions = supportConditions)
        )
        for ((name, slab) in cases) {
            val c = engine.designSlab(slab, 30.0, 400.0, 6.0, 3.0, null, LoadCombination.DEAD_LIVE).shearCheck
            assertEquals("$name: Vu must be the shear on the 6.0 m span", hand, c.appliedShear, 0.1)
        }
    }

    /** And a span read as millimetres is now visibly impossible instead of silently passing: 6000 m is not a design. */
    @Test
    fun aSpanTypedInMillimetresDoesNotPassTheShearCheck() {
        val c = engine.designSlab(
            SlabType.OneWay(thickness = 200.0, span = 6000.0, width = 4.0),
            30.0, 400.0, 6.0, 3.0, null, LoadCombination.DEAD_LIVE
        ).shearCheck
        assertTrue("a 6000 m span cannot pass", !c.isSafe)
    }

    /**
     * The Hordi branch divided the span by a thousand before using it, so the rib moment and the rib shear were
     * computed on 0.006 m instead of 6.0 m - a million times low on the moment, since it carries the span squared.
     *
     * Hand: wu = 1.2 x 6.0 + 1.6 x 3.0 = 12.0 kN/m2, rib spacing 0.5 m, so w = 12.0 x 0.5 = 6.0 kN/m per rib,
     * Mu = w L^2 / 10 = 6.0 x 36 / 10 = 21.6 kN.m per rib and Vu = w L / 2 = 6.0 x 6.0 / 2 = 18.0 kN per rib. Executed after the fix the section needs As = 239.5 mm2 per rib.
     */
    @Test
    fun aHordiRibIsDesignedOnTheSpanInMetres() {
        val hordi = SlabType.Hordi(
            totalThickness = 300.0, ribWidth = 120.0, ribSpacing = 500.0,
            blockWidth = 400.0, blockHeight = 200.0, span = 6.0, supportConditions = supportConditions
        )
        val f = engine.designSlab(hordi, 30.0, 400.0, 6.0, 3.0, null, LoadCombination.DEAD_LIVE).flexureResult
        assertEquals("steel per rib for a 6 m span on a 300 mm ribbed slab", 239.5, f.requiredReinforcement, 1.0)
        assertTrue("and the section must not be designed as a 6 mm span", f.utilizationRatio < 1.0)
    }
}
