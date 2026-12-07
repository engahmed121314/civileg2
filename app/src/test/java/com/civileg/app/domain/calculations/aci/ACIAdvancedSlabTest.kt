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

        // The panel is entered in metres. 6 x 6 m at wu = (5 + 3) x 1.4 = 11.2 kN/m2 gives
        // Mo = 11.2 x 6 x 6^2 / 8 = 302.4 kN.m, and ACI Table 8.3.1.1 gives h_min = 6000 / 30 = 200 mm.
        // Reading the panel as millimetres made those 3.02e-7 kN.m and 0.2 mm.
        assertEquals(200.0, result.flexureResult.minThickness, 1e-6)
        val moNote = result.flexureResult.codeNotes.single { it.startsWith("Mo = wu") }
        assertEquals(302.4, moNote.substringAfterLast("= ").removeSuffix(" kN.m").toDouble(), 0.05)

        // 8.10.4.1 gives M- = 0.65 Mo = 196.56 kN.m, and 8.10.5.1 with Table 8.10.5.5 put 75% of it in
        // the column strip, which is min(ln/2, l2/2) = 3.0 m wide, so 49.14 kN.m/m. The depth is
        // 200 - 20 - 10/2 = 175 mm: the design selects Φ10 @ 101 mm, and d follows the bar it selects,
        // not a Φ12 nobody chose. At fc' = 24 MPa and fy = 420 that gives Rn = 1.7829,
        // rho = 0.004449 and As = 778.5 mm2/m. Minimum steel at this d is 510.3 mm2/m, so the moment
        // governs. Before the depth followed the selected bar this read 783.4 at d = 174; the four and
        // a half mm2 are the Φ12 that used to be assumed.
        assertEquals(778.5, result.flexureResult.requiredReinforcement, 0.1)
    }
}
